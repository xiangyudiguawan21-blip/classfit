package com.classfit.controller.user;

import com.classfit.annotation.Idempotent;
import com.classfit.dto.CouponQueryDTO.ListQuery;
import com.classfit.dto.CouponQueryDTO.MyQuery;
import com.classfit.dto.CouponReceiveDTO;
import com.classfit.dto.CouponUseQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.UserCouponService;
import com.classfit.vo.CouponVO.*;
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
@RequestMapping("/coupon")
@RequiredArgsConstructor
@Tag(name = "优惠券")
public class UserCouponController {
    private final UserCouponService coupons;

    @GetMapping("/list")
    @Operation(summary = "可领取优惠券列表", description = "剩余库存为 -1 表示不限量，是否可领取以 canReceive 为准。")
    public Result<PageResult<Available>> list(@Valid @ParameterObject ListQuery dto) {
        return Result.success(coupons.list(dto));
    }

    @PostMapping("/receive")
    @Idempotent(biz = "coupon", ttlSeconds = 86400)
    @Operation(summary = "领取优惠券",
            parameters = {
                    @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = true,
                            description = "每次独立领取使用新 UUID，同一次重试沿用原值"),
                    @Parameter(name = "X-Device-Id", in = ParameterIn.HEADER, description = "客户端设备标识，可选")
            },
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "领取开发库示例券", value = "{\"couponId\":\"7001\"}"))))
    public Result<Received> receive(@Valid @RequestBody CouponReceiveDTO dto) {
        return Result.success(coupons.receive(dto.couponId()));
    }

    @GetMapping("/my")
    @Operation(summary = "我的优惠券", description = "券状态 0 未使用、1 已使用、2 已过期。")
    public Result<PageResult<Owned>> mine(@Valid @ParameterObject MyQuery dto) {
        return Result.success(coupons.mine(dto));
    }

    @GetMapping("/usable")
    @Operation(summary = "场次可用优惠券及优惠试算", description = "传入场次 ID，默认按场次价格试算。下单时按服务端实际金额重新校验。")
    public Result<Usable> usable(@Valid @ParameterObject CouponUseQueryDTO dto) {
        return Result.success(coupons.usable(dto));
    }
}
