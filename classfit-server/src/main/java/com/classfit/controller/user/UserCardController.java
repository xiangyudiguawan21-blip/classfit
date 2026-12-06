package com.classfit.controller.user;

import com.classfit.annotation.Idempotent;
import com.classfit.dto.CardDeductionsQueryDTO;
import com.classfit.dto.CardListQueryDTO;
import com.classfit.dto.CardPurchaseDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.UserCardService;
import com.classfit.vo.CardVO.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/card")
@RequiredArgsConstructor
@Tag(name = "会员卡")
public class UserCardController {
    private final UserCardService cards;

    @GetMapping("/list")
    @Operation(summary = "我的会员卡列表", description = "状态筛选支持逗号分隔。月卡和年卡不限次，剩余次数为 null。")
    public Result<PageResult<Summary>> list(@ParameterObject CardListQueryDTO dto) {
        return Result.success(cards.list(dto));
    }

    @GetMapping("/{id}")
    @Operation(summary = "会员卡详情", description = "仅本人可查，返回最近五条扣次流水。")
    public Result<Detail> detail(@Parameter(description = "我的会员卡列表返回的卡 ID") @PathVariable Long id) {
        return Result.success(cards.detail(id));
    }

    @PostMapping("/purchase")
    @Idempotent(biz = "card-purchase", ttlSeconds = 86400)
    @Operation(summary = "购买会员卡", description = "1 次卡、2 月卡、3 年卡。需先绑定手机号。创建后使用返回的支付单号模拟支付，15 分钟内付款。",
            parameters = {
                    @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = true,
                            description = "每次独立购买使用新 UUID，同一次重试沿用原值"),
                    @Parameter(name = "X-Device-Id", in = ParameterIn.HEADER, description = "客户端设备标识，可选")
            },
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "10 次卡", value = "{\"type\":1,\"credits\":10,\"channel\":1}"),
                            @ExampleObject(name = "月卡", value = "{\"type\":2}"),
                            @ExampleObject(name = "年卡", value = "{\"type\":3}")
                    })))
    public Result<Purchase> purchase(@Valid @RequestBody CardPurchaseDTO dto) {
        return Result.success(cards.purchase(dto));
    }

    @GetMapping("/deductions")
    @Operation(summary = "查询扣次流水", description = "按会员卡、流水类型和日期筛选。开始和截止日期均包含当天。")
    public Result<PageResult<Deduction>> deductions(@ParameterObject CardDeductionsQueryDTO dto) {
        return Result.success(cards.deductions(dto));
    }
}
