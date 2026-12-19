package com.interviewstar.interview.controller;

import com.interviewstar.contracts.interview.InterviewSummaryDTO;
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.interview.model.InterviewSession;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 面试内部摘要接口，按既有 InterviewSummaryClient 契约返回会话只读摘要。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/internal/v1/interviews")
@RequiredArgsConstructor
public class InterviewSummaryInternalController {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final InterviewSessionMapper sessionMapper;

    /**
     * 查询指定面试会话摘要，不存在或已删除时返回统一 404。
     *
     * @param interviewId 面试 ID
     * @return 面试摘要
     */
    @GetMapping("/{interviewId}/summary")
    public InterviewSummaryDTO getSummary(@PathVariable Long interviewId) {
        if (interviewId == null || interviewId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        InterviewSession session = sessionMapper.selectById(interviewId);
        if (session == null || session.getCreatedAt() == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        return new InterviewSummaryDTO(
                session.getId(),
                session.getUserId(),
                session.getStatus(),
                session.getCreatedAt().atZone(BUSINESS_ZONE).toInstant());
    }
}
