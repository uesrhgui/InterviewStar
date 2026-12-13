package com.interviewstar.platform.service.questions.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.constant.CommonConstant;
import com.interviewstar.platform.mapper.questions.QuestionBankMapper;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import com.interviewstar.platform.model.dto.questions.QuestionBankAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankEditRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankUpdateRequest;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionBankVO;
import com.interviewstar.platform.service.questions.QuestionBankService;
import com.interviewstar.platform.service.questions.QuestionIndexOutboxService;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.membership.MembershipService;
import com.interviewstar.platform.service.users.UserService;
import com.interviewstar.platform.utils.SqlUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Comparator;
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
 * 题库服务实现，沿用答案宇宙查询与校验主体并增加所有权、级联删除和索引事务。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class QuestionBankServiceImpl extends ServiceImpl<QuestionBankMapper, QuestionBank>
        implements QuestionBankService {

    private static final String SYSTEM = "SYSTEM";
    private static final String USER = "USER";
    private static final String PUBLIC = "PUBLIC";
    private static final String PRIVATE = "PRIVATE";
    private static final Set<String> STATUSES = Set.of("DRAFT", "READY", "DISABLED");
    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "id", "id",
            "title", "title",
            "createTime", "created_at",
            "updateTime", "updated_at",
            "createdAt", "created_at",
            "updatedAt", "updated_at",
            "status", "status");

    private final UserService userService;
    private final QuestionPermissionService permissionService;
    private final QuestionBankQuestionMapper relationMapper;
    private final QuestionMapper questionMapper;
    private final QuestionIndexOutboxService outboxService;
    private final MembershipService membershipService;

    /**
     * 保留旧题库参数校验规则，并补充当前状态枚举校验。
     *
     * @param questionBank 题库实体
     * @param add 是否创建
     */
    @Override
    public void validQuestionBank(QuestionBank questionBank, boolean add) {
        ThrowUtils.throwIf(questionBank == null, ErrorCode.PARAMS_ERROR);
        if (add) {
            ThrowUtils.throwIf(StringUtils.isBlank(questionBank.getTitle()), ErrorCode.PARAMS_ERROR);
        }
        if (StringUtils.isNotBlank(questionBank.getTitle())) {
            ThrowUtils.throwIf(questionBank.getTitle().length() > 80, ErrorCode.PARAMS_ERROR, "标题过长");
        }
        if (StringUtils.isNotBlank(questionBank.getDescription())) {
            ThrowUtils.throwIf(questionBank.getDescription().length() > 2000, ErrorCode.PARAMS_ERROR, "描述过长");
        }
        if (StringUtils.isNotBlank(questionBank.getPicture())) {
            ThrowUtils.throwIf(questionBank.getPicture().length() > 2048, ErrorCode.PARAMS_ERROR, "图片地址过长");
        }
        if (questionBank.getStatus() != null) {
            ThrowUtils.throwIf(!STATUSES.contains(questionBank.getStatus()), ErrorCode.PARAMS_ERROR, "题库状态非法");
        }
    }

    /**
     * 创建官方或个人题库，归属和可见性由服务端而非请求体决定。
     *
     * @param addRequest 创建请求
     * @param user 当前用户
     * @param official 是否官方题库
     * @return 新题库 ID
     */
    @Override
    public long createQuestionBank(QuestionBankAddRequest addRequest, User user, boolean official) {
        ThrowUtils.throwIf(addRequest == null || user == null, ErrorCode.PARAMS_ERROR);
        if (official && !userService.isAdmin(user)) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        QuestionBank bank = new QuestionBank();
        bank.setTitle(addRequest.getTitle());
        bank.setDescription(addRequest.getDescription());
        bank.setPicture(addRequest.getPicture());
        bank.setOwnerType(official ? SYSTEM : USER);
        bank.setOwnerId(official ? null : user.getId());
        bank.setVisibility(official ? PUBLIC : PRIVATE);
        bank.setStatus(StringUtils.defaultIfBlank(addRequest.getStatus(), official ? "READY" : "DRAFT"));
        bank.setMemberOnly(official && Boolean.TRUE.equals(addRequest.getMemberOnly()));
        bank.setCreatedBy(user.getId());
        validQuestionBank(bank, true);
        ThrowUtils.throwIf(!this.save(bank), ErrorCode.OPERATION_ERROR);
        return bank.getId();
    }

    /**
     * 按管理员请求更新题库，并在可见性或状态变化时生成索引事件。
     *
     * @param updateRequest 更新请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateQuestionBank(QuestionBankUpdateRequest updateRequest, User user) {
        ThrowUtils.throwIf(updateRequest == null || updateRequest.getId() == null, ErrorCode.PARAMS_ERROR);
        QuestionBank bank = permissionService.requireBankWritableForUpdate(updateRequest.getId(), user);
        return applyUpdate(bank, updateRequest.getTitle(), updateRequest.getDescription(), updateRequest.getPicture(),
                updateRequest.getVisibility(), updateRequest.getStatus(), updateRequest.getMemberOnly());
    }

    /**
     * 按用户编辑请求更新题库。
     *
     * @param editRequest 编辑请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateQuestionBank(QuestionBankEditRequest editRequest, User user) {
        ThrowUtils.throwIf(editRequest == null || editRequest.getId() == null, ErrorCode.PARAMS_ERROR);
        QuestionBank bank = permissionService.requireBankWritableForUpdate(editRequest.getId(), user);
        return applyUpdate(bank, editRequest.getTitle(), editRequest.getDescription(), editRequest.getPicture(),
                editRequest.getVisibility(), editRequest.getStatus(), editRequest.getMemberOnly());
    }

    /**
     * 删除题库及关系，仅级联删除不再被引用的个人题目，并记录索引变化。
     *
     * @param bankId 题库 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteQuestionBank(long bankId, User user) {
        QuestionBank bank = permissionService.requireBankWritableForUpdate(bankId, user);
        List<QuestionBankQuestion> relations = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_bank_id", bankId)).stream()
                .sorted(Comparator.comparing(QuestionBankQuestion::getQuestionId)).toList();
        relationMapper.delete(new QueryWrapper<QuestionBankQuestion>().eq("question_bank_id", bankId));
        ThrowUtils.throwIf(!this.removeById(bankId), ErrorCode.OPERATION_ERROR);
        for (QuestionBankQuestion relation : relations) {
            Question question = questionMapper.selectByIdForUpdate(relation.getQuestionId());
            if (question == null) {
                continue;
            }
            long remaining = relationMapper.selectCount(new QueryWrapper<QuestionBankQuestion>()
                    .eq("question_id", question.getId()));
            if (remaining == 0 && USER.equals(question.getOwnerType())
                    && Objects.equals(bank.getOwnerId(), question.getOwnerId())) {
                ThrowUtils.throwIf(questionMapper.deleteById(question.getId()) != 1, ErrorCode.OPERATION_ERROR);
                outboxService.recordDelete(question.getId());
            } else {
                outboxService.recordUpsert(question.getId(), question.getContentHash());
            }
        }
        return true;
    }

    /**
     * 保留旧题库查询条件构造方式并映射 owner_id 与安全排序列。
     *
     * @param request 查询请求
     * @return 查询条件
     */
    @Override
    public QueryWrapper<QuestionBank> getQueryWrapper(QuestionBankQueryRequest request) {
        QueryWrapper<QuestionBank> query = new QueryWrapper<>();
        if (request == null) {
            return query;
        }
        if (StringUtils.isNotBlank(request.getSearchText())) {
            query.and(wrapper -> wrapper.like("title", request.getSearchText())
                    .or().like("description", request.getSearchText()));
        }
        query.like(StringUtils.isNotBlank(request.getTitle()), "title", request.getTitle());
        query.like(StringUtils.isNotBlank(request.getDescription()), "description", request.getDescription());
        query.ne(ObjectUtils.isNotEmpty(request.getNotId()), "id", request.getNotId());
        query.eq(ObjectUtils.isNotEmpty(request.getId()), "id", request.getId());
        query.eq(ObjectUtils.isNotEmpty(request.getUserId()), "owner_id", request.getUserId());
        query.eq(ObjectUtils.isNotEmpty(request.getOwnerId()), "owner_id", request.getOwnerId());
        query.eq(StringUtils.isNotBlank(request.getOwnerType()), "owner_type", request.getOwnerType());
        query.eq(StringUtils.isNotBlank(request.getVisibility()), "visibility", request.getVisibility());
        query.eq(StringUtils.isNotBlank(request.getStatus()), "status", request.getStatus());
        query.eq(ObjectUtils.isNotEmpty(request.getPicture()), "picture", request.getPicture());
        String sortField = request.getSortField();
        if (SqlUtils.validSortField(sortField) && SORT_COLUMNS.containsKey(sortField)) {
            query.orderBy(true, CommonConstant.SORT_ORDER_ASC.equals(request.getSortOrder()), SORT_COLUMNS.get(sortField));
        }
        return query;
    }

    /**
     * 分页查询可见题库，数据库层面限制在公开官方或本人题库 ID 集合内。
     *
     * @param queryRequest 查询请求
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题库
     * @return 题库分页
     */
    @Override
    public Page<QuestionBank> listVisibleQuestionBanks(QuestionBankQueryRequest queryRequest, User user,
            boolean onlyMine) {
        QuestionBankQueryRequest effective = queryRequest == null ? new QuestionBankQueryRequest() : queryRequest;
        List<Long> bankIds = permissionService.listVisibleBanks(user, onlyMine).stream()
                .map(QuestionBank::getId).toList();
        Page<QuestionBank> empty = new Page<>(effective.getCurrent(), effective.getPageSize(), 0);
        if (bankIds.isEmpty()) {
            return empty;
        }
        QueryWrapper<QuestionBank> query = getQueryWrapper(effective).in("id", bankIds);
        return this.page(new Page<>(effective.getCurrent(), effective.getPageSize()), query);
    }

    /**
     * 获取单个题库 VO 并填充所有者或创建人信息。
     *
     * @param questionBank 题库实体
     * @param request 当前请求
     * @return 题库 VO
     */
    @Override
    public QuestionBankVO getQuestionBankVO(QuestionBank questionBank, HttpServletRequest request) {
        Long relatedUserId = questionBank.getOwnerId() == null ? questionBank.getCreatedBy() : questionBank.getOwnerId();
        User user = relatedUserId == null ? null : userService.getById(relatedUserId);
        return toVO(questionBank, user, userService.getLoginUserPermitNull(request));
    }

    /**
     * 批量获取题库 VO，保留旧用户批量查询方式避免逐条查询。
     *
     * @param page 题库实体分页
     * @param request 当前请求
     * @return 题库 VO 分页
     */
    @Override
    public Page<QuestionBankVO> getQuestionBankVOPage(Page<QuestionBank> page, HttpServletRequest request) {
        Page<QuestionBankVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        if (page.getRecords().isEmpty()) {
            return result;
        }
        Set<Long> userIds = page.getRecords().stream()
                .map(bank -> bank.getOwnerId() == null ? bank.getCreatedBy() : bank.getOwnerId())
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> users = userIds.isEmpty() ? Map.of() : userService.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, value -> value));
        User currentUser = userService.getLoginUserPermitNull(request);
        result.setRecords(page.getRecords().stream().map(bank -> {
            Long userId = bank.getOwnerId() == null ? bank.getCreatedBy() : bank.getOwnerId();
            return toVO(bank, userId == null ? null : users.get(userId), currentUser);
        }).toList());
        return result;
    }

    /**
     * 应用非空字段更新并处理可见范围变化产生的索引事件。
     *
     * @param bank 原题库
     * @param title 新标题
     * @param description 新描述
     * @param picture 新图片
     * @param visibility 新可见范围
     * @param status 新状态
     * @param memberOnly 新会员专享标记
     * @return 更新成功返回 true
     */
    private boolean applyUpdate(QuestionBank bank, String title, String description, String picture,
            String visibility, String status, Boolean memberOnly) {
        String oldVisibility = bank.getVisibility();
        String oldStatus = bank.getStatus();
        Boolean oldMemberOnly = bank.getMemberOnly();
        if (title != null) {
            bank.setTitle(title);
        }
        if (description != null) {
            bank.setDescription(description);
        }
        if (picture != null) {
            bank.setPicture(picture);
        }
        if (visibility != null) {
            boolean valid = SYSTEM.equals(bank.getOwnerType()) && PUBLIC.equals(visibility)
                    || USER.equals(bank.getOwnerType()) && PRIVATE.equals(visibility);
            ThrowUtils.throwIf(!valid, ErrorCode.PARAMS_ERROR, "题库可见范围非法");
            bank.setVisibility(visibility);
        }
        if (status != null) {
            bank.setStatus(status);
        }
        if (memberOnly != null) {
            boolean valid = SYSTEM.equals(bank.getOwnerType()) || !Boolean.TRUE.equals(memberOnly);
            ThrowUtils.throwIf(!valid, ErrorCode.PARAMS_ERROR, "个人题库不能设置为会员专享");
            bank.setMemberOnly(Boolean.TRUE.equals(memberOnly));
        }
        validQuestionBank(bank, false);
        ThrowUtils.throwIf(!this.updateById(bank), ErrorCode.OPERATION_ERROR);
        if (!Objects.equals(oldVisibility, bank.getVisibility()) || !Objects.equals(oldStatus, bank.getStatus())
                || !Objects.equals(oldMemberOnly, bank.getMemberOnly())) {
            writeBankQuestionUpserts(bank.getId());
        }
        return true;
    }

    /**
     * 为题库内全部题目写入 UPSERT 事件，用于题库范围或状态变化。
     *
     * @param bankId 题库 ID
     */
    private void writeBankQuestionUpserts(Long bankId) {
        List<QuestionBankQuestion> relations = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_bank_id", bankId)).stream()
                .sorted(Comparator.comparing(QuestionBankQuestion::getQuestionId)).toList();
        for (QuestionBankQuestion relation : relations) {
            Question question = questionMapper.selectByIdForUpdate(relation.getQuestionId());
            if (question != null) {
                outboxService.recordUpsert(question.getId(), question.getContentHash());
            }
        }
    }

    /**
     * 将题库和用户实体组装为 VO。
     *
     * @param bank 题库实体
     * @param user 关联用户
     * @param currentUser 当前访问用户
     * @return 题库 VO
     */
    private QuestionBankVO toVO(QuestionBank bank, User user, User currentUser) {
        QuestionBankVO view = QuestionBankVO.objToVo(bank);
        view.setUser(userService.getUserVO(user));
        boolean accessible = !SYSTEM.equals(bank.getOwnerType())
                || !Boolean.TRUE.equals(bank.getMemberOnly())
                || membershipService.hasMemberAccess(currentUser);
        view.setAccessible(accessible);
        return view;
    }
}
