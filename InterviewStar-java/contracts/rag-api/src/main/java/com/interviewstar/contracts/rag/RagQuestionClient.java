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
     * 查询候选题目，不负责最终内容权限判定。
     *
     * @param request 召回请求
     * @return 候选题目列表
     */
    @PostMapping("/internal/v1/rag/retrieval")
    List<RetrievedQuestionDTO> retrieve(@RequestBody RagRetrievalRequest request);
}
