package com.interviewstar.platform.service.questions.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.mapper.questions.QuestionBankMapper;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import com.interviewstar.platform.mapper.users.UserMapper;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.enums.users.UserRoleEnum;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.membership.MembershipService;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 题库权限服务实现，以数据库归属字段为唯一授权依据并隐藏他人私有资源。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class QuestionPermissionServiceImpl implements QuestionPermissionService {

    private static final String SYSTEM = "SYSTEM";
    private static final String USER = "USER";
    private static final String PUBLIC = "PUBLIC";
    private static final String READY = "READY";
    private static final String DISABLED = "DISABLED";

    private final QuestionBankMapper questionBankMapper;
    private final QuestionMapper questionMapper;
    private final QuestionBankQuestionMapper relationMapper;
    private final UserMapper userMapper;
    private final MembershipService membershipService;

    /**
     * 校验题库读取权限，公开官方题库允许匿名访问，个人题库仅所有者或管理员可读。
     *
     * @param bankId 题库 ID
     * @param user 当前用户，可为空
     * @return 可访问题库
     */
    @Override
    public QuestionBank requireBankReadable(Long bankId, User user) {
        QuestionBank bank = getBank(bankId);
        if (SYSTEM.equals(bank.getOwnerType())) {
            if (PUBLIC.equals(bank.getVisibility()) && (READY.equals(bank.getStatus()) || isAdmin(user))) {
                requireMemberBankAccess(bank, user);
                return bank;
            }
            if (isAdmin(user)) {
                return bank;
            }
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        if (isAdmin(user) || user != null && Objects.equals(bank.getOwnerId(), user.getId())) {
            return bank;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 校验题库写入权限，官方题库只允许管理员，个人题库只允许所有者或管理员。
     *
     * @param bankId 题库 ID
     * @param user 当前用户
     * @return 可写题库
     */
    @Override
    public QuestionBank requireBankWritable(Long bankId, User user) {
        requireLogin(user);
        QuestionBank bank = getBank(bankId);
        if (SYSTEM.equals(bank.getOwnerType())) {
            if (isAdmin(user)) {
                return bank;
            }
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        if (isAdmin(user) || Objects.equals(bank.getOwnerId(), user.getId())) {
            return bank;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 校验题目读取权限，官方题目公开，个人题目仅所有者或管理员可读。
     *
     * @param questionId 题目 ID
     * @param user 当前用户，可为空
     * @return 可访问题目
     */
    @Override
    public Question requireQuestionReadable(Long questionId, User user) {
        Question question = getQuestion(questionId);
        if (SYSTEM.equals(question.getOwnerType())) {
            if (isAdmin(user)) {
                return question;
            }
            if (hasReadyPublicBankOrLegacyOrphan(questionId)) {
                requireMemberQuestionAccess(question, questionId, user);
                return question;
            }
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        if (isAdmin(user) || user != null && Objects.equals(question.getOwnerId(), user.getId())) {
            return question;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 校验题目写入权限，官方题目只允许管理员，个人题目只允许所有者或管理员。
     *
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 可写题目
     */
    @Override
    public Question requireQuestionWritable(Long questionId, User user) {
        requireLogin(user);
        Question question = getQuestion(questionId);
        if (SYSTEM.equals(question.getOwnerType())) {
            if (isAdmin(user)) {
                return question;
            }
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        if (isAdmin(user) || Objects.equals(question.getOwnerId(), user.getId())) {
            return question;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 校验关系两端权限和归属兼容性，防止个人题库绑定官方或他人题目。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     * @param user 当前用户
     */
    @Override
    public void validateRelation(Long bankId, Long questionId, User user) {
        QuestionBank bank = requireBankWritable(bankId, user);
        Question question = requireQuestionReadable(questionId, user);
        if (!Objects.equals(bank.getOwnerType(), question.getOwnerType())
                || USER.equals(bank.getOwnerType()) && !Objects.equals(bank.getOwnerId(), question.getOwnerId())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "题库与题目归属不兼容");
        }
    }

    /**
     * 在当前事务内锁定题库并重新执行写权限校验。
     *
     * @param bankId 题库 ID
     * @param user 当前用户
     * @return 已锁定题库
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public QuestionBank requireBankWritableForUpdate(Long bankId, User user) {
        requireLogin(user);
        QuestionBank bank = getBankForUpdate(bankId);
        if (SYSTEM.equals(bank.getOwnerType())) {
            if (isAdmin(user)) {
                return bank;
            }
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        if (isAdmin(user) || Objects.equals(bank.getOwnerId(), user.getId())) {
            return bank;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 在当前事务内锁定题目并重新执行写权限校验。
     *
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 已锁定题目
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Question requireQuestionWritableForUpdate(Long questionId, User user) {
        requireLogin(user);
        Question question = getQuestionForUpdate(questionId);
        if (SYSTEM.equals(question.getOwnerType())) {
            if (isAdmin(user)) {
                return question;
            }
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        if (isAdmin(user) || Objects.equals(question.getOwnerId(), user.getId())) {
            return question;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 在当前事务内锁定题目并重新执行读取权限及官方题库状态校验。
     *
     * @param questionId 题目 ID
     * @param user 当前用户，可为空
     * @return 已锁定题目
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Question requireQuestionReadableForUpdate(Long questionId, User user) {
        Question question = getQuestionForUpdate(questionId);
        if (SYSTEM.equals(question.getOwnerType())) {
            if (isAdmin(user)) {
                return question;
            }
            if (hasReadyPublicBankOrLegacyOrphan(questionId)) {
                requireMemberQuestionAccess(question, questionId, user);
                return question;
            }
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        if (isAdmin(user) || user != null && Objects.equals(question.getOwnerId(), user.getId())) {
            return question;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 按统一顺序锁定关系两端，防止绑定与删除并发产生孤立关系或误删共享题。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     * @param user 当前用户
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void validateRelationForUpdate(Long bankId, Long questionId, User user) {
        QuestionBank bank = requireBankWritableForUpdate(bankId, user);
        Question question = requireQuestionReadableForUpdate(questionId, user);
        if (!Objects.equals(bank.getOwnerType(), question.getOwnerType())
                || USER.equals(bank.getOwnerType()) && !Objects.equals(bank.getOwnerId(), question.getOwnerId())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "题库与题目归属不兼容");
        }
    }

    /**
     * 查询公开官方题库和当前用户个人题库，用于普通列表及关系视图过滤。
     *
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题库
     * @return 可访问题库列表
     */
    @Override
    public List<QuestionBank> listVisibleBanks(User user, boolean onlyMine) {
        if (onlyMine) {
            requireLogin(user);
            return questionBankMapper.selectList(new QueryWrapper<QuestionBank>()
                    .eq("owner_type", USER)
                    .eq("owner_id", user.getId()));
        }
        QueryWrapper<QuestionBank> query = new QueryWrapper<>();
        query.eq("owner_type", SYSTEM).eq("visibility", PUBLIC).eq("status", READY);
        if (user != null) {
            query.or().eq("owner_type", USER).eq("owner_id", user.getId());
        }
        return questionBankMapper.selectList(query);
    }

    /**
     * 查询 AI 可检索的题库，官方仅公开 READY，个人排除 DISABLED。
     *
     * @param userId 当前用户 ID
     * @return 可检索题库列表
     */
    @Override
    public List<QuestionBank> listIndexableBanks(Long userId) {
        User user = userId == null ? null : userMapper.selectById(userId);
        boolean memberAccess = membershipService.hasMemberAccess(user);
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
        return questionBankMapper.selectList(query);
    }

    /**
     * 判断官方题是否属于至少一个公开 READY 题库；从未入库的旧孤立官方题保留兼容读取。
     *
     * @param questionId 官方题 ID
     * @return 可公开读取时返回 true
     */
    private boolean hasReadyPublicBankOrLegacyOrphan(Long questionId) {
        List<Long> bankIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_id", questionId)).stream()
                .map(QuestionBankQuestion::getQuestionBankId).toList();
        if (bankIds.isEmpty()) {
            return true;
        }
        return questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .in("id", bankIds)
                .eq("owner_type", SYSTEM)
                .eq("visibility", PUBLIC)
                .eq("status", READY)) > 0;
    }

    /**
     * 判断官方题是否可经至少一个非会员公开 READY 题库读取，旧孤立官方题保持公开。
     *
     * @param questionId 官方题 ID
     * @return 存在免费公开入口时返回 true
     */
    private boolean hasReadyPublicFreeBankOrLegacyOrphan(Long questionId) {
        List<Long> bankIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_id", questionId)).stream()
                .map(QuestionBankQuestion::getQuestionBankId).toList();
        if (bankIds.isEmpty()) {
            return true;
        }
        return questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .in("id", bankIds)
                .eq("owner_type", SYSTEM)
                .eq("visibility", PUBLIC)
                .eq("status", READY)
                .eq("member_only", false)) > 0;
    }

    /**
     * 校验会员题库访问权益，管理员和有效会员放行。
     *
     * @param bank 官方题库
     * @param user 当前用户
     */
    private void requireMemberBankAccess(QuestionBank bank, User user) {
        if (Boolean.TRUE.equals(bank.getMemberOnly()) && !membershipService.hasMemberAccess(user)) {
            throw new BusinessException(ErrorCode.MEMBERSHIP_REQUIRED);
        }
    }

    /**
     * 校验题目自身及题库关系的会员权益，避免直接题目 URL 绕过会员题库入口。
     *
     * @param question 官方题目
     * @param questionId 题目 ID
     * @param user 当前用户
     */
    private void requireMemberQuestionAccess(Question question, Long questionId, User user) {
        if (membershipService.hasMemberAccess(user)) {
            return;
        }
        if (Boolean.TRUE.equals(question.getMemberOnly())
                || !hasReadyPublicFreeBankOrLegacyOrphan(questionId)) {
            throw new BusinessException(ErrorCode.MEMBERSHIP_REQUIRED);
        }
    }

    /**
     * 锁定题库或将无效 ID 统一转换为参数错误或 404。
     *
     * @param bankId 题库 ID
     * @return 已锁定题库
     */
    private QuestionBank getBankForUpdate(Long bankId) {
        if (bankId == null || bankId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        QuestionBank bank = questionBankMapper.selectByIdForUpdate(bankId);
        if (bank == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        return bank;
    }

    /**
     * 锁定题目或将无效 ID 统一转换为参数错误或 404。
     *
     * @param questionId 题目 ID
     * @return 已锁定题目
     */
    private Question getQuestionForUpdate(Long questionId) {
        if (questionId == null || questionId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Question question = questionMapper.selectByIdForUpdate(questionId);
        if (question == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        return question;
    }

    /**
     * 读取题库或将无效 ID 统一转换为 404。
     *
     * @param bankId 题库 ID
     * @return 题库实体
     */
    private QuestionBank getBank(Long bankId) {
        if (bankId == null || bankId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        QuestionBank bank = questionBankMapper.selectById(bankId);
        if (bank == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        return bank;
    }

    /**
     * 读取题目或将无效 ID 统一转换为 404。
     *
     * @param questionId 题目 ID
     * @return 题目实体
     */
    private Question getQuestion(Long questionId) {
        if (questionId == null || questionId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        Question question = questionMapper.selectById(questionId);
        if (question == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        return question;
    }

    /**
     * 确保需要所有权的操作具有登录身份。
     *
     * @param user 当前用户
     */
    private void requireLogin(User user) {
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
    }

    /**
     * 判断当前用户是否为管理员。
     *
     * @param user 当前用户
     * @return 是管理员时返回 true
     */
    private boolean isAdmin(User user) {
        return user != null && UserRoleEnum.ADMIN.getValue().equals(user.getUserRole());
    }
}
