package com.interviewstar.platform.controller.questions;

import com.alibaba.csp.sentinel.Entry;
import com.alibaba.csp.sentinel.EntryType;
import com.alibaba.csp.sentinel.SphU;
import com.alibaba.csp.sentinel.Tracer;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.aop.AuditLog;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.common.request.DeleteRequest;
import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.manager.CounterManager;
import com.interviewstar.platform.model.dto.questions.QuestionAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBatchDeleteRequest;
import com.interviewstar.platform.model.dto.questions.QuestionEditRequest;
import com.interviewstar.platform.model.dto.questions.QuestionQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionUpdateRequest;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.enums.users.UserRoleEnum;
import com.interviewstar.platform.model.vo.questions.QuestionVO;
import com.interviewstar.platform.security.JwtBlacklistService;
import com.interviewstar.platform.sentinel.SentinelConstant;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.questions.QuestionService;
import com.interviewstar.platform.service.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.TimeUnit;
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
 * 题目接口，完整保留答案宇宙旧路由、爬虫计数和 Sentinel 端点并提供个人题目 REST 路由。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class QuestionController {

    private final QuestionService questionService;
    private final QuestionPermissionService permissionService;
    private final UserService userService;
    private final CounterManager counterManager;
    private final JwtBlacklistService jwtBlacklistService;

    /**
     * 通过旧路由创建官方题目。
     *
     * @param addRequest 创建请求
     * @param request 当前请求
     * @return 新题目 ID
     */
    @PostMapping("/question/add")
    @AuditLog(action = "CREATE", resource = "QUESTION", description = "新增题目")
    public BaseResponse<Long> addQuestion(@RequestBody QuestionAddRequest addRequest, HttpServletRequest request) {
        return ResultUtils.success(questionService.createQuestion(addRequest, null,
                userService.getLoginUser(request), true));
    }

    /**
     * 在官方题库中创建题目并建立关系。
     *
     * @param bankId 官方题库 ID
     * @param addRequest 创建请求
     * @param request 当前请求
     * @return 新题目 ID
     */
    @PostMapping("/admin/question-banks/{bankId}/questions")
    @AuditLog(action = "CREATE", resource = "QUESTION", description = "新增官方题库题目")
    public BaseResponse<Long> addOfficialQuestion(@PathVariable Long bankId,
            @RequestBody QuestionAddRequest addRequest, HttpServletRequest request) {
        return ResultUtils.success(questionService.createQuestion(addRequest, bankId,
                userService.getLoginUser(request), true));
    }

    /**
     * 在个人题库中创建题目并建立关系。
     *
     * @param bankId 个人题库 ID
     * @param addRequest 创建请求
     * @param request 当前请求
     * @return 新题目 ID
     */
    @PostMapping("/question-banks/{bankId}/questions")
    @AuditLog(action = "CREATE", resource = "QUESTION", description = "新增个人题库题目")
    public BaseResponse<Long> addPersonalQuestion(@PathVariable Long bankId,
            @RequestBody QuestionAddRequest addRequest, HttpServletRequest request) {
        return ResultUtils.success(questionService.createQuestion(addRequest, bankId,
                userService.getLoginUser(request), false));
    }

    /**
     * 通过旧路由删除题目。
     *
     * @param deleteRequest 删除请求
     * @param request 当前请求
     * @return 删除结果
     */
    @PostMapping("/question/delete")
    @AuditLog(action = "DELETE", resource = "QUESTION", description = "删除题目")
    public BaseResponse<Boolean> deleteQuestion(@RequestBody DeleteRequest deleteRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(deleteRequest == null || deleteRequest.getId() == null || deleteRequest.getId() <= 0,
                ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(questionService.deleteQuestion(deleteRequest.getId(),
                userService.getLoginUser(request)));
    }

    /**
     * 通过新 REST 路由删除题目。
     *
     * @param questionId 题目 ID
     * @param request 当前请求
     * @return 删除结果
     */
    @DeleteMapping("/questions/{questionId}")
    @AuditLog(action = "DELETE", resource = "QUESTION", description = "删除题目")
    public BaseResponse<Boolean> deleteQuestionById(@PathVariable Long questionId, HttpServletRequest request) {
        return ResultUtils.success(questionService.deleteQuestion(questionId, userService.getLoginUser(request)));
    }

    /**
     * 通过旧路由更新题目。
     *
     * @param updateRequest 更新请求
     * @param request 当前请求
     * @return 更新结果
     */
    @PostMapping("/question/update")
    @AuditLog(action = "UPDATE", resource = "QUESTION", description = "更新题目")
    public BaseResponse<Boolean> updateQuestion(@RequestBody QuestionUpdateRequest updateRequest,
            HttpServletRequest request) {
        return ResultUtils.success(questionService.updateQuestion(updateRequest, userService.getLoginUser(request)));
    }

    /**
     * 通过旧编辑路由修改题目。
     *
     * @param editRequest 编辑请求
     * @param request 当前请求
     * @return 更新结果
     */
    @PostMapping("/question/edit")
    @AuditLog(action = "UPDATE", resource = "QUESTION", description = "编辑题目")
    public BaseResponse<Boolean> editQuestion(@RequestBody QuestionEditRequest editRequest,
            HttpServletRequest request) {
        return ResultUtils.success(questionService.updateQuestion(editRequest, userService.getLoginUser(request)));
    }

    /**
     * 通过新 REST 路由编辑题目。
     *
     * @param questionId 题目 ID
     * @param editRequest 编辑请求
     * @param request 当前请求
     * @return 更新结果
     */
    @PatchMapping("/questions/{questionId}")
    @AuditLog(action = "UPDATE", resource = "QUESTION", description = "编辑题目")
    public BaseResponse<Boolean> editQuestionById(@PathVariable Long questionId,
            @RequestBody QuestionEditRequest editRequest, HttpServletRequest request) {
        editRequest.setId(questionId);
        return editQuestion(editRequest, request);
    }

    /**
     * 通过旧路由获取题目 VO，并保留登录用户爬虫计数。
     *
     * @param id 题目 ID
     * @param request 当前请求
     * @return 题目 VO
     */
    @GetMapping("/question/get/vo")
    public BaseResponse<QuestionVO> getQuestionVOById(long id, HttpServletRequest request) {
        User loginUser = userService.getLoginUserPermitNull(request);
        if (loginUser != null) {
            crawlerDetect(loginUser.getId(), request);
        }
        Question question = permissionService.requireQuestionReadable(id, loginUser);
        return ResultUtils.success(questionService.getQuestionVO(question, request));
    }

    /**
     * 通过旧管理员路由分页查询全部题目实体。
     *
     * @param queryRequest 查询请求
     * @return 题目实体分页
     */
    @PostMapping("/question/list/page")
    public BaseResponse<Page<Question>> listQuestionByPage(@RequestBody QuestionQueryRequest queryRequest) {
        return ResultUtils.success(questionService.listQuestionByPage(queryRequest));
    }

    /**
     * 通过旧路由分页查询可访问题目 VO。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 题目 VO 分页
     */
    @PostMapping("/question/list/page/vo")
    public BaseResponse<Page<QuestionVO>> listQuestionVOByPage(@RequestBody QuestionQueryRequest queryRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest.getPageSize() > 20, ErrorCode.PARAMS_ERROR);
        return listVisibleQuestions(queryRequest, request, false);
    }

    /**
     * 保留旧 Sentinel 分页题目端点及本地降级逻辑。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 题目 VO 分页或降级响应
     */
    @PostMapping("/question/list/page/vo/sentinel")
    public BaseResponse<Page<QuestionVO>> listQuestionVOByPageSentinel(
            @RequestBody QuestionQueryRequest queryRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest.getPageSize() > 20, ErrorCode.PARAMS_ERROR);
        String remoteAddr = request.getRemoteAddr();
        Entry entry = null;
        try {
            entry = SphU.entry(SentinelConstant.listQuestionVOByPage, EntryType.IN, 1, remoteAddr);
            return listVisibleQuestions(queryRequest, request, false);
        } catch (BusinessException exception) {
            throw exception;
        } catch (Throwable exception) {
            if (!BlockException.isBlockException(exception)) {
                Tracer.trace(exception);
                return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "系统错误");
            }
            if (exception instanceof DegradeException) {
                return handleFallback(queryRequest, request, exception);
            }
            return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "访问过于频繁，请稍后再试");
        } finally {
            if (entry != null) {
                entry.exit(1, remoteAddr);
            }
        }
    }

    /**
     * 保留旧 Sentinel 降级返回结构。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @param exception 原异常
     * @return 空数据成功响应
     */
    public BaseResponse<Page<QuestionVO>> handleFallback(QuestionQueryRequest queryRequest,
            HttpServletRequest request, Throwable exception) {
        return ResultUtils.success(null);
    }

    /**
     * 通过旧路由分页查询当前用户个人题目。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 个人题目 VO 分页
     */
    @PostMapping("/question/my/list/page/vo")
    public BaseResponse<Page<QuestionVO>> listMyQuestionVOByPage(@RequestBody QuestionQueryRequest queryRequest,
            HttpServletRequest request) {
        queryRequest.setUserId(userService.getLoginUser(request).getId());
        ThrowUtils.throwIf(queryRequest.getPageSize() > 20, ErrorCode.PARAMS_ERROR);
        return listVisibleQuestions(queryRequest, request, true);
    }

    /**
     * 通过旧搜索路由分页查询可访问题目。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @return 题目 VO 分页
     */
    @PostMapping("/question/search/page/vo")
    public BaseResponse<Page<QuestionVO>> searchQuestionVOByPage(@RequestBody QuestionQueryRequest queryRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest.getPageSize() > 200, ErrorCode.PARAMS_ERROR);
        return listVisibleQuestions(queryRequest, request, false);
    }

    /**
     * 通过新 REST 路由分页查询指定题库中的题目。
     *
     * @param bankId 题库 ID
     * @param page 页码
     * @param size 每页大小
     * @param keyword 关键词
     * @param request 当前请求
     * @return 题目 VO 分页
     */
    @GetMapping("/question-banks/{bankId}/questions")
    public BaseResponse<Page<QuestionVO>> listBankQuestions(@PathVariable Long bankId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String keyword, HttpServletRequest request) {
        QuestionQueryRequest query = new QuestionQueryRequest();
        query.setQuestionBankId(bankId);
        query.setCurrent(page);
        query.setPageSize(size);
        query.setSearchText(keyword);
        return listVisibleQuestions(query, request, false);
    }

    /**
     * 通过旧路由批量删除题目。
     *
     * @param batchDeleteRequest 批量删除请求
     * @param request 当前请求
     * @return 删除结果
     */
    @PostMapping("/question/delete/batch")
    @AuditLog(action = "DELETE", resource = "QUESTION", description = "批量删除题目")
    public BaseResponse<Boolean> batchDeleteQuestions(@RequestBody QuestionBatchDeleteRequest batchDeleteRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(batchDeleteRequest == null, ErrorCode.PARAMS_ERROR);
        questionService.batchDeleteQuestions(batchDeleteRequest.getQuestionIdList(), userService.getLoginUser(request));
        return ResultUtils.success(true);
    }

    /**
     * 复用可见性服务查询题目并转换为 VO 分页。
     *
     * @param queryRequest 查询请求
     * @param request 当前请求
     * @param onlyMine 是否仅查询本人题目
     * @return 题目 VO 分页
     */
    private BaseResponse<Page<QuestionVO>> listVisibleQuestions(QuestionQueryRequest queryRequest,
            HttpServletRequest request, boolean onlyMine) {
        User user = onlyMine ? userService.getLoginUser(request) : userService.getLoginUserPermitNull(request);
        Page<Question> questions = questionService.listVisibleQuestionByPage(queryRequest, user, onlyMine);
        return ResultUtils.success(questionService.getQuestionVOPage(questions, request));
    }

    /**
     * 保留旧一分钟访问计数与封禁规则，封禁时撤销当前 JWT 并更新角色。
     *
     * @param loginUserId 登录用户 ID
     * @param request 当前请求
     */
    private void crawlerDetect(long loginUserId, HttpServletRequest request) {
        final int warnCount = 10;
        final int banCount = 20;
        String key = String.format("user:access:%s", loginUserId);
        long count = counterManager.incrAndGetCounter(key, 1, TimeUnit.MINUTES, 180);
        if (count > banCount) {
            User updateUser = new User();
            updateUser.setId(loginUserId);
            updateUser.setUserRole(UserRoleEnum.BAN.getValue());
            userService.updateById(updateUser);
            String authorization = request.getHeader("Authorization");
            if (authorization != null && authorization.startsWith("Bearer ")) {
                jwtBlacklistService.revoke(authorization.substring(7));
            }
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "访问次数过多，已被封号");
        }
        if (count == warnCount) {
            throw new BusinessException(110, "警告：访问太频繁");
        }
    }
}
