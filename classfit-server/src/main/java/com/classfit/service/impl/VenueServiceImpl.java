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
import com.classfit.dto.VenuePageQueryDTO;
import com.classfit.dto.VenueSaveDTO;
import com.classfit.dto.VenueStatusDTO;
import com.classfit.dto.VenueUpdateDTO;
import com.classfit.entity.Venue;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.VenueMapper;
import com.classfit.service.VenueService;
import com.classfit.vo.StatusChangeVO;
import com.classfit.vo.VenuePageVO;
import com.classfit.vo.VenueSaveVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class VenueServiceImpl extends ServiceImpl<VenueMapper, Venue> implements VenueService {
    private final VenueMapper venueMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public PageResult<VenuePageVO> pageQuery(VenuePageQueryDTO venuePageQueryDTO) {
        Page<VenuePageVO> page = new Page<>(venuePageQueryDTO.getPage(), venuePageQueryDTO.getPageSize());
        IPage<VenuePageVO> result = venueMapper.selectVenuePage(page, venuePageQueryDTO);
        return PageUtil.toPageResult(result);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public VenueSaveVO saveVenue(VenueSaveDTO venueSaveDTO) {
        checkNameUnique(venueSaveDTO.getName(), null);
        int status = venueSaveDTO.getStatus() == null ? 1 : venueSaveDTO.getStatus();
        if (status != 0 && status != 1) throw new BusinessException(1003, "状态仅支持 0 或 1");

        Venue venue = new Venue();
        BeanUtils.copyProperties(venueSaveDTO, venue);
        venue.setStatus(status);
        venue.setSort(0);
        this.save(venue);

        VenueSaveVO vo = new VenueSaveVO();
        vo.setId(String.valueOf(venue.getId()));
        vo.setName(venue.getName());
        return vo;
    }

    /**
     * 编辑场馆（4.2.3）：字段可选、未传保持原值；不接受 status（状态走 4.2.4）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateVenue(VenueUpdateDTO dto) {
        if (this.getById(dto.getId()) == null) throw new BusinessException(1003, "场馆不存在");
        if (dto.getName() != null && !dto.getName().trim().isEmpty()) {
            checkNameUnique(dto.getName(), dto.getId());
        }
        // 经纬度成对更新
        if ((dto.getLongitude() == null) != (dto.getLatitude() == null)) {
            throw new BusinessException(1003, "经度与纬度需成对更新");
        }

        Venue update = new Venue();
        BeanUtils.copyProperties(dto, update);
        if (dto.getCoverUrl() != null && dto.getCoverUrl().isEmpty()) update.setCoverUrl("");
        this.updateById(update);
    }

    /**
     * 场馆营业状态（4.2.4）：停业后未开售/可约场次自动置 4 已取消，返回 affectedSchedules
     * （已确认预约的退款流程在 booking 模块实现后异步接入）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public StatusChangeVO changeStatus(VenueStatusDTO venueStatusDTO) {
        Venue venue = this.getById(venueStatusDTO.getId());
        if (venue == null) throw new BusinessException(1003, "场馆不存在");

        StatusChangeVO vo = new StatusChangeVO();
        vo.setId(String.valueOf(venue.getId()));
        vo.setStatus(venue.getStatus());
        vo.setAffectedSchedules(0);
        if (venue.getStatus().equals(venueStatusDTO.getStatus())) {
            return vo; // 幂等：重复设置相同状态返回成功
        }

        if (venueStatusDTO.getStatus() == 1) {
            Venue update = new Venue();
            update.setId(venueStatusDTO.getId());
            update.setStatus(1);
            this.updateById(update);
            vo.setStatus(1);
            return vo;
        }

        if (venueStatusDTO.getStatus() == 0) {
            int affected = cancelSchedulesByVenue(venue.getId());
            Venue update = new Venue();
            update.setId(venueStatusDTO.getId());
            update.setStatus(0);
            this.updateById(update);
            vo.setStatus(0);
            vo.setAffectedSchedules(affected);
            return vo;
        }

        throw new BusinessException(1003, "状态仅支持 0 或 1");
    }

    private void checkNameUnique(String name, Long excludeId) {
        LambdaQueryWrapper<Venue> wrapper = new LambdaQueryWrapper<Venue>().eq(Venue::getName, name);
        if (excludeId != null) wrapper.ne(Venue::getId, excludeId);
        if (this.count(wrapper) > 0) throw new BusinessException(1003, "场馆名称已存在");
    }

    /**
     * 停业联动：未开售/可约场次（status IN (0,1)）置 4 已取消并清空 Redis 库存，返回受影响场次数
     */
    private int cancelSchedulesByVenue(Long venueId) {
        List<CourseSchedule> pending = scheduleMapper.selectList(
                new LambdaQueryWrapper<CourseSchedule>()
                        .eq(CourseSchedule::getVenueId, venueId)
                        .in(CourseSchedule::getStatus, 0, 1));
        if (pending.isEmpty()) {
            return 0;
        }
        CourseSchedule update = new CourseSchedule();
        update.setStatus(4);
        UpdateWrapper<CourseSchedule> wrapper = new UpdateWrapper<>();
        wrapper.eq("venue_id", venueId).in("status", 0, 1);
        int count = scheduleMapper.update(update, wrapper);
        for (CourseSchedule schedule : pending) {
            stringRedisTemplate.delete(RedisConstant.SCHEDULE_STOCK_KEY + schedule.getId());
        }
        return count;
    }
}
