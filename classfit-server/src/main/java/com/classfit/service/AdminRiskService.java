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
import java.util.regex.Pattern;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminRiskService {
    private static final Pattern IPV4 = Pattern.compile("^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}$");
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
                query, ipPattern, LocalDateTime.now(clock)), AdminRiskService::mask);
    }

    private static AdminRiskLogVO mask(AdminRiskLogVO row) {
        String nickname = row.getNickname();
        if (nickname != null && !nickname.isBlank()) {
            int count = nickname.codePointCount(0, nickname.length());
            row.setNickname(count == 1 ? "＊" : nickname.substring(0, nickname.offsetByCodePoints(0, 1)) + "＊");
        }
        String device = row.getDeviceId();
        if (device != null && !device.isBlank()) {
            int count = device.codePointCount(0, device.length());
            row.setDeviceId("••••" + (count > 4 ? device.substring(device.offsetByCodePoints(0, count - 4)) : ""));
        }
        String ip = row.getIp();
        if (ip != null && !ip.isBlank()) {
            row.setIp(IPV4.matcher(ip).matches() ? ip.split("\\.")[0] + "." + ip.split("\\.")[1] + ".*.*" : "••••");
        }
        if (row.getRequestPath() != null) {
            row.setRequestPath(row.getRequestPath().split("[?#]", 2)[0]);
        }
        return row;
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
