package com.interviewstar.admin.model.entity.reports;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.admin.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户薄弱点只读投影，供系统总览统计薄弱点总量。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("user_weak_point")
public class UserWeakPoint extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
}
