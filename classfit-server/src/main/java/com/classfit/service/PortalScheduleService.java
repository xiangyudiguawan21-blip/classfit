package com.classfit.service;

import com.classfit.dto.OnsaleQueryDTO;
import com.classfit.dto.ScheduleListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.vo.AvailabilityVO;
import com.classfit.vo.OnsaleListVO;
import com.classfit.vo.ScheduleDetailVO;
import com.classfit.vo.ScheduleListVO;

public interface PortalScheduleService {

    PageResult<ScheduleListVO> page(ScheduleListQueryDTO dto);

    OnsaleListVO onsale(OnsaleQueryDTO dto);

    ScheduleDetailVO detail(Long id);

    AvailabilityVO availability(Long id);
}
