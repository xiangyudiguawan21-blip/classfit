package com.classfit.vo;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class AdminInfoVO {
    private String id;
    private String phone;
    private String nickname;
    private String avatarUrl;
    private Integer role;
    private List<String> permissions;
    private LocalDateTime lastLoginTime;
}