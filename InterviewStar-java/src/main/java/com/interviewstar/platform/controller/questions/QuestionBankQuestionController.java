package com.interviewstar.platform.controller.questions;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.aop.AuditLog;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.common.request.DeleteRequest;
import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionBatchAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionBatchRemoveRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionRemoveRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionUpdateRequest;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionBankQuestionVO;
import com.interviewstar.platform.service.questions.QuestionBankQuestionService;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 题库题目关系接口，保留旧单条、批量绑定和解绑路由并统一执行后端权限校验。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/questionBankQuestion")
@RequiredArgsConstructor
public class QuestionBankQuestionController {

    private final QuestionBankQuestionService relationService;
    private final QuestionPermissionService permissionService;
    private final UserService userService;

    /**
     * 创建单条题库题目关系。
     *
     * @param addRequest 创建请求
     * @param request 当前请求
     * @return 关系 ID
     */
    @PostMapping("/add")
    @AuditLog(action = "CREATE", resource = "QUESTION_BANK_QUESTION", description = "绑定题目到题库")
    public BaseResponse<Long> addQuestionBankQuestion(@RequestBody QuestionBankQuestionAddRequest addRequest,
            HttpServletRequest request) {
        return ResultUtils.success(relationService.createRelation(addRequest, userService.getLoginUser(request)));
    }

    /**
     * 按关系 ID 删除题库题目关系。
     *
     * @param deleteRequest 删除请求
     * @param request 当前请求
     * @return 删除结果
     */
    @PostMapping("/delete")
    @AuditLog(action = "DELETE", resource = "QUESTION_BANK_QUESTION", description = "删除题库题目关系")
    public BaseResponse<Boolean> deleteQuestionBankQuestion(@RequestBody DeleteRequest deleteRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(deleteRequest == null || deleteRequest.getId() == null || deleteRequest.getId() <= 0,
                ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(relationService.deleteRelation(deleteRequest.getId(),
                userService.getLoginUser(request)));
    }

    /**
     * 更新题库题目关系。
     *
     * @param updateRequest 更新请求
     * @param request 当前请求
     * @return 更新结果
     */
    @PostMapping("/update")
    @AuditLog(action = "UPDATE", resource = "QUESTION_BANK_QUESTION", description = "更新题库题目关系")
    public BaseResponse<Boolean> updateQuestionBankQuestion(@RequestBody QuestionBankQuestionUpdateRequest updateRequest,
            HttpServletRequest request) {
        return ResultUtils.success(relationService.updateRelation(updateRequest, userService.getLoginUser(request)));
    }

    /**
     * 根据关系 ID 获取可访问题库题目关系 VO。
     *
     * @param id 关系 ID
     * @param request 当前请求
     * @return 关系 VO
     */
    @GetMapping("/get/vo")
    public BaseResponse<QuestionBankQuestionVO> getQuestionBankQuestionVOById(long id, HttpServletRequest request) {
        QuestionBankQuestion relation = relationService.getById(id);
        ThrowUtils.throwIf(relation == null, ErrorCode.NOT_FOUND_ERROR);
        User user = userService.getLoginUserPermitNull(request);
        permissionService.requireBankReadable(relation.getQuestionBankId(), user);
        return ResultUtils.success(relationService.getQuestionBankQuestionVO(relation, request));
    }

    /**
     * 通过旧管理员路由分页查询全部关系实体。
     *
     * @param queryRequest 查询请求
     * @return 关系实体分页
     */
    @PostMapping("/list/page")
    public BaseResponse<Page<QuestionBankQuestion>> listQuestionBankQuestionByPage(
            @RequestBody QuestionBankQuestionQueryRequest queryRequest) {
        return ResultUtils.success(relationService.page(new Page<>(queryRequest.getCurrent(), queryRequest.getPageSize()),
                relationService.getQueryWrapper(queryRequest)));
    }

    /**
     * 分页查询当前用户可见的关系 VO。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 关系 VO 分页
     */
    @PostMapping("/list/page/vo")
    public BaseResponse<Page<QuestionBankQuestionVO>> listQuestionBankQuestionVOByPage(
            @RequestBody QuestionBankQuestionQueryRequest queryRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest.getPageSize() > 20, ErrorCode.PARAMS_ERROR);
        return listVisibleRelations(queryRequest, request, false);
    }

