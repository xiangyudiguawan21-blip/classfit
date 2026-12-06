package com.classfit.controller.admin;

import com.classfit.annotation.Idempotent;
import com.classfit.dto.AdminBookingPageQueryDTO;
import com.classfit.dto.AdminBookingRefundDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.AdminBookingQueryService;
import com.classfit.service.BookingRefundService;
import com.classfit.vo.AdminBookingDetailVO;
import com.classfit.vo.AdminBookingPageVO;
import com.classfit.vo.AdminBookingRefundVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/booking")
@RequiredArgsConstructor
@Tag(name = "管理端预约与退款接口")
@SecurityScheme(name = "bookingAdminBearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
        description = "使用 POST /admin/login 返回的管理员 token")
@SecurityRequirement(name = "bookingAdminBearer")
public class AdminBookingController {
    private final AdminBookingQueryService queries;
    private final BookingRefundService refunds;

    @GetMapping("/page")
    @Operation(summary = "分页查询预约", description = "支持订单号、昵称和手机号搜索，状态可用逗号分隔。日期按开课日筛选。")
    public Result<PageResult<AdminBookingPageVO>> page(@ParameterObject AdminBookingPageQueryDTO dto) {
        return Result.success(queries.page(dto));
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询预约详情", description = "包含支付、卡券、退款和操作日志。发起售后退款前先查此接口。")
    public Result<AdminBookingDetailVO> detail(@Parameter(description = "预约 ID") @PathVariable Long id) {
        return Result.success(queries.detail(id));
    }

    @PostMapping("/{id}/refund")
    @Idempotent(biz = "refund", ttlSeconds = 86400, pathVariable = "id")
    @Operation(summary = "发起售后退款",
            description = "金额可省略，默认按可退金额退款。受理后返回退款中，可通过预约详情查看结算结果。",
            parameters = @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "每次独立申请使用新的 UUID，重试使用原值",
                    example = "f0871c55-3564-4acc-9e44-7aa14baa786b"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "按可退金额退款", value = """
                                    {"reason":"经核实同意售后退款","refundCredits":true,"refundCoupon":true}
                                    """),
                            @ExampleObject(name = "部分退款", value = """
                                    {"amount":10.00,"reason":"经核实同意部分退款","refundCredits":false,"refundCoupon":false}
                                    """)
                    })))
    public Result<AdminBookingRefundVO> refund(@Parameter(description = "预约 ID") @PathVariable Long id,
            @Valid @RequestBody AdminBookingRefundDTO dto) {
        return Result.success(refunds.apply(id, dto));
    }
}
