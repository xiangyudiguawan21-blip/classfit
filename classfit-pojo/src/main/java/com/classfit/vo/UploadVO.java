package com.classfit.vo;

import lombok.Data;

@Data
public class UploadVO {
    private String url;
    private String fileName;
    /** 文件大小（字节），JSON 数字 */
    private Integer size;
    private String mimeType;
}
