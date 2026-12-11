package com.interviewstar.platform.rag;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.mapper.questions.QuestionBankMapper;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionIndexOutboxMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.metrics.PlatformMetrics;
import com.interviewstar.platform.model.entity.questions.QuestionIndexOutbox;
import com.interviewstar.platform.model.vo.questions.QuestionVO;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 题目索引 outbox 消费者，以条件状态更新抢占事件并执行幂等索引、有限退避和超时恢复。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class IndexOutboxWorker {

    private final QuestionIndexOutboxMapper outboxMapper;
    private final QuestionMapper questionMapper;
    private final QuestionBankMapper bankMapper;
    private final QuestionBankQuestionMapper relationMapper;
    private final MilvusQuestionIndex milvusIndex;
    private final Bm25IndexManager bm25IndexManager;
    private final IndexRebuildService rebuildService;
    private final PlatformProperties properties;
    private final PlatformMetrics metrics;

    /**
     * 创建 outbox 消费者并复用现有题库 Mapper 与派生索引组件。
     *
     * @param outboxMapper outbox Mapper
     * @param questionMapper 题目 Mapper
     * @param bankMapper 题库 Mapper
     * @param relationMapper 关系 Mapper
     * @param milvusIndex Milvus 索引
     * @param bm25IndexManager BM25 索引管理器
     * @param rebuildService 全量重建服务
     * @param properties 平台配置
     * @param metrics 指标组件
     */
    public IndexOutboxWorker(QuestionIndexOutboxMapper outboxMapper,
                             QuestionMapper questionMapper,
                             QuestionBankMapper bankMapper,
                             QuestionBankQuestionMapper relationMapper,
                             MilvusQuestionIndex milvusIndex,
                             Bm25IndexManager bm25IndexManager,
                             IndexRebuildService rebuildService,
                             PlatformProperties properties,
                             PlatformMetrics metrics) {
        this.outboxMapper = outboxMapper;
        this.questionMapper = questionMapper;
        this.bankMapper = bankMapper;
        this.relationMapper = relationMapper;
        this.milvusIndex = milvusIndex;
        this.bm25IndexManager = bm25IndexManager;
        this.rebuildService = rebuildService;
        this.properties = properties;
        this.metrics = metrics;
    }

    /**
     * 条件抢占并处理一批到期事件，返回成功数量；重建期间暂停避免覆盖全量快照。
     *
     * @return 本轮成功处理的事件数量
     */
    @Scheduled(cron = "${platform.rag.outbox-cron:0/5 * * * * *}")
    public int processPending() {
        if (rebuildService.isRebuilding()) {
            return 0;
        }
        int processed = 0;
        for (QuestionIndexOutbox candidate : findDispatchableEvents()) {
            synchronized (rebuildService) {
                if (rebuildService.isRebuilding()) {
                    break;
                }
                if (claim(candidate) && processClaimed(candidate)) {
                    processed++;
                }
            }
        }
        try {
            metrics.setOutboxBacklog(outboxMapper.selectCount(
                    new QueryWrapper<QuestionIndexOutbox>().ne("status", "DONE")));
        } catch (Exception exception) {
            log.warn("[RAG:outbox] 积压指标更新失败: {}", exception.getMessage());
        }
        return processed;
    }

    /**
     * 查询待处理、到期失败重试和超时 PROCESSING 事件。
     *
     * @return 当前批次候选事件
     */
    private List<QuestionIndexOutbox> findDispatchableEvents() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime staleBefore = now.minus(properties.getRag().getProcessingTimeout());
        int maxRetries = properties.getRag().getMaxRetries();
        QueryWrapper<QuestionIndexOutbox> query = new QueryWrapper<>();
        query.and(outer -> outer
                .and(pending -> pending.eq("status", "PENDING")
                        .and(time -> time.isNull("next_retry_at").or().le("next_retry_at", now)))
                .or(failed -> failed.eq("status", "FAILED").lt("retry_count", maxRetries)
                        .and(time -> time.isNull("next_retry_at").or().le("next_retry_at", now)))
                .or(stale -> stale.eq("status", "PROCESSING").lt("updated_at", staleBefore)));
        query.orderByAsc("id").last("LIMIT " + properties.getRag().getOutboxBatchSize());
        return outboxMapper.selectList(query);
    }

    /**
     * 使用原状态和原更新时间为条件抢占事件，避免重复 worker 同时处理。
     *
     * @param candidate 候选事件
     * @return 抢占成功返回 true
     */
    private boolean claim(QuestionIndexOutbox candidate) {
        UpdateWrapper<QuestionIndexOutbox> update = new UpdateWrapper<>();
        update.eq("id", candidate.getId()).eq("status", candidate.getStatus());
        if ("PROCESSING".equals(candidate.getStatus())) {
            update.eq("updated_at", candidate.getUpdatedAt());
        }
        update.set("status", "PROCESSING").set("updated_at", LocalDateTime.now());
        return outboxMapper.update(null, update) == 1;
    }

    /**
     * 处理已抢占事件并闭合为 DONE 或带退避的 FAILED。
     *
     * @param event 已抢占事件
     * @return 处理成功返回 true
     */
    private boolean processClaimed(QuestionIndexOutbox event) {
        try {
            if ("DELETE".equals(event.getEventType())) {
                deleteFromIndexes(event.getQuestionId());
            } else {
                Optional<QuestionIndexDocument> document = loadCurrentDocument(event.getQuestionId());
                if (document.isPresent()) {
                    milvusIndex.upsert(document.get());
                    bm25IndexManager.upsert(document.get());
                } else {
                    deleteFromIndexes(event.getQuestionId());
                }
            }
            markDone(event.getId());
            return true;
        } catch (Exception exception) {
            markFailed(event, exception);
            log.warn("[RAG:outbox] 事件 {} 处理失败: {}", event.getId(), exception.getMessage());
            return false;
        }
    }

    /**
     * 从两路派生索引幂等删除题目。
     *
     * @param questionId 题目 ID
     */
    private void deleteFromIndexes(Long questionId) {
        milvusIndex.delete(questionId);
        bm25IndexManager.delete(questionId);
    }

    /**
     * 从 MySQL 当前事实构造可索引文档，无可检索题库关系时返回空。
     *
     * @param questionId 题目 ID
     * @return 当前有效文档
     */
    private Optional<QuestionIndexDocument> loadCurrentDocument(Long questionId) {
        Question question = questionMapper.selectById(questionId);
        if (question == null) {
            return Optional.empty();
        }
        List<QuestionBankQuestion> relations = relationMapper.selectList(
                new QueryWrapper<QuestionBankQuestion>().eq("question_id", questionId));
        if (relations.isEmpty()) {
            return Optional.empty();
        }
        List<Long> relationBankIds = relations.stream().map(QuestionBankQuestion::getQuestionBankId).toList();
        Map<Long, QuestionBank> banks = bankMapper.selectBatchIds(relationBankIds).stream()
                .collect(Collectors.toMap(QuestionBank::getId, Function.identity()));
        List<Long> visibleBankIds = relationBankIds.stream()
                .map(banks::get)
                .filter(bank -> isIndexable(bank, question))
                .map(QuestionBank::getId)
                .distinct()
                .toList();
        if (visibleBankIds.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(toDocument(question, visibleBankIds));
    }

    /**
     * 判断题库是否与题目归属兼容且处于 AI 可检索状态。
     *
     * @param bank 题库
     * @param question 题目
     * @return 可索引返回 true
     */
    private boolean isIndexable(QuestionBank bank, Question question) {
        if (bank == null) {
            return false;
        }
        if ("SYSTEM".equals(question.getOwnerType())) {
            return "SYSTEM".equals(bank.getOwnerType())
                    && "PUBLIC".equals(bank.getVisibility()) && "READY".equals(bank.getStatus());
        }
        return "USER".equals(question.getOwnerType()) && "USER".equals(bank.getOwnerType())
                && question.getOwnerId() != null && question.getOwnerId().equals(bank.getOwnerId())
                && !"DISABLED".equals(bank.getStatus());
    }

    /**
     * 将 MySQL 题目转换为带稳定 ID 和完整权限元数据的索引文档。
     *
     * @param question 题目实体
     * @param bankIds 可检索题库 ID
     * @return 索引文档
     */
    private QuestionIndexDocument toDocument(Question question, List<Long> bankIds) {
        QuestionVO view = QuestionVO.objToVo(question);
        return QuestionIndexDocument.builder()
                .id("q_" + question.getId())
                .questionId(question.getId())
                .title(question.getTitle())
                .content(question.getContent())
                .answer(question.getAnswer())
                .questionType(question.getQuestionType())
                .difficulty(question.getDifficulty())
                .tags(view.getTagList())
                .skills(view.getSkillList())
                .ownerType(question.getOwnerType())
                .ownerId(question.getOwnerId())
                .visibility("SYSTEM".equals(question.getOwnerType()) ? "PUBLIC" : "PRIVATE")
                .bankIds(bankIds)
                .contentHash(question.getContentHash())
                .build();
    }

    /**
     * 将事件标记为完成并清除重试信息。
     *
     * @param eventId 事件 ID
     */
    private void markDone(Long eventId) {
        UpdateWrapper<QuestionIndexOutbox> update = new UpdateWrapper<>();
        update.eq("id", eventId).eq("status", "PROCESSING")
                .set("status", "DONE").set("next_retry_at", null).set("last_error", null)
                .set("updated_at", LocalDateTime.now());
        outboxMapper.update(null, update);
    }

    /**
     * 记录有限指数退避，达到上限后保留 FAILED 且不再调度。
     *
     * @param event 当前事件
     * @param exception 处理异常
     */
    private void markFailed(QuestionIndexOutbox event, Exception exception) {
        int retryCount = event.getRetryCount() + 1;
        int maxRetries = properties.getRag().getMaxRetries();
        LocalDateTime nextRetry = null;
        if (retryCount < maxRetries) {
            long multiplier = 1L << Math.min(retryCount - 1, 10);
            nextRetry = LocalDateTime.now().plus(properties.getRag().getRetryBackoff().multipliedBy(multiplier));
        }
        String message = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
        if (message.length() > 2048) {
            message = message.substring(0, 2048);
        }
        UpdateWrapper<QuestionIndexOutbox> update = new UpdateWrapper<>();
        update.eq("id", event.getId()).eq("status", "PROCESSING")
                .set("status", "FAILED").set("retry_count", retryCount)
                .set("next_retry_at", nextRetry).set("last_error", message)
                .set("updated_at", LocalDateTime.now());
        outboxMapper.update(null, update);
    }
}
