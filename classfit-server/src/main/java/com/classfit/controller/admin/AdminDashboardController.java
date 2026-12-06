package com.classfit.controller.admin;

import com.classfit.result.Result;
import com.classfit.service.AdminDashboardService;
import com.classfit.vo.AdminDashboardVO.Summary;
import com.classfit.vo.AdminDashboardVO.TopCourses;
import com.classfit.vo.AdminDashboardVO.Trend;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/admin/dashboard")
@RequiredArgsConstructor
@Tag(name = "数据看板")
public class AdminDashboardController {
    private final AdminDashboardService dashboard;

    @GetMapping("/summary")
    @Operation(summary = "看板总览", description = "预约及上座按开课日期统计，收入按支付及退款发生日期统计。待审核、待退款等是当前数量。")
    public Result<Summary> summary(
            @Parameter(description = "北京时间统计日期，格式 yyyy-MM-dd，省略时取当天", example = "2026-10-30")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.success(dashboard.summary(date));
    }

    @GetMapping("/trend")
    @Operation(summary = "经营趋势", description = "最近 N 天按日期升序，无数据补 0。按场馆筛选时，新会员归到第一笔有效预约的场馆，会员卡支付没有场馆归属。")
    public Result<Trend> trend(
            @Parameter(description = "包含今天在内的天数，1〜90", example = "30")
            @RequestParam(defaultValue = "30") int days,
            @Parameter(description = "booking（预约和核销）、revenue（净收入）、user（新会员）或 all")
            @RequestParam(defaultValue = "all") String metric,
            @Parameter(description = "可选场馆 ID") @RequestParam(required = false) Long venueId) {
        return Result.success(dashboard.trend(days, metric, venueId));
    }

    @GetMapping("/top-courses")
    @Operation(summary = "热门课程排行", description = "统计周期内已确认、已完成或已爽约且未取消的预约，同指标按课程 ID 升序。")
    public Result<TopCourses> topCourses(
            @Parameter(description = "包含今天在内的天数，1〜90", example = "30")
            @RequestParam(defaultValue = "30") int days,
            @Parameter(description = "返回条数，1〜20", example = "10")
            @RequestParam(defaultValue = "10") int limit,
            @Parameter(description = "booking（预约量）、revenue（收入）或 rating（评分）")
            @RequestParam(defaultValue = "booking") String sortBy) {
        return Result.success(dashboard.topCourses(days, limit, sortBy));
    }
}
