package com.interviewstar.contracts.content;

import com.interviewstar.contracts.common.InterviewStarFeignConfiguration;
import com.interviewstar.contracts.common.InternalServiceNames;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Content 服务内部题目快照契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@FeignClient(
        name = InternalServiceNames.CONTENT,
        configuration = InterviewStarFeignConfiguration.class)
public interface ContentQuestionClient {

    /**
     * 批量查询当前用户有权访问的题目快照。
     *
     * @param request 批量查询请求
     * @return 题目快照列表
     */
    @PostMapping("/internal/v1/content/questions/batch")
    List<QuestionSnapshotDTO> batchQuery(@RequestBody QuestionBatchQueryRequest request);
}
