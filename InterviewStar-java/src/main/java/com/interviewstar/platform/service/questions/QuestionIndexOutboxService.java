package com.interviewstar.platform.service.questions;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.mapper.questions.QuestionIndexOutboxMapper;
import com.interviewstar.platform.model.entity.questions.QuestionIndexOutbox;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 题目索引 outbox 写入服务，强制在调用方数据库事务内记录索引变化。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class QuestionIndexOutboxService {

    private final QuestionIndexOutboxMapper outboxMapper;

    /**
     * 写入题目 UPSERT 事件及对应内容哈希。
     *
     * @param questionId 题目 ID
     * @param contentHash 当前内容哈希，删除以外的变化可不为空
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordUpsert(Long questionId, String contentHash) {
        saveEvent(questionId, "UPSERT", contentHash);
    }

    /**
     * 写入题目 DELETE 事件。
     *
     * @param questionId 题目 ID
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDelete(Long questionId) {
        saveEvent(questionId, "DELETE", null);
    }

    /**
     * 构造并持久化一个待处理索引事件。
     *
     * @param questionId 题目 ID
     * @param eventType UPSERT 或 DELETE
     * @param contentHash 内容哈希
     */
    private void saveEvent(Long questionId, String eventType, String contentHash) {
        QuestionIndexOutbox event = new QuestionIndexOutbox();
        event.setQuestionId(questionId);
        event.setEventType(eventType);
        event.setContentHash(contentHash);
        event.setStatus("PENDING");
        event.setRetryCount(0);
        if (outboxMapper.insert(event) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "索引事件写入失败");
        }
    }
}
