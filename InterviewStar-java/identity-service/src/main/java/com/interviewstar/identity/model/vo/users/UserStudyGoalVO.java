package com.interviewstar.identity.model.vo.users;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户求职冲刺目标响应视图。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserStudyGoalVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Boolean configured;

    private String targetRole;

    private LocalDate targetDate;

    private Integer dailyGoal;

    private LocalDateTime updatedAt;
}
