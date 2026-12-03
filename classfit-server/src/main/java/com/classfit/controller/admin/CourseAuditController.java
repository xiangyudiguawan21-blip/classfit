package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.dto.CourseAuditDTO;
import com.classfit.dto.CourseAuditPageQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.CourseAuditService;
import com.classfit.vo.CourseAuditPageVO;
import com.classfit.vo.CourseAuditVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/course/audit")
@RequiredArgsConstructor
public class CourseAuditController {

    private final CourseAuditService courseAuditService;

    @AuditLog(action = "COURSE_AUDIT_PAGE", targetType = "course")
    @GetMapping("/page")
    public Result<PageResult<CourseAuditPageVO>> page(CourseAuditPageQueryDTO dto) {
        return Result.success(courseAuditService.pageQuery(dto));
    }

    @AuditLog(action = "COURSE_AUDIT", targetType = "course")
    @PutMapping
    public Result<CourseAuditVO> audit(@Valid @RequestBody CourseAuditDTO dto) {
        return Result.success(courseAuditService.audit(dto));
    }
}