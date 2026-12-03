package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.classfit.constant.MessageConstant;
import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.exception.BusinessException;
import com.classfit.properties.JwtProperties;
import com.classfit.dto.AdminLoginDTO;
import com.classfit.entity.User;
import com.classfit.utils.JwtUtil;
import com.classfit.vo.AdminInfoVO;
import com.classfit.vo.AdminLoginVO;
import com.classfit.mapper.UserMapper;
import com.classfit.service.AdminAuthService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuthServiceImpl implements AdminAuthService {

    private final UserMapper userMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final JwtProperties jwtProperties;
    private final BCryptPasswordEncoder passwordEncoder;
    private final Clock clock;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public AdminLoginVO login(AdminLoginDTO adminLoginDTO) {
        String phone = adminLoginDTO.getPhone();
        String password = adminLoginDTO.getPassword();

        // 1. 防爆破
        String failKey = RedisConstant.LOGIN_FAIL_KEY + phone;
        String failCountStr = stringRedisTemplate.opsForValue().get(failKey);
        int failCount = failCountStr == null ? 0 : Integer.parseInt(failCountStr);
        if (failCount >= 5) {
            throw new BusinessException(1202, MessageConstant.ACCOUNT_LOCKED);
        }

        // 2. 查库 & 校验
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
        if (user == null || !passwordEncoder.matches(password, user.getPassword())) {
            Long newCount = stringRedisTemplate.opsForValue().increment(failKey);
            if (newCount != null && newCount == 1) {
                stringRedisTemplate.expire(failKey, 10, TimeUnit.MINUTES);
            }
            // 达到锁定阈值时写风控日志（4.1.1：连续 5 次失败锁定并记录）
            if (newCount != null && newCount >= 5) {
                recordRiskLog("admin_login_fail_5", 2);
            }
            throw new BusinessException(1003, MessageConstant.PASSWORD_ERROR);
        }

        // 3. 角色状态校验
        if (user.getRole() != 2) {
            throw new BusinessException(1002, MessageConstant.NO_PERMISSION);
        }
        if (user.getStatus() == 0) {
            throw new BusinessException(1004, MessageConstant.ACCOUNT_DISABLED);
        }

        stringRedisTemplate.delete(failKey);

        // 4. 更新最后登录时间（只更新需要的字段，避免全字段回写覆盖并发修改）
        User update = new User();
        update.setId(user.getId());
        update.setLastLoginTime(LocalDateTime.now(clock));
        userMapper.updateById(update);

        // 5. 生成 Token 与白名单
        String jti = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", String.valueOf(user.getId()));
        claims.put("role", user.getRole());
        claims.put("terminal", "admin");
        claims.put("jti", jti);

        String token = JwtUtil.createJWT(jwtProperties.getAdminSecretKey(), jwtProperties.getAdminTtl(), claims);
        stringRedisTemplate.opsForValue().set(
                RedisConstant.LOGIN_TOKEN_KEY + jti,
                String.valueOf(user.getId()),
                jwtProperties.getAdminTtl(),
                TimeUnit.MILLISECONDS
        );

        // 6. 返回
        String expireTimeStr = LocalDateTime.now(clock)
                .plusSeconds(jwtProperties.getAdminTtl() / 1000)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        return AdminLoginVO.builder()
                .token(token)
                .adminId(String.valueOf(user.getId()))
                .nickname(user.getNickname())
                .role(user.getRole())
                .terminal("admin")
                .expireTime(expireTimeStr)
                .build();
    }

    /*
    获取当前登录的管理员信息
     */
    public AdminInfoVO getInfo() {
        //1.从ThreadLocal中获取当前登录用户ID
        Long userId = BaseContext.getUserId();
        User user = userMapper.selectById(userId);

        // 2. 校验
        if (user == null) {
            throw new BusinessException(1003, "管理员不存在");
        }
        if (user.getStatus() == 0) {
            throw new BusinessException(1004, "管理员账号已停用");
        }

        // 3. 根据文档，管理员拥有全量权限（写死返回）
        List<String> permissions = List.of(
                "venue", "course", "coach", "schedule", "booking",
                "review", "coupon", "points", "user", "dashboard",
                "risk", "knowledge", "cancel-rule"
        );

        return AdminInfoVO.builder()
                .id(String.valueOf(user.getId()))
                .phone(user.getPhone())
                .nickname(user.getNickname())
                .avatarUrl(user.getAvatarUrl() == null ? "" : user.getAvatarUrl())
                .role(user.getRole())
                .permissions(permissions)
                .lastLoginTime(user.getLastLoginTime())
                .build();
    }


   /*
    登出管理员
    */
    public void logout() {
        //从ThreadLocal中获取当前请求的jti
        String jti = BaseContext.getJti();
        if(jti != null){
            //删除redis中的白名单记录，使token立即失效
            stringRedisTemplate.delete(RedisConstant.LOGIN_TOKEN_KEY + jti);
        }
    }

    /**
     * 写风控日志（risk_log）：登录防爆破命中限流规则
     */
    private void recordRiskLog(String hitRule, int level) {
        try {
            String ip = "";
            String deviceId = "";
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest request = attrs.getRequest();
                ip = request.getRemoteAddr() == null ? "" : request.getRemoteAddr();
                String headerDeviceId = request.getHeader("X-Device-Id");
                deviceId = headerDeviceId == null ? "" : headerDeviceId;
            }
            jdbcTemplate.update(
                    "INSERT INTO risk_log (id, device_id, ip, action, hit_rule, level, request_path, handle_result) " +
                            "VALUES (?, ?, ?, 'login', ?, ?, '/admin/login', ?)",
                    IdWorker.getId(), deviceId, ip, hitRule, level, level);
        } catch (Exception e) {
            log.warn("写入风控日志失败：{}", e.getMessage());
        }
    }


}