package com.classfit.extension.ai;

import com.classfit.extension.ai.ChatProtocol.Location;
import com.classfit.extension.ai.ChatProtocol.Source;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface AgentToolPort {
    List<Map<String, Object>> searchSchedules(Integer type, LocalDate date, String timeRange, Location location);
    Map<String, Object> availability(long scheduleId);
    Map<String, Object> usableAssets(long userId);
    Integer points(long userId);
    Knowledge searchKnowledge(String query, boolean useVectors);

    record Knowledge(List<Source> sources, List<String> passages, boolean degraded) {}
}
