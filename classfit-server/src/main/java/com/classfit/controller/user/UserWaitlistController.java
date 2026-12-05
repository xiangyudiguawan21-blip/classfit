package com.classfit.controller.user;

import com.classfit.annotation.Idempotent;
import com.classfit.dto.WaitlistConfirmDTO;
import com.classfit.dto.WaitlistJoinDTO;
import com.classfit.dto.WaitlistListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.UserWaitlistService;
import com.classfit.vo.WaitlistCancelVO;
import com.classfit.vo.WaitlistConfirmVO;
import com.classfit.vo.WaitlistJoinVO;
import com.classfit.vo.WaitlistPageVO;
import com.classfit.vo.WaitlistPositionVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/waitlist")
@RequiredArgsConstructor
@Tag(name = "小程序候补接口")
public class UserWaitlistController {

    private final UserWaitlistService userWaitlistService;

    /**
     * 加入候补（3.6.1）
     */
    @PostMapping
    @Operation(summary = "加入候补")
    public Result<WaitlistJoinVO> join(@Valid @RequestBody WaitlistJoinDTO dto) {
        return Result.success(userWaitlistService.join(dto));
    }

    /**
     * 我的候补列表（3.6.2）
     */
    @GetMapping("/my")
    @Operation(summary = "我的候补列表")
    public Result<PageResult<WaitlistPageVO>> my(@ParameterObject WaitlistListQueryDTO dto) {
        return Result.success(userWaitlistService.my(dto));
    }

    /**
     * 查询候补排位（3.6.3）
     */
    @GetMapping("/position/{scheduleId}")
    @Operation(summary = "查询候补排位")
    public Result<WaitlistPositionVO> position(@PathVariable Long scheduleId) {
        return Result.success(userWaitlistService.position(scheduleId));
    }

    /**
     * 候补递补确认（3.6.4）：强制 Idempotency-Key
     */
    @Idempotent(biz = "waitlist")
    @PostMapping("/{id}/confirm")
    @Operation(summary = "候补递补确认")
    public Result<WaitlistConfirmVO> confirm(@PathVariable Long id,
                                             @RequestBody(required = false) WaitlistConfirmDTO dto) {
        return Result.success(userWaitlistService.confirm(id, dto == null ? new WaitlistConfirmDTO() : dto));
    }

    /**
     * 取消候补（3.6.5）
     */
    @DeleteMapping("/{id}")
    @Operation(summary = "取消候补")
    public Result<WaitlistCancelVO> cancel(@PathVariable Long id) {
        return Result.success(userWaitlistService.cancel(id));
    }
}
