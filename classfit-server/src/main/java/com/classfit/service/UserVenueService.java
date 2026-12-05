package com.classfit.service;

import com.classfit.dto.VenueListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.vo.VenueDetailVO;
import com.classfit.vo.VenueListVO;

import java.math.BigDecimal;

public interface UserVenueService {

    PageResult<VenueListVO> page(VenueListQueryDTO dto);

    VenueDetailVO detail(Long id, BigDecimal longitude, BigDecimal latitude);
}
