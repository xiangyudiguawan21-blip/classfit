package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.classfit.constant.MessageConstant;
import com.classfit.constant.RedisConstant;
import com.classfit.exception.BusinessException;
import com.classfit.properties.JwtProperties;
import com.classfit.utils.JwtUtil;
import com.classfit.dto.AdminLoginDTO;
import com.classfit.entity.User;
import com.classfit.vo.AdminLoginVO;
import com.classfit.mapper.UserMapper;
import com.classfit.service.AdminAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class AdminAuthServiceImpl implements AdminAuthService {

    private final UserMapper userMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final JwtProperties jwtProperties;
    private final BCryptPasswordEncoder passwordEncoder;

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
            stringRedisTemplate.opsForValue().increment(failKey);
            stringRedisTemplate.expire(failKey, 10, TimeUnit.MINUTES);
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

        // 4. 生成 Token 与白名单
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

        // 5. 返回
        String expireTimeStr = LocalDateTime.now()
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
}