package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.result.Result;
import com.classfit.dto.AdminLoginDTO;
import com.classfit.vo.AdminLoginVO;
import com.classfit.service.AdminAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminAuthController {


    private final AdminAuthService adminAuthService;

    @AuditLog(action = "ADMIN_LOGIN", targetType = "admin")
    @PostMapping("/login")
    public Result<AdminLoginVO> login(@Valid @RequestBody AdminLoginDTO adminLoginDTO) {
        log.info("管理员登录: {}", adminLoginDTO.getPhone());
        return Result.success(adminAuthService.login(adminLoginDTO));
    }
}