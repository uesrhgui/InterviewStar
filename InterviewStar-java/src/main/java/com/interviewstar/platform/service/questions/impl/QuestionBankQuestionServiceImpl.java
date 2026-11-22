package com.interviewstar.platform.service.questions.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.constant.CommonConstant;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionUpdateRequest;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionBankQuestionVO;
import com.interviewstar.platform.service.questions.QuestionBankQuestionService;
import com.interviewstar.platform.service.questions.QuestionBankService;
import com.interviewstar.platform.service.questions.QuestionIndexOutboxService;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.questions.QuestionService;
import com.interviewstar.platform.service.users.UserService;
import com.interviewstar.platform.utils.SqlUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.aop.framework.AopContext;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 题库题目关系服务实现，保留旧分批异步绑定流程并适配所有权、事务和索引事件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class QuestionBankQuestionServiceImpl extends ServiceImpl<QuestionBankQuestionMapper, QuestionBankQuestion>
        implements QuestionBankQuestionService {

    private final UserService userService;
    private final QuestionService questionService;
    private final QuestionBankService questionBankService;
    private final QuestionPermissionService permissionService;
    private final QuestionIndexOutboxService outboxService;

    /**
     * 保留旧关系存在性校验。
     *
     * @param relation 关系实体
     * @param add 是否创建
     */
    @Override
    public void validQuestionBankQuestion(QuestionBankQuestion relation, boolean add) {
        ThrowUtils.throwIf(relation == null, ErrorCode.PARAMS_ERROR);
        if (relation.getQuestionId() != null) {
            ThrowUtils.throwIf(questionService.getById(relation.getQuestionId()) == null,
                    ErrorCode.NOT_FOUND_ERROR, "题目不存在");
        }
        if (relation.getQuestionBankId() != null) {
            ThrowUtils.throwIf(questionBankService.getById(relation.getQuestionBankId()) == null,
                    ErrorCode.NOT_FOUND_ERROR, "题库不存在");
        }
    }

    /**
     * 创建单条关系并记录题目 UPSERT 事件。
     *
     * @param request 创建请求
     * @param user 当前用户
     * @return 关系 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public long createRelation(QuestionBankQuestionAddRequest request, User user) {
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR);
        permissionService.validateRelationForUpdate(request.getQuestionBankId(), request.getQuestionId(), user);
        long count = this.count(new QueryWrapper<QuestionBankQuestion>()
                .eq("question_bank_id", request.getQuestionBankId())
                .eq("question_id", request.getQuestionId()));
        ThrowUtils.throwIf(count > 0, ErrorCode.PARAMS_ERROR, "题目已存在于该题库");
        QuestionBankQuestion relation = new QuestionBankQuestion();
        relation.setQuestionBankId(request.getQuestionBankId());
        relation.setQuestionId(request.getQuestionId());
        ThrowUtils.throwIf(!this.save(relation), ErrorCode.OPERATION_ERROR);
        writeUpsert(relation.getQuestionId());
        return relation.getId();
    }

    /**
     * 按关系 ID 删除关系并记录题目 UPSERT 事件。
     *
     * @param relationId 关系 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteRelation(long relationId, User user) {
        QuestionBankQuestion relation = this.getById(relationId);
        ThrowUtils.throwIf(relation == null, ErrorCode.NOT_FOUND_ERROR);
        permissionService.validateRelationForUpdate(relation.getQuestionBankId(), relation.getQuestionId(), user);
        ThrowUtils.throwIf(!this.removeById(relationId), ErrorCode.OPERATION_ERROR);
        writeUpsert(relation.getQuestionId());
        return true;
    }

    /**
     * 更新关系两端并同步新旧题目的题库范围。
     *
     * @param request 更新请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateRelation(QuestionBankQuestionUpdateRequest request, User user) {
        ThrowUtils.throwIf(request == null || request.getId() == null
                || request.getQuestionBankId() == null || request.getQuestionId() == null, ErrorCode.PARAMS_ERROR);
        QuestionBankQuestion relation = this.getById(request.getId());
        ThrowUtils.throwIf(relation == null, ErrorCode.NOT_FOUND_ERROR);
        List<Long> bankIds = java.util.stream.Stream.of(relation.getQuestionBankId(), request.getQuestionBankId())
                .distinct().sorted().toList();
        for (Long bankId : bankIds) {
            permissionService.requireBankWritableForUpdate(bankId, user);
        }
        List<Long> questionIds = java.util.stream.Stream.of(relation.getQuestionId(), request.getQuestionId())
                .distinct().sorted().toList();
        for (Long questionId : questionIds) {
            permissionService.requireQuestionReadableForUpdate(questionId, user);
        }
        permissionService.validateRelation(request.getQuestionBankId(), request.getQuestionId(), user);
        Long oldQuestionId = relation.getQuestionId();
        relation.setQuestionBankId(request.getQuestionBankId());
        relation.setQuestionId(request.getQuestionId());
        ThrowUtils.throwIf(!this.updateById(relation), ErrorCode.OPERATION_ERROR);
        writeUpsert(oldQuestionId);
        if (!Objects.equals(oldQuestionId, relation.getQuestionId())) {
            writeUpsert(relation.getQuestionId());
        }
        return true;
    }

    /**
     * 移除指定题库题目关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeRelation(long bankId, long questionId, User user) {
        permissionService.requireBankWritableForUpdate(bankId, user);
        permissionService.requireQuestionReadableForUpdate(questionId, user);
        boolean removed = this.remove(new QueryWrapper<QuestionBankQuestion>()
                .eq("question_bank_id", bankId).eq("question_id", questionId));
        ThrowUtils.throwIf(!removed, ErrorCode.OPERATION_ERROR, "从题库移除题目失败");
        writeUpsert(questionId);
        return true;
    }

    /**
     * 保留旧批量绑定流程，预先校验全部关系权限，再按 1000 条分批异步写入。
     *
     * @param questionIdList 题目 ID 列表
     * @param questionBankId 题库 ID
     * @param loginUser 当前用户
     */
    @Override
    public void batchAddQuestionsToBank(List<Long> questionIdList, long questionBankId, User loginUser) {
        ThrowUtils.throwIf(questionIdList == null || questionIdList.isEmpty(), ErrorCode.PARAMS_ERROR, "题目列表不能为空");
        ThrowUtils.throwIf(questionBankId <= 0 || loginUser == null, ErrorCode.PARAMS_ERROR);
        for (Long questionId : questionIdList) {
            permissionService.validateRelation(questionBankId, questionId, loginUser);
        }
        Set<Long> existingIds = this.list(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_bank_id", questionBankId).in("question_id", questionIdList)).stream()
                .map(QuestionBankQuestion::getQuestionId).collect(Collectors.toSet());
        List<Long> validIds = questionIdList.stream().filter(id -> !existingIds.contains(id)).distinct().sorted().toList();
        ThrowUtils.throwIf(validIds.isEmpty(), ErrorCode.PARAMS_ERROR, "所有题目都已存在于题库中");
        List<QuestionBankQuestion> relations = validIds.stream().map(questionId -> {
            QuestionBankQuestion relation = new QuestionBankQuestion();
            relation.setQuestionBankId(questionBankId);
            relation.setQuestionId(questionId);
            return relation;
        }).toList();

        ThreadPoolExecutor executor = new ThreadPoolExecutor(20, 50, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(10000), new ThreadPoolExecutor.CallerRunsPolicy());
        try {
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (int i = 0; i < relations.size(); i += 1000) {
                List<QuestionBankQuestion> batch = relations.subList(i, Math.min(i + 1000, relations.size()));
                QuestionBankQuestionService proxy = (QuestionBankQuestionService) AopContext.currentProxy();
                futures.add(CompletableFuture.runAsync(() -> proxy.batchAddQuestionsToBankInner(batch, loginUser), executor));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        } finally {
            executor.shutdown();
        }
    }

    /**
     * 在独立事务中保存一批关系和对应索引事件，保留旧异常转换语义。
     *
     * @param relations 关系列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchAddQuestionsToBankInner(List<QuestionBankQuestion> relations) {
        batchAddQuestionsToBankInner(relations, userService.getLoginUser(null));
    }

    /**
     * 在异步事务中按统一顺序锁定关系两端，再保存关系和索引事件。
     *
     * @param relations 关系列表
     * @param user 当前用户
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchAddQuestionsToBankInner(List<QuestionBankQuestion> relations, User user) {
        List<QuestionBankQuestion> ordered = relations.stream()
                .sorted(java.util.Comparator.comparing(QuestionBankQuestion::getQuestionBankId)
                        .thenComparing(QuestionBankQuestion::getQuestionId)).toList();
        for (QuestionBankQuestion relation : ordered) {
            permissionService.validateRelationForUpdate(relation.getQuestionBankId(), relation.getQuestionId(), user);
        }
        try {
            ThrowUtils.throwIf(!this.saveBatch(ordered), ErrorCode.OPERATION_ERROR, "向题库添加题目失败");
            for (QuestionBankQuestion relation : ordered) {
                writeUpsert(relation.getQuestionId());
            }
        } catch (DataIntegrityViolationException exception) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "题目已存在于该题库，无法重复添加");
        } catch (DataAccessException exception) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "数据库操作失败");
        }
    }

    /**
     * 保留旧批量解绑签名，从安全上下文取得当前用户。
     *
     * @param questionIdList 题目 ID 列表
     * @param questionBankId 题库 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchRemoveQuestionsFromBank(List<Long> questionIdList, long questionBankId) {
        batchRemoveQuestionsFromBank(questionIdList, questionBankId, userService.getLoginUser(null));
    }

    /**
     * 在单一事务中批量解绑并写入索引事件。
     *
     * @param questionIdList 题目 ID 列表
     * @param questionBankId 题库 ID
     * @param user 当前用户
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchRemoveQuestionsFromBank(List<Long> questionIdList, long questionBankId, User user) {
        ThrowUtils.throwIf(questionIdList == null || questionIdList.isEmpty(), ErrorCode.PARAMS_ERROR, "题目列表不能为空");
        permissionService.requireBankWritableForUpdate(questionBankId, user);
        for (Long questionId : questionIdList.stream().sorted().toList()) {
            removeRelation(questionBankId, questionId, user);
        }
    }

    /**
     * 构造旧关系查询条件，userId 通过题库所有者映射。
     *
     * @param request 查询请求
     * @return 查询条件
     */
    @Override
    public QueryWrapper<QuestionBankQuestion> getQueryWrapper(QuestionBankQuestionQueryRequest request) {
        QueryWrapper<QuestionBankQuestion> query = new QueryWrapper<>();
        if (request == null) {
            return query;
        }
        query.ne(ObjectUtils.isNotEmpty(request.getNotId()), "id", request.getNotId());
        query.eq(ObjectUtils.isNotEmpty(request.getId()), "id", request.getId());
        query.eq(ObjectUtils.isNotEmpty(request.getQuestionBankId()), "question_bank_id", request.getQuestionBankId());
        query.eq(ObjectUtils.isNotEmpty(request.getQuestionId()), "question_id", request.getQuestionId());
        if (request.getUserId() != null) {
            List<Long> bankIds = questionBankService.list(new QueryWrapper<QuestionBank>()
                            .eq("owner_id", request.getUserId())).stream().map(QuestionBank::getId).toList();
            if (bankIds.isEmpty()) {
                query.eq("question_bank_id", -1L);
            } else {
                query.in("question_bank_id", bankIds);
            }
        }
        String sortField = request.getSortField();
        Map<String, String> allowedColumns = Map.of("id", "id", "questionBankId", "question_bank_id",
                "questionId", "question_id", "createTime", "created_at", "createdAt", "created_at");
        if (SqlUtils.validSortField(sortField) && allowedColumns.containsKey(sortField)) {
            query.orderBy(true, CommonConstant.SORT_ORDER_ASC.equals(request.getSortOrder()), allowedColumns.get(sortField));
        }
        return query;
    }

    /**
     * 分页查询公开官方或当前用户个人题库中的关系。
     *
     * @param request 查询请求
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题库关系
     * @return 关系分页
     */
    @Override
    public Page<QuestionBankQuestion> listVisibleRelations(QuestionBankQuestionQueryRequest request, User user,
            boolean onlyMine) {
        QuestionBankQuestionQueryRequest effective = request == null ? new QuestionBankQuestionQueryRequest() : request;
        List<Long> bankIds = permissionService.listVisibleBanks(user, onlyMine).stream()
                .map(QuestionBank::getId).toList();
        if (bankIds.isEmpty()) {
            return new Page<>(effective.getCurrent(), effective.getPageSize(), 0);
        }
        return this.page(new Page<>(effective.getCurrent(), effective.getPageSize()),
                getQueryWrapper(effective).in("question_bank_id", bankIds));
    }

    /**
     * 获取关系 VO 并填充题库所有者或创建人信息。
     *
     * @param relation 关系实体
     * @param request 当前请求
     * @return 关系 VO
     */
    @Override
    public QuestionBankQuestionVO getQuestionBankQuestionVO(QuestionBankQuestion relation,
            HttpServletRequest request) {
        QuestionBank bank = questionBankService.getById(relation.getQuestionBankId());
        User user = relatedUser(bank);
        return toVO(relation, bank, user);
    }

    /**
     * 批量获取关系 VO 并填充用户信息。
     *
     * @param page 关系分页
     * @param request 当前请求
     * @return 关系 VO 分页
     */
    @Override
    public Page<QuestionBankQuestionVO> getQuestionBankQuestionVOPage(Page<QuestionBankQuestion> page,
            HttpServletRequest request) {
        Page<QuestionBankQuestionVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        if (page.getRecords().isEmpty()) {
            return result;
        }
        Set<Long> bankIds = page.getRecords().stream().map(QuestionBankQuestion::getQuestionBankId)
                .collect(Collectors.toSet());
        Map<Long, QuestionBank> banks = questionBankService.listByIds(bankIds).stream()
                .collect(Collectors.toMap(QuestionBank::getId, value -> value));
        Set<Long> userIds = banks.values().stream().map(bank -> bank.getOwnerId() == null
                ? bank.getCreatedBy() : bank.getOwnerId()).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> users = userIds.isEmpty() ? Map.of() : userService.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, value -> value));
        result.setRecords(page.getRecords().stream().map(relation -> {
            QuestionBank bank = banks.get(relation.getQuestionBankId());
            User user = bank == null ? null : users.get(bank.getOwnerId() == null
                    ? bank.getCreatedBy() : bank.getOwnerId());
            return toVO(relation, bank, user);
        }).toList());
        return result;
    }

    /**
     * 为指定题目写入当前内容哈希对应的 UPSERT 事件。
     *
     * @param questionId 题目 ID
     */
    private void writeUpsert(Long questionId) {
        Question question = questionService.getById(questionId);
        if (question != null) {
            outboxService.recordUpsert(questionId, question.getContentHash());
        }
    }

    /**
     * 获取题库关联用户。
     *
     * @param bank 题库实体
     * @return 所有者或创建人
     */
    private User relatedUser(QuestionBank bank) {
        if (bank == null) {
            return null;
        }
        Long userId = bank.getOwnerId() == null ? bank.getCreatedBy() : bank.getOwnerId();
        return userId == null ? null : userService.getById(userId);
    }

    /**
     * 组装关系、题库和用户视图。
     *
     * @param relation 关系实体
     * @param bank 题库实体
     * @param user 关联用户
     * @return 关系 VO
     */
    private QuestionBankQuestionVO toVO(QuestionBankQuestion relation, QuestionBank bank, User user) {
        QuestionBankQuestionVO view = QuestionBankQuestionVO.objToVo(relation);
        if (bank != null) {
            view.setUserId(bank.getOwnerId());
        }
        view.setUser(userService.getUserVO(user));
        return view;
    }
}
