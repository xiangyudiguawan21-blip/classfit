package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.entity.Course;
import com.classfit.vo.CoursePageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CourseMapper extends BaseMapper<Course> {
    IPage<CoursePageVO> selectCoursePage(Page<CoursePageVO> page, @Param("dto") CoursePageQueryDTO dto);
}