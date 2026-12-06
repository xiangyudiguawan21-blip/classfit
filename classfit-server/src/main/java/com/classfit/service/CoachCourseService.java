package com.classfit.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.CoachCourseDTO.Create;
import com.classfit.dto.CoachCourseDTO.Edit;
import com.classfit.dto.CoachCoursePageDTO;
import com.classfit.entity.Coach;
import com.classfit.entity.Course;
import com.classfit.entity.CourseAuditLog;
import com.classfit.entity.OperationLog;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CourseAuditLogMapper;
import com.classfit.mapper.CourseMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.result.PageResult;
import com.classfit.support.CoachAccess;
import com.classfit.utils.PageUtil;
import com.classfit.vo.CoachCourseVO.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class CoachCourseService {
    private static final int DRAFT = 0;
    private static final int PENDING = 1;
    private static final int REJECTED = 3;

    private final CourseMapper courses;
    private final CourseAuditLogMapper auditLogs;
    private final OperationLogMapper operationLogs;
    private final CoachAccess access;
    private final Clock clock;

    public PageResult<Summary> page(CoachCoursePageDTO dto) {
        Coach coach = access.currentCoach();
        var rows = courses.selectPage(new Page<>(dto.getPage(), dto.getPageSize()), Wrappers.<Course>lambdaQuery()
                .eq(Course::getCoachId, coach.getId())
                .eq(dto.getAuditStatus() != null, Course::getAuditStatus, dto.getAuditStatus())
                .eq(dto.getStatus() != null, Course::getStatus, dto.getStatus())
                .like(dto.getKeyword() != null && !dto.getKeyword().isBlank(), Course::getName, dto.getKeyword())
                .orderByDesc(Course::getCreateTime, Course::getId));
        return PageUtil.toPageResult(rows, c -> new Summary(c.getId(), c.getName(), c.getType(), c.getDifficulty(),
                c.getDurationMinutes(), c.getCalories(), c.getCoverUrl(), c.getStatus(), c.getAuditStatus(),
                c.getAuditRemark(), c.getSubmitTime(), c.getAuditTime(), c.getPublishTime(), c.getVersion(),
                c.getCreateTime()));
    }

    public Detail detail(Long id) {
        Course c = ownedCourse(id, access.currentCoach());
        return new Detail(c.getId(), c.getName(), c.getType(), c.getDifficulty(), c.getDurationMinutes(),
                c.getCalories(), c.getCoverUrl(), c.getDescription(), c.getStatus(), c.getAuditStatus(),
                c.getAuditRemark(), c.getSubmitTime(), c.getAuditTime(), c.getPublishTime(), c.getVersion(),
                c.getCreateTime(), c.getUpdateTime());
    }

    @Transactional
    public Created create(Create dto) {
        Coach coach = access.currentCoach();
        LocalDateTime now = now();
        Course course = new Course();
        course.setName(dto.name().strip());
        course.setType(dto.type());
        course.setDifficulty(Objects.requireNonNullElse(dto.difficulty(), 1));
        course.setDurationMinutes(dto.durationMinutes());
        course.setCalories(Objects.requireNonNullElse(dto.calories(), 0));
        course.setCoverUrl(Objects.requireNonNullElse(dto.coverUrl(), ""));
        course.setDescription(Objects.requireNonNullElse(dto.description(), ""));
        course.setCoachId(coach.getId());
        course.setAuditStatus(DRAFT);
        course.setStatus(0);
        course.setVersion(0);
        course.setCreateTime(now);
        course.setUpdateTime(now);
        courses.insert(course);
        logOperation(coach, course.getId(), "COURSE_CREATE", "POST", "/coach/course", now);
        return new Created(course.getId(), course.getName(), DRAFT, 0, coach.getId(), 0, now);
    }

    @Transactional
    public Changed edit(Edit dto) {
        Coach coach = access.currentCoach();
        Long id;
        try {
            id = Long.valueOf(dto.id());
        } catch (NumberFormatException ex) {
            throw new BusinessException(1003, "课程 ID 格式不正确");
        }
        Course course = ownedCourse(id, coach);
        requireEditable(course, "当前课程状态不允许编辑");
        if (dto.name() != null && dto.name().isBlank()) {
            throw new BusinessException(1003, "课程名称不能为空");
        }
        LocalDateTime now = now();
        var update = versionedUpdate(course, dto.version(), now)
                .set(dto.name() != null, Course::getName, dto.name() == null ? null : dto.name().strip())
                .set(dto.type() != null, Course::getType, dto.type())
                .set(dto.difficulty() != null, Course::getDifficulty, dto.difficulty())
                .set(dto.durationMinutes() != null, Course::getDurationMinutes, dto.durationMinutes())
                .set(dto.calories() != null, Course::getCalories, dto.calories())
                .set(dto.coverUrl() != null, Course::getCoverUrl, dto.coverUrl())
                .set(dto.description() != null, Course::getDescription, dto.description());
        apply(update);
        logOperation(coach, id, "COURSE_UPDATE", "PUT", "/coach/course", now);
        return new Changed(id, course.getAuditStatus(), dto.version() + 1, now);
    }

    @Transactional
    public Submitted submit(Long id, int version) {
        Coach coach = access.currentCoach();
        Course course = ownedCourse(id, coach);
        requireEditable(course, "当前课程状态不允许提交审核");
        if (course.getName() == null || course.getName().isBlank() || course.getType() == null
                || course.getDifficulty() == null || course.getDurationMinutes() == null) {
            throw new BusinessException(1003, "课程名称、类型、难度和时长不能为空");
        }
        LocalDateTime now = now();
        apply(versionedUpdate(course, version, now).set(Course::getAuditStatus, PENDING)
                .set(Course::getSubmitTime, now).set(Course::getAuditRemark, "")
                .set(Course::getAuditBy, null).set(Course::getAuditTime, null));
        logTransition(coach, course, 1, PENDING, now);
        logOperation(coach, id, "COURSE_SUBMIT", "POST", "/coach/course/" + id + "/submit", now);
        return new Submitted(id, PENDING, now, version + 1);
    }

    @Transactional
    public Changed withdraw(Long id, int version) {
        Coach coach = access.currentCoach();
        Course course = ownedCourse(id, coach);
        if (course.getAuditStatus() != PENDING) {
            throw new BusinessException(1601, "当前课程状态不允许撤回");
        }
        LocalDateTime now = now();
        apply(versionedUpdate(course, version, now).set(Course::getAuditStatus, DRAFT));
        logTransition(coach, course, 4, DRAFT, now);
        logOperation(coach, id, "COURSE_WITHDRAW", "POST", "/coach/course/" + id + "/withdraw", now);
        return new Changed(id, DRAFT, version + 1, now);
    }

    private Course ownedCourse(Long id, Coach coach) {
        Course course = courses.selectById(id);
        if (course == null) {
            throw new BusinessException(1003, "课程不存在");
        }
        if (!coach.getId().equals(course.getCoachId())) {
            throw new BusinessException(1603, "无权操作该课程");
        }
        return course;
    }

    private void requireEditable(Course course, String message) {
        if (course.getAuditStatus() != DRAFT && course.getAuditStatus() != REJECTED) {
            throw new BusinessException(1601, message);
        }
    }

    private LambdaUpdateWrapper<Course> versionedUpdate(Course course, int version, LocalDateTime now) {
        if (!Integer.valueOf(version).equals(course.getVersion())) {
            throw new BusinessException(1208, "课程版本已变更（当前版本 " + course.getVersion()
                    + "），请刷新课程详情后重试");
        }
        return Wrappers.<Course>lambdaUpdate().eq(Course::getId, course.getId())
                .eq(Course::getCoachId, course.getCoachId()).eq(Course::getAuditStatus, course.getAuditStatus())
                .eq(Course::getVersion, version).set(Course::getVersion, version + 1).set(Course::getUpdateTime, now);
    }

    private void apply(LambdaUpdateWrapper<Course> update) {
        if (courses.update(null, update) != 1) {
            throw new BusinessException(1208, "课程已被修改，请刷新课程详情后重试");
        }
    }

    private void logTransition(Coach coach, Course course, int action, int next, LocalDateTime now) {
        auditLogs.insert(CourseAuditLog.builder().courseId(course.getId()).coachId(coach.getId())
                .action(action).fromStatus(course.getAuditStatus()).toStatus(next).remark("")
                .operatorId(coach.getUserId()).operatorRole(1).createTime(now).build());
    }

    private void logOperation(Coach coach, Long id, String action, String method, String path, LocalDateTime now) {
        operationLogs.insert(OperationLog.builder().operatorId(coach.getUserId()).operatorRole(1)
                .operatorName(coach.getRealName()).action(action).targetType("course").targetId(id)
                .requestMethod(method).requestPath(path).createTime(now).build());
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }
}
