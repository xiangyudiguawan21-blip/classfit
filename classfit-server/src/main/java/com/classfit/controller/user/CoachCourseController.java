package com.classfit.controller.user;

import com.classfit.dto.CoachCourseDTO.Create;
import com.classfit.dto.CoachCourseDTO.Edit;
import com.classfit.dto.CoachCourseDTO.Version;
import com.classfit.dto.CoachCoursePageDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.CoachCourseService;
import com.classfit.vo.CoachCourseVO.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/coach/course")
@RequiredArgsConstructor
@Tag(name = "教练课程管理")
public class CoachCourseController {
    private static final String VERSION_EXAMPLE = "{\"version\":0}";
    private final CoachCourseService courses;

    @GetMapping("/page")
    @Operation(summary = "我的课程分页", description = "仅查询本人课程，支持审核状态、上下架状态和课程名筛选。")
    public Result<PageResult<Summary>> page(@Valid @ParameterObject CoachCoursePageDTO dto) {
        return Result.success(courses.page(dto));
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询本人课程详情")
    public Result<Detail> detail(@Parameter(description = "课程 ID") @PathVariable Long id) {
        return Result.success(courses.detail(id));
    }

    @PostMapping
    @Operation(summary = "新建课程草稿",
            parameters = @Parameter(name = "X-Device-Id", in = ParameterIn.HEADER, description = "客户端设备标识"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(name = "新建草稿",
                            value = "{\"name\":\"核心力量训练\",\"type\":4,\"durationMinutes\":45}"))))
    public Result<Created> create(@Valid @RequestBody Create dto) {
        return Result.success(courses.create(dto));
    }

    @PutMapping
    @Operation(summary = "编辑草稿或已驳回课程", description = "使用 GET /coach/course/{id} 返回的 id 和最新 version。id 在 JSON 中加引号，防止长整数精度丢失。只需传要修改的字段；收到 1208 请先刷新详情。",
            parameters = @Parameter(name = "X-Device-Id", in = ParameterIn.HEADER, description = "客户端设备标识"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(name = "修改时长",
                            value = "{\"id\":\"1847362910283746603\",\"version\":0,\"durationMinutes\":60}"))))
    public Result<Changed> edit(@Valid @RequestBody Edit dto) {
        return Result.success(courses.edit(dto));
    }

    @PostMapping("/{id}/submit")
    @Operation(summary = "提交课程审核", description = "草稿或已驳回课程可提交。请求体中的 version 必须与 GET /coach/course/{id} 返回的 data.version 一致。示例 0 仅适用于从未编辑的新草稿。收到 1208 时请先重新查询详情。",
            parameters = @Parameter(name = "X-Device-Id", in = ParameterIn.HEADER, description = "客户端设备标识"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = VERSION_EXAMPLE))))
    public Result<Submitted> submit(@Parameter(description = "本人课程 ID") @PathVariable Long id,
                                    @Valid @RequestBody Version dto) {
        return Result.success(courses.submit(id, dto.version()));
    }

    @PostMapping("/{id}/withdraw")
    @Operation(summary = "撤回课程审核", description = "仅待审核课程可撤回。将提审结果或最新详情的 data.version 填入请求体，收到 1208 时请先重新查询详情。",
            parameters = @Parameter(name = "X-Device-Id", in = ParameterIn.HEADER, description = "客户端设备标识"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = "{\"version\":1}"))))
    public Result<Changed> withdraw(@Parameter(description = "本人课程 ID") @PathVariable Long id,
                                    @Valid @RequestBody Version dto) {
        return Result.success(courses.withdraw(id, dto.version()));
    }
}
