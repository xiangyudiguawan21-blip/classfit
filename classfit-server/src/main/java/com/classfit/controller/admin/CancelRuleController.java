package com.classfit.controller.admin;

import com.classfit.config.CancelRuleOpenApiConfiguration;
import com.classfit.dto.CancelRuleUpdateDTO;
import com.classfit.result.Result;
import com.classfit.service.CancelRuleService;
import com.classfit.vo.CancelRuleVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/cancel-rule")
@RequiredArgsConstructor
@Tag(name = "取消规则管理")
public class CancelRuleController {
    private final CancelRuleService rules;

    @GetMapping("/list")
    @Operation(summary = "查询取消规则列表", description = "按距开课小时数降序返回全部规则，包括已停用的档位。")
    public Result<CancelRuleVO.Listing> list() {
        return Result.success(rules.list());
    }

    @PutMapping
    @Operation(summary = "批量保存取消规则",
            description = "全量覆盖。请先查询列表并保留需要更新的 ID，省略的规则将移除。必须有启用的 0 小时档。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(name = "开发库三档示例",
                            value = CancelRuleOpenApiConfiguration.REQUEST_EXAMPLE))))
    public Result<CancelRuleVO.Saved> update(@Valid @RequestBody CancelRuleUpdateDTO dto) {
        return Result.success(rules.replace(dto.rules()));
    }
}
