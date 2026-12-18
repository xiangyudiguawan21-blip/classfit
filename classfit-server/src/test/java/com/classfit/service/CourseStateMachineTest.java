package com.classfit.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.classfit.context.BaseContext;
import com.classfit.dto.CourseAuditDTO;
import com.classfit.dto.CourseStatusDTO;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.service.impl.CourseAuditServiceImpl;
import com.classfit.service.impl.CourseServiceImpl;
import com.classfit.support.CoachAccess;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CourseStateMachineTest {
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"),ZoneOffset.UTC);
    private final CourseMapper courses=mock(CourseMapper.class);
    private final CourseAuditLogMapper audits=mock(CourseAuditLogMapper.class);
    private final CoachAccess access=mock(CoachAccess.class);
    private final CoachCourseService coachService=new CoachCourseService(courses,audits,mock(OperationLogMapper.class),access,CLOCK);
    private final CourseAuditServiceImpl admin=new CourseAuditServiceImpl(courses,audits,CLOCK);
    private final Course course=new Course();

    @BeforeEach void setup() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),""),Course.class);
        Coach coach=new Coach(); coach.setId(23L); coach.setUserId(45L);
        when(access.currentCoach()).thenReturn(coach);
        course.setId(2133593655138955266L); course.setCoachId(23L);course.setAuditStatus(0);course.setVersion(4);
        course.setStatus(0);course.setName("fixture");course.setType(1);course.setDifficulty(1);course.setDurationMinutes(45);
        when(courses.selectById(course.getId())).thenReturn(course);
        BaseContext.setUserId(54L);
    }
    @AfterEach void cleanup(){ BaseContext.clear(); }

    @Test void submitAndWithdrawUseVersionedStateUpdates() {
        when(courses.update(isNull(),any(LambdaUpdateWrapper.class))).thenReturn(1);
        assertEquals(1,coachService.submit(course.getId(),4).auditStatus());
        course.setAuditStatus(1);course.setVersion(5);
        assertEquals(0,coachService.withdraw(course.getId(),5).auditStatus());
        verify(courses,times(2)).update(isNull(),any(LambdaUpdateWrapper.class));
        verify(audits,times(2)).insert(any(CourseAuditLog.class));
    }

    @Test void wrongStateStaleVersionAndConcurrentWinnerAreRejected() {
        assertEquals(1208,assertThrows(BusinessException.class,()->coachService.submit(course.getId(),3)).getCode());
        assertEquals(1208,assertThrows(BusinessException.class,()->coachService.submit(course.getId(),4)).getCode());
        course.setAuditStatus(1);
        assertEquals(1601,assertThrows(BusinessException.class,()->coachService.submit(course.getId(),4)).getCode());
        verify(audits,never()).insert(any(CourseAuditLog.class));
    }

    @Test void approvalKeepsCourseOfflineUntilSeparatePublish() {
        course.setAuditStatus(1);
        var dto=new CourseAuditDTO();dto.setCourseId(course.getId());dto.setVersion(4);dto.setAuditStatus(2);
        when(courses.updateById(any(Course.class))).thenReturn(1);
        var result=admin.audit(dto);
        assertEquals(2,result.getAuditStatus());assertEquals(0,result.getStatus());assertNull(result.getPublishTime());
        var update=org.mockito.ArgumentCaptor.forClass(Course.class);
        verify(courses).updateById(update.capture());
        assertNull(update.getValue().getStatus());assertNull(update.getValue().getPublishTime());
        assertEquals(4,update.getValue().getVersion());
        var publishing=spy(new CourseServiceImpl(courses,mock(CourseScheduleMapper.class),mock(StringRedisTemplate.class),CLOCK));
        doReturn(course).when(publishing).getById(course.getId());
        var status=new CourseStatusDTO();status.setId(course.getId());status.setStatus(1);
        assertEquals(1602,assertThrows(BusinessException.class,()->publishing.changeStatus(status)).getCode());
        course.setAuditStatus(2);
        doReturn(true).when(publishing).updateById(any(Course.class));
        assertEquals(1,publishing.changeStatus(status).getStatus());
        verify(publishing).updateById(argThat(c->c.getStatus()==1&&c.getPublishTime()!=null));
    }

    @Test void rejectionRequiresReasonAndOptimisticConflictDoesNotAudit(){
        course.setAuditStatus(1);
        var dto=new CourseAuditDTO();dto.setCourseId(course.getId());dto.setVersion(3);dto.setAuditStatus(3);
        assertEquals(1003,assertThrows(BusinessException.class,()->admin.audit(dto)).getCode());
        dto.setRemark("fixture reason");
        assertEquals(1208,assertThrows(BusinessException.class,()->admin.audit(dto)).getCode());
        verify(audits,never()).insert(any(CourseAuditLog.class));
    }
}
