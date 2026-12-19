package com.interviewstar.interview.model.vo.reports;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 当前用户薄弱点视图，不暴露其他用户数据或逻辑删除标记。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserWeakPointVO {

    private Long id;
    private String topic;
    private BigDecimal latestScore;
    private Integer hitCount;
    private Integer wrongCount;
    private LocalDateTime lastSeen;
}
