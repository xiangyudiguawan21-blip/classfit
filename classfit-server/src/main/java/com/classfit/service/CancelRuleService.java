package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.classfit.context.BaseContext;
import com.classfit.dto.CancelRuleUpdateDTO.Rule;
import com.classfit.entity.CancelRule;
import com.classfit.entity.OperationLog;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CancelRuleMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.vo.CancelRuleVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CancelRuleService {
    private final CancelRuleMapper rules;
    private final OperationLogMapper logs;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Transactional(readOnly = true)
    public CancelRuleVO.Listing list() {
        var entries = rules.selectList(Wrappers.<CancelRule>lambdaQuery()
                        .orderByDesc(CancelRule::getHoursBefore).orderByAsc(CancelRule::getId))
                .stream().map(this::toVO).toList();
        return new CancelRuleVO.Listing(entries, latestUpdate());
    }

    @Transactional
    public CancelRuleVO.Saved replace(List<Rule> requested) {
        Long operator = BaseContext.getUserId();
        if (operator == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        Set<Long> explicitIds = validate(requested);
        List<CancelRule> current;
        try {
            current = rules.selectList(Wrappers.<CancelRule>lambdaQuery()
                    .orderByAsc(CancelRule::getId).last("FOR UPDATE"));
        } catch (ConcurrencyFailureException ex) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }
        Map<Long, CancelRule> byId = current.stream().collect(Collectors.toMap(CancelRule::getId, Function.identity()));
        if (!byId.keySet().containsAll(explicitIds)) {
            throw new BusinessException(1003, "取消规则 ID 不存在，请刷新列表");
        }

        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        Set<Long> retained = new HashSet<>(explicitIds);
        boolean changed = false;
        int enabledCount = 0;
        for (Rule input : requested) {
            if (input.enabled()) {
                enabledCount++;
            }
            CancelRule existing = input.id() == null
                    ? current.stream().filter(rule -> !retained.contains(rule.getId()) && sameValues(rule, input))
                            .findFirst().orElse(null)
                    : byId.get(input.id());
            if (existing != null) {
                retained.add(existing.getId());
                if (sameValues(existing, input)) {
                    continue;
                }
            }

            CancelRule entity = new CancelRule();
            entity.setName(input.name().strip());
            entity.setHoursBefore(input.hoursBefore());
            entity.setFeeRatio(input.feeRatio());
            entity.setDeductCredits(input.deductCredits() ? 1 : 0);
            entity.setSort(input.sort());
            entity.setEnabled(input.enabled() ? 1 : 0);
            entity.setUpdateTime(now);
            if (existing == null) {
                entity.setCreateTime(now);
                rules.insert(entity);
            } else {
                entity.setId(existing.getId());
                rules.updateById(entity);
            }
            changed = true;
        }

        for (CancelRule existing : current) {
            if (!retained.contains(existing.getId())) {
                jdbc.update("UPDATE cancel_rule SET deleted = 1, update_time = ? WHERE id = ?",
                        now, existing.getId());
                changed = true;
            }
        }
        if (changed) {
            logs.insert(OperationLog.builder().operatorId(operator).operatorRole(2).operatorName("admin")
                    .action("CANCEL_RULE_UPDATE").targetType("cancel_rule")
                    .detail("保存 %d 档取消规则，其中启用 %d 档".formatted(requested.size(), enabledCount))
                    .requestMethod("PUT").requestPath("/admin/cancel-rule").createTime(now).build());
        }
        return new CancelRuleVO.Saved(requested.size(), enabledCount, changed ? now : latestUpdate());
    }

    private Set<Long> validate(List<Rule> requested) {
        Set<Long> ids = new HashSet<>();
        Set<Integer> thresholds = new HashSet<>();
        boolean hasFallback = false;
        for (Rule input : requested) {
            if (!thresholds.add(input.hoursBefore())) {
                throw new BusinessException(1003, "距开课小时数不能重复");
            }
            if (input.id() != null && !ids.add(input.id())) {
                throw new BusinessException(1003, "取消规则 ID 不能重复");
            }
            if (input.hoursBefore() == 0 && input.enabled()) {
                hasFallback = true;
            }
        }
        if (!hasFallback) {
            throw new BusinessException(1003, "必须保留一条启用的 hoursBefore=0 的规则");
        }
        return ids;
    }

    private boolean sameValues(CancelRule existing, Rule input) {
        return existing.getName().equals(input.name().strip())
                && existing.getHoursBefore().equals(input.hoursBefore())
                && existing.getFeeRatio().compareTo(input.feeRatio()) == 0
                && (existing.getDeductCredits() == 1) == input.deductCredits()
                && existing.getSort().equals(input.sort())
                && (existing.getEnabled() == 1) == input.enabled();
    }

    private LocalDateTime latestUpdate() {
        return jdbc.queryForObject("SELECT MAX(update_time) FROM cancel_rule",
                (rs, rowNum) -> rs.getObject(1, LocalDateTime.class));
    }

    private CancelRuleVO toVO(CancelRule rule) {
        return new CancelRuleVO(rule.getId(), rule.getName(), rule.getHoursBefore(), rule.getFeeRatio(),
                rule.getDeductCredits() == 1, rule.getSort(), rule.getEnabled() == 1);
    }
}
