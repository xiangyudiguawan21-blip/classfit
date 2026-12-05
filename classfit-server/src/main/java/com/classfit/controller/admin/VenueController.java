package com.classfit.controller.admin;

import com.classfit.annotation.AuditLog;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.dto.VenuePageQueryDTO;
import com.classfit.dto.VenueSaveDTO;
import com.classfit.dto.VenueStatusDTO;
import com.classfit.dto.VenueUpdateDTO;
import com.classfit.vo.StatusChangeVO;
import com.classfit.vo.VenuePageVO;
import com.classfit.vo.VenueSaveVO;
import com.classfit.service.VenueService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/venue")
@RequiredArgsConstructor
@Tag(name="场馆管理接口")
public class VenueController {

    private final VenueService venueService;

    @AuditLog(action = "VENUE_PAGE", targetType = "venue")
    @GetMapping("/page")
    @Operation(summary="场馆分页查询")
    public Result<PageResult<VenuePageVO>> page(@ParameterObject VenuePageQueryDTO venuePageQueryDTO) {
        return Result.success(venueService.pageQuery(venuePageQueryDTO));
    }

    @AuditLog(action = "VENUE_CREATE", targetType = "venue")
    @Operation(summary="场馆新增")
    @PostMapping
    public Result<VenueSaveVO> save(@Valid @RequestBody VenueSaveDTO venueSaveDTO) {
        return Result.success(venueService.saveVenue(venueSaveDTO));
    }

    @AuditLog(action = "VENUE_UPDATE", targetType = "venue")
    @Operation(summary="场馆修改")
    @PutMapping
    public Result<Void> update(@Valid @RequestBody VenueUpdateDTO dto) {
        venueService.updateVenue(dto);
        return Result.success(null);
    }

    @AuditLog(action = "VENUE_STATUS", targetType = "venue")
    @Operation(summary="场馆状态修改")
    @PutMapping("/status")
    public Result<StatusChangeVO> changeStatus(@Valid @RequestBody VenueStatusDTO venueStatusDTO) {
        return Result.success(venueService.changeStatus(venueStatusDTO));
    }
}