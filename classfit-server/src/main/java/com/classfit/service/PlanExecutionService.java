package com.classfit.service;

import com.classfit.context.BaseContext;
import com.classfit.dto.PlanDTO.Execute;
import com.classfit.dto.WaitlistJoinDTO;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.PlanStore;
import com.classfit.mapper.PlanStore.Item;
import com.classfit.mapper.PlanStore.Plan;
import com.classfit.result.Result;
import com.classfit.support.BookingOrderPlacer;
import com.classfit.support.MemberFreezePolicy;
import com.classfit.vo.PlanVO.AbandonedPlan;
import com.classfit.vo.PlanVO.ExecutedPlan;
import com.classfit.vo.PlanVO.PlanExecutionItem;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.extern.slf4j.Slf4j;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.classfit.service.TrainingPlanService.*;

@Service
@Slf4j
public class PlanExecutionService {
    private static final Duration LEASE = Duration.ofMinutes(5);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> RENEW = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('PEXPIRE', KEYS[1], ARGV[2]) end
            return 0
            """, Long.class);

    private final PlanStore store;
    private final BookingOrderPlacer bookings;
    private final UserWaitlistService waitlist;
    private final MemberFreezePolicy freeze;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transaction;
    private final ObjectMapper json;
    private final Clock clock;

    public PlanExecutionService(PlanStore store, BookingOrderPlacer bookings, UserWaitlistService waitlist,
                                MemberFreezePolicy freeze, StringRedisTemplate redis,
                                PlatformTransactionManager manager, ObjectMapper json, Clock clock) {
        this.store = store;
        this.bookings = bookings;
        this.waitlist = waitlist;
        this.freeze = freeze;
        this.redis = redis;
        this.json = json;
        this.clock = clock;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public Result<ExecutedPlan> execute(long planId, Execute options, String header) {
        long userId = BaseContext.getUserId();
        owned(store, planId, userId, false);
        String key = key(header, false);
        String resultKey = key == null ? null : "idem:plan-execute:" + userId + ":" + planId + ":" + key;
        return locked(planId, owner -> {
            var cached = cached(resultKey);
            if (cached != null) {
                return cached;
            }
            if (freeze.isFrozen(userId, LocalDateTime.now(clock))) {
                throw new BusinessException(1205, "账号因爽约被冻结");
            }
            Long cardId = parseCard(options.cardId());
            Plan plan = tx(() -> begin(planId, userId, options.startDate()));
            List<PlanExecutionItem> results = new ArrayList<>();
            int stopCode = 0;
            for (Item item : store.items(planId)) {
                var linked = linked(item);
                if (linked != null) {
                    results.add(linked);
                    continue;
                }
                if (stopCode != 0) {
                    results.add(result(item, "FAILED", null, null, null, "批量约课已停止，此项待执行"));
                    continue;
                }
                if (!Long.valueOf(1).equals(redis.execute(RENEW, List.of(lockKey(planId)), owner,
                        Long.toString(LEASE.toMillis())))) {
                    stopCode = 1208;
                    results.add(result(item, "FAILED", null, null, null, "执行锁已过期，此项待执行"));
                    continue;
                }
                LocalDate date = plan.startDate().plusDays(item.dayIndex() - 1L);
                try {
                    results.add(attempt(plan, item, date, cardId, !Boolean.FALSE.equals(options.autoWaitlist())));
                } catch (BusinessException e) {
                    results.add(result(item, "FAILED", null, null, null, e.getMessage()));
                    if (e.getCode() == 1204 || e.getCode() == 1205) {
                        stopCode = e.getCode();
                    }
                } catch (TransientDataAccessException e) {
                    results.add(result(item, "FAILED", null, null, null, "系统繁忙，此项待执行"));
                }
            }
            int booked = count(results, "BOOKED");
            int waiting = count(results, "WAITLIST");
            int skipped = count(results, "SKIPPED");
            int failed = count(results, "FAILED");
            var data = new ExecutedPlan(Long.toString(planId), status(plan, store.items(planId)), results.size(),
                    booked, waiting, skipped, failed, results);
            Result<ExecutedPlan> response = Result.success(data);
            if (failed > 0) {
                response.setCode(stopCode == 0 ? 1208 : stopCode);
                response.setMsg(switch (stopCode) {
                    case 1204 -> "会员卡剩余次数不足，已停止批量约课";
                    case 1205 -> "账号因爽约被冻结";
                    default -> "部分课程约课失败，请查看明细";
                });
            }
            remember(resultKey, response);
            return response;
        });
    }

    public AbandonedPlan abandon(long planId, String reason) {
        long userId = BaseContext.getUserId();
        owned(store, planId, userId, false);
        if (reason != null && reason.length() > 100) {
            throw new BusinessException(1003, "放弃原因最多 100 字符");
        }
        return locked(planId, owner -> tx(() -> {
            Plan plan = owned(store, planId, userId, true);
            var items = store.items(planId);
            if (status(plan, items) >= 2) {
                throw new BusinessException(1003, "训练计划已完成或已放弃");
            }
            int kept = (int) items.stream().filter(item -> validBooking(item.bookingStatus())).count();
            store.abandon(plan, reason == null ? "" : reason.strip());
            return new AbandonedPlan(Long.toString(planId), 3, kept, LocalDateTime.now(clock));
        }));
    }

    private Plan begin(long planId, long userId, LocalDate requested) {
        Plan plan = owned(store, planId, userId, true);
        var items = store.items(planId);
        if (status(plan, items) >= 2) {
            throw new BusinessException(1003, "当前计划状态不可执行");
        }
        if (items.isEmpty() || items.stream().allMatch(item -> linked(item) != null)) {
            throw new BusinessException(1203, "该计划已执行，请勿重复操作");
        }
        if (plan.startDate() != null) {
            if (requested != null && !plan.startDate().equals(requested)) {
                throw new BusinessException(1003, "重试执行须沿用原计划开始日期");
            }
            return plan;
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate start = requested == null ? today.plusDays(1) : requested;
        if (start.isBefore(today) || start.plusWeeks(plan.weeks()).getYear() > 9999) {
            throw new BusinessException(1003, "计划开始日期无效");
        }
        store.begin(plan, start);
        return store.plan(planId, false);
    }

    private PlanExecutionItem attempt(Plan plan, Item item, LocalDate date, Long cardId, boolean autoWaitlist) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (freeze.isFrozen(plan.userId(), now)) {
            throw new BusinessException(1205, "账号因爽约被冻结");
        }
        List<Long> candidates = store.candidates(plan.userId(), item.courseType(), date, now);
        if (candidates.isEmpty()) {
            return tx(() -> {
                var previous = existingResult(plan, item);
                if (previous != null) {
                    return previous;
                }
                store.skip(item.id(), date);
                return result(item, "SKIPPED", null, null, null, "当天无可约场次");
            });
        }
        var full = new ArrayList<Long>();
        BusinessException last = null;
        for (Long scheduleId : candidates) {
            try {
                return tx(() -> {
                    var previous = existingResult(plan, item);
                    if (previous != null) {
                        return previous;
                    }
                    var booking = bookings.place(plan.userId(), scheduleId, cardId, null, "训练计划约课",
                            plan.source() == 1 ? 3 : 1, plan.sessionId(), true, null);
                    long bookingId = Long.parseLong(booking.getBookingId());
                    store.booked(item.id(), date, scheduleId, bookingId);
                    return result(item, "BOOKED", scheduleId, bookingId, null, null);
                });
            } catch (BusinessException e) {
                if (e.getCode() == 1204 || e.getCode() == 1205) {
                    throw e;
                }
                if (e.getCode() == 1201) {
                    full.add(scheduleId);
                }
                last = e;
            }
        }
        if (autoWaitlist) {
            for (Long scheduleId : full) {
                try {
                    return tx(() -> {
                        var previous = existingResult(plan, item);
                        if (previous != null) {
                            return previous;
                        }
                        var request = new WaitlistJoinDTO();
                        request.setScheduleId(scheduleId);
                        request.setCardId(cardId);
                        var entry = waitlist.join(request);
                        long waitlistId = Long.parseLong(entry.getWaitlistId());
                        store.waitlisted(item.id(), date, scheduleId, waitlistId);
                        return result(item, "WAITLIST", scheduleId, null, waitlistId, null);
                    });
                } catch (BusinessException e) {
                    if (e.getCode() == 1205) {
                        throw e;
                    }
                    last = e;
                }
            }
        }
        throw last == null ? new BusinessException(1208, "暂时无法预约") : last;
    }

    private PlanExecutionItem existingResult(Plan plan, Item item) {
        if (owned(store, plan.id(), plan.userId(), true).status() != 1) {
            throw new BusinessException(1003, "当前计划状态不可执行");
        }
        return store.items(plan.id()).stream().filter(row -> row.id() == item.id()).findFirst().map(this::linked)
                .orElse(null);
    }

    private PlanExecutionItem linked(Item item) {
        if (item.status() == 3) {
            return result(item, "SKIPPED", null, null, null, "已跳过");
        }
        if (item.status() == 2 || validBooking(item.bookingStatus())) {
            return result(item, "BOOKED", item.scheduleId(), item.bookingId(), null, null);
        }
        if (item.waitlistId() != null && item.bookingId() == null && item.waitlistStatus() != null
                && item.waitlistStatus() < 2) {
            return result(item, "WAITLIST", item.scheduleId(), null, item.waitlistId(), null);
        }
        return null;
    }

    private static boolean validBooking(Integer status) {
        return status != null && (status == 0 || status == 1 || status == 3);
    }

    private static Long parseCard(String value) {
        try {
            return value == null ? null : Long.valueOf(value);
        } catch (NumberFormatException e) {
            throw new BusinessException(1003, "会员卡 ID 超出范围");
        }
    }

    private static PlanExecutionItem result(Item item, String state, Long schedule, Long booking, Long waiting, String reason) {
        return new PlanExecutionItem(Long.toString(item.id()), item.dayIndex(), state, id(schedule), id(booking), id(waiting), reason);
    }

    private static int count(List<PlanExecutionItem> results, String state) {
        return (int) results.stream().filter(row -> row.result().equals(state)).count();
    }

    private <T> T tx(Supplier<T> task) {
        return transaction.execute(status -> task.get());
    }

    private <T> T locked(long planId, Function<String, T> task) {
        String key = lockKey(planId);
        String owner = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, owner, LEASE))) {
            throw new BusinessException(1208, "计划正在处理，请稍后重试");
        }
        try {
            return task.apply(owner);
        } finally {
            try {
                redis.execute(RELEASE, List.of(key), owner);
            } catch (DataAccessException e) {
                log.warn("计划锁释放失败 planId={}", planId, e);
            }
        }
    }

    private static String lockKey(long planId) {
        return "plan:lock:" + planId;
    }

    private Result<ExecutedPlan> cached(String key) {
        if (key == null) {
            return null;
        }
        String value = redis.opsForValue().get(key);
        if (value == null) {
            return null;
        }
        try {
            var type = json.getTypeFactory().constructParametricType(Result.class, ExecutedPlan.class);
            return json.readValue(value, type);
        } catch (JsonProcessingException e) {
            log.warn("无法解析计划执行结果缓存", e);
            return null;
        }
    }

    private void remember(String key, Result<ExecutedPlan> result) {
        if (key != null) {
            try {
                redis.opsForValue().set(key, json.writeValueAsString(result), Duration.ofMinutes(30));
            } catch (DataAccessException | JsonProcessingException e) {
                log.warn("计划执行结果缓存失败 planId={}", result.getData().planId(), e);
            }
        }
    }
}
