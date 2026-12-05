package com.classfit.service;

import com.classfit.dto.BookingCancelDTO;
import com.classfit.dto.BookingCreateDTO;
import com.classfit.dto.BookingListQueryDTO;
import com.classfit.dto.BookingPreviewDTO;
import com.classfit.result.PageResult;
import com.classfit.vo.BookingCancelVO;
import com.classfit.vo.BookingCreateVO;
import com.classfit.vo.BookingDetailVO;
import com.classfit.vo.BookingListVO;
import com.classfit.vo.BookingPreviewVO;
import com.classfit.vo.BookingQrcodeVO;

public interface UserBookingService {

    BookingPreviewVO preview(BookingPreviewDTO dto);

    BookingCreateVO create(BookingCreateDTO dto);

    PageResult<BookingListVO> my(BookingListQueryDTO dto);

    BookingDetailVO detail(Long id);

    BookingCancelVO cancel(Long id, BookingCancelDTO dto);

    BookingQrcodeVO qrcode(Long id);
}
