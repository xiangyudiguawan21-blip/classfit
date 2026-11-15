package com.classfit.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.dto.CourseSaveDTO;
import com.classfit.dto.CourseStatusDTO;
import com.classfit.entity.Course;
import com.classfit.vo.CoursePageVO;

public interface CourseService extends IService<Course> {

    /**
     * 分页查询课程
     */
    PageResult<CoursePageVO> pageQuery(CoursePageQueryDTO coursePageQueryDTO);
    /**
     * 添加课程
     */
    void saveCourse(CourseSaveDTO courseSaveDTO);
    /**
     * 修改课程
     */
    void updateCourse(CourseSaveDTO dto);
    /**
     * 修改课程状态
     */
    Integer changeStatus(CourseStatusDTO courseStatusDTO);
}