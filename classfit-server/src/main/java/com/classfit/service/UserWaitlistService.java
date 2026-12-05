package com.classfit.service;

import com.classfit.dto.WaitlistConfirmDTO;
import com.classfit.dto.WaitlistJoinDTO;
import com.classfit.dto.WaitlistListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.vo.WaitlistCancelVO;
import com.classfit.vo.WaitlistConfirmVO;
import com.classfit.vo.WaitlistJoinVO;
import com.classfit.vo.WaitlistPageVO;
import com.classfit.vo.WaitlistPositionVO;

public interface UserWaitlistService {

    WaitlistJoinVO join(WaitlistJoinDTO dto);

    PageResult<WaitlistPageVO> my(WaitlistListQueryDTO dto);

    WaitlistPositionVO position(Long scheduleId);

    WaitlistConfirmVO confirm(Long id, WaitlistConfirmDTO dto);

    WaitlistCancelVO cancel(Long id);
}
