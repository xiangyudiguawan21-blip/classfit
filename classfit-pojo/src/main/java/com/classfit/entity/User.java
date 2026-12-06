package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("user")
public class User {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String openid;
    private String unionid;
    private String phone;
    private String password;
    private String nickname;
    private String avatarUrl;
    private String realName;
    private Integer gender;
    private Integer role;
    private Integer status;
    private LocalDateTime freezeUntil;
    private Integer creditScore;
    private Integer points;
    private LocalDateTime lastLoginTime;
    private String extJson;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}