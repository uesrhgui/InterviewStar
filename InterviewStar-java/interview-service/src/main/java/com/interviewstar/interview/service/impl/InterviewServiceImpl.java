package com.interviewstar.interview.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.config.PlatformProperties;
import com.interviewstar.interview.loader.InterviewInputLoader;
import com.interviewstar.interview.model.InterviewCreateRequest;
import com.interviewstar.interview.model.InterviewQuestion;
import com.interviewstar.interview.model.InterviewReport;
import com.interviewstar.interview.model.InterviewQuestionVO;
import com.interviewstar.interview.model.InterviewSession;
import com.interviewstar.interview.model.InterviewSessionVO;
import com.interviewstar.interview.service.InterviewService;
import com.interviewstar.interview.mapper.interviews.InterviewQuestionMapper;
import com.interviewstar.interview.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.interview.mapper.reports.InterviewReportMapper;
import com.interviewstar.interview.model.entity.questions.QuestionBank;
import com.interviewstar.interview.service.membership.InterviewQuotaService;
import com.interviewstar.interview.service.questions.InterviewQuestionCatalog;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 当次面试会话服务实现，使用 MySQL 统一保存事实并通过短事务消费月度额度。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class InterviewServiceImpl implements InterviewService {

    private final InterviewSessionMapper sessionMapper;
    private final InterviewQuestionMapper questionMapper;
    private final InterviewReportMapper reportMapper;
    private final InterviewInputLoader inputLoader;
    private final InterviewQuestionCatalog questionCatalog;
    private final PlatformProperties properties;
    private final ObjectMapper objectMapper;
    private final InterviewQuotaService quotaService;
    private final TransactionTemplate transactionTemplate;

    /**
     * 创建面试，输入解析、权限校验和额度预占在事务外执行，会话落库失败时释放预占、成功后确认预占。
     *
     * @param userId 当前用户 ID
     * @param request 创建请求
     * @return 面试 ID
     */
    @Override
    public Long create(Long userId, InterviewCreateRequest request) {
        String jd = inputLoader.resolveInput(request.getJd());
        String resume = inputLoader.resolveInput(request.getResume());
        if (jd == null || jd.isBlank() || resume == null || resume.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "JD 和简历不能为空");
        }
        List<Long> bankIds = validateBankIds(userId, request.getSelectedBankIds());
        String reservationKey = "interview-create:" + userId + ":" + UUID.randomUUID();
        quotaService.reserveInterviewQuota(userId, reservationKey);
        Long interviewId;
        try {
            interviewId = transactionTemplate.execute(status -> {
                InterviewSession session = new InterviewSession();
                session.setUserId(userId);
                session.setJdText(jd);
                session.setResumeText(resume);
                session.setStatus("INIT");
                session.setSelectedBankIdsJson(writeJson(bankIds));
                session.setModelName(properties.getInterview().getModelName());
                session.setPromptVersion(properties.getInterview().getPromptVersion());
                session.setRetentionExpiresAt(LocalDateTime.now().plus(properties.getInterview().getRetention()));
                if (sessionMapper.insert(session) != 1) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试创建失败");
                }
                return session.getId();
            });
            if (interviewId == null) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试创建失败");
            }
        } catch (RuntimeException exception) {
            quotaService.releaseInterviewQuota(reservationKey);
            throw exception;
        }
        quotaService.confirmInterviewQuota(reservationKey);
        return interviewId;
    }

    /**
     * 查询所有者的当次会话并转换为不含敏感原文的视图。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     * @return 会话视图
     */
    @Override
    public InterviewSessionVO getOwned(Long userId, Long interviewId) {
        InterviewSession session = sessionMapper.selectById(interviewId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        InterviewSessionVO view = new InterviewSessionVO();
        view.setId(session.getId());
        view.setUserId(session.getUserId());
        view.setPosition(session.getPosition());
        view.setStatus(session.getStatus());
        view.setSelectedBankIds(readList(session.getSelectedBankIdsJson(), new TypeReference<>() {
        }));
        view.setErrorCode(session.getErrorCode());
        view.setModelName(session.getModelName());
        view.setPromptVersion(session.getPromptVersion());
        view.setCreatedAt(session.getCreatedAt());
        view.setStartedAt(session.getStartedAt());
        view.setFinishedAt(session.getFinishedAt());
        return view;
    }

    /**
     * 查询所有者当次面试的题目快照，保持题号顺序。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     * @return 题目视图
     */
    @Override
    public List<InterviewQuestionVO> listOwnedQuestions(Long userId, Long interviewId) {
        getOwned(userId, interviewId);
        return questionMapper.selectList(new QueryWrapper<InterviewQuestion>()
                        .eq("interview_id", interviewId).orderByAsc("question_no"))
                .stream().map(this::toQuestionView).toList();
    }

    /**
     * 主动删除当前用户面试，先清除敏感原文和题目回答，再逻辑删除会话与报告。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     */
    @Override
    public void deleteOwned(Long userId, Long interviewId) {
        getOwned(userId, interviewId);
        InterviewSession session = sessionMapper.selectById(interviewId);
        session.setJdText("");
        session.setResumeText("");
        session.setCandidateProfile("");
        sessionMapper.updateById(session);
        questionMapper.delete(new QueryWrapper<InterviewQuestion>().eq("interview_id", interviewId));
        reportMapper.delete(new QueryWrapper<InterviewReport>().eq("interview_id", interviewId));
        sessionMapper.deleteById(interviewId);
    }

    /**
     * 校验请求题库均处于当前用户 AI 可检索范围，任何无权 ID 都返回 404。
     *
     * @param userId 当前用户 ID
     * @param requested 请求题库 ID
     * @return 去重后的题库 ID
     */
    private List<Long> validateBankIds(Long userId, List<Long> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of();
        }
        Set<Long> requestedIds = new LinkedHashSet<>(requested);
        Set<Long> visibleIds = questionCatalog.listIndexableBanks(userId).stream()
                .map(QuestionBank::getId).collect(Collectors.toSet());
        if (!visibleIds.containsAll(requestedIds)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "部分题库不可见或不可用");
        }
        return new ArrayList<>(requestedIds);
    }

    /**
     * 将题目事实转换为不含参考答案快照的视图。
     *
     * @param question 题目实体
     * @return 题目视图
     */
    private InterviewQuestionVO toQuestionView(InterviewQuestion question) {
        InterviewQuestionVO view = new InterviewQuestionVO();
        view.setId(question.getId());
        view.setQuestionNo(question.getQuestionNo());
        view.setSourceQuestionId(question.getSourceQuestionId());
        view.setSourceType(question.getSourceType());
        view.setQuestionSnapshot(question.getQuestionSnapshot());
        view.setType(question.getType());
        view.setDifficulty(question.getDifficulty());
        view.setSkills(readList(question.getSkillsJson(), new TypeReference<>() {
        }));
        view.setUserAnswer(question.getUserAnswer());
        view.setScore(question.getScore());
        view.setScoreStatus(question.getScoreStatus());
        view.setFeedback(question.getFeedback());
        view.setKeyPointsHit(readList(question.getKeyPointsHitJson(), new TypeReference<>() {
        }));
        view.setKeyPointsMissed(readList(question.getKeyPointsMissedJson(), new TypeReference<>() {
        }));
        view.setFollowUpQuestion(question.getFollowUpQuestion());
        view.setFollowUpAnswer(question.getFollowUpAnswer());
        view.setFollowUpScore(question.getFollowUpScore());
        view.setCreatedAt(question.getCreatedAt());
        view.setAnsweredAt(question.getAnsweredAt());
        return view;
    }

    /**
     * 将数据库 JSON 数组读取为指定列表，空值返回空列表。
     *
     * @param json JSON 文本
     * @param type 目标列表类型
     * @return 列表
     * @param <T> 列表元素类型
     */
    private <T> List<T> readList(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "面试记录格式异常");
        }
    }

    /**
     * 将题库范围序列化为 JSON。
     *
     * @param value 题库 ID
     * @return JSON 文本
     */
    private String writeJson(List<Long> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "面试参数保存失败");
        }
    }
}
