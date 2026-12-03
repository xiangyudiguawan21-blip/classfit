package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.CourseAuditDTO;
import com.classfit.dto.CourseAuditPageQueryDTO;
import com.classfit.entity.Course;
import com.classfit.entity.CourseAuditLog;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CourseAuditLogMapper;
import com.classfit.mapper.CourseMapper;
import com.classfit.result.PageResult;
import com.classfit.service.CourseAuditService;
import com.classfit.utils.PageUtil;
import com.classfit.vo.CourseAuditPageVO;
import com.classfit.vo.CourseAuditVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class CourseAuditServiceImpl implements CourseAuditService {

    private final CourseMapper courseMapper;
    private final CourseAuditLogMapper auditLogMapper;
    private final Clock clock;

    @Override
    public PageResult<CourseAuditPageVO> pageQuery(CourseAuditPageQueryDTO dto) {
        // 默认查待审核；显式传入时校验枚举范围
        if (dto.getAuditStatus() == null) {
            dto.setAuditStatus(1);
        } else if (dto.getAuditStatus() < 0 || dto.getAuditStatus() > 3) {
            throw new BusinessException(1003, "审核状态取值不合法");
        }
        Page<CourseAuditPageVO> page = new Page<>(dto.getPage(), dto.getPageSize());
        IPage<CourseAuditPageVO> result = courseMapper.selectCourseAuditPage(page, dto);
        return PageUtil.toPageResult(result);
    }

    /**
     * 课程审核（4.15.2 审核与上下架显式解耦）：
     * 通过仅置 auditStatus=2、保持 status=0 不自动上架、不写 publishTime，
     * 由管理员后续调用 PUT /admin/course/status 显式上架；驳回必填 remark 并保持下架。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CourseAuditVO audit(CourseAuditDTO dto) {
        boolean reject = dto.getAuditStatus() == 3;

        // 1. 参数校验
        if (!reject && dto.getAuditStatus() != 2) {
            throw new BusinessException(1003, "审核结果不合法");
        }
        if (reject && (dto.getRemark() == null || dto.getRemark().trim().isEmpty())) {
            throw new BusinessException(1003, "驳回时必须填写审核意见");
        }

        // 2. 状态机校验：仅待审核可审
        Course course = courseMapper.selectById(dto.getCourseId());
        if (course == null) {
            throw new BusinessException(1003, "课程不存在");
        }
        if (course.getAuditStatus() != 1) {
            throw new BusinessException(1601, "当前课程状态不允许审核");
        }

        String remark = dto.getRemark() == null ? "" : dto.getRemark().trim();
        LocalDateTime now = LocalDateTime.now(clock);

        // 3. 条件更新（version 乐观锁）
        Course update = new Course();
        update.setId(dto.getCourseId());
        update.setVersion(dto.getVersion());
        update.setAuditBy(BaseContext.getUserId());
        update.setAuditTime(now);
        update.setAuditRemark(remark);
        update.setAuditStatus(dto.getAuditStatus());
        if (reject) {
            update.setStatus(0); // 驳回保持下架
        }
        // 通过：不置 status=1、不写 publishTime —— 上架由 PUT /admin/course/status 独立执行

        boolean success = courseMapper.updateById(update) > 0;
        if (!success) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }

        // 4. 写审核日志（同事务）
        CourseAuditLog log = CourseAuditLog.builder()
                .courseId(course.getId())
                .coachId(course.getCoachId())
                .action(reject ? 3 : 2) // 2通过 3驳回
                .fromStatus(1)
                .toStatus(dto.getAuditStatus())
                .remark(remark)
                .operatorId(BaseContext.getUserId())
                .operatorRole(2) // 管理员
                .createTime(now)
                .build();
        auditLogMapper.insert(log);

        // 5. 返回文档结构 {courseId, auditStatus, status, auditRemark, auditTime, publishTime, version}
        CourseAuditVO vo = new CourseAuditVO();
        vo.setCourseId(String.valueOf(course.getId()));
        vo.setAuditStatus(dto.getAuditStatus());
        vo.setStatus(reject ? 0 : course.getStatus());
        vo.setAuditRemark(remark);
        vo.setAuditTime(now);
        vo.setPublishTime(null); // 审核不产生发布时间
        vo.setVersion(course.getVersion() + 1);
        return vo;
    }
}
