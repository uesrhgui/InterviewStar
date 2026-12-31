package com.interviewstar.identity.service.users.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.interviewstar.identity.common.exception.BusinessException;
import com.interviewstar.identity.common.exception.ErrorCode;
import com.interviewstar.identity.mapper.users.UserStudyGoalMapper;
import com.interviewstar.identity.model.dto.users.UserStudyGoalUpdateRequest;
import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.entity.users.UserStudyGoal;
import com.interviewstar.identity.model.vo.users.UserStudyGoalVO;
import com.interviewstar.identity.service.users.UserStudyGoalService;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户求职冲刺目标服务实现，基于 user_study_goal 唯一键保证单用户单记录幂等读写。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class UserStudyGoalServiceImpl implements UserStudyGoalService {

    private static final String DEFAULT_TARGET_ROLE = "Java / AI 后端工程师";
    private static final int DEFAULT_DAILY_GOAL = 5;
    private static final int MAX_ROLE_LENGTH = 128;

    private final UserStudyGoalMapper studyGoalMapper;

    /**
     * 查询当前登录用户的求职冲刺目标；若数据库尚未创建记录，返回 configured=false 的默认推荐值。
     *
     * @param loginUser 当前登录用户
     * @return 求职冲刺目标视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    public UserStudyGoalVO getStudyGoal(User loginUser) {
        requireLoginUser(loginUser);
        UserStudyGoal entity = studyGoalMapper.selectOne(new QueryWrapper<UserStudyGoal>()
                .eq("user_id", loginUser.getId()));
        if (entity == null) {
            UserStudyGoalVO fallback = new UserStudyGoalVO();
            fallback.setConfigured(false);
            fallback.setTargetRole(DEFAULT_TARGET_ROLE);
            fallback.setTargetDate(null);
            fallback.setDailyGoal(DEFAULT_DAILY_GOAL);
            fallback.setUpdatedAt(null);
            return fallback;
        }
        return toView(entity);
    }

    /**
     * 幂等创建或更新当前登录用户的求职冲刺目标，支持将可选目标日期清空为 null。
     *
     * @param loginUser 当前登录用户
     * @param request 目标更新请求
     * @return 更新后的求职冲刺目标视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserStudyGoalVO upsertStudyGoal(User loginUser, UserStudyGoalUpdateRequest request) {
        requireLoginUser(loginUser);
        if (request == null || request.getTargetRole() == null || request.getTargetRole().isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "目标岗位方向不能为空");
        }
        String trimmedRole = request.getTargetRole().trim();
        if (trimmedRole.length() > MAX_ROLE_LENGTH) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "目标岗位方向不能超过 128 个字符");
        }
        Integer dailyGoal = request.getDailyGoal();
        if (dailyGoal == null || dailyGoal < 1 || dailyGoal > 100) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "每日计划刷题数量需在 1 到 100 之间");
        }

        UserStudyGoal existing = studyGoalMapper.selectOne(new QueryWrapper<UserStudyGoal>()
                .eq("user_id", loginUser.getId()));
        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            UserStudyGoal created = new UserStudyGoal();
            created.setUserId(loginUser.getId());
            created.setTargetRole(trimmedRole);
            created.setTargetDate(request.getTargetDate());
            created.setDailyQuestionGoal(dailyGoal);
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            try {
                studyGoalMapper.insert(created);
                return toView(created);
            } catch (DuplicateKeyException duplicate) {
                updateExistingRow(loginUser.getId(), trimmedRole, request, dailyGoal, now);
            }
        } else {
            updateExistingRow(loginUser.getId(), trimmedRole, request, dailyGoal, now);
        }

        UserStudyGoal refreshed = studyGoalMapper.selectOne(new QueryWrapper<UserStudyGoal>()
                .eq("user_id", loginUser.getId()));
        if (refreshed == null) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "求职冲刺目标保存失败");
        }
        return toView(refreshed);
    }

    /**
     * 按 user_id 更新已有冲刺目标记录，显式写入 target_date 以支持置空。
     *
     * @param userId 用户 ID
     * @param trimmedRole 去空白后的目标岗位
     * @param request 更新请求
     * @param dailyGoal 每日计划题量
     * @param now 当前时间
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private void updateExistingRow(Long userId, String trimmedRole,
                                   UserStudyGoalUpdateRequest request, Integer dailyGoal,
                                   LocalDateTime now) {
        int affected = studyGoalMapper.update(null, new UpdateWrapper<UserStudyGoal>()
                .eq("user_id", userId)
                .set("target_role", trimmedRole)
                .set("target_date", request.getTargetDate())
                .set("daily_question_goal", dailyGoal)
                .set("updated_at", now));
        if (affected != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "求职冲刺目标更新失败");
        }
    }

    /**
     * 校验登录用户实体有效。
     *
     * @param loginUser 当前登录用户
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private void requireLoginUser(User loginUser) {
        if (loginUser == null || loginUser.getId() == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
    }

    /**
     * 将持久化实体转换为前端视图。
     *
     * @param entity 用户求职冲刺目标实体
     * @return 求职冲刺目标视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private UserStudyGoalVO toView(UserStudyGoal entity) {
        UserStudyGoalVO view = new UserStudyGoalVO();
        view.setConfigured(true);
        view.setTargetRole(entity.getTargetRole());
        view.setTargetDate(entity.getTargetDate());
        view.setDailyGoal(entity.getDailyQuestionGoal());
        view.setUpdatedAt(entity.getUpdatedAt());
        return view;
    }
}
