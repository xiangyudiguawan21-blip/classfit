package com.classfit.controller.admin;

import com.classfit.dto.ReviewQueryDTO.AdminQuery;
import com.classfit.dto.ReviewStatusDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.ReviewService;
import com.classfit.vo.ReviewVO.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/review")
@RequiredArgsConstructor
@Tag(name = "评价审核")
public class AdminReviewController {
    private final ReviewService reviews;

    @GetMapping("/page")
    @Operation(summary = "评价审核分页", description = "默认查看待审核评价。可按状态、课程、教练、星级和内容筛选。")
    public Result<PageResult<AdminItem>> page(@Valid @ParameterObject AdminQuery dto) {
        return Result.success(reviews.adminPage(dto));
    }

    @PutMapping("/status")
    @Operation(summary = "发布或隐藏评价", description = "评价 ID 从审核分页获取。状态 1 为发布，状态 2 为隐藏，隐藏时必填原因。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "发布", value = "{\"id\":\"1847362910283747301\",\"status\":1}"),
                            @ExampleObject(name = "隐藏",
                                    value = "{\"id\":\"1847362910283747301\",\"status\":2,\"reason\":\"包含广告信息\"}")
                    })))
    public Result<Audited> audit(@Valid @RequestBody ReviewStatusDTO dto) {
        return Result.success(reviews.audit(dto));
    }
}
