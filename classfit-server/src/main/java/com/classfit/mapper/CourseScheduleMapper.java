package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.ScheduleListQueryDTO;
import com.classfit.dto.SchedulePageQueryDTO;
import com.classfit.entity.CourseSchedule;
import com.classfit.vo.ScheduleListVO;
import com.classfit.vo.SchedulePageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CourseScheduleMapper extends BaseMapper<CourseSchedule> {
    IPage<SchedulePageVO> selectSchedulePage(Page<SchedulePageVO> page, @Param("dto") SchedulePageQueryDTO dto);

    IPage<ScheduleListVO> selectScheduleList(Page<ScheduleListVO> page, @Param("dto") ScheduleListQueryDTO dto);

    /**
     * L1 行锁：预约/取消事务内锁定场次
     */
    CourseSchedule selectByIdForUpdate(@Param("id") Long id);
}