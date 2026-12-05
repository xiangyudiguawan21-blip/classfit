package com.classfit.controller.user;

import com.classfit.dto.CoachCheckinDTO;
import com.classfit.dto.PageQueryDTO;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.CoachWorkbenchService;
import com.classfit.vo.CoachCheckinVO;
import com.classfit.vo.CoachScheduleVO;
import com.classfit.vo.CoachStudentVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/coach")
@RequiredArgsConstructor
public class CoachWorkbenchController {
    private final CoachWorkbenchService service;

    @GetMapping("/schedule/today")
    public Result<PageResult<CoachScheduleVO>> schedules(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            PageQueryDTO page) {
        return Result.success(service.schedules(date, page));
    }

    @GetMapping("/schedule/{id}/students")
    public Result<PageResult<CoachStudentVO>> students(@PathVariable Long id,
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        PageQueryDTO pagination = new PageQueryDTO();
        pagination.setPage(page);
        pagination.setPageSize(pageSize);
        return Result.success(service.students(id, status, pagination));
    }


    @PostMapping("/checkin")
    public Result<CoachCheckinVO> checkin(@Valid @RequestBody CoachCheckinDTO dto) {
        return Result.success(service.checkin(dto));
    }
}
