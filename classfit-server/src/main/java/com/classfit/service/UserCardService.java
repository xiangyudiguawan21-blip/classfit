package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.config.CardPriceProperties;
import com.classfit.context.BaseContext;
import com.classfit.dto.CardDeductionsQueryDTO;
import com.classfit.dto.CardListQueryDTO;
import com.classfit.dto.CardPurchaseDTO;
import com.classfit.entity.DeductionRecord;
import com.classfit.entity.MembershipCard;
import com.classfit.entity.PaymentOrder;
import com.classfit.entity.User;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.DeductionRecordMapper;
import com.classfit.mapper.MembershipCardMapper;
import com.classfit.mapper.PaymentOrderMapper;
import com.classfit.mapper.UserMapper;
import com.classfit.result.PageResult;
import com.classfit.support.CardPaymentWindow;
import com.classfit.utils.OrderNoGenerator;
import com.classfit.utils.PageUtil;
import com.classfit.vo.CardVO.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
public class UserCardService {
    private final MembershipCardMapper cards;
    private final DeductionRecordMapper deductions;
    private final PaymentOrderMapper payments;
    private final UserMapper users;
    private final CardPriceProperties prices;
    private final Clock clock;

    public PageResult<Summary> list(CardListQueryDTO dto) {
        Long userId = currentUserId();
        LocalDateTime now = LocalDateTime.now(clock);
        var query = Wrappers.<MembershipCard>lambdaQuery().eq(MembershipCard::getUserId, userId)
                .orderByDesc(MembershipCard::getCreateTime, MembershipCard::getId);
        List<Integer> statuses = filters(dto.getStatus(), 0, 4, "会员卡状态");
        if (!statuses.isEmpty()) {
            String parameters = IntStream.rangeClosed(1, statuses.size())
                    .mapToObj(index -> "{" + index + "}").collect(Collectors.joining(", "));
            Object[] values = new Object[statuses.size() + 1];
            values[0] = now;
            for (int i = 0; i < statuses.size(); i++) {
                values[i + 1] = statuses.get(i);
            }
            query.apply("""
                    CASE WHEN status IN (1, 2) AND valid_until <= {0} THEN 3
                         WHEN status = 1 AND type = 1 AND used_credits >= total_credits THEN 2
                         ELSE status END IN (
                    """ + parameters + ")", values);
        }
        var result = cards.selectPage(new Page<>(dto.getPage(), dto.getPageSize()), query);
        Map<Long, PaymentOrder> pending = pendingPayments(userId, result.getRecords(), now);
        return PageUtil.toPageResult(result, card -> {
            PaymentOrder payment = pending.get(card.getId());
            return new Summary(card.getId(), card.getName(), card.getType(), card.getTotalCredits(),
                    card.getUsedCredits(), remaining(card), card.getPrice(), card.getValidFrom(),
                    card.getValidUntil(), effectiveStatus(card, now), card.getVersion(), card.getCreateTime(),
                    payment == null ? null : payment.getOrderNo(), paymentDeadline(payment));
        });
    }

    public Detail detail(Long cardId) {
        Long userId = currentUserId();
        MembershipCard card = ownedCard(cardId, userId);
        var recent = deductions.selectList(Wrappers.<DeductionRecord>lambdaQuery()
                        .eq(DeductionRecord::getUserId, userId).eq(DeductionRecord::getCardId, cardId)
                        .orderByDesc(DeductionRecord::getCreateTime, DeductionRecord::getId).last("LIMIT 5"))
                .stream().map(row -> new RecentDeduction(row.getId(), row.getType(), signedCredits(row),
                        row.getBookingId(), row.getRemark(), row.getCreateTime())).toList();
        LocalDateTime now = LocalDateTime.now(clock);
        PaymentOrder payment = pendingPayments(userId, List.of(card), now).get(cardId);
        return new Detail(card.getId(), card.getName(), card.getType(), card.getTotalCredits(), card.getUsedCredits(),
                remaining(card), card.getPrice(), card.getValidFrom(), card.getValidUntil(),
                effectiveStatus(card, now), card.getVersion(), card.getCreateTime(), recent,
                payment == null ? null : payment.getOrderNo(), paymentDeadline(payment));
    }

