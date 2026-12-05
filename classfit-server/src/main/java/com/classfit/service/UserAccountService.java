package com.classfit.service;

import com.classfit.dto.BindPhoneDTO;
import com.classfit.dto.SubscribeDTO;
import com.classfit.dto.UserLoginDTO;
import com.classfit.dto.UserRegisterDTO;
import com.classfit.dto.UserUpdateDTO;
import com.classfit.dto.WxLoginDTO;
import com.classfit.vo.BindPhoneVO;
import com.classfit.vo.SubscribeVO;
import com.classfit.vo.UserInfoVO;
import com.classfit.vo.UserLoginVO;
import com.classfit.vo.UserRegisterVO;
import com.classfit.vo.WxLoginVO;

public interface UserAccountService {

    UserRegisterVO register(UserRegisterDTO dto);

    UserLoginVO login(UserLoginDTO dto);

    WxLoginVO wxLogin(WxLoginDTO dto);

    BindPhoneVO bindPhone(BindPhoneDTO dto);

    void logout();

    UserInfoVO info();

    void update(UserUpdateDTO dto);

    SubscribeVO subscribe(SubscribeDTO dto);
}
