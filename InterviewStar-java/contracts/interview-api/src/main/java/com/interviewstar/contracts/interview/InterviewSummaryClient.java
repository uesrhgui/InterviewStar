package com.interviewstar.contracts.interview;

import com.interviewstar.contracts.common.InterviewStarFeignConfiguration;
import com.interviewstar.contracts.common.InternalServiceNames;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Interview 服务内部摘要契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@FeignClient(
        name = InternalServiceNames.INTERVIEW,
        configuration = InterviewStarFeignConfiguration.class)
public interface InterviewSummaryClient {

    /**
     * 查询面试会话摘要。
     *
     * @param interviewId 面试 ID
     * @return 面试摘要
     */
    @GetMapping("/internal/v1/interviews/{interviewId}/summary")
    InterviewSummaryDTO getSummary(@PathVariable("interviewId") Long interviewId);
}
