package com.classfit.service;

import com.classfit.vo.UploadVO;
import org.springframework.web.multipart.MultipartFile;

public interface FileStorageService {

    UploadVO upload(MultipartFile file, String bizType);
}
