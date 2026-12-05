package com.classfit.controller.user;

import com.classfit.dto.CoachCheckinDTO;
import com.classfit.dto.PageQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.CoachWorkbenchService;
import com.classfit.vo.CoachCheckinVO;
import com.classfit.vo.CoachScheduleVO;
import com.classfit.vo.CoachStudentVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/coach")
@RequiredArgsConstructor
@Tag(name = "小程序教练工作台接口")
@SecurityScheme(name = "coachBearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
        description = "使用教练账号通过 POST /user/login 获取的 token")
@SecurityRequirement(name = "coachBearer")
public class CoachWorkbenchController {
    private final CoachWorkbenchService service;

    @GetMapping("/schedule/today")
    @Operation(summary = "教练今日课表", description = "查询本人指定日期的排课，默认按北京时间取当天。")
    public Result<PageResult<CoachScheduleVO>> schedules(
            @Parameter(description = "排课日期，格式 yyyy-MM-dd", example = "2026-12-05")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @ParameterObject PageQueryDTO page) {
        return Result.success(service.schedules(date, page));
    }

    @GetMapping("/schedule/{id}/students")
    @Operation(summary = "场次学员名单", description = "查询本人场次的学员及核销状态，手机号脱敏返回。")
    public Result<PageResult<CoachStudentVO>> students(
            @Parameter(description = "场次 ID，从教练课表获取") @PathVariable Long id,
            @Parameter(description = "预约状态，多个值用逗号分隔。1 已确认，3 已完成，4 已爽约。默认 1,3",
                    example = "1,3") @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        PageQueryDTO pagination = new PageQueryDTO();
        pagination.setPage(page);
        pagination.setPageSize(pageSize);
        return Result.success(service.students(id, status, pagination));
    }

    @PostMapping("/checkin")
    @Operation(summary = "扫码核销与异常补核销",
            description = "常规核销使用 8 位核销码，在开课前后各 30 分钟内操作。补核销在常规窗口结束后 24 小时内操作，可传预约 ID，必须填写原因。省略 checkinType 时由服务端按当前时间判定。",
            parameters = @Parameter(name = "X-Device-Id", in = ParameterIn.HEADER, description = "客户端设备标识"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = {
                            @ExampleObject(name = "常规核销",
                                    value = """
                                            {"checkinCode":"CF8K2M9Q","checkinType":1}
                                            """),
                            @ExampleObject(name = "异常补核销",
                                    value = """
                                            {"bookingId":"1847362910283746801","checkinType":2,"reason":"现场设备离线，学员准时到课"}
                                            """)
                    })))
    public Result<CoachCheckinVO> checkin(@Valid @RequestBody CoachCheckinDTO dto) {
        return Result.success(service.checkin(dto));
    }
}
