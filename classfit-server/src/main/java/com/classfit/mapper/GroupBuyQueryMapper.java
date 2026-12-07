package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.vo.GroupBuyVO.MyGroupRow;
import com.classfit.vo.GroupBuyVO.OpenGroupRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface GroupBuyQueryMapper {
    @Select("""
            <script>
            SELECT CAST(g.id AS CHAR) AS group_buy_id, CAST(g.schedule_id AS CHAR) AS schedule_id,
                   c.name AS course_name, s.start_time, g.group_price, g.min_members, g.joined_count,
                   g.status, CASE WHEN g.creator_id = m.user_id THEN 'creator' ELSE 'member' END AS role,
                   g.expire_time, CAST(m.booking_id AS CHAR) AS booking_id,
                   CASE WHEN m.status = 3 THEN COALESCE(p.refund_amount, 0) END AS refund_amount,
                   CASE WHEN m.status = 3 THEN COALESCE((SELECT r.status FROM refund_record r
                       WHERE r.payment_order_id = p.id AND r.deleted = 0 ORDER BY r.id DESC LIMIT 1), 1)
                   END AS refund_status
            FROM group_buy_member m JOIN group_buy g ON g.id = m.group_id AND g.deleted = 0
            JOIN course_schedule s ON s.id = g.schedule_id
            LEFT JOIN course c ON c.id = s.course_id
            LEFT JOIN payment_order p ON p.id = m.payment_order_id AND p.deleted = 0
            WHERE m.user_id = #{userId} AND m.deleted = 0
            <if test="status != null">AND g.status = #{status}</if>
            ORDER BY g.create_time DESC, g.id DESC
            </script>
            """)
    IPage<MyGroupRow> selectMine(Page<MyGroupRow> page, @Param("userId") long userId, @Param("status") Integer status);

    @Select("""
            SELECT CAST(g.id AS CHAR) AS group_buy_id, u.nickname AS creator_nickname,
                   u.avatar_url AS creator_avatar, g.joined_count, g.min_members, g.group_price,
                   GREATEST(TIMESTAMPDIFF(SECOND, #{now}, g.expire_time), 0) AS remain_seconds, g.expire_time,
                   EXISTS (SELECT 1 FROM group_buy_member m WHERE m.group_id = g.id
                       AND m.user_id = #{userId} AND m.status = 0 AND m.deleted = 0) AS joined
            FROM group_buy g LEFT JOIN user u ON u.id = g.creator_id AND u.deleted = 0
            WHERE g.schedule_id = #{scheduleId} AND g.deleted = 0 AND g.status = 0
              AND g.expire_time > #{now} AND g.joined_count < g.min_members
            ORDER BY g.expire_time, g.id
            """)
    IPage<OpenGroupRow> selectOpen(Page<OpenGroupRow> page, @Param("scheduleId") long scheduleId,
                                 @Param("userId") long userId, @Param("now") LocalDateTime now);
}
