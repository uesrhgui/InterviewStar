package com.interviewstar.rag.rag;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.interviewstar.rag.mapper.QuestionBankMapper;
import com.interviewstar.rag.mapper.QuestionBankQuestionMapper;
import com.interviewstar.rag.mapper.QuestionMapper;
import com.interviewstar.rag.mapper.RagUserMapper;
import com.interviewstar.rag.model.entity.Question;
import com.interviewstar.rag.model.entity.QuestionBank;
import com.interviewstar.rag.model.entity.QuestionBankQuestion;
import com.interviewstar.rag.model.entity.RagUser;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * RAG 权限复核服务，在过渡阶段只读共享 MySQL，复用官方公开、个人归属和会员权益规则。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
public class RagQuestionAccessService {

    private static final String SYSTEM = "SYSTEM";
    private static final String USER = "USER";
    private static final String ADMIN = "ADMIN";
    private static final String PUBLIC = "PUBLIC";
    private static final String READY = "READY";
    private static final String DISABLED = "DISABLED";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final QuestionBankMapper bankMapper;
    private final QuestionBankQuestionMapper relationMapper;
    private final QuestionMapper questionMapper;
    private final RagUserMapper userMapper;

    /**
     * 创建只读权限复核服务。
     *
     * @param bankMapper 题库 Mapper
     * @param relationMapper 题库与题目关系 Mapper
     * @param questionMapper 题目 Mapper
     * @param userMapper 用户只读 Mapper
     */
    public RagQuestionAccessService(QuestionBankMapper bankMapper,
                                    QuestionBankQuestionMapper relationMapper,
                                    QuestionMapper questionMapper,
                                    RagUserMapper userMapper) {
        this.bankMapper = bankMapper;
        this.relationMapper = relationMapper;
        this.questionMapper = questionMapper;
        this.userMapper = userMapper;
    }

    /**
     * 计算当前用户可访问题目及其可访问题库 ID 映射，语义与核心 QuestionQueryFacade 保持一致。
     *
     * @param userId 当前用户 ID，可为空
     * @param questionIds 待复核题目 ID 集合
     * @return 可访问题目 ID 到题库 ID 列表的映射
     */
    public Map<Long, List<Long>> findAccessibleQuestionBanks(Long userId, Collection<Long> questionIds) {
        if (questionIds == null || questionIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> requestedIds = questionIds.stream()
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (requestedIds.isEmpty()) {
            return Map.of();
        }

        boolean memberAccess = hasMemberAccess(userId);
        List<Long> bankIds = listIndexableBankIds(userId, memberAccess);
        if (bankIds.isEmpty()) {
            return Map.of();
        }

        List<QuestionBankQuestion> relations = relationMapper.selectList(
                new QueryWrapper<QuestionBankQuestion>()
                        .in("question_bank_id", bankIds)
                        .in("question_id", requestedIds));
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
        Map<Long, List<Long>> accessible = new LinkedHashMap<>();
        for (Question question : questions) {
            List<Long> accessibleBanks = questionBanks.get(question.getId());
            if (accessibleBanks != null) {
                accessible.put(question.getId(), accessibleBanks);
            }
        }
        return accessible;
    }

    /**
     * 判断用户是否拥有会员权益，管理员直接放行，其他用户按会员到期时间判断。
     *
     * @param userId 用户 ID，可为空
     * @return 具有会员权益时返回 true
     */
    private boolean hasMemberAccess(Long userId) {
        if (userId == null) {
            return false;
        }
        RagUser user = userMapper.selectById(userId);
        if (user == null) {
            return false;
        }
        if (ADMIN.equals(user.getUserRole())) {
            return true;
        }
        return user.getMemberExpireAt() != null
                && user.getMemberExpireAt().isAfter(LocalDateTime.now(BUSINESS_ZONE));
    }

    /**
     * 查询当前用户可检索题库 ID，官方仅公开 READY，个人排除 DISABLED 和非本人题库。
     *
     * @param userId 当前用户 ID，可为空
     * @param memberAccess 是否具有会员权益
     * @return 可检索题库 ID 列表
     */
    private List<Long> listIndexableBankIds(Long userId, boolean memberAccess) {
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
        return bankMapper.selectList(query).stream().map(QuestionBank::getId).toList();
    }

    /**
     * 在 SQL 层再次限制题目归属，防御异常关系数据造成跨用户泄露。
     *
     * @param query 题目查询条件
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
}
