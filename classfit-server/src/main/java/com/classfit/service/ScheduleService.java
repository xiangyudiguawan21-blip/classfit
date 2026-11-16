package com.classfit.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.SchedulePageQueryDTO;
import com.classfit.dto.ScheduleSaveDTO;
import com.classfit.dto.ScheduleStatusDTO;
import com.classfit.entity.CourseSchedule;
import com.classfit.vo.SchedulePageVO;
import jakarta.validation.Valid;

public interface ScheduleService extends IService<CourseSchedule> {
    /**
     * 分页查询场次
     */
    PageResult<SchedulePageVO> pageQuery(SchedulePageQueryDTO schedulePageQueryDTO);

    /**
     * 添加场次
     */
    void saveSchedule(ScheduleSaveDTO dto);

    /**
     * 修改场次
     */
    void updateSchedule(@Valid ScheduleSaveDTO dto);

    /**
     * 修改场次状态
     */
    Integer changeStatus(ScheduleStatusDTO dto);


}