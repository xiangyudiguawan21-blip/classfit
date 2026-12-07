package com.classfit.controller.user;

import com.classfit.annotation.Idempotent;
import com.classfit.dto.MockPayDTO;
import com.classfit.result.Result;
import com.classfit.service.UserPaymentService;
import com.classfit.vo.MockPayVO;
import com.classfit.vo.PaymentOrderVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/payment")
@RequiredArgsConstructor
@Tag(name = "支付")
public class PaymentController {

    private final UserPaymentService userPaymentService;

    /**
     * 模拟支付（3.5.1）：强制 Idempotency-Key
     */
    @Idempotent(biz = "pay")
    @PostMapping("/mock-pay")
    @Operation(summary = "模拟支付",
            description = "支持购卡、普通预约补差和拼团。拼团支付在个人截止时间内确认，全员付齐后返回本人的预约 ID。",
            parameters = @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "模拟支付使用独立的 UUID，同一次支付重试沿用原值"))
    public Result<MockPayVO> mockPay(@Valid @RequestBody MockPayDTO dto) {
        return Result.success(userPaymentService.mockPay(dto));
    }

    /**
     * 查询支付单（3.5.2）
     */
    @GetMapping("/{orderNo}")
    @Operation(summary = "查询支付单")
    public Result<PaymentOrderVO> get(@PathVariable String orderNo) {
        return Result.success(userPaymentService.getByOrderNo(orderNo));
    }
}
