package com.classfit.service;
import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.VenuePageQueryDTO;
import com.classfit.dto.VenueSaveDTO;
import com.classfit.dto.VenueStatusDTO;
import com.classfit.dto.VenueUpdateDTO;
import com.classfit.entity.Venue;
import com.classfit.vo.StatusChangeVO;
import com.classfit.vo.VenuePageVO;
import com.classfit.vo.VenueSaveVO;

public interface VenueService extends IService<Venue> {
    /**
     * 分页查询场馆信息
     * @param venuePageQueryDTO
     * @return
     */
    PageResult<VenuePageVO> pageQuery(VenuePageQueryDTO venuePageQueryDTO);

    /**
     * 保存场馆信息
     * @param venueSaveDTO
     */
    VenueSaveVO saveVenue(VenueSaveDTO venueSaveDTO);

    /**
     * 更新场馆信息
     * @param dto
     */
    void updateVenue(VenueUpdateDTO dto);

    /**
     * 更新场馆状态
     * @param venueStatusDTO
     * @return
     */
    StatusChangeVO changeStatus(VenueStatusDTO venueStatusDTO);
}
