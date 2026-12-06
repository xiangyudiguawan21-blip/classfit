package com.classfit.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.classfit.context.BaseContext;
import com.classfit.entity.Coach;
import com.classfit.entity.User;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CoachMapper;
import com.classfit.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CoachAccess {
    private final CoachMapper coachMapper;
    private final UserMapper userMapper;

    public Coach currentCoach() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        User user = userMapper.selectById(userId);
        if (user == null || !Integer.valueOf(1).equals(user.getRole())) {
            throw new BusinessException(1002, "仅教练可访问");
        }
        Coach coach = coachMapper.selectOne(Wrappers.<Coach>lambdaQuery().eq(Coach::getUserId, userId));
        if (coach == null || !Integer.valueOf(1).equals(coach.getStatus())) {
            throw new BusinessException(1004, "教练已停用");
        }
        return coach;
    }
}
