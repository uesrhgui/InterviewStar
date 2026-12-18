package com.interviewstar.contracts.rag;

import com.interviewstar.contracts.common.InterviewStarFeignConfiguration;
import com.interviewstar.contracts.common.InternalServiceNames;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * RAG 服务内部题目召回契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@FeignClient(
        name = InternalServiceNames.RAG,
        configuration = InterviewStarFeignConfiguration.class)
public interface RagQuestionClient {

    /**
     * 查询候选题目；过渡期由 rag-service 基于共享 MySQL 做防御性权限过滤，最终内容权限仍由调用方复核。
     *
     * @param request 召回请求
     * @return 候选题目列表
     */
    @PostMapping("/internal/v1/rag/retrieval")
    List<RetrievedQuestionDTO> retrieve(@RequestBody RagRetrievalRequest request);
}
