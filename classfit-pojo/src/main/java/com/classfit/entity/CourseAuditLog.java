package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Builder
@TableName("course_audit_log")
public class CourseAuditLog {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long courseId;
    private Long coachId;
    private Integer action; // 1提交 2通过 3驳回 4撤回
    private Integer fromStatus;
    private Integer toStatus;
    private String remark;
    private Long operatorId;
    private Integer operatorRole;
    private LocalDateTime createTime;
}