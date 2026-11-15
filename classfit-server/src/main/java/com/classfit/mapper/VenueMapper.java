package com.classfit.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.VenuePageQueryDTO;
import com.classfit.entity.Venue;
import com.classfit.vo.VenuePageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface VenueMapper extends BaseMapper<Venue> {
    /**
     * 分页查询场馆信息
     * @param page
     * @param dto
     * @return
     */
    IPage<VenuePageVO> selectVenuePage(Page<VenuePageVO> page, @Param("dto") VenuePageQueryDTO dto);
}