package com.classfit.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.dto.CourseSaveDTO;
import com.classfit.dto.CourseStatusDTO;
import com.classfit.dto.CourseUpdateDTO;
import com.classfit.entity.Course;
import com.classfit.vo.CoursePageVO;
import com.classfit.vo.CourseSaveVO;
import com.classfit.vo.CourseUpdateVO;
import com.classfit.vo.StatusChangeVO;

public interface CourseService extends IService<Course> {

    /**
     * 分页查询课程
     */
    PageResult<CoursePageVO> pageQuery(CoursePageQueryDTO coursePageQueryDTO);
    /**
     * 添加课程
     */
    CourseSaveVO saveCourse(CourseSaveDTO courseSaveDTO);
    /**
     * 修改课程
     */
    CourseUpdateVO updateCourse(CourseUpdateDTO dto);
    /**
     * 修改课程上下架状态
     */
    StatusChangeVO changeStatus(CourseStatusDTO courseStatusDTO);
}
