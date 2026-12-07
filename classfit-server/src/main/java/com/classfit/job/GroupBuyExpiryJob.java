package com.classfit.job;

import com.classfit.mapper.GroupBuyStore;
import com.classfit.service.GroupBuyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class GroupBuyExpiryJob {
    private final GroupBuyStore groups;
    private final GroupBuyService service;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.group-buy-expiry-delay:5000}")
    public void expire() {
        for (Long id : groups.due(LocalDateTime.now(clock))) {
            try {
                service.expire(id);
            } catch (RuntimeException e) {
                log.warn("拼团超时处理失败，稍后重试 groupBuyId={}", id, e);
            }
        }
    }
}
