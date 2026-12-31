package com.interviewstar.identity.service.users;

import com.interviewstar.identity.model.dto.users.UserStudyGoalUpdateRequest;
import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.vo.users.UserStudyGoalVO;

/**
 * 用户求职冲刺目标服务，负责查询与幂等保存个人备战岗位、冲刺截止日期和每日计划刷题量。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface UserStudyGoalService {

    /**
     * 查询当前登录用户的求职冲刺目标；尚未配置时返回默认推荐视图且不写入空记录。
     *
     * @param loginUser 当前登录用户
     * @return 求职冲刺目标视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    UserStudyGoalVO getStudyGoal(User loginUser);

    /**
     * 创建或更新当前登录用户的求职冲刺目标。
     *
     * @param loginUser 当前登录用户
     * @param request 目标更新请求
     * @return 保存后的求职冲刺目标视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    UserStudyGoalVO upsertStudyGoal(User loginUser, UserStudyGoalUpdateRequest request);
}
