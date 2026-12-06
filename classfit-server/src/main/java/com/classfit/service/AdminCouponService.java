package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.CouponCreateDTO;
import com.classfit.dto.CouponQueryDTO.AdminQuery;
import com.classfit.dto.CouponStatusDTO;
import com.classfit.entity.Coupon;
import com.classfit.entity.OperationLog;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CouponMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.result.PageResult;
import com.classfit.support.CouponStock;
import com.classfit.utils.PageUtil;
import com.classfit.vo.CouponVO.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AdminCouponService {
    private final CouponMapper coupons;
    private final OperationLogMapper logs;
    private final CouponStock stock;
    private final Clock clock;

    public PageResult<AdminItem> page(AdminQuery dto) {
        var result = coupons.selectPage(new Page<>(dto.getPage(), dto.getPageSize()), Wrappers.<Coupon>lambdaQuery()
                .eq(dto.getType() != null, Coupon::getType, dto.getType())
                .eq(dto.getStatus() != null, Coupon::getStatus, dto.getStatus())
                .like(dto.getKeyword() != null && !dto.getKeyword().isBlank(), Coupon::getName, dto.getKeyword())
                .orderByDesc(Coupon::getCreateTime, Coupon::getId));
        return PageUtil.toPageResult(result, coupon -> new AdminItem(coupon.getId(), coupon.getName(), coupon.getType(),
                coupon.getThresholdAmount(), coupon.getDiscountAmount(), coupon.getType() == 2 ? coupon.getDiscountRatio() : null,
                coupon.getTotalNum(), coupon.getIssuedNum(), coupon.getUsedNum(), coupon.getPerUserLimit(),
                coupon.getValidDays(), stock.remaining(coupon), coupon.getStatus(), coupon.getVersion(), coupon.getCreateTime()));
    }

    @Transactional
    public Created create(CouponCreateDTO dto) {
        validateAmounts(dto);
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        if (dto.receiveEndTime() != null && !dto.receiveEndTime().isAfter(now)) {
            throw new BusinessException(1003, "领取截止时间必须晚于当前时间");
        }
        String name = dto.name().strip();
        Coupon coupon = new Coupon();
        coupon.setName(name);
        coupon.setType(dto.type());
        coupon.setThresholdAmount(Objects.requireNonNullElse(dto.thresholdAmount(), BigDecimal.ZERO));
        coupon.setDiscountAmount(dto.type() == 2 ? BigDecimal.ZERO : dto.discountAmount());
        coupon.setDiscountRatio(dto.type() == 2 ? dto.discountRatio() : BigDecimal.ONE);
        coupon.setTotalNum(dto.totalNum());
        coupon.setIssuedNum(0);
        coupon.setUsedNum(0);
        coupon.setPerUserLimit(Objects.requireNonNullElse(dto.perUserLimit(), 1));
        coupon.setValidDays(dto.validDays());
        coupon.setStartTime(now);
        coupon.setEndTime(dto.receiveEndTime());
        coupon.setStatus(Objects.requireNonNullElse(dto.status(), 1));
        coupon.setVersion(0);
        coupon.setCreateTime(now);
        coupon.setUpdateTime(now);

        try {
            if (coupons.selectOne(Wrappers.<Coupon>lambdaQuery().eq(Coupon::getName, name)
                    .last("LIMIT 1 FOR UPDATE")) != null) {
                throw new BusinessException(1003, "券名称已存在");
            }
            coupons.insert(coupon);
        } catch (ConcurrencyFailureException ex) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }
        log(coupon.getId(), "COUPON_CREATE", name, "POST", "/admin/coupon", now);
        return new Created(coupon.getId(), name, stock.initialize(coupon));
    }

    @Transactional
    public StatusChanged changeStatus(CouponStatusDTO dto) {
        Coupon coupon = coupons.selectOne(Wrappers.<Coupon>lambdaQuery().eq(Coupon::getId, dto.id()).last("FOR UPDATE"));
        if (coupon == null) {
            throw new BusinessException(1003, "优惠券不存在");
        }
        if (!dto.version().equals(coupon.getVersion())) {
            throw new BusinessException(1208, "优惠券已被修改，请刷新后重试");
        }
        if (dto.status().equals(coupon.getStatus())) {
            return new StatusChanged(dto.id(), dto.status(), dto.version(), 0);
        }

        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        if (dto.status() == 1 && coupon.getEndTime() != null && !coupon.getEndTime().isAfter(now)) {
            throw new BusinessException(1003, "优惠券已超过领取截止时间");
        }
        Coupon change = new Coupon();
        change.setId(dto.id());
        change.setVersion(dto.version());
        change.setStatus(dto.status());
        change.setUpdateTime(now);
        if (coupons.updateById(change) != 1) {
            throw new BusinessException(1208, "优惠券已被修改，请刷新后重试");
        }
        log(coupon.getId(), "COUPON_STATUS",
                "发放状态 " + coupon.getStatus() + " → " + dto.status() + " " + Objects.requireNonNullElse(dto.reason(), ""),
                "PUT", "/admin/coupon/status", now);
        int revoked = stock.changeDistribution(coupon, dto.status() == 1);
        return new StatusChanged(dto.id(), dto.status(), dto.version() + 1, revoked);
    }

    private void validateAmounts(CouponCreateDTO dto) {
        if (dto.type() == 1 && (dto.thresholdAmount() == null || dto.discountAmount() == null)) {
            throw new BusinessException(1003, "满减券需填写门槛金额与立减金额");
        }
        if (dto.type() == 2 && (dto.thresholdAmount() == null || dto.discountRatio() == null)) {
            throw new BusinessException(1003, "折扣券需填写门槛金额与折扣比例");
        }
        if (dto.type() == 3 && dto.discountAmount() == null) {
            throw new BusinessException(1003, "次卡立减券需填写立减金额");
        }
    }

    private void log(Long id, String action, String detail, String method, String path, LocalDateTime now) {
        logs.insert(OperationLog.builder().operatorId(BaseContext.getUserId()).operatorRole(2).operatorName("admin")
                .action(action).targetType("coupon").targetId(id).detail(detail).requestPath(path).requestMethod(method)
                .createTime(now).build());
    }
}
