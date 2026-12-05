package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.vo.CoachScheduleVO;
import com.classfit.vo.CoachStudentVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface CoachWorkbenchMapper {

    @Select("""
            SELECT s.id AS scheduleId, c.name AS courseName, c.type AS courseType,
                   v.name AS venueName, s.start_time AS startTime, s.end_time AS endTime,
                   s.capacity, s.booked_count AS bookedCount, s.status,
                   (SELECT COUNT(*) FROM booking b WHERE b.schedule_id = s.id AND b.status = 3
                    AND b.checkin_time IS NOT NULL AND b.deleted = 0) AS checkedInCount
            FROM course_schedule s
            LEFT JOIN course c ON c.id = s.course_id AND c.deleted = 0
            LEFT JOIN venue v ON v.id = s.venue_id AND v.deleted = 0
            WHERE s.deleted = 0 AND s.coach_id = #{coachId}
              AND s.start_time >= #{start} AND s.start_time < #{end}
            ORDER BY s.start_time, s.id
            """)
    IPage<CoachScheduleVO> schedules(Page<CoachScheduleVO> page, @Param("coachId") Long coachId,
                                      @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Select("""
            <script>
            SELECT b.id AS bookingId, b.user_id AS userId, u.nickname, u.avatar_url AS avatarUrl,
                   CASE WHEN CHAR_LENGTH(u.phone) = 11
                        THEN CONCAT(LEFT(u.phone, 3), '****', RIGHT(u.phone, 4))
                        WHEN u.phone IS NOT NULL AND u.phone != '' THEN '****'
                        ELSE u.phone END AS phone,
                   b.status, b.checkin_code AS checkinCode, b.checkin_time AS checkinTime,
                   b.create_time AS bookingTime,
                   NOT EXISTS (SELECT 1 FROM booking h WHERE h.user_id = b.user_id
                               AND h.status = 3 AND h.deleted = 0 AND h.id != b.id) AS isNewUser
            FROM booking b
            LEFT JOIN user u ON u.id = b.user_id AND u.deleted = 0
            WHERE b.deleted = 0 AND b.schedule_id = #{scheduleId} AND b.status IN
            <foreach collection="statuses" item="status" open="(" separator="," close=")">
                #{status}
            </foreach>
            ORDER BY b.create_time, b.id
            </script>
            """)
    IPage<CoachStudentVO> students(Page<CoachStudentVO> page, @Param("scheduleId") Long scheduleId,
                                   @Param("statuses") List<Integer> statuses);
}
