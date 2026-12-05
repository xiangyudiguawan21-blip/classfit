package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.dto.CourseAuditDTO;
import com.classfit.dto.CourseAuditPageQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.CourseAuditService;
import com.classfit.vo.CourseAuditPageVO;
import com.classfit.vo.CourseAuditVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.tags.Tags;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/course/audit")
@RequiredArgsConstructor
@Tag(name = "课程审核接口")
public class CourseAuditController {

    /*
     * 课程审核
     */
    private final CourseAuditService courseAuditService;

    /**
     * 分页查询课程审核信息
     */
    @AuditLog(action = "COURSE_AUDIT_PAGE", targetType = "course")
    @GetMapping("/page")
    @Operation(summary = "分页查询课程审核信息")
    public Result<PageResult<CourseAuditPageVO>> page(@ParameterObject CourseAuditPageQueryDTO dto) {
        return Result.success(courseAuditService.pageQuery(dto));
    }

    /**
     * 审核课程
     */
    @AuditLog(action = "COURSE_AUDIT", targetType = "course")
    @PutMapping
    @Operation(summary = "审核课程")
    public Result<CourseAuditVO> audit(@Valid @RequestBody CourseAuditDTO dto) {
        return Result.success(courseAuditService.audit(dto));
    }
}