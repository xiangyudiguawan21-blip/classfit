package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.NotificationListQueryDTO;
import com.classfit.dto.NotificationReadDTO;
import com.classfit.entity.Notification;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.NotificationMapper;
import com.classfit.result.PageResult;
import com.classfit.support.NotificationUnreadCache;
import com.classfit.utils.PageUtil;
import com.classfit.vo.NotificationVO.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {
    private final NotificationMapper notifications;
    private final NotificationUnreadCache cache;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public PageResult<Item> list(NotificationListQueryDTO dto) {
        List<Integer> types = types(dto.getType());
        Boolean isRead = dto.getIsRead();
        var result = notifications.selectPage(new Page<>(dto.getPage(), dto.getPageSize()),
                Wrappers.<Notification>lambdaQuery().eq(Notification::getUserId, currentUser())
                        .in(!types.isEmpty(), Notification::getType, types)
                        .eq(isRead != null, Notification::getIsRead, Boolean.TRUE.equals(isRead) ? 1 : 0)
                        .orderByDesc(Notification::getCreateTime, Notification::getId));
        return PageUtil.toPageResult(result, row -> new Item(row.getId(), row.getType(), row.getTitle(),
                row.getContent(), row.getIsRead() == 1, row.getBizType(), row.getBizId(), row.getCreateTime()));
    }

    @Transactional
    public Read read(NotificationReadDTO dto) {
        Long userId = currentUser();
        boolean all = Boolean.TRUE.equals(dto.all());
        List<Long> ids = dto.ids() == null ? List.of() : dto.ids().stream().distinct().toList();
        if (!all && ids.isEmpty()) {
            throw new BusinessException(1003, "请指定消息或全部已读");
        }
        if (all && !ids.isEmpty() || !all && dto.type() != null) {
            throw new BusinessException(1003, "指定消息与全部已读只能选一种，类型筛选仅用于全部已读");
        }
        if (!all && notifications.selectCount(Wrappers.<Notification>lambdaQuery()
                .eq(Notification::getUserId, userId).in(Notification::getId, ids)) != ids.size()) {
            throw new BusinessException(1002, "无权操作该消息");
        }

        int updated = notifications.update(null, Wrappers.<Notification>lambdaUpdate()
                .eq(Notification::getUserId, userId).eq(Notification::getIsRead, 0)
                .eq(dto.type() != null, Notification::getType, dto.type()).in(!all, Notification::getId, ids)
                .set(Notification::getIsRead, 1).set(Notification::getReadTime, LocalDateTime.now(clock)));
        cache.invalidateAfterCommit(userId);
        return new Read(updated, countUnread(userId).total());
    }

    public Unread unread() {
        Long userId = currentUser();
        Unread count = cache.get(userId);
        if (count == null) {
            count = countUnread(userId);
            cache.put(userId, count);
        }
        return count;
    }

    private Unread countUnread(Long userId) {
        var byType = new LinkedHashMap<Integer, Integer>();
        for (int type = 1; type <= 6; type++) {
            byType.put(type, 0);
        }
        jdbc.query("""
                SELECT type, COUNT(*) AS amount FROM notification
                WHERE user_id = ? AND is_read = 0 AND deleted = 0 GROUP BY type
                """, rs -> { byType.put(rs.getInt("type"), rs.getInt("amount")); }, userId);
        return new Unread(byType.values().stream().mapToInt(Integer::intValue).sum(), byType);
    }

    private List<Integer> types(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        try {
            List<Integer> types = Arrays.stream(value.split(",", -1)).map(String::strip)
                    .map(Integer::valueOf).distinct().toList();
            if (types.stream().allMatch(type -> type >= 1 && type <= 6)) {
                return types;
            }
        } catch (NumberFormatException ex) {
            // 非数字和范围错误使用相同的参数提示。
        }
        throw new BusinessException(1003, "消息类型需在 1~6 之间");
    }

    private Long currentUser() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return userId;
    }
}
