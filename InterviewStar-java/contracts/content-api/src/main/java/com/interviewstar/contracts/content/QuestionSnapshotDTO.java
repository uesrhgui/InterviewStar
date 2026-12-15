package com.interviewstar.contracts.content;

import java.util.List;

/**
 * 面试和报告使用的只读题目快照。
 *
 * @param id 题目 ID
 * @param title 题目标题
 * @param content 题目正文
 * @param referenceAnswer 参考答案
 * @param questionType 题型
 * @param difficulty 难度
 * @param tags 标签
 * @param ownerType 归属类型
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record QuestionSnapshotDTO(
        Long id,
        String title,
        String content,
        String referenceAnswer,
        String questionType,
        String difficulty,
        List<String> tags,
        String ownerType) {
}
