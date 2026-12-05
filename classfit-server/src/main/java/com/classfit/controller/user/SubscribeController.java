package com.classfit.controller.user;

import com.classfit.dto.SubscribeDTO;
import com.classfit.result.Result;
import com.classfit.service.UserAccountService;
import com.classfit.vo.SubscribeVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/subscribe")
@RequiredArgsConstructor
@Tag(name = "小程序订阅消息接口")
public class SubscribeController {

    private final UserAccountService userAccountService;

    @PostMapping
    @Operation(summary = "记录订阅消息授权")
    public Result<SubscribeVO> subscribe(@Valid @RequestBody SubscribeDTO dto) {
        return Result.success(userAccountService.subscribe(dto));
    }
}