    @Transactional
    public Purchase purchase(CardPurchaseDTO dto) {
        Long userId = currentUserId();
        User user = users.selectById(userId);
        if (user == null || user.getPhone() == null || user.getPhone().isBlank()) {
            throw new BusinessException(1003, "请先绑定手机号再购买会员卡");
        }
        int credits = dto.type() == 1 ? Objects.requireNonNullElse(dto.credits(), 10) : 0;
        BigDecimal price;
        String standardName;
        if (dto.type() == 1) {
            price = switch (credits) {
                case 10 -> prices.getTenCredits();
                case 20 -> prices.getTwentyCredits();
                case 50 -> prices.getFiftyCredits();
                default -> throw new BusinessException(1003, "次卡次数仅支持 10/20/50");
            };
            standardName = credits + " 次团课卡";
        } else {
            price = dto.type() == 2 ? prices.getMonthly() : prices.getYearly();
            standardName = dto.type() == 2 ? "团课月卡" : "团课年卡";
        }

        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        MembershipCard card = new MembershipCard();
        card.setCardNo(OrderNoGenerator.generate("C"));
        card.setUserId(userId);
        card.setName(dto.name() == null || dto.name().isBlank() ? standardName : dto.name().strip());
        card.setType(dto.type());
        card.setTotalCredits(credits);
        card.setUsedCredits(0);
        card.setPrice(price);
        card.setStatus(0);
        card.setVersion(0);
        card.setCreateTime(now);
        card.setUpdateTime(now);
        cards.insert(card);

        PaymentOrder payment = new PaymentOrder();
        payment.setOrderNo(OrderNoGenerator.generate("P"));
        payment.setUserId(userId);
        payment.setBizType(1);
        payment.setBizId(card.getId());
        payment.setAmount(price);
        payment.setChannel(1);
        payment.setStatus(0);
        payment.setCreateTime(now);
        payment.setUpdateTime(now);
        payments.insert(payment);

        return new Purchase(card.getId(), card.getCardNo(), 0, dto.type(), card.getName(), credits,
                price, payment.getOrderNo(), price, true, CardPaymentWindow.expiresAt(now));
    }

    public PageResult<Deduction> deductions(CardDeductionsQueryDTO dto) {
        Long userId = currentUserId();
        Long cardId = dto.getCardId();
        if (cardId != null) {
            ownedCard(cardId, userId);
        }
        var start = dto.getStartDate();
        var end = dto.getEndDate();
        if (start != null && end != null && start.isAfter(end)) {
            throw new BusinessException(1003, "起始日期不能晚于截止日期");
        }
        List<Integer> types = filters(dto.getType(), 1, 6, "扣次流水类型");
        var query = Wrappers.<DeductionRecord>lambdaQuery()
                .eq(DeductionRecord::getUserId, userId).eq(cardId != null, DeductionRecord::getCardId, cardId)
                .in(!types.isEmpty(), DeductionRecord::getType, types)
                .ge(start != null, DeductionRecord::getCreateTime, start == null ? null : start.atStartOfDay())
                .lt(end != null, DeductionRecord::getCreateTime, end == null ? null : end.plusDays(1).atStartOfDay())
                .orderByDesc(DeductionRecord::getCreateTime, DeductionRecord::getId);
        var result = deductions.selectPage(new Page<>(dto.getPage(), dto.getPageSize()), query);
        return PageUtil.toPageResult(result, row -> new Deduction(row.getId(), row.getCardId(), row.getBookingId(),
                row.getType(), signedCredits(row), row.getAmount(), row.getBalanceCredits(), row.getRemark(),
                row.getCreateTime()));
    }

    private Map<Long, PaymentOrder> pendingPayments(Long userId, List<MembershipCard> page, LocalDateTime now) {
        var ids = page.stream().filter(card -> card.getStatus() == 0).map(MembershipCard::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        var rows = payments.selectList(Wrappers.<PaymentOrder>lambdaQuery()
                .eq(PaymentOrder::getUserId, userId).eq(PaymentOrder::getBizType, 1)
                .eq(PaymentOrder::getStatus, 0).in(PaymentOrder::getBizId, ids)
                .gt(PaymentOrder::getCreateTime, CardPaymentWindow.cutoff(now))
                .orderByDesc(PaymentOrder::getCreateTime, PaymentOrder::getId));
        Map<Long, PaymentOrder> pending = new LinkedHashMap<>();
        for (PaymentOrder payment : rows) {
            pending.putIfAbsent(payment.getBizId(), payment);
        }
        return pending;
    }

    private static LocalDateTime paymentDeadline(PaymentOrder payment) {
        return payment == null ? null : CardPaymentWindow.expiresAt(payment.getCreateTime());
    }

    private MembershipCard ownedCard(Long id, Long userId) {
        MembershipCard card = cards.selectById(id);
        if (card == null) {
            throw new BusinessException(1003, "卡不存在");
        }
        if (!userId.equals(card.getUserId())) {
            throw new BusinessException(1002, "无权查看该会员卡");
        }
        return card;
    }

    private Integer remaining(MembershipCard card) {
        return card.getTotalCredits() == 0 ? null : card.getTotalCredits() - card.getUsedCredits();
    }

    private int effectiveStatus(MembershipCard card, LocalDateTime now) {
        int status = card.getStatus();
        if ((status == 1 || status == 2) && card.getValidUntil() != null && !card.getValidUntil().isAfter(now)) {
            return 3;
        }
        if (status == 1 && card.getType() == 1 && card.getUsedCredits() >= card.getTotalCredits()) {
            return 2;
        }
        return status;
    }

    private int signedCredits(DeductionRecord row) {
        return row.getType() == 1 ? -Math.abs(row.getCredits()) : row.getCredits();
    }

    private List<Integer> filters(String raw, int min, int max, String field) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            List<Integer> values = Arrays.stream(raw.split(",", -1))
                    .map(String::strip).map(Integer::valueOf).distinct().toList();
            if (values.stream().allMatch(value -> value >= min && value <= max)) {
                return values;
            }
        } catch (NumberFormatException ex) {
            // 使用统一的参数错误提示。
        }
        throw new BusinessException(1003, field + "仅支持 " + min + " 到 " + max);
    }

    private Long currentUserId() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return userId;
    }
}
