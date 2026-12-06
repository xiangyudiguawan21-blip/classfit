package com.classfit.vo;

import java.time.LocalDateTime;

public final class CoachCourseVO {
    private CoachCourseVO() {}

    public record Summary(Long id, String name, Integer type, Integer difficulty, Integer durationMinutes,
                          Integer calories, String coverUrl, Integer status, Integer auditStatus, String auditRemark,
                          LocalDateTime submitTime, LocalDateTime auditTime, LocalDateTime publishTime,
                          Integer version, LocalDateTime createTime) {}

    public record Detail(Long id, String name, Integer type, Integer difficulty, Integer durationMinutes,
                         Integer calories, String coverUrl, String description, Integer status, Integer auditStatus,
                         String auditRemark, LocalDateTime submitTime, LocalDateTime auditTime, LocalDateTime publishTime,
                         Integer version, LocalDateTime createTime, LocalDateTime updateTime) {}

    public record Created(Long id, String name, int auditStatus, int status, Long coachId, int version,
                          LocalDateTime createTime) {}

    public record Changed(Long id, int auditStatus, int version, LocalDateTime updateTime) {}

    public record Submitted(Long id, int auditStatus, LocalDateTime submitTime, int version) {}
}
