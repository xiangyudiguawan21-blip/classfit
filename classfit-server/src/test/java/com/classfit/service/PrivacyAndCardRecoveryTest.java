package com.classfit.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.config.CardPriceProperties;
import com.classfit.context.BaseContext;
import com.classfit.dto.AdminRiskPageQueryDTO;
import com.classfit.dto.CardListQueryDTO;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.vo.AdminRiskLogVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PrivacyAndCardRecoveryTest {
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"),ZoneOffset.UTC);
    private static final LocalDateTime NOW=LocalDateTime.now(CLOCK);
    private static final long CARD=2133593655138955266L;
    private final MembershipCardMapper cards=mock(MembershipCardMapper.class);
    private final PaymentOrderMapper payments=mock(PaymentOrderMapper.class);
    private final DeductionRecordMapper deductions=mock(DeductionRecordMapper.class);
    private final UserCardService service=new UserCardService(cards,deductions,payments,mock(UserMapper.class),mock(CardPriceProperties.class),CLOCK);

    @BeforeEach void configure(){
        var assistant=new MapperBuilderAssistant(new MybatisConfiguration(),"");
        for(var type:List.of(MembershipCard.class,PaymentOrder.class,DeductionRecord.class)) TableInfoHelper.initTableInfo(assistant,type);
        BaseContext.setUserId(7L);
    }
    @AfterEach void clear(){BaseContext.clear();}

    private MembershipCard card(long id,int state){
        var c=new MembershipCard();c.setId(id);c.setUserId(7L);c.setStatus(state);c.setType(1);
        c.setTotalCredits(10);c.setUsedCredits(0);return c;
    }
    private PaymentOrder pending(){
        var p=new PaymentOrder();p.setId(8L);p.setBizId(CARD);p.setUserId(7L);p.setStatus(0);p.setBizType(1);
        p.setOrderNo("P-fixture");p.setCreateTime(NOW.minusMinutes(5));return p;
    }

    @Test void riskResponseMasksAtServiceBoundaryAndPreservesFiltersAndIds() throws Exception{
        var mapper=mock(AdminRiskMapper.class);
        var a=new AdminRiskLogVO();a.setId("2133593655138955266");a.setUserId("2133593655138955267");
        a.setNickname("FixtureName");a.setDeviceId("device-fixture-1234");a.setIp("192.0.2.75");a.setRequestPath("/booking?opaque=fixture");
        var b=new AdminRiskLogVO();b.setNickname("X");b.setDeviceId("abc");b.setIp("2001:db8::1");
        var c=new AdminRiskLogVO();
        var page=new Page<AdminRiskLogVO>(1,20,3);page.setRecords(List.of(a,b,c));
        var query=new AdminRiskPageQueryDTO();query.setIp("192.0.");query.setDeviceId("device-fixture-1234");
        when(mapper.selectPage(any(),eq(query),eq("192.0.%"),eq(NOW))).thenReturn(page);
        var result=new AdminRiskService(mapper,CLOCK).page(query);
        assertEquals(3,result.getTotal());
        assertEquals("F＊",a.getNickname());assertEquals("••••1234",a.getDeviceId());assertEquals("192.0.*.*",a.getIp());
        assertEquals("/booking",a.getRequestPath());assertEquals("2133593655138955266",a.getId());
        assertEquals("＊",b.getNickname());assertEquals("••••",b.getDeviceId());assertEquals("••••",b.getIp());assertNull(c.getIp());
        String body=new ObjectMapper().writeValueAsString(result);
        assertFalse(body.contains("FixtureName")||body.contains("device-fixture-1234")||body.contains("192.0.2.75")||body.contains("opaque="));
        assertEquals("device-fixture-1234",query.getDeviceId());
    }

    @Test void listAndDetailRecoverSameValidPaymentOnlyForPendingCard(){
        var waiting=card(CARD,0);var active=card(CARD+1,1);
        var page=new Page<MembershipCard>(1,10,2);page.setRecords(List.of(waiting,active));
        when(cards.selectPage(any(Page.class),any())).thenReturn(page);
        when(cards.selectById(CARD)).thenReturn(waiting);
        when(payments.selectList(any())).thenAnswer(inv->{
            LambdaQueryWrapper<PaymentOrder> filter=inv.getArgument(0);
            String sql=filter.getSqlSegment();
            assertTrue(sql.contains("user_id")&&sql.contains("biz_type")&&sql.contains("status")&&sql.contains("biz_id")&&sql.contains("create_time"));
            assertTrue(filter.getParamNameValuePairs().values().containsAll(List.of(7L,1,0,CARD,NOW.minusMinutes(15))));
            return List.of(pending());
        });
        var result=service.list(new CardListQueryDTO()).getRecords();
        assertEquals("P-fixture",result.get(0).paymentOrderNo());assertEquals(NOW.plusMinutes(10),result.get(0).payExpireTime());
        assertNull(result.get(1).paymentOrderNo());assertNull(result.get(1).payExpireTime());
        var detail=service.detail(CARD);
        assertEquals(result.get(0).paymentOrderNo(),detail.paymentOrderNo());assertEquals(result.get(0).payExpireTime(),detail.payExpireTime());
        verify(payments,times(2)).selectList(any());
    }

    @Test void noLiveOrderOrForeignCardCannotExposePayment(){
        var c=card(CARD,0);when(cards.selectById(CARD)).thenReturn(c);
        when(payments.selectList(any())).thenReturn(List.of());
        var detail=service.detail(CARD);
        assertNull(detail.paymentOrderNo());assertNull(detail.payExpireTime());
        c.setUserId(9L);
        assertEquals(1002,assertThrows(BusinessException.class,()->service.detail(CARD)).getCode());
        verify(payments,times(1)).selectList(any());
    }
}
