package com.interviewstar.contracts.content;

import java.util.List;

/**
 * 批量题目快照查询请求。
 *
 * @param userId 当前用户 ID
 * @param questionIds 题目 ID 列表
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record QuestionBatchQueryRequest(Long userId, List<Long> questionIds) {
}
