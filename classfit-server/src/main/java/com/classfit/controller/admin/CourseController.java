package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.dto.CourseSaveDTO;
import com.classfit.dto.CourseStatusDTO;
import com.classfit.dto.CourseUpdateDTO;
import com.classfit.vo.CoursePageVO;
import com.classfit.vo.CourseSaveVO;
import com.classfit.vo.CourseUpdateVO;
import com.classfit.vo.StatusChangeVO;
import com.classfit.service.CourseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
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
    public Result<PageResult<CoursePageVO>> page(@ParameterObject CoursePageQueryDTO coursePageQueryDTO) {
        return Result.success(courseService.pageQuery(coursePageQueryDTO));
    }

    /**
     * 添加课程
     */
    @AuditLog(action = "COURSE_CREATE", targetType = "course")
    @PostMapping
    @Operation(summary = "添加课程")
    public Result<CourseSaveVO> save(@Valid @RequestBody CourseSaveDTO courseSaveDTO) {
        return Result.success(courseService.saveCourse(courseSaveDTO));
    }

    /**
     * 修改课程
     */
    @AuditLog(action = "COURSE_UPDATE", targetType = "course")
    @PutMapping
    @Operation(summary = "修改课程")
    public Result<CourseUpdateVO> update(@Valid @RequestBody CourseUpdateDTO dto) {
        return Result.success(courseService.updateCourse(dto));
    }

    /**
     * 修改课程状态
     */
    @AuditLog(action = "COURSE_STATUS", targetType = "course")
    @PutMapping("/status")
    @Operation(summary = "修改课程状态")
    public Result<StatusChangeVO> changeStatus(@Valid @RequestBody CourseStatusDTO courseStatusDTO) {
        return Result.success(courseService.changeStatus(courseStatusDTO));
    }
}
