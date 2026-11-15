package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.classfit.exception.BusinessException;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.dto.CourseSaveDTO;
import com.classfit.dto.CourseStatusDTO;
import com.classfit.entity.Course;
import com.classfit.mapper.CourseMapper;
import com.classfit.service.CourseService;
import com.classfit.vo.CoursePageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CourseServiceImpl extends ServiceImpl<CourseMapper, Course> implements CourseService {

    private final CourseMapper courseMapper;

    /*
     * 分页查询课程
     */
    public PageResult<CoursePageVO> pageQuery(CoursePageQueryDTO coursePageQueryDTO) {
        Page<CoursePageVO> page = new Page<>(coursePageQueryDTO.getPage(), coursePageQueryDTO.getPageSize());
        IPage<CoursePageVO> result = courseMapper.selectCoursePage(page, coursePageQueryDTO);
        return PageUtil.toPageResult(result);
    }

    /*
     * 新增课程
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveCourse(CourseSaveDTO courseSaveDTO) {
        checkNameUnique(courseSaveDTO.getName(), null);

        Course course = new Course();
        BeanUtils.copyProperties(courseSaveDTO, course);
        course.setAuditStatus(2); // 管理员新增直接通过
        course.setCoachId(0L); // 平台课程
        course.setAvgRating(new java.math.BigDecimal("5.00"));
        course.setReviewCount(0);
        course.setStatus(courseSaveDTO.getStatus() == null ? 0 : courseSaveDTO.getStatus());
        this.save(course);
    }

    /*
     * 更新课程
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateCourse(CourseSaveDTO dto) {
        if (dto.getId() == null || dto.getVersion() == null) throw new BusinessException(1003, "缺少ID或版本号");
        Course exist = this.getById(dto.getId());
        if (exist == null) throw new BusinessException(1003, "课程不存在");

        checkNameUnique(dto.getName(), dto.getId());

        // 1602 校验
        if (dto.getStatus() != null && dto.getStatus() == 1 && exist.getAuditStatus() != 2) {
            throw new BusinessException(1602, "课程审核通过后方可上架");
        }

        Course update = new Course();
        BeanUtils.copyProperties(dto, update);

        // 乐观锁校验
        boolean success = this.updateById(update);
        if (!success) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }
    }

    /*
     * 修改课程上下架状态
     */
    @Transactional(rollbackFor = Exception.class)
    public Integer changeStatus(CourseStatusDTO courseStatusDTO) {
        Course course = this.getById(courseStatusDTO.getId());
        if (course == null) throw new BusinessException(1003, "课程不存在");
        if (course.getStatus().equals(courseStatusDTO.getStatus())) return 0;

        // 1602 校验
        if (courseStatusDTO.getStatus() == 1 && course.getAuditStatus() != 2) {
            throw new BusinessException(1602, "课程审核通过后方可上架");
        }

        Course update = new Course();
        update.setId(courseStatusDTO.getId());
        update.setStatus(courseStatusDTO.getStatus());
        this.updateById(update);

        return 0; // P3 阶段补全真实场次联动
    }

    private void checkNameUnique(String name, Long excludeId) {
        LambdaQueryWrapper<Course> wrapper = new LambdaQueryWrapper<Course>().eq(Course::getName, name);
        if (excludeId != null) {
            wrapper.ne(Course::getId, excludeId);
        }
        if (this.count(wrapper) > 0) {
            throw new BusinessException(1003, "课程名称已存在");
        }
    }
}