package com.classfit.controller.user;

import com.classfit.dto.PlanDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.PlanExecutionService;
import com.classfit.service.TrainingPlanService;
import com.classfit.vo.PlanVO.*;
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
@RequestMapping("/plan")
@RequiredArgsConstructor
@Tag(name = "训练计划")
public class TrainingPlanController {
    private final TrainingPlanService plans;
    private final PlanExecutionService execution;

    @GetMapping("/list")
    @Operation(summary = "我的训练计划列表", description = "支持按状态筛选。0 草稿、1 执行中、2 已完成、3 已放弃。")
    public Result<PageResult<PlanListRow>> list(@Valid @ParameterObject PlanDTO.Query query) {
        return Result.success(plans.page(query));
    }

    @GetMapping("/{id}")
    @Operation(summary = "训练计划详情", description = "返回每日明细及关联预约的最新状态。")
    public Result<PlanDetail> detail(@PathVariable long id) {
        return Result.success(plans.detail(id));
    }

    @PostMapping
    @Operation(summary = "创建训练计划", description = "手动创建时提供 name、goal 和 items。通过 draftId 确认 AI 草稿时填写 Idempotency-Key。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = {
                            @ExampleObject(name = "手动创建", value = """
                                    {"name":"一周基础训练","goal":"体能","weeks":1,
                                     "items":[{"dayIndex":1,"courseType":"瑜伽","intensity":1,"note":"训练后拉伸"}]}
                                    """),
                            @ExampleObject(name = "确认 AI 草稿", value = "{\"draftId\":\"draft_9f8e7d6c5b\"}")
                    })))
    public Result<CreatedPlan> create(@Valid @RequestBody PlanDTO.Create input,
            @Parameter(description = "手动创建可选，确认 AI 草稿必填。重试时沿用原值。")
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return Result.success(plans.create(input, key));
    }

    @PostMapping("/{id}/execute")
    @Operation(summary = "执行训练计划", description = "按开始日期和课型逐条预约。默认明天开始，满员时尝试候补。现金预约仍需自行支付。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
                    @ExampleObject(name = "默认执行", value = "{}"),
                    @ExampleObject(name = "使用会员卡", value = "{\"cardId\":\"1101\",\"autoWaitlist\":true}")
            })))
    public Result<ExecutedPlan> execute(@PathVariable long id, @Valid @RequestBody(required = false) PlanDTO.Execute options,
            @Parameter(description = "可选 UUID，重试同一次执行时沿用原值，以获取原执行结果。")
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return execution.execute(id, options == null ? new PlanDTO.Execute(null, null, null) : options, key);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "放弃训练计划", description = "将计划和未执行项置为放弃或跳过，保留已有的预约与候补。")
    public Result<AbandonedPlan> abandon(@PathVariable long id,
            @Parameter(description = "放弃原因，最多 100 字符") @RequestParam(required = false) String reason) {
        return Result.success(execution.abandon(id, reason));
    }
}
