package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.AdminRiskPageQueryDTO;
import com.classfit.vo.AdminRiskLogVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AdminRiskMapper {
    @Select("""
            <script>
            SELECT CAST(r.id AS CHAR) AS id, CAST(r.user_id AS CHAR) AS user_id, u.nickname,
                   r.device_id, r.ip, CASE WHEN r.action = 'group_buy' THEN 'group-buy' ELSE r.action END AS action,
                   r.hit_rule, r.level, r.request_path, r.create_time,
                   CASE WHEN r.level = 3 AND u.id IS NOT NULL THEN
                       CASE WHEN u.freeze_until &gt; #{now} THEN 1 ELSE 0 END
                   END AS frozen,
                   CASE WHEN r.level = 3 THEN u.freeze_until END AS freeze_until
            FROM risk_log r
            LEFT JOIN user u ON u.id = r.user_id AND u.deleted = 0
            WHERE r.deleted = 0
            <if test="query.userId != null">AND r.user_id = CAST(#{query.userId} AS UNSIGNED)</if>
            <if test="ipPattern != null">AND r.ip LIKE #{ipPattern} ESCAPE '!'</if>
            <if test="query.deviceId != null and !query.deviceId.isBlank()">AND r.device_id = #{query.deviceId}</if>
            <if test="query.action != null and !query.action.isBlank()">
                <choose>
                    <when test="query.action == 'group-buy' or query.action == 'group_buy'">
                        AND r.action IN ('group-buy', 'group_buy')
                    </when>
                    <otherwise>AND r.action = #{query.action}</otherwise>
                </choose>
            </if>
            <if test="query.level != null">AND r.level = #{query.level}</if>
            <if test="query.startTime != null">AND r.create_time &gt;= #{query.startTime}</if>
            <if test="query.endTime != null">AND r.create_time &lt;= #{query.endTime}</if>
            ORDER BY r.create_time DESC, r.id DESC
            </script>
            """)
    IPage<AdminRiskLogVO> selectPage(Page<AdminRiskLogVO> page, @Param("query") AdminRiskPageQueryDTO query,
                                    @Param("ipPattern") String ipPattern, @Param("now") LocalDateTime now);

    @Select("""
            SELECT CAST(id AS CHAR)
            FROM risk_log
            WHERE create_time < #{cutoff}
            ORDER BY create_time, id
            LIMIT #{batchSize}
            FOR UPDATE
            """)
    List<String> lockArchiveBatch(@Param("cutoff") LocalDateTime cutoff, @Param("batchSize") int batchSize);

    @Insert("""
            <script>
            INSERT INTO risk_log_archive (id, user_id, device_id, ip, action, hit_rule, level,
                                          request_path, handle_result, deleted, create_time, update_time)
            SELECT id, user_id, device_id, ip, action, hit_rule, level,
                   request_path, handle_result, deleted, create_time, update_time
            FROM risk_log WHERE id IN
            <foreach item="id" collection="ids" open="(" separator="," close=")">CAST(#{id} AS UNSIGNED)</foreach>
            </script>
            """)
    int copyToArchive(@Param("ids") List<String> ids);

    @Delete("""
            <script>
            DELETE FROM risk_log WHERE id IN
            <foreach item="id" collection="ids" open="(" separator="," close=")">CAST(#{id} AS UNSIGNED)</foreach>
            </script>
            """)
    int removeArchived(@Param("ids") List<String> ids);
}
