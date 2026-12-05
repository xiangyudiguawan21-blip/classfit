package com.classfit.controller.user;

import com.classfit.dto.CourseListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.UserCourseService;
import com.classfit.vo.CourseDetailVO;
import com.classfit.vo.CourseListVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/course")
@RequiredArgsConstructor
@Tag(name = "小程序课程接口")
public class UserCourseController {

    private final UserCourseService userCourseService;

    /**
     * 课程列表（3.2.3，公开）
     */
    @GetMapping("/list")
    @Operation(summary = "课程列表")
    public Result<PageResult<CourseListVO>> list(@ParameterObject CourseListQueryDTO dto) {
        return Result.success(userCourseService.page(dto));
    }

    /**
     * 课程详情（3.2.4，公开）
     */
    @GetMapping("/{id}")
    @Operation(summary = "课程详情")
    public Result<CourseDetailVO> detail(@PathVariable Long id) {
        return Result.success(userCourseService.detail(id));
    }
}
