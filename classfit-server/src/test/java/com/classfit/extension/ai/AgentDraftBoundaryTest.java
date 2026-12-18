package com.classfit.extension.ai;

import com.classfit.dto.PlanDTO;
import com.classfit.exception.BusinessException;
import com.classfit.support.PlanDrafts;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AgentDraftBoundaryTest {
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"),ZoneOffset.UTC);
    private static final LocalDateTime NOW=LocalDateTime.now(CLOCK);
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();

    @Test void modelCannotCallMutationToolOrGenerateUnrequestedDraft() {
        var store=mock(ChatStore.class);
        var model=mock(ChatModel.class);
        var tools=mock(AgentToolPort.class);
        var drafts=mock(ChatDraftWriter.class);
        when(model.configured()).thenReturn(true);
        when(model.round(anyList(),anyList(),any())).thenReturn(
                new ChatModel.Answer("","",List.of(new ChatModel.Invocation("a","cancel_booking","{}"),new ChatModel.Invocation("b","build_plan_draft","{}"))),
                new ChatModel.Answer("","",List.of()));
        var service=new ChatService(json,CLOCK,store,model,tools,drafts);
        var reply=service.run(7L,new ChatProtocol.Request("查询课程","session","book",null,false),
                new ChatStore.Turn("session",true,"lease",List.of()),event->{});
        assertTrue(reply.toolCalls().isEmpty());
        assertNull(reply.plan());
        verifyNoInteractions(tools,drafts);
        verify(store).unlock(any());
    }

    @Test void draftWriterStoresOwnerAndPayloadForThirtyMinutesAndEnforcesOwnerAndExpiry() throws Exception {
        var redis=mock(StringRedisTemplate.class);
        var validator=mock(Validator.class);
        var values=mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(validator.validate(any(PlanDTO.Item.class))).thenReturn(Set.of());
        var writer=new ChatDraftWriter(CLOCK,validator,json,redis);
        var input=new ChatDraftWriter.Input("fixture","体能",1,List.of(new PlanDTO.Item(1,"力量",2,"")));
        var preview=writer.write(7L,"session",input);
        assertEquals(NOW.plusMinutes(30),preview.expireAt());
        var key="ai:draft:7:"+preview.draftId();
        verify(redis).execute(argThat((RedisScript<Long> s)->s.getScriptAsString().contains("'EX', 1800")),
                eq(List.of(key,"ai:draft:owner:"+preview.draftId())),anyString(),eq("7"));
        var drafts=new PlanDrafts(redis,json,CLOCK);
        var valid=new PlanDrafts.Draft(7L,input.name(),input.goal(),input.weeks(),input.items(),"session",preview.expireAt());
        when(values.get(key)).thenReturn(json.writeValueAsString(valid));
        assertEquals(valid,drafts.require(7L,preview.draftId()));
        when(values.get("ai:draft:owner:"+preview.draftId())).thenReturn("7");
        assertEquals(1002,assertThrows(BusinessException.class,()->drafts.require(8L,preview.draftId())).getCode());
        var expired=new PlanDrafts.Draft(7L,input.name(),input.goal(),1,input.items(),"session",NOW);
        when(values.get(key)).thenReturn(json.writeValueAsString(expired));
        assertEquals(1003,assertThrows(BusinessException.class,()->drafts.require(7L,preview.draftId())).getCode());
    }
}
