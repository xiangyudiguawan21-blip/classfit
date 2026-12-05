package com.classfit.controller.user;

import com.classfit.result.Result;
import com.classfit.service.FileStorageService;
import com.classfit.vo.UploadVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/upload")
@RequiredArgsConstructor
@Tag(name = "小程序文件上传接口")
public class UploadController {

    private final FileStorageService fileStorageService;

    @PostMapping
    @Operation(summary = "通用图片上传")
    public Result<UploadVO> upload(@RequestParam("file") MultipartFile file,
                                   @RequestParam(value = "bizType", required = false) String bizType) {
        return Result.success(fileStorageService.upload(file, bizType));
    }
}
