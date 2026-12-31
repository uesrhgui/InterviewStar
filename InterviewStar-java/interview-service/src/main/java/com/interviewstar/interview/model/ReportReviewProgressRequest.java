package com.interviewstar.interview.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 评估报告靶向复习计划完成勾选进度更新请求。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class ReportReviewProgressRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "已完成复习主题列表不能为空")
    @Size(max = 100, message = "已完成复习主题数量不能超过 100 项")
    private List<String> completedTopics;
}
