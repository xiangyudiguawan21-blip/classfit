package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.constant.RedisConstant;
import com.classfit.dto.CourseListQueryDTO;
import com.classfit.entity.Coach;
import com.classfit.entity.Course;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CoachMapper;
import com.classfit.mapper.CourseMapper;
import com.classfit.result.PageResult;
import com.classfit.service.PortalCourseService;
import com.classfit.utils.PageUtil;
import com.classfit.vo.CourseDetailVO;
import com.classfit.vo.CourseListVO;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PortalCourseServiceImpl implements PortalCourseService {

    private final CourseMapper courseMapper;
    private final CoachMapper coachMapper;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public PageResult<CourseListVO> page(CourseListQueryDTO dto) {
        if (dto.getType() != null && (dto.getType() < 1 || dto.getType() > 7)) {
            throw new BusinessException(1003, "课程类型不合法");
        }
        if (dto.getDifficulty() != null && (dto.getDifficulty() < 1 || dto.getDifficulty() > 3)) {
            throw new BusinessException(1003, "课程难度不合法");
        }
        if (dto.getMinRating() != null
                && (dto.getMinRating().compareTo(BigDecimal.ZERO) < 0
                || dto.getMinRating().compareTo(BigDecimal.valueOf(5)) > 0)) {
            throw new BusinessException(1003, "评分范围不合法");
        }
        Page<CourseListVO> page = new Page<>(dto.getPage(), dto.getPageSize());
        IPage<CourseListVO> result = courseMapper.selectCourseList(page, dto);
        return PageUtil.toPageResult(result);
    }

    @Override
    public CourseDetailVO detail(Long id) {
        Course course = courseMapper.selectById(id);
        if (course == null) {
            throw new BusinessException(1003, "课程不存在");
        }
        if (course.getAuditStatus() == null || course.getAuditStatus() != 2) {
            throw new BusinessException(1602, "课程审核通过后方可查看");
        }
        if (course.getStatus() == null || course.getStatus() != 1) {
            throw new BusinessException(1003, "课程不存在");
        }

        CourseDetailVO vo = new CourseDetailVO();
        vo.setId(String.valueOf(course.getId()));
        vo.setName(course.getName());
        vo.setType(course.getType());
        vo.setDifficulty(course.getDifficulty());
        vo.setDurationMinutes(course.getDurationMinutes());
        vo.setCoverUrl(course.getCoverUrl());
        vo.setDescription(course.getDescription());
        vo.setAvgRating(course.getAvgRating());
        vo.setReviewCount(course.getReviewCount());
        vo.setStatus(course.getStatus());
        vo.setCalories(course.getCalories());
        if (course.getCoachId() != null && course.getCoachId() != 0) {
            vo.setCoachId(String.valueOf(course.getCoachId()));
            Coach coach = coachMapper.selectById(course.getCoachId());
            vo.setCoachName(coach == null ? null : coach.getRealName());
        }
        vo.setRecentReviews(queryReviews(course.getId()));
        vo.setNextSchedules(queryNextSchedules(course.getId()));
        return vo;
    }

    private List<CourseDetailVO.ReviewBrief> queryReviews(Long courseId) {
        return jdbcTemplate.query(
                "SELECT r.id, CASE WHEN r.anonymous = 1 THEN CONCAT(LEFT(u.nickname, 1), '**') ELSE u.nickname END AS nickname, " +
                        "r.rating, r.content, r.create_time " +
                        "FROM review r LEFT JOIN user u ON r.user_id = u.id " +
                        "WHERE r.course_id = ? AND r.status = 1 AND r.deleted = 0 " +
                        "ORDER BY r.create_time DESC LIMIT 3",
                ps -> ps.setLong(1, courseId),
                (rs, i) -> {
                    CourseDetailVO.ReviewBrief brief = new CourseDetailVO.ReviewBrief();
                    brief.setId(String.valueOf(rs.getLong("id")));
                    brief.setNickname(rs.getString("nickname"));
                    brief.setRating(rs.getInt("rating"));
                    brief.setContent(rs.getString("content"));
                    java.sql.Timestamp createTime = rs.getTimestamp("create_time");
                    brief.setCreateTime(createTime == null ? null : createTime.toLocalDateTime());
                    return brief;
                });
    }

    private List<CourseDetailVO.NextSchedule> queryNextSchedules(Long courseId) {
        return jdbcTemplate.query(
                "SELECT cs.id, cs.start_time, v.name AS venue_name, co.real_name AS coach_name, " +
                        "cs.capacity, cs.booked_count, cs.price, cs.sale_time, cs.status " +
                        "FROM course_schedule cs " +
                        "LEFT JOIN venue v ON cs.venue_id = v.id AND v.deleted = 0 " +
                        "LEFT JOIN coach co ON cs.coach_id = co.id AND co.deleted = 0 " +
                        "WHERE cs.course_id = ? AND cs.deleted = 0 AND cs.status IN (0, 1) " +
                        "AND cs.start_time BETWEEN NOW() AND DATE_ADD(NOW(), INTERVAL 7 DAY) " +
                        "ORDER BY cs.start_time ASC LIMIT 5",
                ps -> ps.setLong(1, courseId),
                (rs, i) -> {
                    CourseDetailVO.NextSchedule item = new CourseDetailVO.NextSchedule();
                    item.setId(String.valueOf(rs.getLong("id")));
                    java.sql.Timestamp startTime = rs.getTimestamp("start_time");
                    item.setStartTime(startTime == null ? null : startTime.toLocalDateTime());
                    item.setVenueName(rs.getString("venue_name"));
                    item.setCoachName(rs.getString("coach_name"));
                    item.setRemain(remain(rs.getLong("id"), rs.getInt("capacity"), rs.getInt("booked_count")));
                    item.setPrice(rs.getBigDecimal("price"));
                    java.sql.Timestamp saleTime = rs.getTimestamp("sale_time");
                    item.setSaleTime(saleTime == null ? null : saleTime.toLocalDateTime());
                    item.setStatus(rs.getInt("status"));
                    return item;
                });
    }

    private Integer remain(Long scheduleId, int capacity, int bookedCount) {
        String stock = stringRedisTemplate.opsForValue().get(RedisConstant.SCHEDULE_STOCK_KEY + scheduleId);
        if (stock != null) {
            try {
                return Integer.parseInt(stock);
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return Math.max(capacity - bookedCount, 0);
    }
}
