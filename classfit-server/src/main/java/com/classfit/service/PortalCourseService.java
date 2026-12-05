package com.classfit.service;

import com.classfit.dto.CourseListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.vo.CourseDetailVO;
import com.classfit.vo.CourseListVO;

public interface PortalCourseService {

    PageResult<CourseListVO> page(CourseListQueryDTO dto);

    CourseDetailVO detail(Long id);
}
