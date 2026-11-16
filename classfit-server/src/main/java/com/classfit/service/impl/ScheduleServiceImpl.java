package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.classfit.constant.RedisConstant;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.dto.SchedulePageQueryDTO;
import com.classfit.dto.ScheduleSaveDTO;
import com.classfit.dto.ScheduleStatusDTO;
import com.classfit.mapper.*;
import com.classfit.service.ScheduleService;
import com.classfit.vo.SchedulePageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class ScheduleServiceImpl extends ServiceImpl<CourseScheduleMapper, CourseSchedule> implements ScheduleService {

    private final CourseScheduleMapper scheduleMapper;
    private final VenueMapper venueMapper;
    private final CourseMapper courseMapper;
    private final CoachMapper coachMapper;
    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 分页查询场次列表
     */
    public PageResult<SchedulePageVO> pageQuery(SchedulePageQueryDTO schedulePageQueryDTO) {
        Page<SchedulePageVO> page = new Page<>(schedulePageQueryDTO.getPage(), schedulePageQueryDTO.getPageSize());
        IPage<SchedulePageVO> result = scheduleMapper.selectSchedulePage(page, schedulePageQueryDTO);
        return PageUtil.toPageResult(result);
    }

    /**
     * 新增场次
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveSchedule(ScheduleSaveDTO dto) {
        // 1. 基本校验
        validateScheduleParams(dto, null);

        CourseSchedule schedule = new CourseSchedule();
        BeanUtils.copyProperties(dto, schedule);

        schedule.setBookedCount(0);
        schedule.setWaitlistCount(0);
        schedule.setStatus(dto.getStatus() == null ? 0 : dto.getStatus());

        this.save(schedule);

        // 2. 如果状态为立即开售，初始化 Redis 库存
        if (schedule.getStatus() == 1 || schedule.getSaleTime().isBefore(LocalDateTime.now())) {
            schedule.setStatus(1);
            this.updateById(schedule);
            stringRedisTemplate.opsForValue().set(
                    RedisConstant.SCHEDULE_STOCK_KEY + schedule.getId(),
                    String.valueOf(schedule.getCapacity())
            );
        }
    }

    /**
     * 修改场次
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateSchedule(ScheduleSaveDTO dto) {
        if (dto.getId() == null || dto.getVersion() == null) throw new BusinessException(1003, "缺少ID或版本号");
        CourseSchedule exist = this.getById(dto.getId());
        if (exist == null) throw new BusinessException(1003, "场次不存在");
        if (exist.getStatus() == 3 || exist.getStatus() == 4) throw new BusinessException(1405, "场次已结束或取消，不可修改");

        validateScheduleParams(dto, dto.getId());

        CourseSchedule update = new CourseSchedule();
        BeanUtils.copyProperties(dto, update);

        // 如果修改了容量，同步修改 Redis 库存
        if (dto.getCapacity() != null && !dto.getCapacity().equals(exist.getCapacity())) {
            if (dto.getCapacity() < exist.getBookedCount()) {
                throw new BusinessException(1003, "容量不能小于已预约人数 " + exist.getBookedCount());
            }
            // 同步 Redis 库存
            if (exist.getStatus() == 1 || exist.getStatus() == 2) {
                int diff = dto.getCapacity() - exist.getCapacity();
                stringRedisTemplate.opsForValue().increment(RedisConstant.SCHEDULE_STOCK_KEY + dto.getId(), diff);
            }
        }

        boolean success = this.updateById(update);
        if (!success) throw new BusinessException(1208, "场次已被其他管理员修改，请刷新后重试");
    }

    /**
     * 修改场次状态
     */
    @Transactional(rollbackFor = Exception.class)
    public Integer changeStatus(ScheduleStatusDTO dto) {
        CourseSchedule schedule = this.getById(dto.getId());
        if (schedule == null) throw new BusinessException(1003, "场次不存在");
        if (schedule.getStatus().equals(dto.getStatus())) return 0;
        if (schedule.getStatus() == 3) throw new BusinessException(1405, "场次已结束，不可变更");

        CourseSchedule update = new CourseSchedule();
        update.setId(dto.getId());
        update.setVersion(dto.getVersion());
        update.setStatus(dto.getStatus());

        if (dto.getStatus() == 4) {
            // 取消场次
            boolean success = this.updateById(update);
            if (!success) throw new BusinessException(1208, "场次已被其他管理员修改");

            // 清空 Redis 库存
            stringRedisTemplate.delete(RedisConstant.SCHEDULE_STOCK_KEY + dto.getId());

            // TODO: 联动预约退款和候补失效 (B批完成)
            // 返回受影响人数（这里先查一下，虽然 P3 还没做真实的退款）
            int affectedBookings = Math.toIntExact(((ScheduleServiceImpl) this).getBaseMapper().selectCount(
                    new LambdaQueryWrapper<CourseSchedule>().eq(CourseSchedule::getId, dto.getId())
            )); // 占位，真实应为查booking表
            return affectedBookings;

        } else if (dto.getStatus() == 1) {
            // 恢复可约
            boolean success = this.updateById(update);
            if (!success) throw new BusinessException(1208, "场次已被其他管理员修改");
            // 恢复库存
            stringRedisTemplate.opsForValue().set(
                    RedisConstant.SCHEDULE_STOCK_KEY + dto.getId(),
                    String.valueOf(schedule.getCapacity() - schedule.getBookedCount())
            );
            return 0;
        }
        throw new BusinessException(1003, "仅支持恢复可约或取消场次");
    }

    private void validateScheduleParams(ScheduleSaveDTO dto, Long excludeId) {
        // 1. 时间校验
        if (dto.getEndTime().isBefore(dto.getStartTime())) throw new BusinessException(1003, "下课时间必须晚于开课时间");
        if (dto.getSaleTime().isAfter(dto.getStartTime())) throw new BusinessException(1003, "开售时间必须早于开课时间");
        if (dto.getStartTime().isBefore(LocalDateTime.now())) throw new BusinessException(1003, "开课时间必须晚于当前时间");

        // 2. 场馆校验
        Venue venue = venueMapper.selectById(dto.getVenueId());
        if (venue == null || venue.getStatus() == 0) throw new BusinessException(1003, "场馆不存在或已停业");

        // 3. 课程校验
        Course course = courseMapper.selectById(dto.getCourseId());
        if (course == null || course.getStatus() == 0 || course.getAuditStatus() != 2) {
            throw new BusinessException(1602, "课程未通过审核或已下架，无法排期");
        }

        // 4. 教练校验
        Coach coach = coachMapper.selectById(dto.getCoachId());
        if (coach == null || coach.getStatus() == 0) throw new BusinessException(1003, "教练不存在或已停用");

        // 5. 教练时间冲突校验（核心）
        LambdaQueryWrapper<CourseSchedule> wrapper = new LambdaQueryWrapper<CourseSchedule>()
                .eq(CourseSchedule::getCoachId, dto.getCoachId())
                .in(CourseSchedule::getStatus, 0, 1, 2) // 未开售、可约、已约满占用时间
                .and(w -> w.lt(CourseSchedule::getStartTime, dto.getEndTime())
                        .gt(CourseSchedule::getEndTime, dto.getStartTime()));
        if (excludeId != null) {
            wrapper.ne(CourseSchedule::getId, excludeId);
        }
        if (this.count(wrapper) > 0) {
            throw new BusinessException(1003, "该教练在此时间段已有排课");
        }

        // 6. 容量校验
        if (dto.getCapacity() < 1 || dto.getCapacity() > 200) throw new BusinessException(1003, "容量需在1~200之间");
    }
}