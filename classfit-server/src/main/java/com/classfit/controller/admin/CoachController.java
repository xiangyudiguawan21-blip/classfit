package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.dto.CoachPageQueryDTO;
import com.classfit.dto.CoachSaveDTO;
import com.classfit.dto.CoachStatusDTO;
import com.classfit.vo.CoachPageVO;
import com.classfit.service.CoachService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/coach")
@RequiredArgsConstructor
@Tag(name = "教练管理接口")
public class CoachController {

    private final CoachService coachService;

    /*
     * 分页查询教练信息
     */
    @AuditLog(action = "COACH_PAGE", targetType = "coach")
    @GetMapping("/page")
    @Operation(summary = "分页查询教练信息")
    public Result<PageResult<CoachPageVO>> page(CoachPageQueryDTO coachPageQueryDTO) {
        return Result.success(coachService.pageQuery(coachPageQueryDTO));
    }

    /*
     * 添加教练信息
     */
    @AuditLog(action = "COACH_CREATE", targetType = "coach")
    @PostMapping
    @Operation(summary = "添加教练信息")
    public Result<String> save(@Valid @RequestBody CoachSaveDTO coachSaveDTO) {
        // 返回初始密码（如果创建了新账号）
        return Result.success(coachService.saveCoach(coachSaveDTO));
    }

    /*
     * 修改教练信息
     */
    @AuditLog(action = "COACH_UPDATE", targetType = "coach")
    @PutMapping
    @Operation(summary = "修改教练信息")
    public Result<Void> update(@Valid @RequestBody CoachSaveDTO dto) {
        coachService.updateCoach(dto);
        return Result.success(null);
    }

    /*
     * 修改教练状态
     */
    @AuditLog(action = "COACH_STATUS", targetType = "coach")
    @PutMapping("/status")
    @Operation(summary = "修改教练状态")
    public Result<Integer> changeStatus(@Valid @RequestBody CoachStatusDTO coachStatusDTO) {
        return Result.success(coachService.changeStatus(coachStatusDTO));
    }
}