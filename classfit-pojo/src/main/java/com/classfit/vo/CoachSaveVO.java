package com.classfit.vo;

import lombok.Data;

/**
 * 新增教练返回体（4.4.2）
 */
@Data
public class CoachSaveVO {
    private String id;
    private String userId;
    private String realName;
    private String phone;
    private String initialPassword;
}
