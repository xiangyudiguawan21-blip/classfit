package com.classfit.controller.user;

import com.classfit.dto.VenueListQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.UserVenueService;
import com.classfit.vo.VenueDetailVO;
import com.classfit.vo.VenueListVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/venue")
@RequiredArgsConstructor
@Tag(name = "小程序场馆接口")
public class UserVenueController {

    private final UserVenueService userVenueService;

    /**
     * 场馆列表（3.2.1，公开）
     */
    @GetMapping("/list")
    @Operation(summary = "场馆列表")
    public Result<PageResult<VenueListVO>> list(@ParameterObject VenueListQueryDTO dto) {
        return Result.success(userVenueService.page(dto));
    }

    /**
     * 场馆详情（3.2.2，公开）
     */
    @GetMapping("/{id}")
    @Operation(summary = "场馆详情")
    public Result<VenueDetailVO> detail(@PathVariable Long id,
                                        @RequestParam(required = false) BigDecimal longitude,
                                        @RequestParam(required = false) BigDecimal latitude) {
        return Result.success(userVenueService.detail(id, longitude, latitude));
    }
}
