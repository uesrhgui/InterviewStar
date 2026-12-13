package com.interviewstar.platform.service.questions.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import com.interviewstar.platform.mapper.users.UserMapper;
import com.interviewstar.platform.model.dto.questions.QuestionDTO;
import com.interviewstar.platform.model.dto.questions.QuestionQuery;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.vo.questions.QuestionVO;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.questions.QuestionQueryFacade;
import com.interviewstar.platform.service.membership.MembershipService;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * AI 题目只读门面实现，以可检索题库和关系约束结果集，并在返回前再次限制题目归属。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class QuestionQueryFacadeImpl implements QuestionQueryFacade {

    private final QuestionPermissionService permissionService;
    private final QuestionBankQuestionMapper relationMapper;
    private final QuestionMapper questionMapper;
    private final UserMapper userMapper;
    private final MembershipService membershipService;

    /**
     * 分页检索可访问题目，bankIds 只缩小权限范围内结果，不扩大可见集合。
     *
     * @param userId 当前用户 ID
     * @param query 查询条件
     * @return 可访问题目分页
     */
    @Override
    public Page<QuestionDTO> searchAccessible(Long userId, QuestionQuery query) {
        QuestionQuery effective = query == null ? new QuestionQuery() : query;
        effective.normalized();
        AccessibleRelations accessible = accessibleRelations(userId,
                effective.getBankIds() == null ? Set.of() : new LinkedHashSet<>(effective.getBankIds()));
        if (accessible.questionBanks().isEmpty()) {
            return new Page<>(effective.getCurrent(), effective.getPageSize(), 0);
        }
        QueryWrapper<Question> wrapper = new QueryWrapper<Question>()
                .in("id", accessible.questionBanks().keySet());
        if (StringUtils.isNotBlank(effective.getKeyword())) {
            wrapper.and(condition -> condition.like("title", effective.getKeyword())
                    .or().like("content", effective.getKeyword()));
        }
        restrictMemberQuestions(wrapper, userId);
        restrictOwnership(wrapper, userId);
        Page<Question> page = questionMapper.selectPage(
                new Page<>(effective.getCurrent(), effective.getPageSize()), wrapper);
        Page<QuestionDTO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(page.getRecords().stream()
                .map(question -> toDTO(question, accessible.questionBanks().get(question.getId()))).toList());
        return result;
    }

    /**
     * 按 ID 获取可访问题目，过滤他人私有题和不在可检索关系中的题目。
     *
     * @param userId 当前用户 ID
     * @param ids 题目 ID 集合
     * @return 可访问题目列表
     */
    @Override
    public List<QuestionDTO> findAccessible(Long userId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Set<Long> requestedIds = new LinkedHashSet<>(ids);
        AccessibleRelations accessible = accessibleRelations(userId, Set.of());
        Set<Long> allowedIds = accessible.questionBanks().keySet().stream()
                .filter(requestedIds::contains).collect(Collectors.toSet());
        if (allowedIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper<Question> wrapper = new QueryWrapper<Question>().in("id", allowedIds);
        restrictMemberQuestions(wrapper, userId);
        restrictOwnership(wrapper, userId);
        return questionMapper.selectList(wrapper).stream()
                .map(question -> toDTO(question, accessible.questionBanks().get(question.getId()))).toList();
    }

    /**
     * 计算当前用户可检索题库、题目和题库 ID 映射，并按请求题库范围收窄。
     *
     * @param userId 当前用户 ID
     * @param requestedBankIds 请求题库范围，空集合表示不额外限制
     * @return 可访问关系
     */
    private AccessibleRelations accessibleRelations(Long userId, Set<Long> requestedBankIds) {
        List<Long> bankIds = permissionService.listIndexableBanks(userId).stream()
                .map(QuestionBank::getId)
                .filter(id -> requestedBankIds.isEmpty() || requestedBankIds.contains(id)).toList();
        if (bankIds.isEmpty()) {
            return new AccessibleRelations(Map.of());
        }
        List<QuestionBankQuestion> relations = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                .in("question_bank_id", bankIds));
        Map<Long, List<Long>> questionBanks = relations.stream().collect(Collectors.groupingBy(
                QuestionBankQuestion::getQuestionId,
                Collectors.mapping(QuestionBankQuestion::getQuestionBankId, Collectors.toList())));
        return new AccessibleRelations(questionBanks);
    }

    /**
     * 在 SQL 层再次限制题目归属，防御异常关系数据造成跨用户泄露。
     *
     * @param wrapper 查询条件
     * @param userId 当前用户 ID
     */
    private void restrictOwnership(QueryWrapper<Question> wrapper, Long userId) {
        wrapper.and(condition -> {
            condition.eq("owner_type", "SYSTEM");
            if (userId != null) {
                condition.or().eq("owner_type", "USER").eq("owner_id", userId);
            }
        });
    }

    /**
     * 对非会员隐藏会员专享题目，管理员和有效会员不增加该过滤。
     *
     * @param wrapper 查询条件
     * @param userId 当前用户 ID
     */
    private void restrictMemberQuestions(QueryWrapper<Question> wrapper, Long userId) {
        if (membershipService.hasMemberAccess(userId == null ? null : userMapper.selectById(userId))) {
            return;
        }
        wrapper.eq("member_only", false);
    }

    /**
     * 将实体转换为 AI 只读 DTO，并附加本次可见的题库 ID。
     *
     * @param question 题目实体
     * @param bankIds 可访问题库 ID
     * @return 只读题目 DTO
     */
    private QuestionDTO toDTO(Question question, List<Long> bankIds) {
        QuestionVO view = QuestionVO.objToVo(question);
        QuestionDTO dto = new QuestionDTO();
        dto.setId(question.getId());
        dto.setTitle(question.getTitle());
        dto.setContent(question.getContent());
        dto.setAnswer(question.getAnswer());
        dto.setTags(view.getTagList());
        dto.setSkills(view.getSkillList());
        dto.setQuestionType(question.getQuestionType());
        dto.setDifficulty(question.getDifficulty());
        dto.setOwnerType(question.getOwnerType());
        dto.setOwnerId(question.getOwnerId());
        dto.setMemberOnly(question.getMemberOnly());
        dto.setBankIds(bankIds);
        dto.setContentHash(question.getContentHash());
        return dto;
    }

    /**
     * 可访问题目及其题库关系。
     *
     * @param questionBanks 题目到可访问题库 ID 的映射
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private record AccessibleRelations(Map<Long, List<Long>> questionBanks) {
    }
}
