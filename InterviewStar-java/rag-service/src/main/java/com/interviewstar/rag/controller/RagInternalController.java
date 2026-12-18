package com.interviewstar.rag.controller;

import com.interviewstar.contracts.rag.RagRetrievalRequest;
import com.interviewstar.contracts.rag.RetrievedQuestionDTO;
import com.interviewstar.rag.common.exception.BusinessException;
import com.interviewstar.rag.common.exception.ErrorCode;
import com.interviewstar.rag.rag.HybridQuestionRetriever;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * RAG 服务内部召回接口，按契约返回候选题目 ID、融合分数与召回来源。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/internal/v1/rag")
public class RagInternalController {

    private final HybridQuestionRetriever hybridQuestionRetriever;

    /**
     * 创建内部召回控制器。
     *
     * @param hybridQuestionRetriever 混合题目检索器
     */
    public RagInternalController(HybridQuestionRetriever hybridQuestionRetriever) {
        this.hybridQuestionRetriever = hybridQuestionRetriever;
    }

    /**
     * 执行候选题目召回，成功时直接返回数组以匹配 OpenFeign 契约。
     *
     * @param request 召回请求
     * @return 候选题目列表
     */
    @PostMapping("/retrieval")
    public List<RetrievedQuestionDTO> retrieve(@RequestBody RagRetrievalRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "召回请求不能为空");
        }
        return hybridQuestionRetriever.retrieve(
                        request.userId(), request.bankIds(), request.query(), request.topK())
                .stream()
                .map(question -> new RetrievedQuestionDTO(
                        question.questionId(), question.score(), question.source()))
                .toList();
    }
}
