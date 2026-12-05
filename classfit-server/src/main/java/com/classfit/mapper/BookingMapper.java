package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.BookingListQueryDTO;
import com.classfit.entity.Booking;
import com.classfit.vo.BookingListVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface BookingMapper extends BaseMapper<Booking> {

    IPage<BookingListVO> selectMyPage(Page<BookingListVO> page,
                                      @Param("userId") Long userId,
                                      @Param("dto") BookingListQueryDTO dto,
                                      @Param("statusList") List<Integer> statusList);
}
