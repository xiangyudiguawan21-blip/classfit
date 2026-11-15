package com.classfit.controller.admin;
import com.classfit.annotation.AuditLog;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.dto.VenuePageQueryDTO;
import com.classfit.dto.VenueSaveDTO;
import com.classfit.dto.VenueStatusDTO;
import com.classfit.vo.VenuePageVO;
import com.classfit.service.VenueService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/venue")
@RequiredArgsConstructor
@Tag(name="场馆管理接口")
public class VenueController {
    private final VenueService venueService;

    /*
     * 分页查询场馆信息
     */
    @AuditLog(action = "VENUE_PAGE", targetType = "venue")
    @GetMapping("/page")
    public Result<PageResult<VenuePageVO>> page(VenuePageQueryDTO dto) {
        return Result.success(venueService.pageQuery(dto));
    }

    /**
     * 添加场馆信息
     */
    @AuditLog(action = "VENUE_CREATE", targetType = "venue")
    @PostMapping
    public Result<Void> save(@Valid @RequestBody VenueSaveDTO dto) {
        venueService.saveVenue(dto);
        return Result.success(null);
    }

    /**
     * 修改场馆信息
     */

    @AuditLog(action = "VENUE_UPDATE", targetType = "venue")
    @PutMapping
    public Result<Void> update(@Valid @RequestBody VenueSaveDTO dto) {
        venueService.updateVenue(dto);
        return Result.success(null);
    }

    /**
     * 修改场馆状态
     */
    @AuditLog(action = "VENUE_STATUS", targetType = "venue")
    @PutMapping("/status")
    public Result<Integer> changeStatus(@Valid @RequestBody VenueStatusDTO dto) {
        return Result.success(venueService.changeStatus(dto));
    }
}