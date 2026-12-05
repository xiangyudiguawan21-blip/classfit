package com.classfit.service;

import com.classfit.dto.MockPayDTO;
import com.classfit.vo.MockPayVO;
import com.classfit.vo.PaymentOrderVO;

public interface UserPaymentService {

    MockPayVO mockPay(MockPayDTO dto);

    PaymentOrderVO getByOrderNo(String orderNo);
}
