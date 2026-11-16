package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("coach")
public class Coach {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private String realName;
    private String avatarUrl;
    private Integer gender;
    private String intro;
    private String specialties;
    private Integer years;
    private BigDecimal rating;
    private Integer reviewCount;
    private Integer status;
    private Integer sort;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}