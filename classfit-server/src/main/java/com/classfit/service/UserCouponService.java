package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.CouponQueryDTO.ListQuery;
import com.classfit.dto.CouponQueryDTO.MyQuery;
import com.classfit.dto.CouponUseQueryDTO;
import com.classfit.entity.Coupon;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.MembershipCard;
import com.classfit.entity.UserCoupon;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CouponMapper;
import com.classfit.mapper.CouponPageMapper;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.MembershipCardMapper;
import com.classfit.mapper.UserCouponMapper;
import com.classfit.mapper.UserMapper;
import com.classfit.result.PageResult;
import com.classfit.support.CouponPricing;
import com.classfit.support.CouponStock;
import com.classfit.utils.PageUtil;
import com.classfit.vo.CouponVO.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserCouponService {
    private final CouponMapper coupons;
    private final UserCouponMapper userCoupons;
    private final UserMapper users;
    private final CouponPageMapper pages;
    private final CourseScheduleMapper schedules;
    private final MembershipCardMapper cards;
    private final CouponStock stock;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public PageResult<Available> list(ListQuery dto) {
        Long userId = currentUserId();
        LocalDateTime now = LocalDateTime.now(clock);
        var page = coupons.selectPage(new Page<>(dto.getPage(), dto.getPageSize()), Wrappers.<Coupon>lambdaQuery()
                .eq(dto.getType() != null, Coupon::getType, dto.getType()).eq(Coupon::getStatus, 1)
                .and(q -> q.isNull(Coupon::getStartTime).or().le(Coupon::getStartTime, now))
                .and(q -> q.isNull(Coupon::getEndTime).or().gt(Coupon::getEndTime, now))
                .orderByDesc(Coupon::getCreateTime, Coupon::getId));

        var ids = page.getRecords().stream().map(Coupon::getId).toList();
        Map<Long, Long> counts = ids.isEmpty() ? Map.of() : userCoupons.selectList(Wrappers.<UserCoupon>lambdaQuery()
                        .select(UserCoupon::getCouponId).eq(UserCoupon::getUserId, userId)
                        .in(UserCoupon::getCouponId, ids))
                .stream().collect(Collectors.groupingBy(UserCoupon::getCouponId, Collectors.counting()));
        return PageUtil.toPageResult(page, coupon -> {
            int remaining = stock.remaining(coupon);
            int count = counts.getOrDefault(coupon.getId(), 0L).intValue();
            return new Available(coupon.getId(), coupon.getName(), coupon.getType(), coupon.getThresholdAmount(),
                    coupon.getDiscountAmount(), coupon.getType() == 2 ? coupon.getDiscountRatio() : null,
                    coupon.getValidDays(), coupon.getPerUserLimit(), remaining, count,
                    remaining != 0 && count < coupon.getPerUserLimit(), coupon.getEndTime());
        });
    }

    @Transactional
    public Received receive(Long couponId) {
        Long userId = currentUserId();
        var user = users.selectById(userId);
        if (user == null || Integer.valueOf(0).equals(user.getStatus())) {
            throw new BusinessException(1004, "账号已被禁用");
        }
        if (user.getFreezeUntil() != null && user.getFreezeUntil().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessException(1205, "账号因爽约被冻结");
        }
        stock.limitRequests(userId);
        stock.lockClaim(userId, couponId);
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        Coupon template = lockIssuableTemplate(couponId, now);
        Issued issued = issue(template, userId, 1, now);
        UserCoupon row = issued.coupon();
        return new Received(row.getId(), couponId, template.getName(), template.getType(), template.getThresholdAmount(),
                template.getDiscountAmount(), template.getValidDays(), row.getExpiredAt(), now, issued.remaining());
    }

    Coupon lockIssuableTemplate(long couponId, LocalDateTime now) {
        Coupon template = coupons.selectOne(Wrappers.<Coupon>lambdaQuery()
                .eq(Coupon::getId, couponId).last("FOR UPDATE"));
        if (template == null || template.getStatus() != 1
                || template.getStartTime() != null && template.getStartTime().isAfter(now)
                || template.getEndTime() != null && !template.getEndTime().isAfter(now)) {
            throw new BusinessException(1401, "该券已停止发放");
        }
        return template;
    }

    record Issued(UserCoupon coupon, int remaining) {}

    Issued issue(Coupon template, long userId, int source, LocalDateTime now) {
        long couponId = template.getId();
        long count = userCoupons.selectCount(Wrappers.<UserCoupon>lambdaQuery()
                .eq(UserCoupon::getCouponId, couponId).eq(UserCoupon::getUserId, userId));
        if (count >= template.getPerUserLimit()) {
            throw new BusinessException(1401, "每人限领 " + template.getPerUserLimit() + " 张，您已领满");
        }
        int remaining = stock.take(template);
        int updated = jdbc.update("""
                UPDATE coupon SET issued_num = issued_num + 1
                WHERE id = ? AND deleted = 0 AND status = 1 AND (total_num = 0 OR issued_num < total_num)
                """, couponId);
        if (updated != 1) {
            throw new BusinessException(1401, "该券已领完");
        }

        UserCoupon row = new UserCoupon();
        row.setUserId(userId);
        row.setCouponId(couponId);
        row.setStatus(0);
        row.setSource(source);
        row.setReceivedAt(now);
        // 历史模板允许 valid_days=0 且无截止时间，按数据库可表示的上限保留其无限期语义。
        row.setExpiredAt(template.getValidDays() > 0 ? now.plusDays(template.getValidDays())
                : template.getEndTime() == null ? LocalDateTime.of(9999, 12, 31, 23, 59, 59) : template.getEndTime());
        userCoupons.insert(row);
        return new Issued(row, remaining);
    }

    public PageResult<Owned> mine(MyQuery dto) {
        return PageUtil.toPageResult(pages.mine(new Page<>(dto.getPage(), dto.getPageSize()), currentUserId(),
                dto.getType(), dto.getStatus(), LocalDateTime.now(clock)));
    }

    public Usable usable(CouponUseQueryDTO dto) {
        Long userId = currentUserId();
        CourseSchedule schedule = schedules.selectById(dto.getScheduleId());
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        BigDecimal amount = dto.getAmount() == null ? schedule.getPrice() : dto.getAmount();
        MembershipCard card = dto.getCardId() == null ? null : cards.selectById(dto.getCardId());
        if (dto.getCardId() != null && (card == null || !userId.equals(card.getUserId()))) {
            throw new BusinessException(1003, "会员卡不存在或不可用");
        }

        var valid = new ArrayList<Discount>();
        var invalid = new ArrayList<Unavailable>();
        for (Owned coupon : pages.candidates(userId, LocalDateTime.now(clock))) {
            if (coupon.getStatus() == 2) {
                invalid.add(new Unavailable(coupon.getId(), coupon.getName(), "优惠券已过期", 1401));
                continue;
            }

            boolean cardOnly = coupon.getType() == 3;
            if (cardOnly && (card == null || card.getType() != 1)) {
                invalid.add(new Unavailable(coupon.getId(), coupon.getName(), "仅适用于购买次卡", 1401));
                continue;
            }
            BigDecimal basis = cardOnly && dto.getAmount() == null ? card.getPrice() : amount;
            try {
                BigDecimal discount = CouponPricing.discount(coupon.getType(), coupon.getThresholdAmount(),
                        coupon.getDiscountAmount(), coupon.getDiscountRatio(), basis);
                valid.add(new Discount(coupon.getId(), coupon.getName(), coupon.getType(), discount, basis.subtract(discount)));
            } catch (BusinessException ex) {
                invalid.add(new Unavailable(coupon.getId(), coupon.getName(), ex.getMessage(), 1401));
            }
        }
        return new Usable(schedule.getId(), amount,
                valid.stream().sorted(Comparator.comparing(Discount::discountAmount).reversed()).limit(10).toList(),
                invalid);
    }

    private Long currentUserId() {
        Long id = BaseContext.getUserId();
        if (id == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return id;
    }
}
