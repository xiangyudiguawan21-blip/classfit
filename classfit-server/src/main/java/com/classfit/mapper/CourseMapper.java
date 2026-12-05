package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.CourseAuditPageQueryDTO;
import com.classfit.dto.CourseListQueryDTO;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.entity.Course;
import com.classfit.vo.CourseAuditPageVO;
import com.classfit.vo.CourseListVO;
import com.classfit.vo.CoursePageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CourseMapper extends BaseMapper<Course> {
    // 原有的课程分页
    IPage<CoursePageVO> selectCoursePage(Page<CoursePageVO> page, @Param("dto") CoursePageQueryDTO dto);

    // 新增的审核分页
    IPage<CourseAuditPageVO> selectCourseAuditPage(Page<CourseAuditPageVO> page, @Param("dto") CourseAuditPageQueryDTO dto);

    // 小程序公开课程列表
    IPage<CourseListVO> selectCourseList(Page<CourseListVO> page, @Param("dto") CourseListQueryDTO dto);
}