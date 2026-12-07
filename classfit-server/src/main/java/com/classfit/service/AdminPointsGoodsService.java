package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.PointsDTO.CreateGoods;
import com.classfit.dto.PointsDTO.EditGoods;
import com.classfit.dto.PointsDTO.GoodsQuery;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.PointsMapper;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.vo.PointsVO.GoodsCreated;
import com.classfit.vo.PointsVO.PointsGoodsRow;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AdminPointsGoodsService {
    private final PointsMapper pages;
    private final JdbcTemplate jdbc;
    private final UserCouponService coupons;
    private final Clock clock;

    public PageResult<PointsGoodsRow> page(GoodsQuery request) {
        String keyword = request.getKeyword();
        String pattern = keyword == null || keyword.isBlank() ? null
                : "%" + keyword.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return PageUtil.toPageResult(pages.adminGoods(new Page<>(request.getPage(), request.getPageSize()),
                request.getStatus(), pattern));
    }

    @Transactional
    public GoodsCreated create(CreateGoods request) {
        long couponId = PointsService.parseId(request.couponId());
        LocalDateTime now = LocalDateTime.now(clock);
        checkTemplate(couponId, now);
        long id = IdWorker.getId();
        String name = request.name().strip();
        jdbc.update("""
                INSERT INTO points_goods (id, name, cost_points, coupon_id, stock, status, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, name, request.costPoints(), couponId, request.stock(),
                request.status() == null ? 0 : request.status(), now);
        audit(id, "POINTS_GOODS_CREATE", "POST", "新增积分商品 " + name, now);
        return new GoodsCreated(Long.toString(id), name, request.costPoints(), request.stock());
    }

    @Transactional
    public void edit(EditGoods request) {
        long id = PointsService.parseId(request.id());
        var rows = jdbc.query("""
                SELECT name, cost_points, coupon_id, stock, exchanged_num, status FROM points_goods
                WHERE id = ? AND deleted = 0 FOR UPDATE
                """, (rs, i) -> new Current(rs.getString(1), rs.getInt(2), rs.getObject(3, Long.class),
                        rs.getInt(4), rs.getInt(5), rs.getInt(6)), id);
        if (rows.isEmpty()) {
            throw new BusinessException(1003, "商品不存在");
        }
        Current current = rows.get(0);
        String name = request.name() == null ? current.name : request.name().strip();
        if (name.isEmpty()) {
            throw new BusinessException(1003, "商品名不能为空");
        }
        int stock = request.stock() == null ? current.stock : request.stock();
        if (stock < current.exchanged) {
            throw new BusinessException(1003, "库存不能小于已兑换数量 " + current.exchanged);
        }
        int status = request.status() == null ? current.status : request.status();
        Long couponId = request.couponId() == null ? current.couponId : Long.valueOf(PointsService.parseId(request.couponId()));
        LocalDateTime now = LocalDateTime.now(clock);
        int cost = request.costPoints() == null ? current.cost : request.costPoints();
        if (new Current(name, cost, couponId, stock, current.exchanged, status).equals(current)) {
            return;
        }
        if (request.couponId() != null || status == 1 && current.status == 0) {
            checkTemplate(couponId, now);
        }
        jdbc.update("UPDATE points_goods SET name = ?, cost_points = ?, coupon_id = ?, stock = ?, status = ? WHERE id = ?",
                name, cost, couponId, stock, status, id);
        audit(id, "POINTS_GOODS_UPDATE", "PUT", "编辑积分商品 " + name, now);
    }

    private void checkTemplate(Long id, LocalDateTime now) {
        if (id == null) {
            throw new BusinessException(1003, "关联优惠券不可用");
        }
        try {
            coupons.lockIssuableTemplate(id, now);
        } catch (BusinessException e) {
            throw new BusinessException(1003, "关联优惠券不可用");
        }
    }

    private void audit(long id, String action, String method, String detail, LocalDateTime now) {
        jdbc.update("""
                INSERT INTO operation_log (id, operator_id, operator_role, operator_name, action, target_type, target_id,
                                           detail, request_path, request_method, create_time)
                VALUES (?, ?, 2, 'admin', ?, 'points_goods', ?, ?, '/admin/points-goods', ?, ?)
                """, IdWorker.getId(), BaseContext.getUserId(), action, id, detail, method, now);
    }

    private record Current(String name, int cost, Long couponId, int stock, int exchanged, int status) {}
}
