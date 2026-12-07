package com.classfit.mapper;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class GroupBuyStore {
    private final JdbcTemplate jdbc;

    public record Group(long id, long scheduleId, long creatorId, BigDecimal originPrice, BigDecimal groupPrice,
                        int minMembers, int joinedCount, int status, LocalDateTime expireTime) {}

    public record Member(long id, long userId, Long bookingId, int status, LocalDateTime joinedAt,
                         LocalDateTime payExpireTime, Long paymentOrderId, String paymentOrderNo,
                         BigDecimal amount, Integer paymentStatus, String paymentRemark, String nickname,
                         String avatarUrl) {
        public boolean paid() {
            return Integer.valueOf(1).equals(paymentStatus);
        }
    }

    public record ScheduleNames(String courseName, String coachName, String venueName, LocalDateTime startTime) {}

    public Group find(long id, boolean lock) {
        var rows = jdbc.query("""
                SELECT id, schedule_id, creator_id, origin_price, group_price, min_members, joined_count, status, expire_time
                FROM group_buy WHERE id = ? AND deleted = 0
                """ + (lock ? " FOR UPDATE" : ""), DataClassRowMapper.newInstance(Group.class), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void insert(Group group, String orderNo, LocalDateTime now) {
        jdbc.update("""
                INSERT INTO group_buy (id, group_no, schedule_id, creator_id, origin_price, group_price, min_members,
                                       joined_count, expire_time, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                """, group.id(), orderNo, group.scheduleId(), group.creatorId(), group.originPrice(),
                group.groupPrice(), group.minMembers(), group.expireTime(), now);
    }

    public void insertMember(long id, long groupId, long userId, long paymentId, LocalDateTime now, LocalDateTime deadline) {
        jdbc.update("""
                INSERT INTO group_buy_member (id, group_id, user_id, payment_order_id, joined_at, pay_expire_time, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, groupId, userId, paymentId, now, deadline, now);
    }

    public List<Member> members(long groupId) {
        return jdbc.query("""
                SELECT m.id, m.user_id, m.booking_id, m.status, m.joined_at, m.pay_expire_time, m.payment_order_id,
                       p.order_no AS payment_order_no, p.amount, p.status AS payment_status, p.remark AS payment_remark,
                       u.nickname, u.avatar_url
                FROM group_buy_member m LEFT JOIN payment_order p ON p.id = m.payment_order_id AND p.deleted = 0
                LEFT JOIN user u ON u.id = m.user_id AND u.deleted = 0
                WHERE m.group_id = ? AND m.deleted = 0 ORDER BY m.joined_at, m.id
                """, DataClassRowMapper.newInstance(Member.class), groupId);
    }

    public ScheduleNames scheduleNames(long id) {
        return jdbc.queryForObject("""
                SELECT c.name AS course_name, h.real_name AS coach_name, v.name AS venue_name, s.start_time
                FROM course_schedule s LEFT JOIN course c ON c.id = s.course_id
                LEFT JOIN coach h ON h.id = s.coach_id LEFT JOIN venue v ON v.id = s.venue_id WHERE s.id = ?
                """, DataClassRowMapper.newInstance(ScheduleNames.class), id);
    }

    public void updateCount(long id, int count) {
        jdbc.update("UPDATE group_buy SET joined_count = ? WHERE id = ?", count, id);
    }

    public void finish(long id, int status, LocalDateTime now) {
        jdbc.update("UPDATE group_buy SET status = ?, finish_time = ? WHERE id = ?", status, now, id);
    }

    public void confirmMember(long id, long bookingId) {
        jdbc.update("UPDATE group_buy_member SET status = 1, booking_id = ? WHERE id = ?", bookingId, id);
    }

    public void removeMember(long id, int status, LocalDateTime now) {
        jdbc.update("UPDATE group_buy_member SET status = ?, quit_time = ? WHERE id = ?", status, now, id);
    }

    public List<Long> due(LocalDateTime now) {
        return jdbc.queryForList("""
                SELECT g.id FROM group_buy g LEFT JOIN course_schedule s ON s.id = g.schedule_id AND s.deleted = 0
                WHERE g.status = 0 AND g.deleted = 0 AND (g.expire_time <= ? OR s.id IS NULL OR s.status IN (3,4)
                  OR EXISTS (SELECT 1 FROM group_buy_member m JOIN payment_order p ON p.id = m.payment_order_id
                    WHERE m.group_id = g.id AND m.status = 0 AND m.deleted = 0 AND p.status = 0 AND p.deleted = 0
                      AND m.pay_expire_time <= ?))
                ORDER BY g.expire_time, g.id LIMIT 100
                """, Long.class, now, now);
    }

    public List<Long> openForSchedule(long scheduleId) {
        return jdbc.queryForList("""
                SELECT id FROM group_buy WHERE schedule_id = ? AND status = 0 AND deleted = 0 ORDER BY id FOR UPDATE
                """, Long.class, scheduleId);
    }

    public void tightenDeadlines(long scheduleId, LocalDateTime deadline) {
        jdbc.update("""
                UPDATE group_buy SET expire_time = LEAST(expire_time, ?)
                WHERE schedule_id = ? AND status = 0 AND deleted = 0
                """, deadline, scheduleId);
        jdbc.update("""
                UPDATE group_buy_member m JOIN group_buy g ON g.id = m.group_id
                SET m.pay_expire_time = LEAST(m.pay_expire_time, g.expire_time)
                WHERE g.schedule_id = ? AND g.status = 0 AND g.deleted = 0 AND m.status = 0 AND m.deleted = 0
                  AND m.pay_expire_time > g.expire_time
                """, scheduleId);
    }
}
