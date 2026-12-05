package com.classfit.controller.user;

import com.classfit.dto.OnsaleQueryDTO;
import com.classfit.dto.ScheduleListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.UserScheduleService;
import com.classfit.vo.AvailabilityVO;
import com.classfit.vo.OnsaleListVO;
import com.classfit.vo.ScheduleDetailVO;
import com.classfit.vo.ScheduleListVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/schedule")
@RequiredArgsConstructor
@Tag(name = "小程序课表接口")
public class UserScheduleController {

    private final UserScheduleService userScheduleService;

    /**
     * 课表列表（3.3.1，公开；携带 token 返回 myBookingStatus）
     */
    @GetMapping("/list")
    @Operation(summary = "课表列表")
    public Result<PageResult<ScheduleListVO>> list(@ParameterObject ScheduleListQueryDTO dto) {
        return Result.success(userScheduleService.page(dto));
    }

    /**
     * 即将开售列表（3.3.2，公开）
     */
    @GetMapping("/onsale")
    @Operation(summary = "即将开售列表")
    public Result<OnsaleListVO> onsale(@ParameterObject OnsaleQueryDTO dto) {
        return Result.success(userScheduleService.onsale(dto));
    }

    /**
     * 场次详情（3.3.3，公开；携带 token 返回我的预约/候补状态）
     */
    @GetMapping("/{id}")
    @Operation(summary = "场次详情")
    public Result<ScheduleDetailVO> detail(@PathVariable Long id) {
        return Result.success(userScheduleService.detail(id));
    }

    /**
     * 场次实时余量（3.3.4，公开；携带 token 返回候补排位）
     */
    @GetMapping("/{id}/availability")
    @Operation(summary = "场次实时余量")
    public Result<AvailabilityVO> availability(@PathVariable Long id) {
        return Result.success(userScheduleService.availability(id));
    }
}
