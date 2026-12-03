package com.classfit.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.classfit.result.PageResult;
import com.classfit.dto.CoachPageQueryDTO;
import com.classfit.dto.CoachSaveDTO;
import com.classfit.dto.CoachStatusDTO;
import com.classfit.dto.CoachUpdateDTO;
import com.classfit.entity.Coach;
import com.classfit.vo.CoachPageVO;
import com.classfit.vo.CoachSaveVO;
import com.classfit.vo.StatusChangeVO;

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
     * @return 新增结果（含初始密码，仅本次返回）
     */
    CoachSaveVO saveCoach(CoachSaveDTO coachSaveDTO);

    /**
     * 修改教练信息
     *
     * @param dto 修改参数
     */
    void updateCoach(CoachUpdateDTO dto);

    /**
     * 修改教练状态
     *
     * @param coachStatusDTO 状态修改参数
     * @return 变更结果（含受影响场次数）
     */
    StatusChangeVO changeStatus(CoachStatusDTO coachStatusDTO);
}
