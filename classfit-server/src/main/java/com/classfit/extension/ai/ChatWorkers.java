package com.classfit.extension.ai;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.concurrent.*;

@Component
public class ChatWorkers {
    private final ExecutorService worker = new ThreadPoolExecutor(2, 8, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), task -> new Thread(task, "classfit-chat"));
    private final ScheduledThreadPoolExecutor heartbeat = new ScheduledThreadPoolExecutor(2,
            task -> new Thread(task, "classfit-chat-heartbeat"));

    public ChatWorkers() {
        heartbeat.setRemoveOnCancelPolicy(true);
    }

    public Future<?> submit(Runnable task) {
        return worker.submit(task);
    }

    public ScheduledFuture<?> heartbeat(Runnable task) {
        return heartbeat.scheduleAtFixedRate(task, 15, 15, TimeUnit.SECONDS);
    }

    @PreDestroy
    void shutdown() {
        heartbeat.shutdownNow();
        worker.shutdownNow();
    }
}
