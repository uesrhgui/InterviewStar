package com.interviewstar.platform.service.questions.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.constant.CommonConstant;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import com.interviewstar.platform.model.dto.questions.QuestionAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionEditRequest;
import com.interviewstar.platform.model.dto.questions.QuestionQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionUpdateRequest;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionVO;
import com.interviewstar.platform.service.questions.QuestionContentHasher;
import com.interviewstar.platform.service.questions.QuestionIndexOutboxService;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.questions.QuestionService;
import com.interviewstar.platform.service.membership.MembershipService;
import com.interviewstar.platform.service.users.UserService;
import com.interviewstar.platform.utils.SqlUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 题目服务实现，沿用答案宇宙查询、校验和 VO 主体并适配归属、内容哈希和 outbox。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class QuestionServiceImpl extends ServiceImpl<QuestionMapper, Question> implements QuestionService {

    private static final String SYSTEM = "SYSTEM";
    private static final String USER = "USER";
    private static final Set<String> QUESTION_TYPES = Set.of("BASIC", "EXPERIENCE", "DESIGN", "ALGORITHM");
    private static final Set<String> DIFFICULTIES = Set.of("EASY", "MEDIUM", "HARD");
    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "id", "id",
            "title", "title",
            "createTime", "created_at",
            "updateTime", "updated_at",
            "createdAt", "created_at",
            "updatedAt", "updated_at",
            "difficulty", "difficulty",
            "questionType", "question_type");

    private final UserService userService;
    private final QuestionPermissionService permissionService;
    private final QuestionBankQuestionMapper relationMapper;
    private final QuestionIndexOutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final QuestionContentHasher contentHasher;
    private final MembershipService membershipService;

    /**
     * 保留旧题目长度校验，并增加数据库必填内容、题型和难度约束。
     *
     * @param question 题目实体
     * @param add 是否创建
     */
    @Override
    public void validQuestion(Question question, boolean add) {
        ThrowUtils.throwIf(question == null, ErrorCode.PARAMS_ERROR);
        if (add) {
            ThrowUtils.throwIf(StringUtils.isBlank(question.getTitle()), ErrorCode.PARAMS_ERROR);
            ThrowUtils.throwIf(StringUtils.isBlank(question.getContent()), ErrorCode.PARAMS_ERROR, "题目内容不能为空");
        }
        if (StringUtils.isNotBlank(question.getTitle())) {
            ThrowUtils.throwIf(question.getTitle().length() > 80, ErrorCode.PARAMS_ERROR, "标题过长");
        }
        if (StringUtils.isNotBlank(question.getContent())) {
            ThrowUtils.throwIf(question.getContent().length() > 10240, ErrorCode.PARAMS_ERROR, "内容过长");
        }
        if (StringUtils.isNotBlank(question.getTagsJson())) {
            ThrowUtils.throwIf(question.getTagsJson().length() > 1024, ErrorCode.PARAMS_ERROR, "标签过长");
        }
        if (StringUtils.isNotBlank(question.getAnswer())) {
            ThrowUtils.throwIf(question.getAnswer().length() > 20000, ErrorCode.PARAMS_ERROR, "答案过长");
        }
        ThrowUtils.throwIf(!QUESTION_TYPES.contains(question.getQuestionType()), ErrorCode.PARAMS_ERROR, "题型非法");
        ThrowUtils.throwIf(!DIFFICULTIES.contains(question.getDifficulty()), ErrorCode.PARAMS_ERROR, "难度非法");
    }

    /**
     * 创建题目、可选题库关系和 UPSERT 事件，三者由同一事务提交。
     *
     * @param addRequest 创建请求
     * @param bankId 目标题库 ID，可为空
     * @param user 当前用户
     * @param official 是否官方题目
     * @return 新题目 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public long createQuestion(QuestionAddRequest addRequest, Long bankId, User user, boolean official) {
        ThrowUtils.throwIf(addRequest == null || user == null, ErrorCode.PARAMS_ERROR);
        if (official && !userService.isAdmin(user)) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        QuestionBank bank = null;
        if (bankId != null) {
            bank = permissionService.requireBankWritableForUpdate(bankId, user);
            boolean bankOfficial = SYSTEM.equals(bank.getOwnerType());
            ThrowUtils.throwIf(bankOfficial != official, ErrorCode.PARAMS_ERROR, "题库与题目归属不兼容");
        }
        Question question = new Question();
        question.setTitle(addRequest.getTitle());
        question.setContent(addRequest.getContent());
        question.setAnswer(addRequest.getAnswer());
        question.setTagsJson(writeList(addRequest.getTags()));
        question.setSkillsJson(writeList(addRequest.getSkills()));
        question.setQuestionType(StringUtils.defaultIfBlank(addRequest.getQuestionType(), "BASIC"));
        question.setDifficulty(StringUtils.defaultIfBlank(addRequest.getDifficulty(), "MEDIUM"));
        question.setMemberOnly(official && Boolean.TRUE.equals(addRequest.getMemberOnly()));
        question.setOwnerType(official ? SYSTEM : USER);
        question.setOwnerId(official ? null : bank == null ? user.getId() : bank.getOwnerId());
        question.setSourceType("ADMIN");
        question.setCreatedBy(user.getId());
        validQuestion(question, true);
        question.setContentHash(contentHasher.hash(question));
        ThrowUtils.throwIf(!this.save(question), ErrorCode.OPERATION_ERROR);
        if (bank != null) {
            QuestionBankQuestion relation = new QuestionBankQuestion();
            relation.setQuestionBankId(bank.getId());
            relation.setQuestionId(question.getId());
            ThrowUtils.throwIf(relationMapper.insert(relation) != 1, ErrorCode.OPERATION_ERROR);
        }
        outboxService.recordUpsert(question.getId(), question.getContentHash());
        return question.getId();
    }

    /**
     * 按管理员请求更新题目并写入新的内容哈希与索引事件。
     *
     * @param updateRequest 更新请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateQuestion(QuestionUpdateRequest updateRequest, User user) {
        ThrowUtils.throwIf(updateRequest == null || updateRequest.getId() == null, ErrorCode.PARAMS_ERROR);
        Question question = permissionService.requireQuestionWritableForUpdate(updateRequest.getId(), user);
        return applyUpdate(question, updateRequest.getTitle(), updateRequest.getContent(), updateRequest.getTags(),
                updateRequest.getSkills(), updateRequest.getAnswer(), updateRequest.getQuestionType(),
                updateRequest.getDifficulty(), updateRequest.getMemberOnly());
    }

    /**
     * 按用户请求编辑题目并写入新的内容哈希与索引事件。
     *
     * @param editRequest 编辑请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateQuestion(QuestionEditRequest editRequest, User user) {
        ThrowUtils.throwIf(editRequest == null || editRequest.getId() == null, ErrorCode.PARAMS_ERROR);
        Question question = permissionService.requireQuestionWritableForUpdate(editRequest.getId(), user);
        return applyUpdate(question, editRequest.getTitle(), editRequest.getContent(), editRequest.getTags(),
                editRequest.getSkills(), editRequest.getAnswer(), editRequest.getQuestionType(),
                editRequest.getDifficulty(), editRequest.getMemberOnly());
    }

    /**
     * 删除题目及其全部关系，并在同事务写入 DELETE 事件。
     *
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteQuestion(long questionId, User user) {
        List<Long> bankIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_id", questionId)).stream()
                .map(QuestionBankQuestion::getQuestionBankId).distinct().sorted().toList();
        for (Long bankId : bankIds) {
            permissionService.requireBankWritableForUpdate(bankId, user);
        }
        Question question = permissionService.requireQuestionWritableForUpdate(questionId, user);
        relationMapper.delete(new QueryWrapper<QuestionBankQuestion>().eq("question_id", question.getId()));
        ThrowUtils.throwIf(!this.removeById(question.getId()), ErrorCode.OPERATION_ERROR);
        outboxService.recordDelete(question.getId());
        return true;
    }

    /**
     * 保留旧批量删除签名，从 Spring Security 上下文取得当前用户。
     *
     * @param questionIdList 题目 ID 列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchDeleteQuestions(List<Long> questionIdList) {
        batchDeleteQuestions(questionIdList, userService.getLoginUser(null));
    }

    /**
     * 在单一事务中批量删除题目及关系。
     *
     * @param questionIdList 题目 ID 列表
     * @param user 当前用户
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchDeleteQuestions(List<Long> questionIdList, User user) {
        ThrowUtils.throwIf(questionIdList == null || questionIdList.isEmpty(), ErrorCode.PARAMS_ERROR,
                "要删除的题目列表不能为空");
        for (Long questionId : questionIdList.stream().sorted().toList()) {
            deleteQuestion(questionId, user);
        }
    }

    /**
     * 保留旧题目查询条件构造主体，并适配 JSON 列、归属列和安全排序白名单。
     *
     * @param request 查询请求
     * @return 查询条件
     */
    @Override
    public QueryWrapper<Question> getQueryWrapper(QuestionQueryRequest request) {
        QueryWrapper<Question> query = new QueryWrapper<>();
        if (request == null) {
            return query;
        }
        if (StringUtils.isNotBlank(request.getSearchText())) {
            query.and(wrapper -> wrapper.like("title", request.getSearchText())
                    .or().like("content", request.getSearchText()));
        }
        query.like(StringUtils.isNotBlank(request.getTitle()), "title", request.getTitle());
        query.like(StringUtils.isNotBlank(request.getContent()), "content", request.getContent());
        query.like(StringUtils.isNotBlank(request.getAnswer()), "answer", request.getAnswer());
        if (request.getTags() != null) {
            for (String tag : request.getTags()) {
                query.like("tags_json", "\"" + tag + "\"");
            }
        }
        query.ne(ObjectUtils.isNotEmpty(request.getNotId()), "id", request.getNotId());
        query.eq(ObjectUtils.isNotEmpty(request.getId()), "id", request.getId());
        query.eq(ObjectUtils.isNotEmpty(request.getUserId()), "owner_id", request.getUserId());
        query.eq(ObjectUtils.isNotEmpty(request.getOwnerId()), "owner_id", request.getOwnerId());
        query.eq(StringUtils.isNotBlank(request.getOwnerType()), "owner_type", request.getOwnerType());
        query.eq(StringUtils.isNotBlank(request.getQuestionType()), "question_type", request.getQuestionType());
        query.eq(StringUtils.isNotBlank(request.getDifficulty()), "difficulty", request.getDifficulty());
        String sortField = request.getSortField();
        if (SqlUtils.validSortField(sortField) && SORT_COLUMNS.containsKey(sortField)) {
            query.orderBy(true, CommonConstant.SORT_ORDER_ASC.equals(request.getSortOrder()), SORT_COLUMNS.get(sortField));
        }
        return query;
    }

    /**
     * 保留旧按题库分页查询逻辑，使用关系表限定题目 ID。
     *
     * @param request 查询请求
     * @return 题目分页
     */
    @Override
    public Page<Question> listQuestionByPage(QuestionQueryRequest request) {
        QuestionQueryRequest effective = request == null ? new QuestionQueryRequest() : request;
        QueryWrapper<Question> query = getQueryWrapper(effective);
        Long bankId = effective.getQuestionBankId();
        if (bankId != null) {
            List<Long> questionIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                            .eq("question_bank_id", bankId)).stream()
                    .map(QuestionBankQuestion::getQuestionId).toList();
            if (questionIds.isEmpty()) {
                return new Page<>(effective.getCurrent(), effective.getPageSize(), 0);
            }
            query.in("id", questionIds);
        }
        return this.page(new Page<>(effective.getCurrent(), effective.getPageSize()), query);
    }

    /**
     * 分页查询公开官方或当前用户题库中的题目，防止跨用户私有数据泄露。
     *
     * @param request 查询请求
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题目
     * @return 题目分页
     */
    @Override
    public Page<Question> listVisibleQuestionByPage(QuestionQueryRequest request, User user, boolean onlyMine) {
        QuestionQueryRequest effective = request == null ? new QuestionQueryRequest() : request;
        if (effective.getQuestionBankId() != null) {
            QuestionBank bank = permissionService.requireBankReadable(effective.getQuestionBankId(), user);
            ThrowUtils.throwIf(onlyMine && (user == null || !Objects.equals(bank.getOwnerId(), user.getId())),
                    ErrorCode.NOT_FOUND_ERROR);
            List<Long> questionIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                            .eq("question_bank_id", bank.getId())).stream()
                    .map(QuestionBankQuestion::getQuestionId).toList();
            if (questionIds.isEmpty()) {
                return new Page<>(effective.getCurrent(), effective.getPageSize(), 0);
            }
            QueryWrapper<Question> query = getQueryWrapper(effective).in("id", questionIds)
                    .eq("owner_type", bank.getOwnerType());
            if (USER.equals(bank.getOwnerType())) {
                query.eq("owner_id", bank.getOwnerId());
            }
            restrictVisibleOwnership(query, user, onlyMine);
            return this.page(new Page<>(effective.getCurrent(), effective.getPageSize()), query);
        }
        boolean memberAccess = membershipService.hasMemberAccess(user);
        List<Long> bankIds = permissionService.listVisibleBanks(user, onlyMine).stream()
                .filter(bank -> onlyMine || memberAccess || !Boolean.TRUE.equals(bank.getMemberOnly()))
                .map(QuestionBank::getId).toList();
        if (bankIds.isEmpty()) {
            return new Page<>(effective.getCurrent(), effective.getPageSize(), 0);
        }
        List<Long> questionIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .in("question_bank_id", bankIds)).stream()
                .map(QuestionBankQuestion::getQuestionId).distinct().toList();
        if (questionIds.isEmpty()) {
            return new Page<>(effective.getCurrent(), effective.getPageSize(), 0);
        }
        QueryWrapper<Question> query = getQueryWrapper(effective).in("id", questionIds);
        restrictVisibleOwnership(query, user, onlyMine);
        return this.page(new Page<>(effective.getCurrent(), effective.getPageSize()), query);
    }

    /**
     * 在普通题目列表的最终 SQL 上限制题目归属，防御异常关系造成跨用户泄露。
     *
     * @param query 查询条件
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题目
     */
    private void restrictVisibleOwnership(QueryWrapper<Question> query, User user, boolean onlyMine) {
        if (onlyMine) {
            if (user == null) {
                throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
            }
            query.eq("owner_type", USER).eq("owner_id", user.getId());
            return;
        }
        query.and(condition -> {
            condition.eq("owner_type", SYSTEM);
            if (user != null) {
                condition.or().eq("owner_type", USER).eq("owner_id", user.getId());
            }
        });
    }

    /**
     * 获取单个题目 VO 并填充所有者或创建人信息。
     *
     * @param question 题目实体
     * @param request 当前请求
     * @return 题目 VO
     */
    @Override
    public QuestionVO getQuestionVO(Question question, HttpServletRequest request) {
        Long userId = question.getOwnerId() == null ? question.getCreatedBy() : question.getOwnerId();
        User user = userId == null ? null : userService.getById(userId);
        return toVO(question, user, true);
    }

    /**
     * 批量获取题目 VO 并批量填充用户信息。
     *
     * @param page 题目实体分页
     * @param request 当前请求
     * @return 题目 VO 分页
     */
    @Override
    public Page<QuestionVO> getQuestionVOPage(Page<Question> page, HttpServletRequest request) {
        Page<QuestionVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        if (page.getRecords().isEmpty()) {
            return result;
        }
        Set<Long> userIds = page.getRecords().stream()
                .map(question -> question.getOwnerId() == null ? question.getCreatedBy() : question.getOwnerId())
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> users = userIds.isEmpty() ? Map.of() : userService.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, value -> value));
        User currentUser = userService.getLoginUserPermitNull(request);
        boolean memberAccess = membershipService.hasMemberAccess(currentUser);
        result.setRecords(page.getRecords().stream().map(question -> {
            Long userId = question.getOwnerId() == null ? question.getCreatedBy() : question.getOwnerId();
            boolean accessible = !SYSTEM.equals(question.getOwnerType())
                    || !Boolean.TRUE.equals(question.getMemberOnly())
                    || memberAccess;
            return toVO(question, userId == null ? null : users.get(userId), accessible);
        }).toList());
        return result;
    }

    /**
     * 应用非空题目字段、重新计算哈希并在同事务写入 UPSERT 事件。
     *
     * @param question 原题目
     * @param title 新标题
     * @param content 新内容
     * @param tags 新标签
     * @param skills 新技能
     * @param answer 新答案
     * @param questionType 新题型
     * @param difficulty 新难度
     * @param memberOnly 新会员专享标记
     * @return 更新成功返回 true
     */
    private boolean applyUpdate(Question question, String title, String content, List<String> tags,
            List<String> skills, String answer, String questionType, String difficulty, Boolean memberOnly) {
        if (title != null) {
            question.setTitle(title);
        }
        if (content != null) {
            question.setContent(content);
        }
        if (tags != null) {
            question.setTagsJson(writeList(tags));
        }
        if (skills != null) {
            question.setSkillsJson(writeList(skills));
        }
        if (answer != null) {
            question.setAnswer(answer);
        }
        if (questionType != null) {
            question.setQuestionType(questionType);
        }
        if (difficulty != null) {
            question.setDifficulty(difficulty);
        }
        if (memberOnly != null) {
            boolean valid = SYSTEM.equals(question.getOwnerType()) || !Boolean.TRUE.equals(memberOnly);
            ThrowUtils.throwIf(!valid, ErrorCode.PARAMS_ERROR, "个人题目不能设置为会员专享");
            question.setMemberOnly(Boolean.TRUE.equals(memberOnly));
        }
        validQuestion(question, false);
        question.setContentHash(contentHasher.hash(question));
        ThrowUtils.throwIf(!this.updateById(question), ErrorCode.OPERATION_ERROR);
        outboxService.recordUpsert(question.getId(), question.getContentHash());
        return true;
    }

    /**
     * 将标签或技能列表序列化为 JSON。
     *
     * @param values 字符串列表
     * @return JSON 文本，输入为空时返回 null
     */
    private String writeList(List<String> values) {
        if (values == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "标签格式错误");
        }
    }

    /**
     * 将题目与用户实体组装为 VO。
     *
     * @param question 题目实体
     * @param user 关联用户
     * @param accessible 当前用户是否可读取完整内容
     * @return 题目 VO
     */
    private QuestionVO toVO(Question question, User user, boolean accessible) {
        QuestionVO view = QuestionVO.objToVo(question);
        view.setUser(userService.getUserVO(user));
        view.setAccessible(accessible);
        if (!accessible) {
            view.setContent(null);
            view.setAnswer(null);
        }
        return view;
    }
}
