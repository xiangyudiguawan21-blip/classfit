package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.vo.PlanVO.PlanListRow;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PlanQueryMapper {
    String BOOKING_ID = "COALESCE(i.booking_id, w.converted_booking_id)";
    String BOOKING_LINK = """
             LEFT JOIN waitlist w ON w.id = (SELECT MAX(w2.id) FROM waitlist w2
                  WHERE w2.user_id = p.user_id AND w2.schedule_id = i.schedule_id
                    AND w2.remark = CONCAT('plan-item:', i.id) AND w2.deleted = 0)
             LEFT JOIN booking b ON b.id =
            """ + BOOKING_ID + " AND b.user_id = p.user_id AND b.deleted = 0 ";
    String ITEM_STATUS = """
            CASE WHEN i.status = 3 THEN 3
                 WHEN b.status = 3 OR i.status = 2 THEN 2
                 WHEN b.status IN (0,1) THEN 1
                 ELSE 0 END
            """;

    @Select("""
            <script>
            SELECT q.* FROM (
                SELECT CAST(p.id AS CHAR) AS id, p.name, p.goal, p.weeks, p.source, p.create_time,
                    COUNT(i.id) AS item_count,
                    COALESCE(SUM(b.status IN (0,1,3)),0) AS booked_count,
                    COALESCE(SUM(b.status = 3 OR i.status = 2),0) AS done_count,
                    CASE WHEN p.status = 1 AND SUM(b.status = 3 OR i.status = 2) &gt; 0
                              AND SUM(CASE WHEN b.status = 3 OR i.status IN (2,3) THEN 1 ELSE 0 END) = COUNT(i.id)
                         THEN 2 ELSE p.status END AS status
                FROM training_plan p LEFT JOIN training_plan_item i ON i.plan_id = p.id AND i.deleted = 0
            """ + BOOKING_LINK + """
                WHERE p.user_id = #{userId} AND p.deleted = 0
                GROUP BY p.id, p.name, p.goal, p.weeks, p.source, p.create_time, p.status
            ) q
            <if test="status != null">WHERE q.status = #{status}</if>
            ORDER BY q.create_time DESC, CAST(q.id AS UNSIGNED) DESC
            </script>
            """)
    IPage<PlanListRow> page(Page<PlanListRow> page, @Param("userId") long userId, @Param("status") Integer status);
}
