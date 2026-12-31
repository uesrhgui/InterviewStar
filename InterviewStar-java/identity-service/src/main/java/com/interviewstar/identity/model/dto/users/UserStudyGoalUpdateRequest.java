package com.interviewstar.identity.model.dto.users;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import java.time.LocalDate;
import lombok.Data;

/**
 * 用户求职冲刺目标创建或更新请求参数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserStudyGoalUpdateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "目标岗位方向不能为空")
    @Size(max = 128, message = "目标岗位方向不能超过 128 个字符")
    private String targetRole;

    private LocalDate targetDate;

    @NotNull(message = "每日计划刷题数量不能为空")
    @Min(value = 1, message = "每日计划刷题数量需在 1 到 100 之间")
    @Max(value = 100, message = "每日计划刷题数量需在 1 到 100 之间")
    private Integer dailyGoal;
}
