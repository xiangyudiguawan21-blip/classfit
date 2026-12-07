package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.dto.BindPhoneDTO;
import com.classfit.dto.SubscribeDTO;
import com.classfit.dto.UserLoginDTO;
import com.classfit.dto.UserRegisterDTO;
import com.classfit.dto.UserUpdateDTO;
import com.classfit.dto.WxLoginDTO;
import com.classfit.entity.Coach;
import com.classfit.entity.User;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CoachMapper;
import com.classfit.mapper.UserMapper;
import com.classfit.service.UserAccountService;
import com.classfit.support.MpTokenService;
import com.classfit.support.WechatSubscriptionClient;
import com.classfit.vo.BindPhoneVO;
import com.classfit.vo.SubscribeVO;
import com.classfit.vo.UserInfoVO;
import com.classfit.vo.UserLoginVO;
import com.classfit.vo.UserRegisterVO;
import com.classfit.vo.WxLoginVO;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class UserAccountServiceImpl implements UserAccountService {

    private static final String USER_LOGIN_FAIL_KEY = "login:fail:user:";
    private static final String DEMO_SMS_CODE = "123456";
    private static final DefaultRedisScript<Long> CONSUME_SMS = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            return redis.call('DEL', KEYS[1])
            """, Long.class);
    private static final Map<String, String> TEMPLATE_NAMES = new LinkedHashMap<>();

    static {
        TEMPLATE_NAMES.put("CLASS_REMIND", "开课提醒");
        TEMPLATE_NAMES.put("WAITLIST_CALL", "候补递补");
        TEMPLATE_NAMES.put("BOOKING_RESULT", "预约结果");
        TEMPLATE_NAMES.put("REFUND_RESULT", "退款结果");
        TEMPLATE_NAMES.put("SYSTEM_NOTICE", "系统通知");
    }

    private final UserMapper userMapper;
    private final CoachMapper coachMapper;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final BCryptPasswordEncoder passwordEncoder;
    private final MpTokenService mpTokenService;
    private final WechatSubscriptionClient wechat;
    private final Clock clock;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserRegisterVO register(UserRegisterDTO dto) {
        String password = dto.getPassword();
        if (!password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new BusinessException(1003, "密码需 6~32 位且包含字母与数字");
        }
        if (dto.getCode() != null && !dto.getCode().isBlank()
                && !DEMO_SMS_CODE.equals(dto.getCode())) {
            throw new BusinessException(1003, "验证码错误");
        }
        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user WHERE phone = ?", Long.class, dto.getPhone());
        if (exists != null && exists > 0) {
            throw new BusinessException(1003, "该手机号已注册，请直接登录");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        User user = new User();
        user.setPhone(dto.getPhone());
        user.setPassword(passwordEncoder.encode(password));
        String nickname = dto.getNickname() == null || dto.getNickname().isBlank()
                ? "会员" + dto.getPhone().substring(dto.getPhone().length() - 4)
                : dto.getNickname();
        user.setNickname(nickname);
        user.setAvatarUrl("");
        user.setRealName("");
        user.setGender(0);
        user.setRole(0);
        user.setStatus(1);
        user.setCreditScore(100);
        user.setPoints(0);
        user.setCreateTime(now);
        user.setUpdateTime(now);
        userMapper.insert(user);

        UserRegisterVO vo = new UserRegisterVO();
        vo.setUserId(String.valueOf(user.getId()));
        vo.setNickname(user.getNickname());
        vo.setRole(user.getRole());
        vo.setToken(mpTokenService.issue(user));
        return vo;
    }

    @Override
    public UserLoginVO login(UserLoginDTO dto) {
        String failKey = USER_LOGIN_FAIL_KEY + dto.getPhone();
        String failValue = stringRedisTemplate.opsForValue().get(failKey);
        int failCount = failValue == null ? 0 : Integer.parseInt(failValue);
        if (failCount >= 5) {
            throw new BusinessException(1202, "尝试过于频繁，请 10 分钟后再试");
        }

        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, dto.getPhone()));
        if (user == null || !passwordEncoder.matches(dto.getPassword(), user.getPassword())) {
            Long count = stringRedisTemplate.opsForValue().increment(failKey);
            if (count != null && count == 1L) {
                stringRedisTemplate.expire(failKey, 10, TimeUnit.MINUTES);
            }
            if (count != null && count >= 5) {
                writeRiskLog(user == null ? null : user.getId(), "连续 5 次密码错误", 2);
            }
            throw new BusinessException(1003, "手机号或密码错误");
        }
        if (Integer.valueOf(2).equals(user.getRole())) {
            throw new BusinessException(1002, "请使用管理端登录入口");
        }
        if (Integer.valueOf(0).equals(user.getStatus())) {
            throw new BusinessException(1004, "账号已被禁用");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        stringRedisTemplate.delete(failKey);

        User update = new User();
        update.setId(user.getId());
        update.setLastLoginTime(now);
        userMapper.updateById(update);

        UserLoginVO vo = new UserLoginVO();
        vo.setToken(mpTokenService.issue(user));
        vo.setUserId(String.valueOf(user.getId()));
        vo.setRole(user.getRole());
        vo.setNickname(user.getNickname());
        vo.setAvatarUrl(user.getAvatarUrl() == null ? "" : user.getAvatarUrl());
        vo.setIsNewUser(false);
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WxLoginVO wxLogin(WxLoginDTO dto) {
        if (dto.getCode() == null || dto.getCode().isBlank()) {
            throw new BusinessException(1003, "登录凭证无效，请重新授权");
        }
        String openid = wechat.exchangeLoginCode(dto.getCode().strip());
        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getOpenid, openid));
        boolean isNewUser = false;
        LocalDateTime now = LocalDateTime.now(clock);
        if (user == null) {
            isNewUser = true;
            user = new User();
            user.setOpenid(openid);
            user.setPassword("");
            user.setNickname(dto.getNickname() == null || dto.getNickname().isBlank()
                    ? "微信用户" + openid.substring(Math.max(0, openid.length() - 4)) : dto.getNickname());
            user.setAvatarUrl(dto.getAvatarUrl() == null ? "" : dto.getAvatarUrl());
            user.setRealName("");
            user.setGender(0);
            user.setRole(0);
            user.setStatus(1);
            user.setCreditScore(100);
            user.setPoints(0);
            user.setCreateTime(now);
            user.setUpdateTime(now);
            try {
                userMapper.insert(user);
            } catch (DuplicateKeyException e) {
                user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getOpenid, openid));
                if (user == null) {
                    throw e;
                }
                isNewUser = false;
            }
        }
        if (Integer.valueOf(0).equals(user.getStatus())) {
            throw new BusinessException(1004, "账号已被禁用");
        }

        Coach coach = coachMapper.selectOne(
                new LambdaQueryWrapper<Coach>().eq(Coach::getUserId, user.getId()));
        Integer role = coach != null ? 1 : (user.getRole() == null ? 0 : user.getRole());

        User update = new User();
        update.setId(user.getId());
        update.setLastLoginTime(now);
        userMapper.updateById(update);

        WxLoginVO vo = new WxLoginVO();
        vo.setToken(mpTokenService.issue(user, role));
        vo.setUserId(String.valueOf(user.getId()));
        vo.setRole(role);
        vo.setIsNewUser(isNewUser);
        vo.setNeedBindPhone(user.getPhone() == null || user.getPhone().isBlank());
        vo.setNickname(user.getNickname());
        vo.setAvatarUrl(user.getAvatarUrl() == null ? "" : user.getAvatarUrl());
        vo.setCoachId(coach == null ? null : String.valueOf(coach.getId()));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BindPhoneVO bindPhone(BindPhoneDTO dto) {
        Long userId = currentUserId();
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getId, userId).last("FOR UPDATE"));
        if (user == null) {
            throw new BusinessException(1003, "用户不存在");
        }
        if (user.getPhone() != null && !user.getPhone().isBlank()) {
            throw new BusinessException(1203, "已绑定手机号，请勿重复操作");
        }

        String phone;
        if (dto.getCode() != null && !dto.getCode().isBlank()) {
            phone = wechat.exchangePhoneCode(dto.getCode().strip());
        } else {
            phone = dto.getPhone();
            if (phone == null || !phone.matches("^1[3-9]\\d{9}$")) {
                throw new BusinessException(1003, "手机号格式不正确");
            }
            String sms = dto.getSmsCode();
            if (sms == null || !sms.matches("[0-9]{6}") || !Long.valueOf(1).equals(stringRedisTemplate.execute(
                    CONSUME_SMS, List.of("sms:bind:" + userId + ":" + phone), sms))) {
                throw new BusinessException(1003, "验证码无效或已过期");
            }
        }

        Long bound = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user WHERE phone = ? AND id <> ?", Long.class, phone, userId);
        if (bound != null && bound > 0) {
            throw new BusinessException(1003, "该手机号已绑定其他账号");
        }
        User update = new User();
        update.setId(userId);
        update.setPhone(phone);
        try {
            userMapper.updateById(update);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(1003, "该手机号已绑定其他账号");
        }

        BindPhoneVO vo = new BindPhoneVO();
        vo.setPhone(phone);
        vo.setBound(true);
        return vo;
    }

    @Override
    public void logout() {
        String jti = BaseContext.getJti();
        if (jti != null) {
            stringRedisTemplate.delete(RedisConstant.LOGIN_TOKEN_KEY + jti);
        }
    }

    @Override
    public UserInfoVO info() {
        Long userId = currentUserId();
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(1003, "用户不存在");
        }
        Coach coach = coachMapper.selectOne(
                new LambdaQueryWrapper<Coach>().eq(Coach::getUserId, userId));
        Integer cardCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM membership_card WHERE user_id = ? AND status = 1 AND deleted = 0",
                Integer.class, userId);
        Integer couponCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_coupon WHERE user_id = ? AND status = 0 " +
                        "AND expired_at > NOW() AND deleted = 0", Integer.class, userId);
        Integer unreadCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE user_id = ? AND is_read = 0 AND deleted = 0",
                Integer.class, userId);

        UserInfoVO vo = new UserInfoVO();
        vo.setId(String.valueOf(user.getId()));
        vo.setPhone(user.getPhone());
        vo.setNickname(user.getNickname());
        vo.setRealName(user.getRealName());
        vo.setAvatarUrl(user.getAvatarUrl());
        vo.setGender(user.getGender());
        vo.setRole(user.getRole());
        vo.setStatus(user.getStatus());
        vo.setPoints(user.getPoints());
        vo.setCreditScore(user.getCreditScore());
        vo.setFreezeUntil(user.getFreezeUntil());
        vo.setCoachId(coach == null ? null : String.valueOf(coach.getId()));
        vo.setCardCount(cardCount == null ? 0 : cardCount);
        vo.setCouponCount(couponCount == null ? 0 : couponCount);
        vo.setUnreadCount(unreadCount == null ? 0 : unreadCount);
        vo.setCreateTime(user.getCreateTime());
        return vo;
    }

    @Override
    public void update(UserUpdateDTO dto) {
        Long userId = currentUserId();
        User update = new User();
        update.setId(userId);
        if (dto.getNickname() != null) {
            String nickname = dto.getNickname().trim();
            if (nickname.isEmpty()) {
                throw new BusinessException(1003, "昵称不能为空");
            }
            update.setNickname(nickname);
        }
        if (dto.getAvatarUrl() != null) {
            update.setAvatarUrl(dto.getAvatarUrl());
        }
        if (dto.getGender() != null) {
            update.setGender(dto.getGender());
        }
        userMapper.updateById(update);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SubscribeVO subscribe(SubscribeDTO dto) {
        Long userId = currentUserId();
        if (dto.getTemplateIds() == null || dto.getTemplateIds().isEmpty()
                || dto.getTemplateIds().size() > 3) {
            throw new BusinessException(1003, "订阅模板数量需在 1~3 个之间");
        }
        for (String templateId : dto.getTemplateIds()) {
            if (!TEMPLATE_NAMES.containsKey(templateId)) {
                throw new BusinessException(1003, "订阅模板不存在");
            }
        }

        List<String> subscribed = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        for (int i = 0; i < dto.getTemplateIds().size(); i++) {
            String templateId = dto.getTemplateIds().get(i);
            String result = dto.getResults() != null && dto.getResults().size() > i
                    ? dto.getResults().get(i) : "accept";
            int status = "accept".equals(result) ? 1 : 0;
            String templateName = TEMPLATE_NAMES.get(templateId);

            List<Long> existing = jdbcTemplate.queryForList(
                    "SELECT id FROM user_subscribe WHERE user_id = ? AND template_id = ? " +
                            "AND deleted = 0 ORDER BY id DESC LIMIT 1", Long.class, userId, templateId);
            if (existing.isEmpty()) {
                jdbcTemplate.update(
                        "INSERT INTO user_subscribe (id, user_id, template_id, template_name, status, " +
                                "subscribe_time, remark) VALUES (?, ?, ?, ?, ?, NOW(), ?)",
                        IdWorker.getId(), userId, templateId, templateName, status, result);
            } else {
                jdbcTemplate.update(
                        "UPDATE user_subscribe SET status = ?, template_name = ?, " +
                                "subscribe_time = NOW(), remark = ? WHERE id = ?",
                        status, templateName, result, existing.get(0));
            }
            if (status == 1) {
                subscribed.add(templateId);
            } else {
                rejected.add(templateId);
            }
        }

        SubscribeVO vo = new SubscribeVO();
        vo.setSubscribed(subscribed);
        vo.setRejected(rejected);
        return vo;
    }

    private Long currentUserId() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return userId;
    }

    private void writeRiskLog(Long userId, String rule, int level) {
        try {
            String ip = "";
            String deviceId = "";
            ServletRequestAttributes attributes =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                ip = request.getRemoteAddr() == null ? "" : request.getRemoteAddr();
                String header = request.getHeader("X-Device-Id");
                deviceId = header == null ? "" : header;
            }
            jdbcTemplate.update(
                    "INSERT INTO risk_log (id, user_id, device_id, ip, action, hit_rule, level, " +
                            "request_path, handle_result) VALUES (?, ?, ?, ?, 'login', ?, ?, '/user/login', ?)",
                    IdWorker.getId(), userId, deviceId, ip, rule, level, level);
        } catch (Exception ignored) {
            // 风控日志失败不阻断主流程
        }
    }
}
