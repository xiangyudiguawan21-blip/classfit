package com.classfit.service.impl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.classfit.exception.BusinessException;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.dto.VenuePageQueryDTO;
import com.classfit.dto.VenueSaveDTO;
import com.classfit.dto.VenueStatusDTO;
import com.classfit.entity.Venue;
import com.classfit.mapper.VenueMapper;
import com.classfit.service.VenueService;
import com.classfit.vo.VenuePageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VenueServiceImpl extends ServiceImpl<VenueMapper, Venue> implements VenueService {
    private final VenueMapper venueMapper;

    @Override
    public PageResult<VenuePageVO> pageQuery(VenuePageQueryDTO venuePageQueryDTO) {
        Page<VenuePageVO> page = new Page<>(venuePageQueryDTO.getPage(), venuePageQueryDTO.getPageSize());
        IPage<VenuePageVO> result = venueMapper.selectVenuePage(page, venuePageQueryDTO);
        return PageUtil.toPageResult(result);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveVenue(VenueSaveDTO venueSaveDTO) {
        checkNameUnique(venueSaveDTO.getName(), null);
        Venue venue = new Venue();
        BeanUtils.copyProperties(venueSaveDTO, venue);
        venue.setStatus(venueSaveDTO.getStatus() == null ? 1 : venueSaveDTO.getStatus());
        venue.setSort(0);
        this.save(venue);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateVenue(VenueSaveDTO dto) {
        if (dto.getId() == null) throw new BusinessException(1003, "场馆ID不能为空");
        if (this.getById(dto.getId()) == null) throw new BusinessException(1003, "场馆不存在");
        checkNameUnique(dto.getName(), dto.getId());

        Venue update = new Venue();
        BeanUtils.copyProperties(dto, update);
        if (dto.getCoverUrl() != null && dto.getCoverUrl().isEmpty()) update.setCoverUrl("");
        this.updateById(update);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer changeStatus(VenueStatusDTO venueStatusDTO) {
        Venue venue = this.getById(venueStatusDTO.getId());
        if (venue == null) throw new BusinessException(1003, "场馆不存在");
        if (venue.getStatus().equals(venueStatusDTO.getStatus())) return 0;

        Venue update = new Venue();
        update.setId(venueStatusDTO.getId());
        update.setStatus(venueStatusDTO.getStatus());
        this.updateById(update);

        // P3 / P4 阶段补全联动的场次修改与退款调用
        return 0;
    }

    private void checkNameUnique(String name, Long excludeId) {
        LambdaQueryWrapper<Venue> wrapper = new LambdaQueryWrapper<Venue>().eq(Venue::getName, name);
        if (excludeId != null) wrapper.ne(Venue::getId, excludeId);
        if (this.count(wrapper) > 0) throw new BusinessException(1003, "场馆名称已存在");
    }
}