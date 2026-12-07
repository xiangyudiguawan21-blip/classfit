package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.vo.PointsVO.ExchangeGoodsRow;
import com.classfit.vo.PointsVO.PointsGoodsRow;
import com.classfit.vo.PointsVO.PointsRecordRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface PointsMapper {
    @Select("""
            <script>
            SELECT CAST(id AS CHAR) AS id, type, change_points, balance, remark, create_time
            FROM points_record WHERE deleted = 0 AND user_id = #{userId}
            <if test="type != null">AND type = #{type}</if>
            <if test="start != null">AND create_time &gt;= #{start}</if>
            <if test="end != null">AND create_time &lt; #{end}</if>
            ORDER BY create_time DESC, id DESC
            </script>
            """)
    IPage<PointsRecordRow> records(Page<PointsRecordRow> page, @Param("userId") long userId, @Param("type") Integer type,
                                  @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Select("""
            <script>
            SELECT CAST(g.id AS CHAR) AS id, g.name, g.cost_points, CAST(g.coupon_id AS CHAR) AS coupon_id,
                   c.name AS coupon_name, g.stock, g.exchanged_num, g.status, g.create_time
            FROM points_goods g LEFT JOIN coupon c ON c.id = g.coupon_id AND c.deleted = 0
            WHERE g.deleted = 0
            <if test="status != null">AND g.status = #{status}</if>
            <if test="keyword != null">AND g.name LIKE #{keyword} ESCAPE '!'</if>
            ORDER BY g.create_time DESC, g.id DESC
            </script>
            """)
    IPage<PointsGoodsRow> adminGoods(Page<PointsGoodsRow> page, @Param("status") Integer status,
                                   @Param("keyword") String keyword);

    @Select("""
            SELECT CAST(g.id AS CHAR) AS id, g.name, g.cost_points, CAST(g.coupon_id AS CHAR) AS coupon_id,
                   c.name AS coupon_name, g.stock - g.exchanged_num AS stock, g.status,
                   CASE WHEN g.stock > g.exchanged_num AND #{points} >= g.cost_points AND c.status = 1
                         AND (c.start_time IS NULL OR c.start_time <= #{now})
                         AND (c.end_time IS NULL OR c.end_time > #{now})
                         AND (c.total_num = 0 OR c.issued_num < c.total_num)
                         AND (SELECT COUNT(*) FROM user_coupon u WHERE u.user_id = #{userId}
                              AND u.coupon_id = c.id AND u.deleted = 0) < c.per_user_limit
                        THEN 1 ELSE 0 END AS can_exchange
            FROM points_goods g LEFT JOIN coupon c ON c.id = g.coupon_id AND c.deleted = 0
            WHERE g.status = 1 AND g.deleted = 0
            ORDER BY g.cost_points, g.id
            """)
    IPage<ExchangeGoodsRow> goods(Page<ExchangeGoodsRow> page, @Param("points") int points,
                                 @Param("userId") long userId, @Param("now") LocalDateTime now);
}