    /**
     * 分页查询当前用户个人题库的关系 VO。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 关系 VO 分页
     */
    @PostMapping("/my/list/page/vo")
    public BaseResponse<Page<QuestionBankQuestionVO>> listMyQuestionBankQuestionVOByPage(
            @RequestBody QuestionBankQuestionQueryRequest queryRequest, HttpServletRequest request) {
        queryRequest.setUserId(userService.getLoginUser(request).getId());
        ThrowUtils.throwIf(queryRequest.getPageSize() > 20, ErrorCode.PARAMS_ERROR);
        return listVisibleRelations(queryRequest, request, true);
    }

    /**
     * 移除单条题库题目关系。
     *
     * @param removeRequest 移除请求
     * @param request 当前请求
     * @return 删除结果
     */
    @PostMapping("/remove")
    @AuditLog(action = "DELETE", resource = "QUESTION_BANK_QUESTION", description = "解绑题库题目关系")
    public BaseResponse<Boolean> removeQuestionBankQuestion(@RequestBody QuestionBankQuestionRemoveRequest removeRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(removeRequest == null || removeRequest.getQuestionBankId() == null
                || removeRequest.getQuestionId() == null, ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(relationService.removeRelation(removeRequest.getQuestionBankId(),
                removeRequest.getQuestionId(), userService.getLoginUser(request)));
    }

    /**
     * 批量添加题目到题库。
     *
     * @param batchAddRequest 批量添加请求
     * @param request 当前请求
     * @return 添加结果
     */
    @PostMapping("/add/batch")
    @AuditLog(action = "CREATE", resource = "QUESTION_BANK_QUESTION", description = "批量绑定题目到题库")
    public BaseResponse<Boolean> batchAddQuestionsToBank(@RequestBody QuestionBankQuestionBatchAddRequest batchAddRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(batchAddRequest == null || batchAddRequest.getQuestionBankId() == null,
                ErrorCode.PARAMS_ERROR);
        relationService.batchAddQuestionsToBank(batchAddRequest.getQuestionIdList(),
                batchAddRequest.getQuestionBankId(), userService.getLoginUser(request));
        return ResultUtils.success(true);
    }

    /**
     * 批量从题库移除题目。
     *
     * @param batchRemoveRequest 批量移除请求
     * @param request 当前请求
     * @return 移除结果
     */
    @PostMapping("/remove/batch")
    @AuditLog(action = "DELETE", resource = "QUESTION_BANK_QUESTION", description = "批量解绑题库题目关系")
    public BaseResponse<Boolean> batchRemoveQuestionsFromBank(
            @RequestBody QuestionBankQuestionBatchRemoveRequest batchRemoveRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(batchRemoveRequest == null || batchRemoveRequest.getQuestionBankId() == null,
                ErrorCode.PARAMS_ERROR);
        relationService.batchRemoveQuestionsFromBank(batchRemoveRequest.getQuestionIdList(),
                batchRemoveRequest.getQuestionBankId(), userService.getLoginUser(request));
        return ResultUtils.success(true);
    }

    /**
     * 复用可见性服务查询关系并转换为 VO 分页。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @param onlyMine 是否仅查询本人题库关系
     * @return 关系 VO 分页
     */
    private BaseResponse<Page<QuestionBankQuestionVO>> listVisibleRelations(
            QuestionBankQuestionQueryRequest queryRequest, HttpServletRequest request, boolean onlyMine) {
        User user = onlyMine ? userService.getLoginUser(request) : userService.getLoginUserPermitNull(request);
        Page<QuestionBankQuestion> relations = relationService.listVisibleRelations(queryRequest, user, onlyMine);
        return ResultUtils.success(relationService.getQuestionBankQuestionVOPage(relations, request));
    }
}
