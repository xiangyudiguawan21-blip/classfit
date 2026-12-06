package com.classfit.controller.user;

import com.classfit.dto.NotificationListQueryDTO;
import com.classfit.dto.NotificationReadDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.NotificationService;
import com.classfit.vo.NotificationVO.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/notification")
@RequiredArgsConstructor
@Tag(name = "消息通知")
public class NotificationController {
    private final NotificationService notifications;

    @GetMapping("/list")
    @Operation(summary = "查询站内消息", description = "仅查询本人消息。类型支持逗号分隔，查询列表不会标记已读。")
    public Result<PageResult<Item>> list(@ParameterObject NotificationListQueryDTO dto) {
        return Result.success(notifications.list(dto));
    }

    @PutMapping("/read")
    @Operation(summary = "标记消息已读", description = "指定消息与全部已读二选一，只有全部已读时可按类型筛选。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "标记指定消息", value = "{\"ids\":[\"1847362910283747601\"]}"),
                            @ExampleObject(name = "标记全部预约成功消息", value = "{\"all\":true,\"type\":5}")
                    })))
    public Result<Read> read(@Valid @RequestBody NotificationReadDTO dto) {
        return Result.success(notifications.read(dto));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "查询未读消息数", description = "返回总数及类型 1~6 的未读数。")
    public Result<Unread> unread() {
        return Result.success(notifications.unread());
    }
}
