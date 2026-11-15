package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.result.Result;
import com.classfit.dto.AdminLoginDTO;
import com.classfit.vo.AdminInfoVO;
import com.classfit.vo.AdminLoginVO;
import com.classfit.service.AdminAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
@Tag(name="管理员认证接口")
public class AdminAuthController {


    private final AdminAuthService adminAuthService;

    @AuditLog(action = "ADMIN_LOGIN", targetType = "admin")
    @PostMapping("/login")
    @Operation(summary="管理员登录")
    public Result<AdminLoginVO> login(@Valid @RequestBody AdminLoginDTO adminLoginDTO) {
        log.info("管理员登录: {}", adminLoginDTO.getPhone());
        return Result.success(adminAuthService.login(adminLoginDTO));
    }


    //管理员信息
    @AuditLog(action = "ADMIN_INFO", targetType = "admin")
    @GetMapping("/info")
    @Operation(summary="获取管理员信息")
    public Result<AdminInfoVO> info() {
        log.info("查询管理员信息");
        return Result.success(adminAuthService.getInfo());
    }

    // 管理员退出
    @AuditLog(action = "ADMIN_LOGOUT", targetType = "admin")
    @PostMapping("/logout")
    @Operation(summary="管理员退出登录")
    public Result<Void> logout() {
        log.info("管理员退出登录");
        adminAuthService.logout();
        return Result.success(null); // 文档要求 data 返回 null
    }
}