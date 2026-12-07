package com.classfit.controller.user;

import com.classfit.context.BaseContext;
import com.classfit.exception.BusinessException;
import com.classfit.extension.ai.ChatProtocol.*;
import com.classfit.extension.ai.ChatService;
import com.classfit.extension.ai.ChatStore;
import com.classfit.extension.ai.ChatWorkers;
import com.classfit.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
@Validated
@Tag(name = "AI 助手")
public class ChatController {
    private final ChatStore store;
    private final ChatService chat;
    private final ChatWorkers workers;

    @PostMapping
    @Operation(summary = "AI 对话", description = "默认返回 SSE。Swagger 调试可传 stream=false 查看完整响应。场景可填 book、plan 或 knowledge。",
            responses = @ApiResponse(responseCode = "200", description = "对话响应或降级事件",
                    content = {
                            @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ReplyEnvelope.class)),
                            @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE, schema = @Schema(type = "string"))
                    }),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = """
                            {"message":"训练后为什么要拉伸？","scene":"knowledge","stream":false}
                            """))))
    public Object chat(@Valid @RequestBody Request request, HttpServletResponse response) {
        long user = BaseContext.getUserId();
        var turn = store.start(user, request.sessionId());
        if (Boolean.FALSE.equals(request.stream())) {
            var reply = chat.run(user, request, turn, event -> {});
            var result = Result.success(reply);
            if (reply.events().stream().anyMatch(event -> "error".equals(event.type()))) {
                result.setCode(1501);
                result.setMsg("AI 服务降级，已切换基础检索");
            }
            return result;
        }
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        SseEmitter emitter = new SseEmitter(150000L);
        var heartbeat = workers.heartbeat(() -> {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException e) {
                emitter.complete();
            }
        });
        try {
            workers.submit(() -> {
                try {
                    chat.run(user, request, turn, event -> send(emitter, event));
                } catch (RuntimeException e) {
                    try {
                        send(emitter, new Event("error", Map.of("code", 1501, "message", "对话暂不可用", "recoverable", true)));
                    } catch (RuntimeException ignored) {
                        // 请求可能已断开。
                    }
                } finally {
                    heartbeat.cancel(false);
                    emitter.complete();
                }
            });
        } catch (RejectedExecutionException e) {
            heartbeat.cancel(false);
            store.unlock(turn);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            throw new BusinessException(1208, "系统繁忙，请稍后重试");
        }
        emitter.onCompletion(() -> heartbeat.cancel(false));
        emitter.onTimeout(() -> heartbeat.cancel(false));
        emitter.onError(e -> heartbeat.cancel(false));
        return emitter;
    }

    private static void send(SseEmitter emitter, Event event) {
        try {
            emitter.send(SseEmitter.event().name(event.type()).data(event.data(), MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @GetMapping("/sessions")
    @Operation(summary = "AI 会话列表", description = "返回最近活跃会话及 5 分钟内有效的一次性 WebSocket 票据。")
    public Result<Sessions> sessions(@RequestParam(defaultValue = "1") @Min(1) int page,
                                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return Result.success(store.list(BaseContext.getUserId(), page, pageSize, BaseContext.getJti()));
    }

    @GetMapping("/history")
    @Operation(summary = "AI 会话历史", description = "最多保留最近十轮，可通过 beforeMessageId 向前读取。")
    public Result<History> history(@RequestParam @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String sessionId,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
                                   @RequestParam(required = false) @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String beforeMessageId) {
        return Result.success(store.history(BaseContext.getUserId(), sessionId, limit, beforeMessageId));
    }

    @DeleteMapping("/session/{sessionId}")
    @Operation(summary = "删除 AI 会话", description = "删除会话历史及列表索引。")
    public Result<Deleted> delete(@PathVariable @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String sessionId) {
        return Result.success(store.delete(BaseContext.getUserId(), sessionId));
    }
}
