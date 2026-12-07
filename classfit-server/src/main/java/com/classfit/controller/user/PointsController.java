package com.classfit.controller.user;

import com.classfit.dto.PageQueryDTO;
import com.classfit.dto.PointsDTO.ExchangeRequest;
import com.classfit.dto.PointsDTO.Records;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.PointsService;
import com.classfit.vo.PointsVO.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/points")
@RequiredArgsConstructor
@Tag(name = "积分")
public class PointsController {
    private final PointsService service;

    @GetMapping("/balance")
    @Operation(summary = "积分余额", description = "返回当前余额、签到状态和累计获得及消耗。")
    public Result<Balance> balance() {
        return Result.success(service.balance());
    }

    @GetMapping("/records")
    @Operation(summary = "积分流水", description = "按类型和日期筛选，日期使用 yyyy-MM-dd，起止日期都包含。")
    public Result<PageResult<PointsRecordRow>> records(@Valid @ParameterObject Records query) {
        return Result.success(service.records(query));
    }

    @PostMapping("/sign-in")
    @Operation(summary = "每日签到", description = "北京时间每日签到加 5 积分。同日重复签到返回 1203，无请求体。")
    public Result<Signed> signIn() {
        return Result.success(service.signIn());
    }

    @GetMapping("/goods")
    @Operation(summary = "积分商品列表", description = "只展示上架商品，stock 为剩余可兑换数量。")
    public Result<PageResult<ExchangeGoodsRow>> goods(@ParameterObject PageQueryDTO query) {
        return Result.success(service.goods(query));
    }

    @PostMapping("/exchange")
    @Operation(summary = "积分兑换", description = "goodsId 填积分商品列表的 id。成功后发券并写积分流水。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = "{\"goodsId\":\"填写商品列表返回的ID\"}"))))
    public Result<Exchanged> exchange(
            @Parameter(description = "可选 UUID。重试同一次兑换时沿用原值。留空时同一会员同一商品当天仅兑换一次。")
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ExchangeRequest request) {
        return Result.success(service.exchange(request.goodsId(), key));
    }
}
