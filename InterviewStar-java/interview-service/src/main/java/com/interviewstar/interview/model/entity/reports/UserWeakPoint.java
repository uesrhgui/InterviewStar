package com.interviewstar.interview.model.entity.reports;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.interview.common.persistence.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户长期薄弱点实体，供面试规划只读加载及 Phase 8 复习闭环使用。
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
    private Long userId;
    private String topic;
    private BigDecimal latestScore;
    private Integer hitCount;
    private Integer wrongCount;
    private LocalDateTime lastSeen;
}
