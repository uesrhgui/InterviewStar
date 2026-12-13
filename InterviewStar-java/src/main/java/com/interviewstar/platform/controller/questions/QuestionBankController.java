package com.interviewstar.platform.controller.questions;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.aop.AuditLog;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.common.request.DeleteRequest;
import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.model.dto.questions.QuestionBankAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankEditRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankUpdateRequest;
import com.interviewstar.platform.model.dto.questions.QuestionQueryRequest;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionBankVO;
import com.interviewstar.platform.model.vo.questions.QuestionVO;
import com.interviewstar.platform.sentinel.SentinelConstant;
import com.interviewstar.platform.service.questions.QuestionBankService;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.questions.QuestionService;
import com.interviewstar.platform.service.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 题库接口，完整保留答案宇宙旧路由并提供统一官方、个人题库 REST 路由。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class QuestionBankController {

    private final QuestionBankService questionBankService;
    private final QuestionService questionService;
    private final QuestionPermissionService permissionService;
    private final UserService userService;

    /**
     * 通过旧路由创建官方题库。
     *
     * @param addRequest 创建请求
     * @param request 当前请求
     * @return 新题库 ID
     */
    @PostMapping("/questionBank/add")
    @AuditLog(action = "CREATE", resource = "QUESTION_BANK", description = "新增官方题库")
    public BaseResponse<Long> addQuestionBank(@RequestBody QuestionBankAddRequest addRequest,
            HttpServletRequest request) {
        return ResultUtils.success(questionBankService.createQuestionBank(addRequest,
                userService.getLoginUser(request), true));
    }

    /**
     * 创建当前用户的个人题库。
     *
     * @param addRequest 创建请求
     * @param request 当前请求
     * @return 新题库 ID
     */
    @PostMapping("/question-banks")
    @AuditLog(action = "CREATE", resource = "QUESTION_BANK", description = "新增个人题库")
    public BaseResponse<Long> addPersonalQuestionBank(@RequestBody QuestionBankAddRequest addRequest,
            HttpServletRequest request) {
        return ResultUtils.success(questionBankService.createQuestionBank(addRequest,
                userService.getLoginUser(request), false));
    }

    /**
     * 通过旧路由删除题库。
     *
     * @param deleteRequest 删除请求
     * @param request 当前请求
     * @return 删除结果
     */
    @PostMapping("/questionBank/delete")
    @AuditLog(action = "DELETE", resource = "QUESTION_BANK", description = "删除题库")
    public BaseResponse<Boolean> deleteQuestionBank(@RequestBody DeleteRequest deleteRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(deleteRequest == null || deleteRequest.getId() == null || deleteRequest.getId() <= 0,
                ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(questionBankService.deleteQuestionBank(deleteRequest.getId(),
                userService.getLoginUser(request)));
    }

    /**
     * 通过新 REST 路由删除题库。
     *
     * @param bankId 题库 ID
     * @param request 当前请求
     * @return 删除结果
     */
    @DeleteMapping("/question-banks/{bankId}")
    @AuditLog(action = "DELETE", resource = "QUESTION_BANK", description = "删除题库")
    public BaseResponse<Boolean> deleteQuestionBankById(@PathVariable Long bankId, HttpServletRequest request) {
        return ResultUtils.success(questionBankService.deleteQuestionBank(bankId, userService.getLoginUser(request)));
    }

    /**
     * 通过旧路由更新题库。
     *
     * @param updateRequest 更新请求
     * @param request 当前请求
     * @return 更新结果
     */
    @PostMapping("/questionBank/update")
    @AuditLog(action = "UPDATE", resource = "QUESTION_BANK", description = "更新题库")
    public BaseResponse<Boolean> updateQuestionBank(@RequestBody QuestionBankUpdateRequest updateRequest,
            HttpServletRequest request) {
        return ResultUtils.success(questionBankService.updateQuestionBank(updateRequest,
                userService.getLoginUser(request)));
    }

    /**
     * 通过新 REST 路由更新官方或个人题库。
     *
     * @param bankId 题库 ID
     * @param updateRequest 更新请求
     * @param request 当前请求
     * @return 更新结果
     */
    @PatchMapping("/question-banks/{bankId}")
    @AuditLog(action = "UPDATE", resource = "QUESTION_BANK", description = "更新题库")
    public BaseResponse<Boolean> updateQuestionBankById(@PathVariable Long bankId,
            @RequestBody QuestionBankUpdateRequest updateRequest, HttpServletRequest request) {
        updateRequest.setId(bankId);
        return updateQuestionBank(updateRequest, request);
    }

    /**
     * 通过旧编辑路由修改题库。
     *
     * @param editRequest 编辑请求
     * @param request 当前请求
     * @return 更新结果
     */
    @PostMapping("/questionBank/edit")
    @AuditLog(action = "UPDATE", resource = "QUESTION_BANK", description = "编辑题库")
    public BaseResponse<Boolean> editQuestionBank(@RequestBody QuestionBankEditRequest editRequest,
            HttpServletRequest request) {
        return ResultUtils.success(questionBankService.updateQuestionBank(editRequest,
                userService.getLoginUser(request)));
    }

    /**
     * 通过旧路由获取题库 VO，可按需关联题目分页。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 题库 VO
     */
    @GetMapping("/questionBank/get/vo")
    public BaseResponse<QuestionBankVO> getQuestionBankVOById(QuestionBankQueryRequest queryRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest == null || queryRequest.getId() == null, ErrorCode.PARAMS_ERROR);
        User user = userService.getLoginUserPermitNull(request);
        QuestionBank bank = permissionService.requireBankReadable(queryRequest.getId(), user);
        QuestionBankVO view = questionBankService.getQuestionBankVO(bank, request);
        if (queryRequest.isNeedQueryQuestionList()) {
            QuestionQueryRequest questionQuery = new QuestionQueryRequest();
            questionQuery.setQuestionBankId(bank.getId());
            questionQuery.setCurrent(queryRequest.getCurrent());
            questionQuery.setPageSize(queryRequest.getPageSize());
            Page<Question> questions = questionService.listVisibleQuestionByPage(questionQuery, user, false);
            Page<QuestionVO> questionViews = questionService.getQuestionVOPage(questions, request);
            view.setQuestionPage(questionViews);
        }
        return ResultUtils.success(view);
    }

    /**
     * 通过旧管理员路由分页查询全部题库实体。
     *
     * @param queryRequest 查询请求
     * @return 题库实体分页
     */
    @PostMapping("/questionBank/list/page")
    public BaseResponse<Page<QuestionBank>> listQuestionBankByPage(
            @RequestBody QuestionBankQueryRequest queryRequest) {
        return ResultUtils.success(questionBankService.page(new Page<>(queryRequest.getCurrent(),
                queryRequest.getPageSize()), questionBankService.getQueryWrapper(queryRequest)));
    }

    /**
     * 通过旧路由分页查询可访问题库 VO，并保留 Sentinel 资源定义。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 可访问题库 VO 分页
     */
    @PostMapping("/questionBank/list/page/vo")
    @SentinelResource(value = SentinelConstant.listQuestionBankVOByPage,
            blockHandler = "handleBlockException", fallback = "handleFallback")
    public BaseResponse<Page<QuestionBankVO>> listQuestionBankVOByPage(
            @RequestBody QuestionBankQueryRequest queryRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest.getPageSize() > 200, ErrorCode.PARAMS_ERROR);
        return listVisibleBanks(queryRequest, request, false);
    }

    /**
     * 通过新 REST 路由按 OFFICIAL 或 MINE 范围分页查询题库。
     *
     * @param scope 查询范围
     * @param keyword 关键词
     * @param page 页码
     * @param size 每页大小
     * @param request 当前请求
     * @return 题库 VO 分页
     */
    @GetMapping("/question-banks")
    public BaseResponse<Page<QuestionBankVO>> listQuestionBanks(
            @RequestParam(defaultValue = "OFFICIAL") String scope,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request) {
        ThrowUtils.throwIf(!"OFFICIAL".equals(scope) && !"MINE".equals(scope), ErrorCode.PARAMS_ERROR,
                "题库查询范围非法");
        QuestionBankQueryRequest query = new QuestionBankQueryRequest();
        query.setSearchText(keyword);
        query.setCurrent(page);
        query.setPageSize(size);
        if ("OFFICIAL".equals(scope)) {
            query.setOwnerType("SYSTEM");
        }
        return listVisibleBanks(query, request, "MINE".equals(scope));
    }

    /**
     * 通过旧路由分页查询当前用户个人题库。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 个人题库 VO 分页
     */
    @PostMapping("/questionBank/my/list/page/vo")
    public BaseResponse<Page<QuestionBankVO>> listMyQuestionBankVOByPage(
            @RequestBody QuestionBankQueryRequest queryRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest.getPageSize() > 20, ErrorCode.PARAMS_ERROR);
        queryRequest.setUserId(userService.getLoginUser(request).getId());
        return listVisibleBanks(queryRequest, request, true);
    }

    /**
     * 保留旧 Sentinel 流控处理方法。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @param exception Sentinel 阻塞异常
     * @return 降级或限流响应
     */
    public BaseResponse<Page<QuestionBankVO>> handleBlockException(QuestionBankQueryRequest queryRequest,
            HttpServletRequest request, BlockException exception) {
        if (exception instanceof DegradeException) {
            return handleFallback(queryRequest, request, exception);
        }
        return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "系统压力过大，请耐心等待");
    }

    /**
     * 保留旧 Sentinel 降级返回结构。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @param exception 原异常
     * @return 空数据成功响应
     */
    public BaseResponse<Page<QuestionBankVO>> handleFallback(QuestionBankQueryRequest queryRequest,
            HttpServletRequest request, Throwable exception) {
        return ResultUtils.success(null);
    }

    /**
     * 复用可见性服务查询题库并转换为 VO 分页。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @param onlyMine 是否仅查询本人题库
     * @return 题库 VO 分页
     */
    private BaseResponse<Page<QuestionBankVO>> listVisibleBanks(QuestionBankQueryRequest queryRequest,
            HttpServletRequest request, boolean onlyMine) {
        User user = onlyMine ? userService.getLoginUser(request) : userService.getLoginUserPermitNull(request);
        Page<QuestionBank> banks = questionBankService.listVisibleQuestionBanks(queryRequest, user, onlyMine);
        return ResultUtils.success(questionBankService.getQuestionBankVOPage(banks, request));
    }
}
