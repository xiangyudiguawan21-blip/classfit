package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.classfit.constant.RedisConstant;
import com.classfit.entity.Coach;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.User;
import com.classfit.exception.BusinessException;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.dto.CoachPageQueryDTO;
import com.classfit.dto.CoachSaveDTO;
import com.classfit.dto.CoachStatusDTO;
import com.classfit.dto.CoachUpdateDTO;
import com.classfit.mapper.CoachMapper;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.UserMapper;
import com.classfit.service.CoachService;
import com.classfit.vo.CoachPageVO;
import com.classfit.vo.CoachSaveVO;
import com.classfit.vo.StatusChangeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CoachServiceImpl extends ServiceImpl<CoachMapper, Coach> implements CoachService {

    private final CoachMapper coachMapper;
    private final UserMapper userMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final BCryptPasswordEncoder passwordEncoder;

    /**
     * 分页查询教练列表（手机号脱敏）
     */
    public PageResult<CoachPageVO> pageQuery(CoachPageQueryDTO coachPageQueryDTO) {
        Page<CoachPageVO> page = new Page<>(coachPageQueryDTO.getPage(), coachPageQueryDTO.getPageSize());
        IPage<CoachPageVO> result = coachMapper.selectCoachPage(page, coachPageQueryDTO);
        result.getRecords().forEach(this::maskPhone);
        return PageUtil.toPageResult(result);
    }

    /**
     * 新增教练（4.4.2）：可关联已有账号或同时创建教练账号（默认密码 ClassFit@123）
     */
    @Transactional(rollbackFor = Exception.class)
    public CoachSaveVO saveCoach(CoachSaveDTO coachSaveDTO) {
        User user;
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
            initialPassword = (coachSaveDTO.getPassword() != null && !coachSaveDTO.getPassword().isBlank())
                    ? coachSaveDTO.getPassword().trim() : "ClassFit@123";
            if (initialPassword.length() < 6 || initialPassword.length() > 32) {
                throw new BusinessException(1003, "密码需 6~32 位");
            }
            user.setPassword(passwordEncoder.encode(initialPassword));
            user.setNickname(coachSaveDTO.getRealName());
            user.setRole(1); // 教练
            user.setStatus(1);
            userMapper.insert(user);
        } else {
            throw new BusinessException(1003, "请提供 userId 或 手机号");
        }

        int coachStatus = coachSaveDTO.getStatus() == null ? 1 : coachSaveDTO.getStatus();
        if (coachStatus != 0 && coachStatus != 1) throw new BusinessException(1003, "状态仅支持 0 或 1");

        Coach coach = new Coach();
        BeanUtils.copyProperties(coachSaveDTO, coach);
        coach.setUserId(user.getId());
        coach.setStatus(coachStatus);
        coach.setRating(new BigDecimal("5.00"));
        coach.setReviewCount(0);
        this.save(coach);

        CoachSaveVO vo = new CoachSaveVO();
        vo.setId(String.valueOf(coach.getId()));
        vo.setUserId(String.valueOf(user.getId()));
        vo.setRealName(coach.getRealName());
        vo.setPhone(user.getPhone());
        vo.setInitialPassword(initialPassword);
        return vo;
    }

    /**
     * 更新教练信息（4.4.3）：字段可选、未传保持原值；停用（status 1→0）与 4.4.4 保持同一联动语义
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCoach(CoachUpdateDTO dto) {
        Coach exist = this.getById(dto.getId());
        if (exist == null) throw new BusinessException(1003, "教练不存在");
        // 关联账号被禁用时不可编辑
        User user = userMapper.selectById(exist.getUserId());
        if (user != null && user.getStatus() != null && user.getStatus() == 0) {
            throw new BusinessException(1004, "关联账号已被禁用");
        }
        if (dto.getStatus() != null && dto.getStatus() != 0 && dto.getStatus() != 1) {
            throw new BusinessException(1003, "状态仅支持 0 或 1");
        }

        Coach update = new Coach();
        BeanUtils.copyProperties(dto, update);
        this.updateById(update);

        // 编辑中停用：未开售/可约场次同步置 4 已取消
        if (Integer.valueOf(0).equals(dto.getStatus()) && Integer.valueOf(1).equals(exist.getStatus())) {
            cancelSchedulesByCoach(exist.getId());
        }
    }

    /**
     * 教练在岗状态（4.4.4）：停用后未开售/可约场次置 4 已取消，返回 affectedSchedules
     * （已确认预约的退款与学员通知在 booking 模块实现后异步接入）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public StatusChangeVO changeStatus(CoachStatusDTO coachStatusDTO) {
        Coach coach = this.getById(coachStatusDTO.getId());
        if (coach == null) throw new BusinessException(1003, "教练不存在");

        StatusChangeVO vo = new StatusChangeVO();
        vo.setId(String.valueOf(coach.getId()));
        vo.setStatus(coach.getStatus());
        vo.setAffectedSchedules(0);
        if (coach.getStatus().equals(coachStatusDTO.getStatus())) {
            return vo; // 幂等：重复设置相同状态返回成功
        }

        if (coachStatusDTO.getStatus() == 1) {
            Coach update = new Coach();
            update.setId(coachStatusDTO.getId());
            update.setStatus(1);
            this.updateById(update);
            vo.setStatus(1);
            return vo;
        }

        if (coachStatusDTO.getStatus() == 0) {
            int affected = cancelSchedulesByCoach(coach.getId());
            Coach update = new Coach();
            update.setId(coachStatusDTO.getId());
            update.setStatus(0);
            this.updateById(update);
            vo.setStatus(0);
            vo.setAffectedSchedules(affected);
            return vo;
        }

        throw new BusinessException(1003, "状态仅支持 0 或 1");
    }

    /**
     * 停用联动：未开售/可约场次（status IN (0,1)）置 4 已取消并清空 Redis 库存，返回受影响场次数
     */
    private int cancelSchedulesByCoach(Long coachId) {
        List<CourseSchedule> pending = scheduleMapper.selectList(
                new LambdaQueryWrapper<CourseSchedule>()
                        .eq(CourseSchedule::getCoachId, coachId)
                        .in(CourseSchedule::getStatus, 0, 1));
        if (pending.isEmpty()) {
            return 0;
        }
        CourseSchedule update = new CourseSchedule();
        update.setStatus(4);
        UpdateWrapper<CourseSchedule> wrapper = new UpdateWrapper<>();
        wrapper.eq("coach_id", coachId).in("status", 0, 1);
        int count = scheduleMapper.update(update, wrapper);
        for (CourseSchedule schedule : pending) {
            stringRedisTemplate.delete(RedisConstant.SCHEDULE_STOCK_KEY + schedule.getId());
        }
        return count;
    }

    /**
     * 手机号脱敏：137****5678
     */
    private void maskPhone(CoachPageVO vo) {
        String phone = vo.getPhone();
        if (phone != null && phone.length() >= 7) {
            vo.setPhone(phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4));
        }
    }
}
