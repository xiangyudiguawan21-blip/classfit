package com.classfit.mapper;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.classfit.dto.PlanDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class PlanStore {
    private final JdbcTemplate jdbc;

    public record Plan(long id, long userId, String name, String goal, int weeks, int status,
                       int source, LocalDate startDate, String remark, String sessionId, LocalDateTime createTime) {}

    public record Item(long id, int dayIndex, Integer courseType, int intensity, String note, int status,
                       Long scheduleId, Long bookingId, Integer bookingStatus, LocalDateTime startTime,
                       Long waitlistId, Integer waitlistStatus) {}

    public Plan plan(long id, boolean lock) {
        var rows = jdbc.query("""
                SELECT id, user_id, name, goal, weeks, status, source, start_date, remark, session_id, create_time
                FROM training_plan WHERE id = ? AND deleted = 0
                """ + (lock ? " FOR UPDATE" : ""), DataClassRowMapper.newInstance(Plan.class), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Item> items(long id) {
        return jdbc.query("""
                SELECT i.id, i.day_index, i.course_type, i.intensity, i.note,
                """ + PlanQueryMapper.ITEM_STATUS + """
                 AS status, i.schedule_id, b.id AS booking_id, b.status AS booking_status,
                   s.start_time, w.id AS waitlist_id, w.status AS waitlist_status
                FROM training_plan p JOIN training_plan_item i ON i.plan_id = p.id AND i.deleted = 0
                """ + PlanQueryMapper.BOOKING_LINK + """
                LEFT JOIN course_schedule s ON s.id = COALESCE(b.schedule_id,i.schedule_id)
                WHERE p.id = ? ORDER BY i.day_index, i.id
                """, DataClassRowMapper.newInstance(Item.class), id);
    }

    public void insert(Plan plan) {
        jdbc.update("""
                INSERT INTO training_plan (id,user_id,name,goal,weeks,status,source,session_id,remark,create_time)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, plan.id(), plan.userId(), plan.name(), plan.goal(), plan.weeks(), plan.status(), plan.source(),
                plan.sessionId(), plan.remark(), plan.createTime());
    }

    public void insertItem(long planId, PlanDTO.Item item, int type) {
        jdbc.update("""
                INSERT INTO training_plan_item (id,plan_id,day_index,course_type,intensity,note)
                VALUES (?,?,?,?,?,?)
                """, IdWorker.getId(), planId, item.dayIndex(), type, item.intensity() == null ? 2 : item.intensity(),
                item.note() == null ? "" : item.note());
    }

    public Long duplicateSubmission(long userId, String draftMark, String keyMark) {
        return jdbc.query("""
                SELECT id FROM training_plan WHERE deleted = 0 AND user_id = ?
                    AND ((? <> '' AND LOCATE(?,remark) > 0) OR (? <> '' AND LOCATE(?,remark) > 0))
                LIMIT 1
                """, rs -> rs.next() ? rs.getLong(1) : null, userId, draftMark, draftMark, keyMark, keyMark);
    }

    public List<Long> openNames(long userId, String name) {
        return jdbc.queryForList("""
                SELECT id FROM training_plan WHERE user_id = ? AND name = ? AND status IN (0,1) AND deleted = 0
                """, Long.class, userId, name);
    }

    public void begin(Plan plan, LocalDate start) {
        jdbc.update("UPDATE training_plan SET status = 1, start_date = ?, end_date = ? WHERE id = ?",
                start, start.plusWeeks(plan.weeks()).minusDays(1), plan.id());
    }

    public void booked(long itemId, LocalDate date, long scheduleId, long bookingId) {
        jdbc.update("UPDATE training_plan_item SET status = 1, plan_date = ?, schedule_id = ?, booking_id = ? WHERE id = ?",
                date, scheduleId, bookingId, itemId);
    }

    public void waitlisted(long itemId, LocalDate date, long scheduleId, long waitlistId) {
        jdbc.update("UPDATE waitlist SET remark = ? WHERE id = ?", "plan-item:" + itemId, waitlistId);
        jdbc.update("UPDATE training_plan_item SET status = 0, plan_date = ?, schedule_id = ?, booking_id = NULL WHERE id = ?",
                date, scheduleId, itemId);
    }

    public void skip(long itemId, LocalDate date) {
        jdbc.update("UPDATE training_plan_item SET status = 3, plan_date = ? WHERE id = ?", date, itemId);
    }

    public void abandon(Plan plan, String reason) {
        jdbc.update("UPDATE training_plan SET status = 3, remark = ? WHERE id = ?", plan.remark() + reason, plan.id());
        jdbc.update("""
                UPDATE training_plan_item i SET i.status = 3
                WHERE i.plan_id = ? AND i.status = 0 AND i.deleted = 0
                  AND NOT EXISTS (SELECT 1 FROM waitlist w WHERE w.user_id = ? AND w.schedule_id = i.schedule_id
                        AND w.remark = CONCAT('plan-item:', i.id) AND w.deleted = 0 AND w.converted_booking_id IS NOT NULL)
                """, plan.id(), plan.userId());
    }

    public List<Long> candidates(long userId, Integer type, LocalDate date, LocalDateTime now) {
        return jdbc.queryForList("""
                SELECT s.id FROM course_schedule s JOIN course c ON c.id = s.course_id
                JOIN venue v ON v.id = s.venue_id
                WHERE s.deleted = 0 AND s.status IN (1,2) AND s.sale_time <= ? AND s.start_time > ?
                  AND s.start_time >= ? AND s.start_time < ?
                  AND c.deleted = 0 AND c.type = ? AND c.status = 1 AND c.audit_status = 2
                  AND v.deleted = 0 AND v.status = 1
                  AND NOT EXISTS (SELECT 1 FROM booking b WHERE b.user_id = ? AND b.schedule_id = s.id AND b.active_flag = 1)
                ORDER BY CASE WHEN s.status = 1 THEN 0 ELSE 1 END, s.start_time, s.id
                """, Long.class, now, now, date.atStartOfDay(), date.plusDays(1).atStartOfDay(), type, userId);
    }
}
