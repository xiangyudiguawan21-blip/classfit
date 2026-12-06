package com.classfit.controller.user;

import com.classfit.dto.ReviewQueryDTO.MineQuery;
import com.classfit.dto.ReviewQueryDTO.PublicQuery;
import com.classfit.dto.ReviewSubmitDTO;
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
@RequestMapping("/review")
@RequiredArgsConstructor
@Tag(name = "课后评价")
public class UserReviewController {
    private final ReviewService reviews;

    @PostMapping
    @Operation(summary = "提交课后评价", description = "使用本人已完成预约的 ID，每笔预约只能评价一次。提交后等待审核。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(name = "匿名评价",
                            value = """
                                    {"bookingId":"1847362910283746801","rating":5,
                                      "content":"教练讲解清楚，节奏合适","tags":["氛围好","讲解清楚"],"anonymous":true}
                                    """))))
    public Result<Submitted> submit(@Valid @RequestBody ReviewSubmitDTO dto) {
        return Result.success(reviews.submit(dto));
    }

    @GetMapping("/list")
    @Operation(summary = "公开查询评价", description = "至少填课程 ID 或教练 ID。仅显示已发布评价，登录时可判断是否为本人评价。当前只支持文字和标签。")
    public Result<PageResult<PublicItem>> list(@Valid @ParameterObject PublicQuery dto) {
        return Result.success(reviews.published(dto));
    }

    @GetMapping("/my")
    @Operation(summary = "我的评价", description = "可按状态筛选，0 待审核、1 已发布、2 已隐藏。")
    public Result<PageResult<MineItem>> mine(@Valid @ParameterObject MineQuery dto) {
        return Result.success(reviews.mine(dto));
    }
}
