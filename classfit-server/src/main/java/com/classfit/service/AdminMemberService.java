package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.AdminMemberPageQueryDTO;
import com.classfit.dto.AdminMemberStatusDTO;
import com.classfit.entity.OperationLog;
import com.classfit.entity.User;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.AdminMemberMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.mapper.UserMapper;
import com.classfit.result.PageResult;
import com.classfit.support.MpSessionEpoch;
import com.classfit.utils.PageUtil;
import com.classfit.vo.AdminMemberVO.Changed;
import com.classfit.vo.AdminMemberVO.Row;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AdminMemberService {
    private final AdminMemberMapper members;
    private final UserMapper users;
    private final OperationLogMapper logs;
    private final MpSessionEpoch sessions;
    private final Clock clock;

    public PageResult<Row> page(AdminMemberPageQueryDTO dto) {
        return PageUtil.toPageResult(members.selectPage(new Page<>(dto.getPage(), dto.getPageSize()), dto));
    }

    @Transactional
    public Changed changeStatus(AdminMemberStatusDTO dto) {
        User user = users.selectOne(Wrappers.<User>lambdaQuery()
                .eq(User::getId, dto.getId()).last("FOR UPDATE"));
        if (user == null) {
            throw new BusinessException(1003, "用户不存在");
        }
        if (user.getRole() == 2) {
            throw new BusinessException(1002, "不可操作管理员账号");
        }

        int status = dto.getStatus();
        int score = Objects.requireNonNullElse(dto.getCreditScore(), user.getCreditScore());
        LocalDateTime freeze = dto.hasFreezeUntil() ? dto.getFreezeUntil() : user.getFreezeUntil();
        if (dto.getFreezeUntil() != null && status != 1) {
            throw new BusinessException(1003, "设置冻结截止时间时账号状态须为正常");
        }
        if (status == user.getStatus() && score == user.getCreditScore() && Objects.equals(freeze, user.getFreezeUntil())) {
            return new Changed(user.getId(), status, freeze, score);
        }
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        if (dto.getFreezeUntil() != null && !dto.getFreezeUntil().isAfter(now)) {
            throw new BusinessException(1003, "冻结截止时间必须晚于当前时间");
        }

        var update = Wrappers.<User>lambdaUpdate().eq(User::getId, user.getId())
                .set(User::getStatus, status).set(User::getFreezeUntil, freeze).set(User::getCreditScore, score)
                .set(User::getUpdateTime, now);
        boolean disabling = status == 0 && user.getStatus() != 0;
        boolean enablingLegacyAccount = status == 1 && user.getStatus() == 0 && sessions.current(user) == 0;
        if (disabling || enablingLegacyAccount) {
            update.set(User::getExtJson, sessions.revoke(user));
        }
        users.update(null, update);
        String detail = "状态 %d → %d；冻结截止 %s → %s；信用分 %d → %d；原因：%s".formatted(
                user.getStatus(), status, user.getFreezeUntil(), freeze, user.getCreditScore(), score,
                dto.getReason().strip());
        logs.insert(OperationLog.builder().operatorId(BaseContext.getUserId()).operatorRole(2).operatorName("admin")
                .action("USER_STATUS").targetType("user").targetId(user.getId()).detail(detail)
                .requestPath("/admin/user/status").requestMethod("PUT").createTime(now).build());

        return new Changed(user.getId(), status, freeze, score);
    }
}
