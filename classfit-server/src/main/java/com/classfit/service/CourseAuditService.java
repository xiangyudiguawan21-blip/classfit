package com.classfit.service;

import com.classfit.result.PageResult;
import com.classfit.dto.CourseAuditDTO;
import com.classfit.dto.CourseAuditPageQueryDTO;
import com.classfit.vo.CourseAuditPageVO;
import com.classfit.vo.CourseAuditVO;

public interface CourseAuditService {
    PageResult<CourseAuditPageVO> pageQuery(CourseAuditPageQueryDTO dto);

    /**
     * 课程审核（通过仅置 auditStatus=2 不自动上架；驳回必填意见）
     */
    CourseAuditVO audit(CourseAuditDTO dto);
}