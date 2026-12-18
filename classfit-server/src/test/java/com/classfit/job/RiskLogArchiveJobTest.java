package com.classfit.job;

import com.classfit.mapper.AdminRiskMapper;
import com.classfit.service.AdminRiskService;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.time.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class RiskLogArchiveJobTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime CUTOFF = LocalDateTime.now(CLOCK).minusDays(90);

    @Test void archivesInBatchesUntilShortBatchAtNinetyDayCutoff() {
        AdminRiskService risks = mock(AdminRiskService.class);
        when(risks.archiveBatch(CUTOFF, 500)).thenReturn(500, 2);
        new RiskLogArchiveJob(risks, CLOCK).archive();
        verify(risks, times(2)).archiveBatch(CUTOFF, 500);
    }

    @Test void copiesBeforeDeletingAndCommitsOnlyMatchingCount() {
        AdminRiskMapper mapper = mock(AdminRiskMapper.class);
        var manager = mock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(status);
        AdminRiskService service = proxy(mapper, manager);
        List<String> ids = List.of("2133615446922211329", "2133615446922211330");
        when(mapper.lockArchiveBatch(CUTOFF, 500)).thenReturn(ids);
        when(mapper.copyToArchive(ids)).thenReturn(2);
        when(mapper.removeArchived(ids)).thenReturn(2);
        assertEquals(2, service.archiveBatch(CUTOFF, 500));
        var order = inOrder(mapper, manager);
        order.verify(manager).getTransaction(any());
        order.verify(mapper).lockArchiveBatch(CUTOFF, 500);
        order.verify(mapper).copyToArchive(ids);
        order.verify(mapper).removeArchived(ids);
        order.verify(manager).commit(status);
    }

    @Test void partialCopyRollsBackWithoutDeleting() {
        AdminRiskMapper mapper = mock(AdminRiskMapper.class);
        var manager = mock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(status);
        var ids = List.of("2133615446922211329");
        when(mapper.lockArchiveBatch(CUTOFF, 500)).thenReturn(ids);
        assertThrows(IllegalStateException.class, () -> proxy(mapper, manager).archiveBatch(CUTOFF, 500));
        verify(mapper, never()).removeArchived(anyList());
        verify(manager).rollback(status);
        verify(manager, never()).commit(any());
    }

    private AdminRiskService proxy(AdminRiskMapper mapper, PlatformTransactionManager manager) {
        var factory = new ProxyFactory(new AdminRiskService(mapper, CLOCK));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        return (AdminRiskService) factory.getProxy();
    }
}
