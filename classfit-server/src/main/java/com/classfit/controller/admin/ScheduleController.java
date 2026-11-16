package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.dto.SchedulePageQueryDTO;
import com.classfit.dto.ScheduleSaveDTO;
import com.classfit.dto.ScheduleStatusDTO;
import com.classfit.vo.SchedulePageVO;
import com.classfit.service.ScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/schedule")
@RequiredArgsConstructor
@Tag(name = "场次管理接口")
public class ScheduleController {

    private final ScheduleService scheduleService;

    /*
     * 分页查询场次
     */
    @AuditLog(action = "SCHEDULE_PAGE", targetType = "schedule")
    @GetMapping("/page")
    @Operation(summary = "分页查询场次")
    public Result<PageResult<SchedulePageVO>> page(SchedulePageQueryDTO schedulePageQueryDTO) {
        return Result.success(scheduleService.pageQuery(schedulePageQueryDTO));
    }

    /*
     * 添加场次
     */
    @AuditLog(action = "SCHEDULE_CREATE", targetType = "schedule")
    @PostMapping
    @Operation(summary = "添加场次")
    public Result<Void> save(@Valid @RequestBody ScheduleSaveDTO scheduleSaveDTO) {
        scheduleService.saveSchedule(scheduleSaveDTO);
        return Result.success(null);
    }

    /*
     * 修改场次
     */
    @AuditLog(action = "SCHEDULE_UPDATE", targetType = "schedule")
    @PutMapping
    @Operation(summary = "修改场次")
    public Result<Void> update(@Valid @RequestBody ScheduleSaveDTO dto) {
        scheduleService.updateSchedule(dto);
        return Result.success(null);
    }

    /*
     * 修改场次状态
     */
    @AuditLog(action = "SCHEDULE_STATUS", targetType = "schedule")
    @PutMapping("/status")
    @Operation(summary = "修改场次状态")
    public Result<Integer> changeStatus(@Valid @RequestBody ScheduleStatusDTO scheduleStatusDTO) {
        return Result.success(scheduleService.changeStatus(scheduleStatusDTO));
    }
}