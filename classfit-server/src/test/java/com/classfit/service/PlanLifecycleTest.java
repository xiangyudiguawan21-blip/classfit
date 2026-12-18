package com.classfit.service;

import com.classfit.context.BaseContext;
import com.classfit.dto.PlanDTO;
import com.classfit.mapper.PlanStore;
import com.classfit.mapper.PlanQueryMapper;
import com.classfit.support.BookingOrderPlacer;
import com.classfit.support.MemberFreezePolicy;
import com.classfit.support.PlanDrafts;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PlanLifecycleTest {
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"),ZoneOffset.UTC);
    private static final LocalDateTime NOW=LocalDateTime.now(CLOCK);

    @Test void confirmsDraftPersistsPlanItemsAndDefersConsumptionUntilCommit(){
        var store=mock(PlanStore.class);var drafts=mock(PlanDrafts.class);
        var jdbc=mock(JdbcTemplate.class);var validator=mock(Validator.class);
        var item=new PlanDTO.Item(1,"力量",2,"");
        when(jdbc.queryForList(anyString(),eq(Long.class),eq(7L))).thenReturn(List.of(7L));
        when(drafts.require(7,"draft_fixture")).thenReturn(new PlanDrafts.Draft(7L,"fixture","体能",1,List.of(item),"session",NOW.plusMinutes(30)));
        when(validator.validate(item)).thenReturn(Set.of());
        when(store.duplicateSubmission(eq(7L),anyString(),anyString())).thenReturn(null);
        BaseContext.setUserId(7L);
        try{
            var service=new TrainingPlanService(store,mock(PlanQueryMapper.class),drafts,jdbc,validator,CLOCK);
            String key=UUID.randomUUID().toString();
            var plan=service.create(new PlanDTO.Create("draft_fixture",null,null,null,null),key);
            verify(store).insert(argThat(p->p.userId()==7&&p.source()==1&&p.status()==1));
            verify(store).insertItem(eq(Long.parseLong(plan.planId())),eq(item),eq(4));
            verify(drafts).consumeAfterCommit(7L,"draft_fixture",key,plan);
        } finally { BaseContext.clear(); }
    }

    @Test void abandoningKeepsExistingBookingAndNeverCallsBookingOrWaitlistServices(){
        var store=mock(PlanStore.class);var bookings=mock(BookingOrderPlacer.class);var waitlist=mock(UserWaitlistService.class);
        var redis=mock(StringRedisTemplate.class);var values=mock(ValueOperations.class);var manager=mock(PlatformTransactionManager.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq("plan:lock:50"),anyString(),eq(Duration.ofMinutes(5)))).thenReturn(true);
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        var plan=new PlanStore.Plan(50,7,"fixture","体能",1,1,1,NOW.toLocalDate(),"","session",NOW);
        when(store.plan(50,false)).thenReturn(plan);when(store.plan(50,true)).thenReturn(plan);
        when(store.items(50)).thenReturn(List.of(new PlanStore.Item(1,1,4,2,"",1,10L,20L,1,NOW,null,null)));
        BaseContext.setUserId(7L);
        try{
            var service=new PlanExecutionService(store,bookings,waitlist,mock(MemberFreezePolicy.class),redis,manager,new ObjectMapper(),CLOCK);
            var result=service.abandon(50,"fixture");
            assertEquals(3,result.status());
            verify(store).abandon(plan,"fixture"); verifyNoInteractions(bookings,waitlist);
        }finally{BaseContext.clear();}
    }
}
