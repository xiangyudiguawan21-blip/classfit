package com.classfit.service;
import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.VenuePageQueryDTO;
import com.classfit.dto.VenueSaveDTO;
import com.classfit.dto.VenueStatusDTO;
import com.classfit.entity.Venue;
import com.classfit.vo.VenuePageVO;

public interface VenueService extends IService<Venue> {
    /**
     * 分页查询场馆信息
     * @param dto
     * @return
     */
    PageResult<VenuePageVO> pageQuery(VenuePageQueryDTO dto);
    /**
     * 保存场馆信息
     * @param dto
     */
    void saveVenue(VenueSaveDTO dto);
    /**
     * 更新场馆信息
     * @param dto
     */
    void updateVenue(VenueSaveDTO dto);
    /**
     * 更新场馆状态
     * @param dto
     * @return
     */
    Integer changeStatus(VenueStatusDTO dto);
}