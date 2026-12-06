package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.ReviewQueryDTO.AdminQuery;
import com.classfit.dto.ReviewQueryDTO.PublicQuery;
import com.classfit.entity.Review;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface ReviewMapper extends BaseMapper<Review> {
    String SELECT_FIELDS = """
            SELECT r.id, r.booking_id AS bookingId, r.user_id AS userId, r.rating, r.content, r.tags, r.anonymous,
                   r.status, r.audit_remark AS auditRemark, r.create_time AS createTime,
                   c.name AS courseName, ch.real_name AS coachName
            """;
    String JOIN_SUBJECTS = """
            LEFT JOIN course c ON c.id = r.course_id
            LEFT JOIN coach ch ON ch.id = r.coach_id
            """;
    String SUBJECT_FILTERS = """
            <if test="dto.courseId != null">AND r.course_id = #{dto.courseId}</if>
            <if test="dto.coachId != null">AND r.coach_id = #{dto.coachId}</if>
            <if test="dto.rating != null">AND r.rating = #{dto.rating}</if>
            """;

    @Select("<script>" + SELECT_FIELDS + """
            , u.nickname, u.avatar_url AS avatarUrl
            FROM review r LEFT JOIN user u ON u.id = r.user_id AND u.deleted = 0
            """ + JOIN_SUBJECTS + """
            WHERE r.deleted = 0 AND r.status = 1
            """ + SUBJECT_FILTERS + """
            ORDER BY <if test="dto.sortBy == 'rating'">r.rating DESC,</if> r.create_time DESC, r.id DESC
            </script>
            """)
    IPage<Row> published(Page<Row> page, @Param("dto") PublicQuery dto);

    @Select("<script>" + SELECT_FIELDS + " FROM review r " + JOIN_SUBJECTS + """
            WHERE r.deleted = 0 AND r.user_id = #{userId}
            <if test="status != null">AND r.status = #{status}</if>
            ORDER BY r.create_time DESC, r.id DESC
            </script>
            """)
    IPage<Row> mine(Page<Row> page, @Param("userId") Long userId, @Param("status") Integer status);

    @Select("<script>" + SELECT_FIELDS + """
            , u.nickname, EXISTS (
                SELECT 1 FROM operation_log o WHERE o.target_type = 'review' AND o.target_id = r.id
                    AND o.action = 'REVIEW_AUTO_HIDE' AND o.deleted = 0
            ) AS riskFlag
            FROM review r LEFT JOIN user u ON u.id = r.user_id AND u.deleted = 0
            """ + JOIN_SUBJECTS + """
            WHERE r.deleted = 0 AND r.status = #{status}
            """ + SUBJECT_FILTERS + """
            <if test="dto.keyword != null and !dto.keyword.isBlank()">
                AND r.content LIKE CONCAT('%', #{dto.keyword}, '%')
            </if>
            ORDER BY r.create_time DESC, r.id DESC
            </script>
            """)
    IPage<Row> adminPage(Page<Row> page, @Param("dto") AdminQuery dto, @Param("status") int status);

    @Data
    class Row {
        private Long id;
        private Long bookingId;
        private Long userId;
        private Integer rating;
        private String content;
        private String tags;
        private Integer anonymous;
        private Integer status;
        private String auditRemark;
        private LocalDateTime createTime;
        private String courseName;
        private String coachName;
        private String nickname;
        private String avatarUrl;
        private boolean riskFlag;
    }
}
