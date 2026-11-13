package com.classfit.service;

import com.classfit.dto.AdminLoginDTO;
import com.classfit.vo.AdminLoginVO;

public interface AdminAuthService {
    AdminLoginVO login(AdminLoginDTO adminLoginDTO);
}