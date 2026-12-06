package com.classfit.controller.admin;

import com.classfit.dto.CouponCreateDTO;
import com.classfit.dto.CouponQueryDTO.AdminQuery;
import com.classfit.dto.CouponStatusDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.AdminCouponService;
import com.classfit.vo.CouponVO.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/coupon")
@RequiredArgsConstructor
@Tag(name = "优惠券管理")
public class AdminCouponController {
    private final AdminCouponService coupons;

    @GetMapping("/page")
    @Operation(summary = "优惠券模板分页")
    public Result<PageResult<AdminItem>> page(@Valid @ParameterObject AdminQuery dto) {
        return Result.success(coupons.page(dto));
    }

    @PostMapping
    @Operation(summary = "新增优惠券",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "满减券",
                                    value = "{\"name\":\"团课满45减15\",\"type\":1,\"thresholdAmount\":45,\"discountAmount\":15,\"totalNum\":100,\"validDays\":14}"),
                            @ExampleObject(name = "折扣券",
                                    value = "{\"name\":\"团课9折体验券\",\"type\":2,\"thresholdAmount\":0,\"discountRatio\":0.90,\"totalNum\":100,\"validDays\":14}")
                    })))
    public Result<Created> create(@Valid @RequestBody CouponCreateDTO dto) {
        return Result.success(coupons.create(dto));
    }

    @PutMapping("/status")
    @Operation(summary = "开始或停止优惠券发放", description = "填写模板分页返回的 ID 和最新版本号。停止发放后，已领券仍按原有效期使用。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(name = "停止发放",
                            value = "{\"id\":\"7001\",\"status\":0,\"version\":0,\"reason\":\"活动结束\"}"))))
    public Result<StatusChanged> changeStatus(@Valid @RequestBody CouponStatusDTO dto) {
        return Result.success(coupons.changeStatus(dto));
    }
}
