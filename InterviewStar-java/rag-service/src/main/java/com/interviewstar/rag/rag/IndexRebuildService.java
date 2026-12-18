package com.interviewstar.rag.rag;

import com.interviewstar.rag.config.PlatformProperties;
import com.interviewstar.rag.mapper.QuestionBankMapper;
import com.interviewstar.rag.mapper.QuestionBankQuestionMapper;
import com.interviewstar.rag.mapper.QuestionMapper;
import com.interviewstar.rag.metrics.PlatformMetrics;
import com.interviewstar.rag.model.entity.Question;
import com.interviewstar.rag.model.entity.QuestionBank;
import com.interviewstar.rag.model.entity.QuestionBankQuestion;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * 全量索引重建服务，从共享 MySQL 事实异步重建 Milvus 与 BM25，并使用 Redisson 锁互斥。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Service
public class IndexRebuildService {

    private final QuestionMapper questionMapper;
    private final QuestionBankMapper bankMapper;
    private final QuestionBankQuestionMapper relationMapper;
    private final MilvusQuestionIndex milvusIndex;
    private final Bm25IndexManager bm25IndexManager;
    private final RedissonClient redissonClient;
    private final ExecutorService ragExecutor;
    private final PlatformProperties properties;
    private final PlatformMetrics metrics;
    private final QuestionIndexDocumentFactory documentFactory;
    private final AtomicBoolean rebuilding = new AtomicBoolean();
    private final AtomicBoolean rebuildFailed = new AtomicBoolean();

    /**
     * 创建全量重建服务。
     *
     * @param questionMapper 题目 Mapper
     * @param bankMapper 题库 Mapper
     * @param relationMapper 关系 Mapper
     * @param milvusIndex Milvus 索引
     * @param bm25IndexManager BM25 索引管理器
     * @param redissonClient Redisson 客户端
     * @param ragExecutor 有界 RAG 执行器
     * @param properties 平台配置
     * @param metrics 指标组件
     * @param documentFactory 索引文档工厂
     */
    public IndexRebuildService(QuestionMapper questionMapper,
                               QuestionBankMapper bankMapper,
                               QuestionBankQuestionMapper relationMapper,
                               MilvusQuestionIndex milvusIndex,
                               Bm25IndexManager bm25IndexManager,
                               RedissonClient redissonClient,
                               @Qualifier("ragExecutor") ExecutorService ragExecutor,
                               PlatformProperties properties,
                               PlatformMetrics metrics,
                               QuestionIndexDocumentFactory documentFactory) {
        this.questionMapper = questionMapper;
        this.bankMapper = bankMapper;
        this.relationMapper = relationMapper;
        this.milvusIndex = milvusIndex;
        this.bm25IndexManager = bm25IndexManager;
        this.redissonClient = redissonClient;
        this.ragExecutor = ragExecutor;
        this.properties = properties;
        this.metrics = metrics;
        this.documentFactory = documentFactory;
    }

    /**
     * 在应用就绪后或人工内部调用时异步重建，失败只记录降级而不中断应用启动。
     *
     * @return 异步重建结果，重复调用或关闭自动重建时返回已完成结果
     */
    @EventListener(ApplicationReadyEvent.class)
    public CompletableFuture<Void> rebuildAsync() {
        if (!properties.getRag().isAutoRebuild() || !rebuilding.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(null);
        }
        try {
            return CompletableFuture.runAsync(this::rebuildUnderLock, ragExecutor)
                    .whenComplete((ignored, error) -> rebuilding.set(false));
        } catch (RuntimeException exception) {
            rebuilding.set(false);
            log.warn("[RAG:rebuild] 重建任务提交失败: {}", exception.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    /**
     * 查询当前是否因重建中或上次重建失败而必须保持降级。
     *
     * @return 需要保持 INDEX_REBUILDING 降级时返回 true
     */
    public boolean isRebuilding() {
        return rebuilding.get() || rebuildFailed.get();
    }

    /**
     * 在分布式锁内读取 MySQL 快照并依次替换 Milvus、BM25 索引。
     */
    private synchronized void rebuildUnderLock() {
        RLock lock = redissonClient.getLock("question:index:lock");
        lock.lock();
        long start = System.nanoTime();
        try {
            List<QuestionIndexDocument> documents = loadCurrentDocuments();
            milvusIndex.replaceAll(documents);
            bm25IndexManager.replaceAll(documents);
            rebuildFailed.set(false);
            metrics.recordIndexRebuild(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), true);
            log.info("[RAG:rebuild] 全量索引重建完成，共 {} 道题", documents.size());
        } catch (Exception exception) {
            rebuildFailed.set(true);
            metrics.recordIndexRebuild(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), false);
            log.warn("[RAG:rebuild] 全量索引重建失败，保持检索降级且保留题库管理能力: {}",
                    exception.getMessage());
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 从当前 MySQL 题目、题库和关系构造全部有效索引文档。
     *
     * @return 当前有效文档集合
     */
    private List<QuestionIndexDocument> loadCurrentDocuments() {
        Map<Long, QuestionBank> banks = bankMapper.selectList(null).stream()
                .collect(Collectors.toMap(QuestionBank::getId, Function.identity()));
        Map<Long, List<Long>> relationBankIds = relationMapper.selectList(null).stream()
                .collect(Collectors.groupingBy(QuestionBankQuestion::getQuestionId,
                        Collectors.mapping(QuestionBankQuestion::getQuestionBankId, Collectors.toList())));
        List<QuestionIndexDocument> documents = new ArrayList<>();
        for (Question question : questionMapper.selectList(null)) {
            List<Long> visibleBankIds = relationBankIds.getOrDefault(question.getId(), List.of()).stream()
                    .map(banks::get)
                    .filter(bank -> documentFactory.isIndexable(bank, question))
                    .map(QuestionBank::getId)
                    .distinct()
                    .toList();
            if (!visibleBankIds.isEmpty()) {
                documents.add(documentFactory.create(question, visibleBankIds));
            }
        }
        return documents;
    }
}
