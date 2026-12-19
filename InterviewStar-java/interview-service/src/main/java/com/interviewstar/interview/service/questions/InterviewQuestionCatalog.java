package com.interviewstar.interview.service.questions;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.contracts.rag.RagQuestionClient;
import com.interviewstar.contracts.rag.RagRetrievalRequest;
import com.interviewstar.contracts.rag.RetrievedQuestionDTO;
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.mapper.questions.QuestionBankMapper;
import com.interviewstar.interview.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.interview.mapper.questions.QuestionMapper;
import com.interviewstar.interview.mapper.users.UserMapper;
import com.interviewstar.interview.model.dto.questions.QuestionDTO;
import com.interviewstar.interview.model.entity.questions.Question;
import com.interviewstar.interview.model.entity.questions.QuestionBank;
import com.interviewstar.interview.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.service.membership.InterviewQuotaService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 面试题目目录服务，通过既有 RAG 契约召回候选 ID，并读取共享 MySQL 题目快照做最终权限复核。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class InterviewQuestionCatalog {

    private static final String SYSTEM = "SYSTEM";
    private static final String USER = "USER";
    private static final String PUBLIC = "PUBLIC";
    private static final String READY = "READY";
    private static final String DISABLED = "DISABLED";
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final RagQuestionClient ragQuestionClient;
    private final UserMapper userMapper;
    private final QuestionBankMapper bankMapper;
    private final QuestionBankQuestionMapper relationMapper;
    private final QuestionMapper questionMapper;
    private final InterviewQuotaService quotaService;
    private final ObjectMapper objectMapper;

    /**
     * 查询当前用户 AI 可检索的题库，官方仅公开 READY 且按会员权益过滤，个人排除禁用和他人题库。
     *
     * @param userId 当前用户 ID
     * @return 可检索题库列表
     */
    public List<QuestionBank> listIndexableBanks(Long userId) {
        User user = userId == null ? null : userMapper.selectById(userId);
        boolean memberAccess = quotaService.hasMemberAccess(user);
        return listIndexableBanks(userId, memberAccess);
    }

    /**
     * 通过 interviewstar-rag 召回候选题，再在 SQL 层复核会员、归属与指定题库边界。
     *
     * @param userId 当前用户 ID
     * @param bankIds 请求题库范围，空列表表示不额外收窄
     * @param query 检索文本
     * @param topK 最大返回数量
     * @return 按召回排序后且通过权限复核的题目
     */
    public List<QuestionDTO> retrieve(Long userId, List<Long> bankIds, String query, int topK) {
        List<Long> requestedBanks = normalizeIds(bankIds);
        int limit = topK > 0 ? topK : 10;
        List<RetrievedQuestionDTO> candidates = ragQuestionClient.retrieve(
                new RagRetrievalRequest(userId, requestedBanks, query, limit));
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<Long> orderedIds = candidates.stream()
                .filter(Objects::nonNull)
                .map(RetrievedQuestionDTO::questionId)
                .filter(Objects::nonNull)
                .collect(Collectors.collectingAndThen(
                        Collectors.toCollection(LinkedHashSet::new), ArrayList::new));
        if (orderedIds.isEmpty()) {
            return List.of();
        }
        Map<Long, QuestionDTO> accessible = findAccessibleQuestions(userId, requestedBanks, orderedIds);
        List<QuestionDTO> result = new ArrayList<>();
        for (Long questionId : orderedIds) {
            QuestionDTO question = accessible.get(questionId);
            if (question != null) {
                result.add(question);
                if (result.size() >= limit) {
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 按用户归属、会员权益和请求题库范围加载可访问题目，保持 RAG 候选 ID 顺序由调用方恢复。
     *
     * @param userId 当前用户 ID
     * @param requestedBanks 请求题库范围
     * @param questionIds 候选题目 ID
     * @return 可访问题目映射
     */
    private Map<Long, QuestionDTO> findAccessibleQuestions(Long userId,
                                                           List<Long> requestedBanks,
                                                           Collection<Long> questionIds) {
        if (questionIds == null || questionIds.isEmpty()) {
            return Map.of();
        }
        User user = userId == null ? null : userMapper.selectById(userId);
        boolean memberAccess = quotaService.hasMemberAccess(user);
        Set<Long> requested = Set.copyOf(normalizeIds(requestedBanks));
        List<Long> allowedBanks = listIndexableBanks(userId, memberAccess).stream()
                .map(QuestionBank::getId)
                .filter(id -> requested.isEmpty() || requested.contains(id))
                .toList();
        if (allowedBanks.isEmpty()) {
            return Map.of();
        }

        List<QuestionBankQuestion> relations = relationMapper.selectList(
                new QueryWrapper<QuestionBankQuestion>()
                        .in("question_bank_id", allowedBanks)
                        .in("question_id", questionIds));
        if (relations.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Long>> questionBanks = relations.stream()
                .collect(Collectors.groupingBy(
                        QuestionBankQuestion::getQuestionId,
                        LinkedHashMap::new,
                        Collectors.mapping(QuestionBankQuestion::getQuestionBankId, Collectors.toList())));
        if (questionBanks.isEmpty()) {
            return Map.of();
        }

        QueryWrapper<Question> query = new QueryWrapper<Question>().in("id", questionBanks.keySet());
        restrictOwnership(query, userId);
        if (!memberAccess) {
            query.eq("member_only", false);
        }
        List<Question> questions = questionMapper.selectList(query);
        Map<Long, QuestionDTO> accessible = new LinkedHashMap<>();
        for (Question question : questions) {
            accessible.put(question.getId(), toDTO(question, questionBanks.get(question.getId())));
        }
        return accessible;
    }

    /**
     * 计算当前用户可检索题库集合。
     *
     * @param userId 当前用户 ID
     * @param memberAccess 是否拥有会员权益
     * @return 可检索题库列表
     */
    private List<QuestionBank> listIndexableBanks(Long userId, boolean memberAccess) {
        QueryWrapper<QuestionBank> query = new QueryWrapper<>();
        query.and(wrapper -> {
            wrapper.eq("owner_type", SYSTEM).eq("visibility", PUBLIC).eq("status", READY);
            if (!memberAccess) {
                wrapper.eq("member_only", false);
            }
            if (userId != null) {
                wrapper.or().eq("owner_type", USER).eq("owner_id", userId).ne("status", DISABLED);
            }
        });
        return bankMapper.selectList(query);
    }

    /**
     * 在 SQL 层再次限制题目归属，防御异常关系数据造成跨用户泄露。
     *
     * @param query 查询条件
     * @param userId 当前用户 ID
     */
    private void restrictOwnership(QueryWrapper<Question> query, Long userId) {
        query.and(wrapper -> {
            wrapper.eq("owner_type", SYSTEM);
            if (userId != null) {
                wrapper.or().eq("owner_type", USER).eq("owner_id", userId);
            }
        });
    }

    /**
     * 将题目事实转换为面试编排所需只读 DTO。
     *
     * @param question 题目实体
     * @param bankIds 本次允许的题库 ID
     * @return 只读题目 DTO
     */
    private QuestionDTO toDTO(Question question, List<Long> bankIds) {
        QuestionDTO dto = new QuestionDTO();
        dto.setId(question.getId());
        dto.setTitle(question.getTitle());
        dto.setContent(question.getContent());
        dto.setAnswer(question.getAnswer());
        dto.setTags(readList(question.getTagsJson()));
        dto.setSkills(readList(question.getSkillsJson()));
        dto.setQuestionType(question.getQuestionType());
        dto.setDifficulty(question.getDifficulty());
        dto.setOwnerType(question.getOwnerType());
        dto.setOwnerId(question.getOwnerId());
        dto.setMemberOnly(question.getMemberOnly());
        dto.setBankIds(bankIds == null ? List.of() : List.copyOf(bankIds));
        dto.setContentHash(question.getContentHash());
        return dto;
    }

    /**
     * 解析数据库中的 JSON 字符串数组，空值返回空列表。
     *
     * @param json JSON 文本
     * @return 字符串列表
     */
    private List<String> readList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "题目标签数据格式错误");
        }
    }

    /**
     * 过滤空值并按原顺序去重题库或题目 ID。
     *
     * @param ids 原始 ID 列表
     * @return 规范化 ID 列表
     */
    private List<Long> normalizeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull)
                .collect(Collectors.collectingAndThen(
                        Collectors.toCollection(LinkedHashSet::new), ArrayList::new));
    }
}
