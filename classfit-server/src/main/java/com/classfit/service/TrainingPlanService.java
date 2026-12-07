package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.PlanDTO;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.PlanQueryMapper;
import com.classfit.mapper.PlanStore;
import com.classfit.mapper.PlanStore.Item;
import com.classfit.mapper.PlanStore.Plan;
import com.classfit.result.PageResult;
import com.classfit.support.PlanDrafts;
import com.classfit.utils.PageUtil;
import com.classfit.vo.PlanVO.*;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TrainingPlanService {
    private static final Set<String> GOALS = Set.of("减脂","增肌","塑形","体能");
    private static final Map<Integer, String> TYPES = Map.of(1,"瑜伽",2,"搏击",3,"舞蹈",4,"力量",5,"单车",6,"普拉提",7,"其他");
    private final PlanStore store;
    private final PlanQueryMapper queries;
    private final PlanDrafts drafts;
    private final JdbcTemplate jdbc;
    private final Validator validator;
    private final Clock clock;

    public PageResult<PlanListRow> page(PlanDTO.Query request) {
        return PageUtil.toPageResult(queries.page(new Page<>(request.getPage(), request.getPageSize()),
                BaseContext.getUserId(), request.getStatus()));
    }

    @Transactional(readOnly = true)
    public PlanDetail detail(long id) {
        Plan plan = owned(store, id, BaseContext.getUserId(), false);
        var items = store.items(id);
        var details = items.stream().map(item -> new PlanItemDetail(Long.toString(item.id()), item.dayIndex(),
                item.courseType() == null ? null : TYPES.get(item.courseType()), item.courseType(), item.intensity(),
                item.note(), item.status(), item.bookingId() == null ? null : id(item.scheduleId()),
                id(item.bookingId()), item.bookingId() == null ? null : item.startTime(), item.bookingStatus())).toList();
        return new PlanDetail(Long.toString(id), plan.name(), plan.goal(), plan.weeks(), status(plan, items),
                plan.source(), plan.createTime(), (int) items.stream().filter(item -> item.status() == 2).count(), details);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CreatedPlan create(PlanDTO.Create input, String header) {
        String draftId = input.draftId();
        String key = key(header, draftId != null);
        long userId = BaseContext.getUserId();
        var user = jdbc.queryForList("SELECT id FROM user WHERE id = ? AND status = 1 AND deleted = 0 FOR UPDATE",
                Long.class, userId);
        if (user.isEmpty()) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        var cached = drafts.cachedResult(userId, key);
        if (cached != null) {
            return cached;
        }
        String draftMark = mark("draft", draftId);
        String keyMark = mark("key", key);
        if (store.duplicateSubmission(userId, draftMark, keyMark) != null) {
            throw new BusinessException(1203, "该训练计划已创建，请勿重复提交");
        }
        PlanDrafts.Draft draft = draftId == null ? null : drafts.require(userId, draftId);
        String requestedName = input.name() == null || input.name().isBlank() ? null : input.name().strip();
        String name = draft == null || requestedName != null ? requestedName : draft.name();
        String goal = draft == null ? input.goal() : draft.goal();
        Integer requestedWeeks = draft == null ? input.weeks() : draft.weeks();
        int weeks = requestedWeeks == null ? 1 : requestedWeeks;
        List<PlanDTO.Item> items = draft == null ? input.items() : draft.items();
        if (name == null || name.isBlank() || name.length() > 100 || goal == null || !GOALS.contains(goal.strip())
                || weeks < 1 || weeks > 12) {
            throw new BusinessException(1003, "请检查计划名称、目标和周期");
        }
        if (items == null || items.isEmpty() || items.size() > 28) {
            throw new BusinessException(1003, "计划明细需在 1~28 条之间");
        }
        if (store.openNames(userId, name.strip()).stream().anyMatch(existing ->
                status(store.plan(existing, false), store.items(existing)) < 2)) {
            throw new BusinessException(1203, "已存在同名进行中计划");
        }
        String session = draft == null || draft.sessionId() == null ? "" : draft.sessionId();
        if (session.length() > 64) {
            throw new BusinessException(1003, "训练计划草稿内容无效，请重新生成");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        long id = IdWorker.getId();
        int source = draft == null ? 2 : 1;
        int initial = draft == null ? 0 : 1;
        store.insert(new Plan(id, userId, name.strip(), goal.strip(), weeks, initial, source, null,
                draftMark + keyMark, session, now));
        for (var item : items) {
            if (item == null || !validator.validate(item).isEmpty()) {
                throw new BusinessException(1003, "训练计划明细格式不正确");
            }
            int type = TYPES.entrySet().stream().filter(entry -> entry.getValue().equals(item.courseType().strip()))
                    .map(Map.Entry::getKey).findFirst().orElseThrow(() -> new BusinessException(1003, "课程类型不合法"));
            store.insertItem(id, item, type);
        }
        var result = new CreatedPlan(Long.toString(id), draftId, initial, source, items.size(), now);
        drafts.consumeAfterCommit(userId, draftId, key, result);
        return result;
    }

    static Plan owned(PlanStore store, long id, long userId, boolean lock) {
        Plan plan = store.plan(id, lock);
        if (plan == null) {
            throw new BusinessException(1003, "训练计划不存在");
        }
        if (plan.userId() != userId) {
            throw new BusinessException(1002, "无权操作该训练计划");
        }
        return plan;
    }

    static int status(Plan plan, List<Item> items) {
        if (plan.status() == 1 && items.stream().anyMatch(item -> item.status() == 2)
                && items.stream().allMatch(item -> item.status() >= 2)) {
            return 2;
        }
        return plan.status();
    }

    static String key(String header, boolean required) {
        if (header == null || header.isBlank()) {
            if (required) {
                throw new BusinessException(1003, "缺少幂等键 Idempotency-Key");
            }
            return null;
        }
        if (header.length() < 8 || header.length() > 64) {
            throw new BusinessException(1003, "幂等键长度需在 8~64 位之间");
        }
        return header;
    }

    private static String mark(String name, String value) {
        if (value == null) {
            return "";
        }
        try {
            return "[" + name + ":" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8))) + "]";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String id(Long value) {
        return value == null ? null : value.toString();
    }
}
