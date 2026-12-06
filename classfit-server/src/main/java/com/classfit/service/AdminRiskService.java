package com.classfit.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.AdminRiskPageQueryDTO;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.AdminRiskMapper;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.vo.AdminRiskLogVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminRiskService {
    private final AdminRiskMapper risks;
    private final Clock clock;

    public PageResult<AdminRiskLogVO> page(AdminRiskPageQueryDTO query) {
        String userId = query.getUserId();
        if (userId != null && new BigInteger(userId).bitLength() > Long.SIZE) {
            throw new BusinessException(1003, "userId 超出范围");
        }
        LocalDateTime start = query.getStartTime();
        LocalDateTime end = query.getEndTime();
        if (start != null && end != null && (end.isBefore(start) || end.isAfter(start.plusDays(30)))) {
            throw new BusinessException(1003, "结束时间须不早于起始时间，查询范围不得超过 30 天");
        }

        String ip = query.getIp();
        String ipPattern = ip == null || ip.isBlank() ? null
                : ip.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return PageUtil.toPageResult(risks.selectPage(new Page<>(query.getPage(), query.getPageSize()),
                query, ipPattern, LocalDateTime.now(clock)));
    }

    @Transactional
    public int archiveBatch(LocalDateTime cutoff, int batchSize) {
        List<String> ids = risks.lockArchiveBatch(cutoff, batchSize);
        if (ids.isEmpty()) {
            return 0;
        }
        if (risks.copyToArchive(ids) != ids.size() || risks.removeArchived(ids) != ids.size()) {
            throw new IllegalStateException("风控日志归档条数不一致");
        }
        return ids.size();
    }
}
