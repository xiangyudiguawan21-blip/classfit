package com.classfit.controller.admin;

import com.classfit.dto.PointsDTO.CreateGoods;
import com.classfit.dto.PointsDTO.EditGoods;
import com.classfit.dto.PointsDTO.GoodsQuery;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.AdminPointsGoodsService;
import com.classfit.vo.PointsVO.GoodsCreated;
import com.classfit.vo.PointsVO.PointsGoodsRow;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/points-goods")
@RequiredArgsConstructor
@Tag(name = "积分商品")
public class AdminPointsGoodsController {
    private final AdminPointsGoodsService service;

    @GetMapping("/page")
    @Operation(summary = "积分商品分页", description = "支持按上下架状态和商品名筛选。stock 为总库存，exchangedNum 为已兑换数量。")
    public Result<PageResult<PointsGoodsRow>> page(@Valid @ParameterObject GoodsQuery query) {
        return Result.success(service.page(query));
    }

    @PostMapping
    @Operation(summary = "新增积分商品", description = "couponId 填可发放的券模板 ID。status 省略时默认下架。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = """
                            {"name":"积分兑换满减券","costPoints":100,"couponId":"7001","stock":30,"status":1}
                            """))))
    public Result<GoodsCreated> create(@Valid @RequestBody CreateGoods request) {
        return Result.success(service.create(request));
    }

    @PutMapping
    @Operation(summary = "编辑积分商品", description = "stock 为总库存，不能小于已兑换数量。status=0 下架，status=1 上架。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = """
                            {"id":"填写商品分页返回的ID","stock":50,"status":1}
                            """))))
    public Result<Void> edit(@Valid @RequestBody EditGoods request) {
        service.edit(request);
        return Result.success(null);
    }
}
