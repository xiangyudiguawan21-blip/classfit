package com.classfit.controller;

import com.classfit.result.Result;
import com.classfit.vo.ServerTimeVO;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@RestController
@RequestMapping("/common")
@RequiredArgsConstructor
@Tag(name = "公共接口")
public class CommonController {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Clock clock;

    /**
     * 服务器时间（3.1.9）：公开接口，用于开售/待支付/候补倒计时对时
     */
    @GetMapping("/time")
    @Tag(name = "获取服务器时间")
    public Result<ServerTimeVO> time() {
        LocalDateTime now = LocalDateTime.now(clock);
        return Result.success(ServerTimeVO.builder()
                .serverTime(now.format(FMT))
                .timestamp(BigInteger.valueOf(Instant.now(clock).toEpochMilli()))
                .timezone(clock.getZone().getId())
                .offsetSeconds(0)
                .build());
    }
}
