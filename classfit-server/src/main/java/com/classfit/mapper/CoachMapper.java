package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.CoachPageQueryDTO;
import com.classfit.entity.Coach;
import com.classfit.vo.CoachPageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CoachMapper extends BaseMapper<Coach> {
    IPage<CoachPageVO> selectCoachPage(Page<CoachPageVO> page, @Param("dto") CoachPageQueryDTO dto);
}