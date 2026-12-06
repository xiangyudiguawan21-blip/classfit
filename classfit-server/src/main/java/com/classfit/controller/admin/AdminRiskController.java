package com.classfit.controller.admin;

import com.classfit.dto.AdminRiskPageQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.AdminRiskService;
import com.classfit.vo.AdminRiskLogVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/risk")
@RequiredArgsConstructor
@Tag(name = "风控日志")
public class AdminRiskController {
    private final AdminRiskService risks;

    @GetMapping("/list")
    @Operation(summary = "风控日志列表",
            description = "查询未归档的风控命中记录，所有筛选条件同时生效，按命中时间倒序。"
                    + "同时传入起止时间时，跨度最多 30 天。等级 3 记录展示关联账号的当前预约冻结状态。",
            parameters = {
                    @Parameter(name = "userId", in = ParameterIn.QUERY, description = "用户 ID，按字符串填写"),
                    @Parameter(name = "ip", in = ParameterIn.QUERY, description = "IP 地址前缀，支持 IPv4 和 IPv6", example = "120.55."),
                    @Parameter(name = "deviceId", in = ParameterIn.QUERY, description = "设备指纹，精确匹配"),
                    @Parameter(name = "action", in = ParameterIn.QUERY, description = "触发动作，如 booking、coupon、group-buy、login"),
                    @Parameter(name = "level", in = ParameterIn.QUERY, description = "风险等级，1 观察，2 限流，3 拉黑"),
                    @Parameter(name = "startTime", in = ParameterIn.QUERY, description = "北京时间起始时间（含）",
                            schema = @Schema(type = "string"), example = "2026-10-01 00:00:00"),
                    @Parameter(name = "endTime", in = ParameterIn.QUERY, description = "北京时间截止时间（含）",
                            schema = @Schema(type = "string"), example = "2026-10-30 23:59:59"),
                    @Parameter(name = "page", in = ParameterIn.QUERY, description = "页码，默认 1"),
                    @Parameter(name = "pageSize", in = ParameterIn.QUERY, description = "每页条数，默认 20，最大 100")
            })
    public Result<PageResult<AdminRiskLogVO>> list(@Valid @ParameterObject AdminRiskPageQueryDTO query) {
        return Result.success(risks.page(query));
    }
}
