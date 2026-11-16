package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.classfit.entity.Coach;
import com.classfit.entity.User;
import com.classfit.exception.BusinessException;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.dto.CoachPageQueryDTO;
import com.classfit.dto.CoachSaveDTO;
import com.classfit.dto.CoachStatusDTO;
import com.classfit.mapper.CoachMapper;
import com.classfit.mapper.UserMapper;
import com.classfit.service.CoachService;
import com.classfit.vo.CoachPageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class CoachServiceImpl extends ServiceImpl<CoachMapper, Coach> implements CoachService {

    private final CoachMapper coachMapper;
    private final UserMapper userMapper;
    private final BCryptPasswordEncoder passwordEncoder;

    /**
     * 分页查询教练列表
     */
    public PageResult<CoachPageVO> pageQuery(CoachPageQueryDTO coachPageQueryDTO) {
        Page<CoachPageVO> page = new Page<>(coachPageQueryDTO.getPage(), coachPageQueryDTO.getPageSize());
        IPage<CoachPageVO> result = coachMapper.selectCoachPage(page, coachPageQueryDTO);
        return PageUtil.toPageResult(result);
    }

    /**
     * 新增或修改教练
     */
    @Transactional(rollbackFor = Exception.class)
    public String saveCoach(CoachSaveDTO coachSaveDTO) {
        User user = null;
        String initialPassword = null;

        if (coachSaveDTO.getUserId() != null) {
            // 关联已有账号
            user = userMapper.selectById(coachSaveDTO.getUserId());
            if (user == null) throw new BusinessException(1003, "关联的账号不存在");
            if (user.getRole() == 1) throw new BusinessException(1003, "该用户已是教练");

            // 校验是否已有教练档案
            if (this.count(new LambdaQueryWrapper<Coach>().eq(Coach::getUserId, user.getId())) > 0) {
                throw new BusinessException(1003, "该账号已绑定教练档案");
            }

            user.setRole(1);
            userMapper.updateById(user);

        } else if (coachSaveDTO.getPhone() != null && !coachSaveDTO.getPhone().isEmpty()) {
            // 创建新账号
            user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getPhone, coachSaveDTO.getPhone()));
            if (user != null) {
                throw new BusinessException(1003, "该手机号已注册，请传入 userId 关联");
            }

            user = new User();
            user.setPhone(coachSaveDTO.getPhone());
            initialPassword = "ClassFit@123";
            user.setPassword(passwordEncoder.encode(initialPassword));
            user.setNickname(coachSaveDTO.getRealName());
            user.setRole(1); // 教练
            user.setStatus(1);
            userMapper.insert(user);
        } else {
            throw new BusinessException(1003, "请提供 userId 或 手机号");
        }

        Coach coach = new Coach();
        BeanUtils.copyProperties(coachSaveDTO, coach);
        coach.setUserId(user.getId());
        coach.setStatus(coachSaveDTO.getStatus() == null ? 1 : coachSaveDTO.getStatus());
        coach.setRating(new BigDecimal("5.00"));
        coach.setReviewCount(0);
        this.save(coach);

        return initialPassword;
    }

    /**
     * 更新教练信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCoach(CoachSaveDTO dto) {
        if (dto.getId() == null) throw new BusinessException(1003, "教练ID不能为空");
        Coach exist = this.getById(dto.getId());
        if (exist == null) throw new BusinessException(1003, "教练不存在");

        Coach update = new Coach();
        BeanUtils.copyProperties(dto, update);
        // 不允许修改关联账号
        update.setUserId(null);
        this.updateById(update);
    }

    /**
     * 修改教练状态
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer changeStatus(CoachStatusDTO coachStatusDTO) {
        Coach coach = this.getById(coachStatusDTO.getId());
        if (coach == null) throw new BusinessException(1003, "教练不存在");
        if (coach.getStatus().equals(coachStatusDTO.getStatus())) return 0;

        Coach update = new Coach();
        update.setId(coachStatusDTO.getId());
        update.setStatus(coachStatusDTO.getStatus());
        this.updateById(update);

        // 联动：停用教练，未开售/可约场次置 4
        // 由于 CourseSchedule 还没建，这里先返回 0 占位，稍后在 ScheduleServiceImpl 中完善
        return 0;
    }
}