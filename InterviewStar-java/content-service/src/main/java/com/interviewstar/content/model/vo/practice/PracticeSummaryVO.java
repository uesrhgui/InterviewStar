package com.interviewstar.content.model.vo.practice;

import java.io.Serializable;
import lombok.Data;

/**
 * 当前登录用户全局刷题掌握度、收藏、错题与笔记数量汇总视图。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class PracticeSummaryVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long masteredCount = 0L;

    private Long fuzzyCount = 0L;

    private Long reviewCount = 0L;

    private Long favoriteCount = 0L;

    private Long mistakeCount = 0L;

    private Long noteCount = 0L;
}
