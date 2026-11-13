package com.classfit.service;

import com.classfit.dto.AdminLoginDTO;
import com.classfit.vo.AdminInfoVO;
import com.classfit.vo.AdminLoginVO;

public interface AdminAuthService {
    AdminLoginVO login(AdminLoginDTO adminLoginDTO);

    /*
     * 获取当前登录的管理员信息
     */
    AdminInfoVO getInfo();

    /*
    登出管理员账号
     */
    void logout();
}
