package com.classfit.extension.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class ChatProtocol {
    private ChatProtocol() {}

    public record Location(@NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
                           @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude) {}
    public record Request(@NotBlank(message = "消息长度需在 1~2000 字符之间") @Size(max = 2000) String message,
                          @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String sessionId,
                          @Pattern(regexp = "book|plan|knowledge") String scene, @Valid Location location, Boolean stream) {}
    public record Event(String type, Object data) {}
    public record ToolCall(String tool, Map<String, Object> arguments) {}
    public record Source(String docId, String title, double score) {}
    public record Message(String messageId, String role, String content, List<ToolCall> toolCalls,
                          List<Source> sources, LocalDateTime createTime) {}
    public record SessionRow(String sessionId, String title, String lastMessage, int messageCount,
                             LocalDateTime lastActiveTime, LocalDateTime createTime) {}
    public record Sessions(int total, int pages, List<SessionRow> records, String wsTicket) {}
    public record History(String sessionId, boolean hasMore, List<Message> messages) {}
    public record Deleted(String sessionId, boolean deleted) {}
    public record Reply(String sessionId, String messageId, String answer, Object plan,
                        List<ToolCall> toolCalls, List<Source> sources, List<String> suggestions, List<Event> events) {}
    public record ReplyEnvelope(int code, String msg, Reply data) {}
}
