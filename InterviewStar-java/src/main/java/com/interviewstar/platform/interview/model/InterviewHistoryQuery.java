package com.interviewstar.platform.interview.model;

import java.time.LocalDate;
import lombok.Data;

/**
 * 面试历史查询条件，支持岗位关键词、状态、创建时间范围和分页。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class InterviewHistoryQuery {

    private String position;
    private String status;
    private LocalDate startDate;
    private LocalDate endDate;
    private int page = 1;
    private int size = 20;
}
