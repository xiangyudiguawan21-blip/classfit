package com.classfit.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.CoachPageQueryDTO;
import com.classfit.dto.CoachSaveDTO;
import com.classfit.dto.CoachStatusDTO;
import com.classfit.entity.Coach;
import com.classfit.vo.CoachPageVO;

public interface CoachService extends IService<Coach> {
    /**
     * 分页查询教练信息
     *
     * @param coachPageQueryDTO 分页查询参数
     * @return 分页查询结果
     */
    PageResult<CoachPageVO> pageQuery(CoachPageQueryDTO coachPageQueryDTO);

    /**
     * 添加教练信息
     *
     * @param coachSaveDTO 添加参数
     * @return 初始密码
     */
    String saveCoach(CoachSaveDTO coachSaveDTO);

    /**
     * 修改教练信息
     *
     * @param dto 修改参数
     */
    void updateCoach(CoachSaveDTO dto);

    /**
     * 修改教练状态
     *
     * @param coachStatusDTO 状态修改参数
     * @return 受影响行数
     */
    Integer changeStatus(CoachStatusDTO coachStatusDTO);
}