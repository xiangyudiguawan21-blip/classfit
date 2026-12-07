package com.classfit.controller.user;

import com.classfit.annotation.Idempotent;
import com.classfit.dto.BookingCancelDTO;
import com.classfit.dto.BookingCreateDTO;
import com.classfit.dto.BookingListQueryDTO;
import com.classfit.dto.BookingPreviewDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.UserBookingService;
import com.classfit.vo.BookingCancelVO;
import com.classfit.vo.BookingCreateVO;
import com.classfit.vo.BookingDetailVO;
import com.classfit.vo.BookingListVO;
import com.classfit.vo.BookingPreviewVO;
import com.classfit.vo.BookingQrcodeVO;
import io.swagger.v3.oas.annotations.Operation;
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
@RequestMapping("/booking")
@RequiredArgsConstructor
@Tag(name = "约课与订单")
public class UserBookingController {

    private final UserBookingService userBookingService;

    /**
     * 约课预结算（3.4.1）
     */
    @PostMapping("/preview")
    @Operation(summary = "约课预结算")
    public Result<BookingPreviewVO> preview(@Valid @RequestBody BookingPreviewDTO dto) {
        return Result.success(userBookingService.preview(dto));
    }

    /**
     * 提交约课订单（3.4.2）：强制 Idempotency-Key
     */
    @Idempotent(biz = "booking")
    @PostMapping
    @Operation(summary = "提交约课订单")
    public Result<BookingCreateVO> create(@Valid @RequestBody BookingCreateDTO dto) {
        return Result.success(userBookingService.create(dto));
    }

    /**
     * 我的预约列表（3.4.3）
     */
    @GetMapping("/my")
    @Operation(summary = "我的预约列表")
    public Result<PageResult<BookingListVO>> my(@ParameterObject BookingListQueryDTO dto) {
        return Result.success(userBookingService.my(dto));
    }

    /**
     * 预约详情（3.4.4）
     */
    @GetMapping("/{id}")
    @Operation(summary = "预约详情")
    public Result<BookingDetailVO> detail(@PathVariable Long id) {
        return Result.success(userBookingService.detail(id));
    }

    /**
     * 取消预约（3.4.5）
     */
    @PostMapping("/{id}/cancel")
    @Operation(summary = "取消预约",
            description = "有违约金时先返回扣费提示，再提交 confirmPenalty=true 确认。"
                    + "有应退金额时返回 refundNo，可在预约详情查看退款状态。")
    public Result<BookingCancelVO> cancel(@PathVariable Long id,
                                          @Valid @RequestBody(required = false) BookingCancelDTO dto) {
        return Result.success(userBookingService.cancel(id, dto == null ? new BookingCancelDTO() : dto));
    }

    /**
     * 预约核销二维码（3.4.6）
     */
    @GetMapping("/{id}/qrcode")
    @Operation(summary = "预约核销二维码")
    public Result<BookingQrcodeVO> qrcode(@PathVariable Long id) {
        return Result.success(userBookingService.qrcode(id));
    }
}
