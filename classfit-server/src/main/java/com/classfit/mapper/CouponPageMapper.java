package com.classfit.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.vo.CouponVO.Owned;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface CouponPageMapper {
    String OWNED_COLUMNS = """
            SELECT u.id, u.coupon_id AS couponId, c.name, c.type, c.threshold_amount AS thresholdAmount,
                   c.discount_amount AS discountAmount, c.discount_ratio AS discountRatio,
                   CASE WHEN u.status = 0 AND u.expired_at &lt;= #{now} THEN 2 ELSE u.status END AS status,
                   u.received_at AS validFrom, u.expired_at AS expiredAt, u.used_booking_id AS usedBookingId,
                   u.received_at AS receivedAt
            FROM user_coupon u JOIN coupon c ON c.id = u.coupon_id AND c.deleted = 0
            WHERE u.user_id = #{userId} AND u.deleted = 0
            """;

    @Select("<script>" + OWNED_COLUMNS + """
            <if test="type != null">AND c.type = #{type}</if>
            <if test="status != null">
                AND (CASE WHEN u.status = 0 AND u.expired_at &lt;= #{now} THEN 2 ELSE u.status END) = #{status}
            </if>
            ORDER BY status ASC, u.expired_at ASC, u.id ASC
            </script>
            """)
    IPage<Owned> mine(Page<Owned> page, @Param("userId") Long userId, @Param("type") Integer type,
                      @Param("status") Integer status, @Param("now") LocalDateTime now);

    @Select("<script>" + OWNED_COLUMNS + """
            AND u.status IN (0, 2)
            ORDER BY status ASC, u.expired_at ASC, u.id ASC
            </script>
            """)
    List<Owned> candidates(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
