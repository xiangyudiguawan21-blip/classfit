package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.AdminMemberPageQueryDTO;
import com.classfit.vo.AdminMemberVO.Row;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AdminMemberMapper {
    @Select("""
            <script>
            SELECT u.id, u.nickname, u.avatar_url AS avatarUrl, u.role, u.status, u.points,
                   u.credit_score AS creditScore, u.freeze_until AS freezeUntil, u.create_time AS createTime,
                   CASE WHEN CHAR_LENGTH(u.phone) = 11 THEN CONCAT(LEFT(u.phone, 3), '****', RIGHT(u.phone, 4))
                        WHEN u.phone IS NOT NULL AND u.phone != '' THEN '****' ELSE u.phone END AS phone,
                   (SELECT COUNT(*) FROM booking b WHERE b.user_id = u.id AND b.deleted = 0) AS bookingCount,
                   (SELECT COUNT(*) FROM booking b WHERE b.user_id = u.id AND b.deleted = 0 AND b.status = 4) AS noShowCount
            FROM user u WHERE u.deleted = 0
            <choose>
                <when test="dto.role != null">AND u.role = #{dto.role}</when>
                <otherwise>AND u.role IN (0, 1)</otherwise>
            </choose>
            <if test="dto.status != null">AND u.status = #{dto.status}</if>
            <if test="dto.keyword != null and !dto.keyword.isBlank()">
                AND (u.phone LIKE CONCAT('%', #{dto.keyword}, '%') OR u.nickname LIKE CONCAT('%', #{dto.keyword}, '%'))
            </if>
            ORDER BY u.create_time DESC, u.id DESC
            </script>
            """)
    IPage<Row> selectPage(Page<Row> page, @Param("dto") AdminMemberPageQueryDTO dto);
}
