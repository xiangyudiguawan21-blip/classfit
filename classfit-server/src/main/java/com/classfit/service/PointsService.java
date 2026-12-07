package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.PageQueryDTO;
import com.classfit.dto.PointsDTO.Records;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.PointsMapper;
import com.classfit.result.PageResult;
import com.classfit.utils.OrderNoGenerator;
import com.classfit.utils.PageUtil;
import com.classfit.vo.PointsVO.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.*;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PointsService {
    private static final int SIGN_REWARD = 5;
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);

    private final JdbcTemplate jdbc;
    private final PointsMapper pages;
    private final UserCouponService coupons;
    private final StringRedisTemplate redis;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Balance balance() {
        long userId = BaseContext.getUserId();
        LocalDateTime now = LocalDateTime.now(clock);
        Account account = account(userId, false);
        LocalDate today = now.toLocalDate();
        String revision = jdbc.queryForObject("""
                SELECT CONCAT(COUNT(*), ':', COALESCE(MAX(id), 0)) FROM points_record WHERE user_id = ? AND deleted = 0
                """, String.class, userId);
        String key = "points:summary:" + userId + ":" + today + ":" + revision;
        Summary summary = cached(key);
        if (summary == null) {
            int days = streak(userId, today);
            summary = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(GREATEST(change_points, 0)), 0),
                           COALESCE(SUM(-LEAST(change_points, 0)), 0),
                           COALESCE(MAX(sign_date = ?), 0)
                    FROM points_record WHERE user_id = ? AND deleted = 0
                    """, (rs, i) -> new Summary(rs.getInt(1), rs.getInt(2), rs.getBoolean(3), days),
                    today, userId);
            try {
                redis.opsForValue().set(key, summary.earned + ":" + summary.spent + ":" + summary.signed
                        + ":" + summary.days, Duration.ofSeconds(60));
            } catch (DataAccessException e) {
                log.debug("积分汇总缓存写入失败", e);
            }
        }
        return new Balance(account.points, summary.signed, summary.days, summary.earned, summary.spent, 0, now);
    }

    public PageResult<PointsRecordRow> records(Records request) {
        LocalDate start = request.getStartDate();
        LocalDate end = request.getEndDate();
        if (start != null && end != null && start.isAfter(end)) {
            throw new BusinessException(1003, "截止日期不得早于起始日期");
        }
        return PageUtil.toPageResult(pages.records(new Page<>(request.getPage(), request.getPageSize()),
                BaseContext.getUserId(), request.getType(), start == null ? null : start.atStartOfDay(),
                end == null ? null : end.plusDays(1).atStartOfDay()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Signed signIn() {
        long userId = BaseContext.getUserId();
        Account account = account(userId, true);
        LocalDateTime now = LocalDateTime.now(clock);
        if (account.freezeUntil != null && account.freezeUntil.isAfter(now)) {
            throw new BusinessException(1205, "账号因爽约被冻结");
        }
        LocalDate today = now.toLocalDate();
        int next = Math.addExact(account.points, SIGN_REWARD);
        try {
            saveRecord(userId, 2, SIGN_REWARD, next, "sign_in", null, today, "每日签到", now);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(1203, "今日已签到");
        }
        jdbc.update("UPDATE user SET points = points + ? WHERE id = ? AND points + ? >= 0",
                SIGN_REWARD, userId, SIGN_REWARD);
        return new Signed(true, next, SIGN_REWARD, streak(userId, today), SIGN_REWARD, today);
    }

    public PageResult<ExchangeGoodsRow> goods(PageQueryDTO request) {
        long userId = BaseContext.getUserId();
        return PageUtil.toPageResult(pages.goods(new Page<>(request.getPage(), request.getPageSize()),
                account(userId, false).points, userId, LocalDateTime.now(clock)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Exchanged exchange(String goodsId, String key) {
        long id = parseId(goodsId);
        long userId = BaseContext.getUserId();
        boolean hasKey = key != null && !key.isBlank();
        if (hasKey && (key.length() < 8 || key.length() > 64)) {
            throw new BusinessException(1003, "幂等键长度需在 8~64 位之间");
        }
        String marker = hasKey ? jdbc.queryForObject("SELECT CONCAT('idem:', SHA2(?, 256))", String.class, key) : "";
        lockGoods(id);
        Account account = account(userId, true);
        LocalDateTime now = LocalDateTime.now(clock);
        boolean duplicate = marker.isEmpty()
                ? Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM points_exchange WHERE user_id = ? AND goods_id = ? AND status = 1
                        AND deleted = 0 AND create_time >= ? AND create_time < ?)
                    """, Boolean.class, userId, id, now.toLocalDate().atStartOfDay(), now.toLocalDate().plusDays(1).atStartOfDay()))
                : Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM points_exchange WHERE user_id = ? AND remark = ? AND status = 1 AND deleted = 0)
                    """, Boolean.class, userId, marker));
        if (duplicate) {
            throw new BusinessException(1203, "请勿重复兑换");
        }
        var matches = jdbc.query("""
                SELECT coupon_id, cost_points, stock, exchanged_num, status FROM points_goods
                WHERE id = ? AND deleted = 0 FOR UPDATE
                """, (rs, i) -> new Goods(rs.getObject(1, Long.class), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)), id);
        if (matches.isEmpty() || matches.get(0).status != 1) {
            throw new BusinessException(1003, "商品已下架");
        }
        Goods goods = matches.get(0);
        if (goods.stock <= goods.exchanged) {
            throw new BusinessException(1406, "商品已兑完");
        }
        if (account.points < goods.cost) {
            throw new BusinessException(1402, "积分不足，还差 " + (goods.cost - account.points) + " 分");
        }
        if (goods.couponId == null) {
            throw new BusinessException(1401, "关联优惠券不可用");
        }
        var template = coupons.lockIssuableTemplate(goods.couponId, now);
        if (jdbc.update("UPDATE user SET points = points - ? WHERE id = ? AND points >= ?",
                goods.cost, userId, goods.cost) != 1) {
            throw new BusinessException(1402, "积分不足");
        }
        if (jdbc.update("""
                UPDATE points_goods SET exchanged_num = exchanged_num + 1
                WHERE id = ? AND status = 1 AND exchanged_num < stock AND deleted = 0
                """, id) != 1) {
            throw new BusinessException(1406, "商品已兑完");
        }
        var coupon = coupons.issue(template, userId, 2, now).coupon();
        long exchangeId = IdWorker.getId();
        jdbc.update("""
                INSERT INTO points_exchange (id, exchange_no, user_id, goods_id, cost_points, user_coupon_id, status, remark, create_time)
                VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?)
                """, exchangeId, OrderNoGenerator.generate("E"), userId, id, goods.cost, coupon.getId(), marker, now);
        int next = account.points - goods.cost;
        saveRecord(userId, 3, -goods.cost, next, "exchange", exchangeId, null, "兑换积分商品", now);
        return new Exchanged(Long.toString(exchangeId), goodsId, goods.cost, 1, next,
                coupon.getId().toString(), template.getName(), now);
    }

    private Account account(long userId, boolean lock) {
        var rows = jdbc.query("SELECT points, freeze_until, status FROM user WHERE id = ? AND deleted = 0"
                        + (lock ? " FOR UPDATE" : ""),
                (rs, i) -> new Account(rs.getInt(1), rs.getObject(2, LocalDateTime.class), rs.getInt(3)), userId);
        if (rows.isEmpty() || rows.get(0).status != 1) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return rows.get(0);
    }

    private int streak(long userId, LocalDate today) {
        var dates = jdbc.query("""
                SELECT sign_date FROM points_record WHERE user_id = ? AND sign_date <= ? AND deleted = 0
                ORDER BY sign_date DESC
                """, (rs, i) -> rs.getObject(1, LocalDate.class), userId, today);
        int days = 0;
        LocalDate expected = dates.isEmpty() || today.equals(dates.get(0)) ? today : today.minusDays(1);
        for (LocalDate date : dates) {
            if (!expected.equals(date)) {
                break;
            }
            days++;
            expected = expected.minusDays(1);
        }
        return days;
    }

    private Summary cached(String key) {
        try {
            String value = redis.opsForValue().get(key);
            if (value != null) {
                String[] fields = value.split(":");
                if (fields.length == 4) {
                    return new Summary(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]),
                            Boolean.parseBoolean(fields[2]), Integer.parseInt(fields[3]));
                }
            }
        } catch (DataAccessException | NumberFormatException e) {
            log.debug("积分汇总缓存读取失败", e);
        }
        return null;
    }

    private void saveRecord(long userId, int type, int change, int balance, String bizType, Long bizId,
                            LocalDate date, String remark, LocalDateTime now) {
        jdbc.update("""
                INSERT INTO points_record (id, user_id, type, change_points, balance, biz_type, biz_id, sign_date, remark, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, IdWorker.getId(), userId, type, change, balance, bizType, bizId, date, remark, now);
    }

    private void lockGoods(long id) {
        String key = "goods:lock:" + id;
        String owner = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, owner, Duration.ofSeconds(10)))) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                try {
                    redis.execute(RELEASE, List.of(key), owner);
                } catch (DataAccessException e) {
                    log.warn("积分商品锁释放失败 goodsId={}", id, e);
                }
            }
        });
    }

    static long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new BusinessException(1003, "ID 超出范围");
        }
    }

    private record Account(int points, LocalDateTime freezeUntil, int status) {}
    private record Summary(int earned, int spent, boolean signed, int days) {}
    private record Goods(Long couponId, int cost, int stock, int exchanged, int status) {}
}
