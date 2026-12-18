package com.interviewstar.rag.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewstar.rag.common.exception.BusinessException;
import com.interviewstar.rag.common.exception.ErrorCode;
import com.interviewstar.rag.common.exception.GlobalExceptionHandler;
import com.interviewstar.rag.common.trace.TraceIdFilter;
import com.interviewstar.rag.rag.HybridQuestionRetriever;
import com.interviewstar.rag.rag.RetrievedQuestion;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * RAG 内部接口测试，验证 Feign 契约、traceId 透传、统一错误响应与健康检查。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@WebMvcTest({RagInternalController.class, RagHealthController.class})
@Import({GlobalExceptionHandler.class, TraceIdFilter.class})
@AutoConfigureMockMvc
class RagInternalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HybridQuestionRetriever hybridQuestionRetriever;

    /**
     * 验证内部召回返回裸数组以匹配 OpenFeign，并透传 X-Trace-Id。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void retrievalMatchesFeignContractAndPropagatesTrace() throws Exception {
        when(hybridQuestionRetriever.retrieve(7L, List.of(10L), "java", 10))
                .thenReturn(List.of(new RetrievedQuestion(101L, 0.032, "hybrid")));

        mockMvc.perform(post("/internal/v1/rag/retrieval")
                        .header("X-Trace-Id", "trace-12345678")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": 7,
                                  "bankIds": [10],
                                  "query": "java",
                                  "topK": 10
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", "trace-12345678"))
                .andExpect(jsonPath("$[0].questionId").value(101))
                .andExpect(jsonPath("$[0].score").value(0.032))
                .andExpect(jsonPath("$[0].source").value("hybrid"));

        verify(hybridQuestionRetriever).retrieve(7L, List.of(10L), "java", 10);
    }

    /**
     * 验证重建降级返回 500 与可被 Feign 错误解码器识别的统一错误体。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void rebuildingErrorUsesUnifiedErrorEnvelope() throws Exception {
        when(hybridQuestionRetriever.retrieve(any(), any(), any(), anyInt()))
                .thenThrow(new BusinessException(ErrorCode.OPERATION_ERROR, "INDEX_REBUILDING"));

        mockMvc.perform(post("/internal/v1/rag/retrieval")
                        .header("X-Trace-Id", "trace-error-1234")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": 7,
                                  "bankIds": [],
                                  "query": "java",
                                  "topK": 10
                                }
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("X-Trace-Id", "trace-error-1234"))
                .andExpect(jsonPath("$.code").value(50001))
                .andExpect(jsonPath("$.message").value("INDEX_REBUILDING"))
                .andExpect(jsonPath("$.traceId").value("trace-error-1234"));
    }

    /**
     * 验证独立服务健康接口无需外部依赖即可返回 UP。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void healthEndpointIsAvailable() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("interviewstar-rag"));
    }
}
