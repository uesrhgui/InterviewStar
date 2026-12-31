package com.interviewstar.identity.model.entity.users;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户求职冲刺目标持久化实体，对应 user_study_goal 表，按 user_id 唯一记录目标岗位、目标日期与每日计划题量。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("user_study_goal")
public class UserStudyGoal implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String targetRole;

    private LocalDate targetDate;

    private Integer dailyQuestionGoal;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
