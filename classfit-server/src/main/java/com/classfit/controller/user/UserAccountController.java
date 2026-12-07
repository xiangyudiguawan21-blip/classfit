package com.classfit.controller.user;

import com.classfit.dto.BindPhoneDTO;
import com.classfit.dto.UserLoginDTO;
import com.classfit.dto.UserRegisterDTO;
import com.classfit.dto.UserUpdateDTO;
import com.classfit.dto.WxLoginDTO;
import com.classfit.result.Result;
import com.classfit.service.UserAccountService;
import com.classfit.vo.BindPhoneVO;
import com.classfit.vo.UserInfoVO;
import com.classfit.vo.UserLoginVO;
import com.classfit.vo.UserRegisterVO;
import com.classfit.vo.WxLoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
@Tag(name = "账号与登录")
public class UserAccountController {

    private final UserAccountService userAccountService;

    @PostMapping("/register")
    @Operation(summary = "手机号密码注册")
    public Result<UserRegisterVO> register(@Valid @RequestBody UserRegisterDTO dto) {
        return Result.success(userAccountService.register(dto));
    }

    @PostMapping("/login")
    @Operation(summary = "手机号密码登录")
    public Result<UserLoginVO> login(@Valid @RequestBody UserLoginDTO dto) {
        return Result.success(userAccountService.login(dto));
    }

    @PostMapping("/wxLogin")
    @Operation(summary = "微信小程序登录", description = "code 填 wx.login 返回的临时凭证，仅使用一次。")
    public Result<WxLoginVO> wxLogin(@Valid @RequestBody WxLoginDTO dto) {
        return Result.success(userAccountService.wxLogin(dto));
    }

    @PostMapping("/bindPhone")
    @Operation(summary = "绑定手机号", description = "微信授权时填写 getPhoneNumber 返回的 code。短信方式须同时提供 phone 和有效 smsCode。")
    public Result<BindPhoneVO> bindPhone(@RequestBody BindPhoneDTO dto) {
        return Result.success(userAccountService.bindPhone(dto));
    }

    @PostMapping("/logout")
    @Operation(summary = "退出登录")
    public Result<Void> logout() {
        userAccountService.logout();
        return Result.success(null);
    }

    @GetMapping("/info")
    @Operation(summary = "当前用户信息")
    public Result<UserInfoVO> info() {
        return Result.success(userAccountService.info());
    }

    @PutMapping("/info")
    @Operation(summary = "修改用户资料")
    public Result<Void> update(@Valid @RequestBody UserUpdateDTO dto) {
        userAccountService.update(dto);
        return Result.success(null);
    }
}
