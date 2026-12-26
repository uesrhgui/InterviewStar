package com.interviewstar.content.controller.questions;

import com.interviewstar.content.model.dto.questions.QuestionDTO;
import com.interviewstar.content.service.questions.QuestionQueryFacade;
import com.interviewstar.contracts.content.QuestionBatchQueryRequest;
import com.interviewstar.contracts.content.QuestionSnapshotDTO;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Content 内部题目快照接口，按既有 ContentQuestionClient 契约返回裸 DTO 数组。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/internal/v1/content")
@RequiredArgsConstructor
public class ContentQuestionInternalController {

    private final QuestionQueryFacade questionQueryFacade;

    /**
     * 批量查询指定用户有权访问的题目快照，按请求 ID 顺序返回并过滤无权题目。
     *
     * @param request 批量查询请求
     * @return 只读题目快照列表
     */
    @PostMapping("/questions/batch")
    public List<QuestionSnapshotDTO> batchQuery(@RequestBody QuestionBatchQueryRequest request) {
        if (request == null || request.questionIds() == null || request.questionIds().isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Long> orderedIds = new LinkedHashSet<>();
        for (Long id : request.questionIds()) {
            if (id != null && id > 0) {
                orderedIds.add(id);
            }
        }
        if (orderedIds.isEmpty()) {
            return List.of();
        }
        List<QuestionDTO> accessible = questionQueryFacade.findAccessible(request.userId(), orderedIds);
        Map<Long, QuestionSnapshotDTO> byId = new LinkedHashMap<>();
        for (QuestionDTO question : accessible) {
            if (question == null || question.getId() == null) {
                continue;
            }
            byId.put(question.getId(), new QuestionSnapshotDTO(
                    question.getId(),
                    question.getTitle(),
                    question.getContent(),
                    question.getAnswer(),
                    question.getQuestionType(),
                    question.getDifficulty(),
                    question.getTags() == null ? List.of() : List.copyOf(question.getTags()),
                    question.getOwnerType()));
        }
        List<QuestionSnapshotDTO> result = new ArrayList<>();
        for (Long id : orderedIds) {
            QuestionSnapshotDTO dto = byId.get(id);
            if (Objects.nonNull(dto)) {
                result.add(dto);
            }
        }
        return result;
    }
}
