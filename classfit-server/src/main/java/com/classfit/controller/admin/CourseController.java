package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.dto.CourseSaveDTO;
import com.classfit.dto.CourseStatusDTO;
import com.classfit.vo.CoursePageVO;
import com.classfit.service.CourseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/course")
@RequiredArgsConstructor
@Tag(name = "课程管理接口")
public class CourseController {

    private final CourseService courseService;

    /**
     * 分页查询课程
     */
    @AuditLog(action = "COURSE_PAGE", targetType = "course")
    @GetMapping("/page")
    @Operation(summary = "分页查询课程")
    public Result<PageResult<CoursePageVO>> page(CoursePageQueryDTO coursePageQueryDTO) {
        return Result.success(courseService.pageQuery(coursePageQueryDTO));
    }

    /**
     * 添加课程
     */
    @AuditLog(action = "COURSE_CREATE", targetType = "course")
    @PostMapping
    @Operation(summary = "添加课程")
    public Result<Void> save(@Valid @RequestBody CourseSaveDTO courseSaveDTO) {
        courseService.saveCourse(courseSaveDTO);
        return Result.success(null);
    }

    /**
     * 修改课程
     */
    @AuditLog(action = "COURSE_UPDATE", targetType = "course")
    @PutMapping
    @Operation(summary = "修改课程")
    public Result<Void> update(@Valid @RequestBody CourseSaveDTO dto) {
        courseService.updateCourse(dto);
        return Result.success(null);
    }

    /**
     * 修改课程状态
     */
    @AuditLog(action = "COURSE_STATUS", targetType = "course")
    @PutMapping("/status")
    @Operation(summary = "修改课程状态")
    public Result<Integer> changeStatus(@Valid @RequestBody CourseStatusDTO courseStatusDTO) {
        return Result.success(courseService.changeStatus(courseStatusDTO));
    }
}
