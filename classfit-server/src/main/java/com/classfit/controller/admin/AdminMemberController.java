package com.classfit.controller.admin;

import com.classfit.dto.AdminMemberPageQueryDTO;
import com.classfit.dto.AdminMemberStatusDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.AdminMemberService;
import com.classfit.vo.AdminMemberVO.Changed;
import com.classfit.vo.AdminMemberVO.Row;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/user")
@RequiredArgsConstructor
@Tag(name = "会员管理")
public class AdminMemberController {
    private final AdminMemberService members;

    @GetMapping("/page")
    @Operation(summary = "会员分页", description = "支持按手机号、昵称、角色和状态筛选。只有明确指定 role=2 时才展示管理员。")
    public Result<PageResult<Row>> page(@Valid @ParameterObject AdminMemberPageQueryDTO dto) {
        return Result.success(members.page(dto));
    }

    @PutMapping("/status")
    @Operation(summary = "更新会员账号状态",
            description = "用会员分页返回的 ID。status=0 禁用，status=1 启用。省略 freezeUntil 保留原值，传 null 解除冻结，也可单独调整 creditScore。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "解除预约冻结",
                                    value = "{\"id\":\"1847362910283746305\",\"status\":1,\"freezeUntil\":null,\"reason\":\"已核实，解除冻结\"}"),
                            @ExampleObject(name = "禁用账号",
                                    value = "{\"id\":\"1847362910283746305\",\"status\":0,\"reason\":\"异常账号处理\"}"),
                            @ExampleObject(name = "启用账号并修正信用分",
                                    value = "{\"id\":\"1847362910283746305\",\"status\":1,\"creditScore\":90,\"reason\":\"人工复核\"}")
                    })))
    public Result<Changed> changeStatus(@Valid @RequestBody AdminMemberStatusDTO dto) {
        return Result.success(members.changeStatus(dto));
    }
}
