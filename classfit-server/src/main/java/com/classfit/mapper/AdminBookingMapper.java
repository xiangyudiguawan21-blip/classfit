package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.AdminBookingPageQueryDTO;
import com.classfit.vo.AdminBookingPageVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AdminBookingMapper {
    @Select("""
            <script>
            SELECT b.id, b.order_no AS orderNo, b.user_id AS userId, u.nickname,
                   CASE WHEN CHAR_LENGTH(u.phone) = 11 THEN CONCAT(LEFT(u.phone, 3), '****', RIGHT(u.phone, 4))
                        WHEN u.phone IS NOT NULL AND u.phone != '' THEN '****' ELSE u.phone END AS phone,
                   b.schedule_id AS scheduleId, c.name AS courseName, ch.real_name AS coachName,
                   v.name AS venueName, s.start_time AS startTime, b.status, b.pay_amount AS payAmount,
                   b.checkin_time AS checkinTime, b.create_time AS createTime,
                   (SELECT r.status FROM refund_record r WHERE r.booking_id = b.id AND r.deleted = 0
                    ORDER BY r.create_time DESC, r.id DESC LIMIT 1) AS refundStatus
            FROM booking b
            LEFT JOIN user u ON u.id = b.user_id
            LEFT JOIN course_schedule s ON s.id = b.schedule_id
            LEFT JOIN course c ON c.id = b.course_id
            LEFT JOIN coach ch ON ch.id = COALESCE(s.coach_id, b.coach_id)
            LEFT JOIN venue v ON v.id = b.venue_id
            WHERE b.deleted = 0
            <if test="dto.userId != null">AND b.user_id = #{dto.userId}</if>
            <if test="dto.scheduleId != null">AND b.schedule_id = #{dto.scheduleId}</if>
            <if test="dto.keyword != null and !dto.keyword.isBlank()">
                AND (b.order_no LIKE CONCAT('%', #{dto.keyword}, '%')
                     OR u.nickname LIKE CONCAT('%', #{dto.keyword}, '%')
                     OR u.phone LIKE CONCAT('%', #{dto.keyword}, '%'))
            </if>
            <if test="start != null">AND s.start_time &gt;= #{start}</if>
            <if test="end != null">AND s.start_time &lt; #{end}</if>
            <if test="!statuses.isEmpty()">
                AND b.status IN
                <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            ORDER BY b.create_time DESC, b.id DESC
            </script>
            """)
    IPage<AdminBookingPageVO> selectPage(Page<AdminBookingPageVO> page,
            @Param("dto") AdminBookingPageQueryDTO dto, @Param("statuses") List<Integer> statuses,
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
