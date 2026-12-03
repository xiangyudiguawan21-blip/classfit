package com.classfit.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.SchedulePageQueryDTO;
import com.classfit.dto.ScheduleSaveDTO;
import com.classfit.dto.ScheduleStatusDTO;
import com.classfit.dto.ScheduleUpdateDTO;
import com.classfit.entity.CourseSchedule;
import com.classfit.vo.SchedulePageVO;
import com.classfit.vo.ScheduleSaveVO;
import com.classfit.vo.ScheduleStatusVO;
import com.classfit.vo.ScheduleUpdateVO;
import jakarta.validation.Valid;

public interface ScheduleService extends IService<CourseSchedule> {
    /**
     * 分页查询场次/排课
     */
    PageResult<SchedulePageVO> pageQuery(SchedulePageQueryDTO schedulePageQueryDTO);

    /**
     * 添加场次/排课
     */
    ScheduleSaveVO saveSchedule(ScheduleSaveDTO dto);

    /**
     * 修改场次/排课
     */
    ScheduleUpdateVO updateSchedule(@Valid ScheduleUpdateDTO dto);

    /**
     * 修改场次/排课状态
     */
    ScheduleStatusVO changeStatus(ScheduleStatusDTO dto);
}
