package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.classfit.entity.PaymentOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PaymentOrderMapper extends BaseMapper<PaymentOrder> {
    @Select("""
            <script>
            SELECT p.* FROM payment_order p
            WHERE p.deleted = 0 AND p.id = COALESCE(
                (SELECT m.payment_order_id FROM group_buy_member m
                    WHERE m.booking_id = #{bookingId} AND m.deleted = 0 LIMIT 1),
                (SELECT r.id FROM payment_order r
                    WHERE r.biz_type = 2 AND r.biz_id = #{bookingId} AND r.deleted = 0 ORDER BY r.id DESC LIMIT 1))
            <if test="lock">FOR UPDATE</if>
            </script>
            """)
    PaymentOrder findForBooking(@Param("bookingId") long bookingId, @Param("lock") boolean lock);
}
