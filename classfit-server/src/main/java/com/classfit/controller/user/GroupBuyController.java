package com.classfit.controller.user;

import com.classfit.annotation.Idempotent;
import com.classfit.dto.GroupBuyDTO.Join;
import com.classfit.dto.GroupBuyDTO.MyGroups;
import com.classfit.dto.GroupBuyDTO.Start;
import com.classfit.dto.PageQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.GroupBuyService;
import com.classfit.vo.GroupBuyVO.Detail;
import com.classfit.vo.GroupBuyVO.MyGroupRow;
import com.classfit.vo.GroupBuyVO.OpenGroupRow;
import com.classfit.vo.GroupBuyVO.Participation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/group-buy")
@RequiredArgsConstructor
@Tag(name = "拼团")
public class GroupBuyController {
    private final GroupBuyService groups;

    @Idempotent(biz = "group-buy-start")
    @PostMapping
    @Operation(summary = "发起拼团",
            description = "返回活动截止时间 expireTime 和团长个人支付截止时间 payExpireTime。默认 2 人成团。",
            parameters = @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "首次开团填写 UUID，重试同一次开团时沿用原值"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = "{\"scheduleId\":\"5001\",\"minMembers\":2}"))))
    public Result<Participation> start(@Valid @RequestBody Start request) {
        return Result.success(groups.start(request));
    }

    @Idempotent(biz = "group-buy-join", pathVariable = "id")
    @PostMapping("/{id}/join")
    @Operation(summary = "参与拼团",
            description = "现金参团传空 JSON。全员付齐后才生成预约，needPay 为 true 时调用模拟支付。",
            parameters = @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "首次参团填写 UUID，重试同一次参团时沿用原值"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = {
                            @ExampleObject(name = "现金参团", value = "{}"),
                            @ExampleObject(name = "使用会员卡", value = "{\"cardId\":\"1101\"}")
                    })))
    public Result<Participation> join(@PathVariable long id, @Valid @RequestBody Join request) {
        return Result.success(groups.join(id, request));
    }

    @GetMapping("/{id}")
    @Operation(summary = "拼团详情", description = "展示成团进度和双倒计时。支付单号和预约 ID 仅本人可见。")
    public Result<Detail> detail(@PathVariable long id) {
        return Result.success(groups.detail(id));
    }

    @GetMapping("/my")
    @Operation(summary = "我的拼团", description = "按拼团状态分页，0 拼团中、1 已成团、2 失败已退款。")
    public Result<PageResult<MyGroupRow>> mine(@Valid @ParameterObject MyGroups query) {
        return Result.success(groups.mine(query));
    }

    @GetMapping("/schedule/{scheduleId}")
    @Operation(summary = "场次进行中的拼团", description = "查询尚未满员且未截止的团，按活动截止时间升序。")
    public Result<PageResult<OpenGroupRow>> openGroups(@PathVariable long scheduleId,
                                                       @ParameterObject PageQueryDTO query) {
        return Result.success(groups.openGroups(scheduleId, query));
    }
}
