package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.classfit.constant.RedisConstant;
import com.classfit.entity.CourseSchedule;
import com.classfit.exception.BusinessException;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.dto.CoursePageQueryDTO;
import com.classfit.dto.CourseSaveDTO;
import com.classfit.dto.CourseStatusDTO;
import com.classfit.dto.CourseUpdateDTO;
import com.classfit.entity.Course;
import com.classfit.mapper.CourseMapper;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.service.CourseService;
import com.classfit.vo.CoursePageVO;
import com.classfit.vo.CourseSaveVO;
import com.classfit.vo.CourseUpdateVO;
import com.classfit.vo.StatusChangeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CourseServiceImpl extends ServiceImpl<CourseMapper, Course> implements CourseService {

    private final CourseMapper courseMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final Clock clock;

    /*
     * 分页查询课程
     */
    public PageResult<CoursePageVO> pageQuery(CoursePageQueryDTO coursePageQueryDTO) {
        Page<CoursePageVO> page = new Page<>(coursePageQueryDTO.getPage(), coursePageQueryDTO.getPageSize());
        IPage<CoursePageVO> result = courseMapper.selectCoursePage(page, coursePageQueryDTO);
        return PageUtil.toPageResult(result);
    }

    /*
     * 新增课程（4.3.2）：管理员创建默认审核通过（auditStatus=2）、coachId=0（平台课程）
     */
    @Transactional(rollbackFor = Exception.class)
    public CourseSaveVO saveCourse(CourseSaveDTO courseSaveDTO) {
        checkNameUnique(courseSaveDTO.getName(), null);

        Course course = new Course();
        BeanUtils.copyProperties(courseSaveDTO, course);
        course.setAuditStatus(2); // 管理员新增直接通过
        course.setCoachId(0L); // 平台课程
        course.setAvgRating(new BigDecimal("5.00"));
        course.setReviewCount(0);
        Integer status = courseSaveDTO.getStatus() == null ? 0 : courseSaveDTO.getStatus();
        if (status != 0 && status != 1) {
            throw new BusinessException(1003, "状态仅支持 0 或 1");
        }
        course.setStatus(status);
        if (status == 1) {
            course.setPublishTime(LocalDateTime.now(clock)); // 创建即上架时记录首次发布时间
        }
        this.save(course);

        CourseSaveVO vo = new CourseSaveVO();
        vo.setId(String.valueOf(course.getId()));
        vo.setName(course.getName());
        vo.setAuditStatus(course.getAuditStatus());
        vo.setCoachId("0");
        vo.setStatus(course.getStatus());
        return vo;
    }

    /*
     * 更新课程（4.3.3）：字段可选、未传保持原值；乐观锁；上架仍需审核通过（1602）；
     * 编辑中下架（status 1→0）与 4.3.4 保持同一联动语义
     */
    @Transactional(rollbackFor = Exception.class)
    public CourseUpdateVO updateCourse(CourseUpdateDTO dto) {
        Course exist = this.getById(dto.getId());
        if (exist == null) throw new BusinessException(1003, "课程不存在");

        if (dto.getName() != null) {
            checkNameUnique(dto.getName(), dto.getId());
        }
        if (dto.getStatus() != null && dto.getStatus() != 0 && dto.getStatus() != 1) {
            throw new BusinessException(1003, "状态仅支持 0 或 1");
        }
        // 1602 校验：上架仍需审核通过
        if (Integer.valueOf(1).equals(dto.getStatus()) && exist.getAuditStatus() != 2) {
            throw new BusinessException(1602, "课程审核通过后方可上架");
        }

        Course update = new Course();
        BeanUtils.copyProperties(dto, update);

        // 由下架转为上架且首次上架时记录发布时间
        if (Integer.valueOf(1).equals(dto.getStatus()) && !Integer.valueOf(1).equals(exist.getStatus())
                && exist.getPublishTime() == null) {
            update.setPublishTime(LocalDateTime.now(clock));
        }

        // 乐观锁校验
        boolean success = this.updateById(update);
        if (!success) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }

        // 编辑中下架：未开售场次同步置 4 已取消
        if (Integer.valueOf(0).equals(dto.getStatus()) && Integer.valueOf(1).equals(exist.getStatus())) {
            cancelPendingSchedulesByCourse(exist.getId());
        }

        CourseUpdateVO vo = new CourseUpdateVO();
        vo.setId(String.valueOf(exist.getId()));
        vo.setVersion(exist.getVersion() + 1);
        return vo;
    }

    /*
     * 修改课程上下架状态（4.3.4）：
     * 上架前置校验 auditStatus=2 并记录 publishTime；下架同步取消未开售场次并返回 affectedSchedules
     */
    @Transactional(rollbackFor = Exception.class)
    public StatusChangeVO changeStatus(CourseStatusDTO courseStatusDTO) {
        Course course = this.getById(courseStatusDTO.getId());
        if (course == null) throw new BusinessException(1003, "课程不存在");

        StatusChangeVO vo = new StatusChangeVO();
        vo.setId(String.valueOf(course.getId()));
        vo.setStatus(course.getStatus());
        vo.setAffectedSchedules(0);
        if (course.getStatus().equals(courseStatusDTO.getStatus())) {
            return vo; // 幂等：重复设置相同状态返回成功
        }

        if (courseStatusDTO.getStatus() == 1) {
            // 上架：审核通过才允许，首次上架写 publishTime
            if (course.getAuditStatus() != 2) {
                throw new BusinessException(1602, "课程审核通过后方可上架");
            }
            Course update = new Course();
            update.setId(courseStatusDTO.getId());
            update.setStatus(1);
            if (course.getPublishTime() == null) {
                update.setPublishTime(LocalDateTime.now(clock));
            }
            this.updateById(update);
            vo.setStatus(1);
            return vo;
        }

        if (courseStatusDTO.getStatus() == 0) {
            // 下架：未开售场次同步置 4 已取消（已开售场次保留，仅不再新增预约）
            int affected = cancelPendingSchedulesByCourse(course.getId());
            Course update = new Course();
            update.setId(courseStatusDTO.getId());
            update.setStatus(0);
            this.updateById(update);
            vo.setStatus(0);
            vo.setAffectedSchedules(affected);
            return vo;
        }

        throw new BusinessException(1003, "状态仅支持 0 或 1");
    }

    private void checkNameUnique(String name, Long excludeId) {
        if (name == null || name.trim().isEmpty()) {
            return;
        }
        LambdaQueryWrapper<Course> wrapper = new LambdaQueryWrapper<Course>().eq(Course::getName, name);
        if (excludeId != null) {
            wrapper.ne(Course::getId, excludeId);
        }
        if (this.count(wrapper) > 0) {
            throw new BusinessException(1003, "课程名称已存在");
        }
    }

    /**
     * 下架联动：未开售场次（status=0）置 4 已取消并清空 Redis 库存，返回受影响场次数
     */
    private int cancelPendingSchedulesByCourse(Long courseId) {
        List<CourseSchedule> pending = scheduleMapper.selectList(
                new LambdaQueryWrapper<CourseSchedule>()
                        .eq(CourseSchedule::getCourseId, courseId)
                        .eq(CourseSchedule::getStatus, 0));
        if (pending.isEmpty()) {
            return 0;
        }
        CourseSchedule update = new CourseSchedule();
        update.setStatus(4);
        UpdateWrapper<CourseSchedule> wrapper = new UpdateWrapper<>();
        wrapper.eq("course_id", courseId).eq("status", 0);
        int count = scheduleMapper.update(update, wrapper);
        for (CourseSchedule schedule : pending) {
            stringRedisTemplate.delete(RedisConstant.SCHEDULE_STOCK_KEY + schedule.getId());
        }
        return count;
    }
}
