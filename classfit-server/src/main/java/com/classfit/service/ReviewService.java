package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.ReviewQueryDTO.AdminQuery;
import com.classfit.dto.ReviewQueryDTO.MineQuery;
import com.classfit.dto.ReviewQueryDTO.PublicQuery;
import com.classfit.dto.ReviewStatusDTO;
import com.classfit.dto.ReviewSubmitDTO;
import com.classfit.entity.Booking;
import com.classfit.entity.OperationLog;
import com.classfit.entity.Review;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.BookingMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.mapper.ReviewMapper;
import com.classfit.result.PageResult;
import com.classfit.support.AuthHelper;
import com.classfit.support.ReviewModeration;
import com.classfit.support.ReviewRatings;
import com.classfit.utils.PageUtil;
import com.classfit.vo.ReviewVO.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ReviewService {
    private final ReviewMapper reviews;
    private final BookingMapper bookings;
    private final OperationLogMapper logs;
    private final ReviewRatings ratings;
    private final ReviewModeration moderation;
    private final AuthHelper auth;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Value("${classfit.review.anonymous-avatar-url:}")
    private String anonymousAvatarUrl;

    @Transactional
    public Submitted submit(ReviewSubmitDTO dto) {
        Long userId = currentUser();
        Booking booking = bookings.selectOne(Wrappers.<Booking>lambdaQuery()
                .eq(Booking::getId, dto.bookingId()).last("FOR UPDATE"));
        if (booking == null || !userId.equals(booking.getUserId())) {
            throw new BusinessException(1002, "无权评价该预约");
        }
        if (booking.getStatus() != 3) {
            throw new BusinessException(1003, "仅已完成的预约可评价");
        }
        // 同一用户不同预约的评价也串行判断刷评规则。
        jdbc.queryForList("SELECT id FROM user WHERE id = ? FOR UPDATE", Long.class, userId);
        Long existing = jdbc.queryForObject("SELECT COUNT(*) FROM review WHERE booking_id = ?", Long.class, booking.getId());
        if (existing != null && existing > 0) {
            throw duplicate();
        }

        LocalDateTime now = now();
        String content = dto.content() == null ? "" : dto.content().strip();
        List<String> tags = dto.tags() == null ? List.of() : dto.tags().stream().map(String::strip).toList();
        String hiddenReason = moderation.hiddenReason(userId, content, tags, now);
        Review review = new Review();
        review.setUserId(userId);
        review.setBookingId(booking.getId());
        review.setScheduleId(booking.getScheduleId());
        review.setCourseId(booking.getCourseId());
        review.setCoachId(booking.getCoachId());
        review.setRating(dto.rating());
        review.setContent(content);
        review.setTags(encodeTags(tags));
        review.setAnonymous(Boolean.TRUE.equals(dto.anonymous()) ? 1 : 0);
        review.setStatus(hiddenReason.isEmpty() ? 0 : 2);
        review.setAuditRemark(hiddenReason);
        review.setCreateTime(now);
        review.setUpdateTime(now);
        try {
            reviews.insert(review);
        } catch (DuplicateKeyException ex) {
            throw duplicate();
        }
        if (!hiddenReason.isEmpty()) {
            log(review.getId(), 0L, 0, "REVIEW_AUTO_HIDE", hiddenReason, "POST", "/review", now);
        }
        ratings.enqueue(review.getId());
        return new Submitted(review.getId(), booking.getId(), review.getRating(), review.getStatus(), 0, now);
    }

    public PageResult<PublicItem> published(PublicQuery dto) {
        if (dto.getCourseId() == null && dto.getCoachId() == null) {
            throw new BusinessException(1003, "请指定课程或教练");
        }
        if (Boolean.TRUE.equals(dto.getHasImage())) {
            return new PageResult<>(0, 0, List.of());
        }
        Long userId = auth.optionalMpUserId();
        var page = reviews.published(new Page<>(dto.getPage(), dto.getPageSize()), dto);
        return PageUtil.toPageResult(page, row -> {
            boolean anonymous = row.getAnonymous() == 1;
            return new PublicItem(row.getId(), anonymous ? "练**" : row.getNickname(),
                    anonymous ? anonymousAvatarUrl : row.getAvatarUrl(), row.getRating(), row.getContent(),
                    decodeTags(row.getTags()), anonymous, row.getCourseName(), row.getCoachName(),
                    row.getCreateTime(), row.getUserId().equals(userId));
        });
    }

    public PageResult<MineItem> mine(MineQuery dto) {
        var page = reviews.mine(new Page<>(dto.getPage(), dto.getPageSize()), currentUser(), dto.getStatus());
        return PageUtil.toPageResult(page, row -> new MineItem(row.getId(), row.getBookingId(), row.getCourseName(),
                row.getCoachName(), row.getRating(), row.getContent(), decodeTags(row.getTags()), row.getStatus(),
                row.getCreateTime(), row.getStatus() == 2 ? row.getAuditRemark() : null));
    }

    public PageResult<AdminItem> adminPage(AdminQuery dto) {
        int status = dto.getStatus() == null ? 0 : dto.getStatus();
        var page = reviews.adminPage(new Page<>(dto.getPage(), dto.getPageSize()), dto, status);
        return PageUtil.toPageResult(page, row -> new AdminItem(row.getId(), row.getBookingId(), row.getUserId(),
                row.getNickname(), row.getCourseName(), row.getCoachName(), row.getRating(), row.getContent(),
                decodeTags(row.getTags()), row.getStatus(), row.isRiskFlag(), row.getCreateTime()));
    }

    @Transactional
    public Audited audit(ReviewStatusDTO dto) {
        Long admin = currentUser();
        int status = dto.status();
        if (status != 1 && status != 2) {
            throw new BusinessException(1003, "仅支持发布或隐藏");
        }
        String reason = dto.reason() == null ? "" : dto.reason().strip();
        if (status == 2 && reason.isEmpty()) {
            throw new BusinessException(1003, "请填写隐藏原因");
        }
        Review review = reviews.selectById(dto.id());
        if (review == null) {
            throw new BusinessException(1003, "评价不存在");
        }
        if (review.getStatus() != status) {
            LocalDateTime now = now();
            review.setPublishTime(status == 1 ? now : null);
            int updated = reviews.update(null, Wrappers.<Review>lambdaUpdate()
                    .eq(Review::getId, dto.id()).eq(Review::getStatus, review.getStatus())
                    .set(Review::getStatus, status).set(Review::getAuditRemark, reason)
                    .set(Review::getPublishTime, review.getPublishTime()).set(Review::getUpdateTime, now));
            if (updated != 1) {
                Review current = reviews.selectOne(Wrappers.<Review>lambdaQuery()
                        .eq(Review::getId, dto.id()).last("FOR UPDATE"));
                if (current != null && current.getStatus() == status) {
                    return audited(current, status);
                }
                throw new BusinessException(1208, "评价状态已变更，请刷新后重试");
            }
            String detail = "评价状态 " + review.getStatus() + " → " + status + (reason.isEmpty() ? "" : " " + reason);
            log(dto.id(), admin, 2, "REVIEW_AUDIT", detail, "PUT", "/admin/review/status", now);
            ratings.enqueue(dto.id());
        }
        return audited(review, status);
    }

    private Audited audited(Review review, int status) {
        return new Audited(review.getId(), status, review.getPublishTime(), ratings.course(review.getCourseId()).rating(),
                review.getCoachId() == 0 ? null : ratings.coach(review.getCoachId()).rating());
    }

    private void log(Long reviewId, Long userId, int role, String action, String detail, String method, String path,
                     LocalDateTime now) {
        logs.insert(OperationLog.builder().operatorId(userId).operatorRole(role)
                .operatorName(role == 0 ? "system" : "admin").action(action).targetType("review").targetId(reviewId)
                .detail(detail).requestMethod(method).requestPath(path).createTime(now).build());
    }

    private String encodeTags(List<String> tags) {
        if (tags.stream().noneMatch(tag -> tag.contains(",") || tag.contains("，") || tag.startsWith("["))) {
            return String.join(",", tags);
        }
        try {
            return json.writeValueAsString(tags);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("评价标签序列化失败", ex);
        }
    }

    private List<String> decodeTags(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        if (value.startsWith("[")) {
            try {
                return json.readValue(value, new TypeReference<List<String>>() {});
            } catch (JsonProcessingException ex) {
                // 兼容以方括号开头的旧逗号分隔标签。
            }
        }
        return Arrays.stream(value.split("[,，]")).map(String::strip).filter(tag -> !tag.isEmpty()).toList();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    private BusinessException duplicate() {
        return new BusinessException(1203, "该预约已评价，请勿重复提交");
    }

    private Long currentUser() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return userId;
    }
}
