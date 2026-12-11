package com.interviewstar.platform.interview.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.interview.loader.InterviewInputLoader;
import com.interviewstar.platform.interview.model.InterviewCreateRequest;
import com.interviewstar.platform.interview.model.InterviewQuestion;
import com.interviewstar.platform.interview.model.InterviewReport;
import com.interviewstar.platform.interview.model.InterviewQuestionVO;
import com.interviewstar.platform.interview.model.InterviewSession;
import com.interviewstar.platform.interview.model.InterviewSessionVO;
import com.interviewstar.platform.interview.service.InterviewService;
import com.interviewstar.platform.mapper.interviews.InterviewQuestionMapper;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.platform.mapper.reports.InterviewReportMapper;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 当次面试会话服务实现，使用 MySQL 统一保存事实并复用题库权限与安全输入边界。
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
    private final QuestionPermissionService permissionService;
    private final PlatformProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * 创建面试，输入解析与权限查询在锁外执行，计数和单条自动提交插入在单实例锁内完成。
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
        synchronized (this) {
            LocalDate today = LocalDate.now();
            Long count = sessionMapper.selectCount(new QueryWrapper<InterviewSession>()
                    .eq("user_id", userId)
                    .ge("created_at", today.atStartOfDay())
                    .lt("created_at", today.plusDays(1).atStartOfDay()));
            if (count >= properties.getInterview().getMaxDailyInterviews()) {
                throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS_ERROR, "每日面试次数已达上限");
            }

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
        }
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
        Set<Long> visibleIds = permissionService.listIndexableBanks(userId).stream()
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
