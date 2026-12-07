package com.classfit.controller.user;

import com.classfit.result.Result;
import com.classfit.service.TrainingService;
import com.classfit.vo.TrainingVO.Calendar;
import com.classfit.vo.TrainingVO.Stats;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/training")
@RequiredArgsConstructor
@Tag(name = "训练日历与统计")
public class TrainingController {
    private final TrainingService training;

    @GetMapping("/calendar")
    @Operation(summary = "训练日历", description = "返回整月每天的预约，包括待支付、已确认和已完成。跨天课程按开课日期归属。")
    public Result<Calendar> calendar(
            @Parameter(description = "北京时间月份 yyyy-MM，仅支持当前月及前后三个月", example = "2026-12")
            @RequestParam String month,
            @Parameter(description = "场馆 ID，省略时查询全部场馆", schema = @Schema(type = "string"))
            @RequestParam(required = false) Long venueId) {
        return Result.success(training.calendar(month, venueId));
    }

    @GetMapping("/stats")
    @Operation(summary = "训练统计",
            description = "总数包含待支付、已确认和已完成。仅已完成预约计入训练量及环比。评分取本人已发布评价，连续天数截至北京时间今天。")
    public Result<Stats> stats(
            @Parameter(description = "北京时间月份 yyyy-MM，省略时查询当前月", example = "2026-12")
            @RequestParam(required = false) String month) {
        return Result.success(training.stats(month));
    }
}
