package com.interviewstar.content.controller.practice;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.content.common.response.BaseResponse;
import com.interviewstar.content.common.response.ResultUtils;
import com.interviewstar.content.model.dto.practice.PracticeStatesQueryRequest;
import com.interviewstar.content.model.dto.practice.QuestionPracticeUpdateRequest;
import com.interviewstar.content.model.entity.users.User;
import com.interviewstar.content.model.vo.practice.PracticeCollectionItemVO;
import com.interviewstar.content.model.vo.practice.PracticeSummaryVO;
import com.interviewstar.content.model.vo.practice.QuestionPracticeDetailVO;
import com.interviewstar.content.model.vo.practice.QuestionPracticeStateVO;
import com.interviewstar.content.service.practice.QuestionPracticeService;
import com.interviewstar.content.service.users.ContentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户刷题掌握度、收藏夹、错题本与单题 Markdown 笔记接口控制器。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/practice")
@RequiredArgsConstructor
public class PracticeController {

    private final QuestionPracticeService practiceService;
    private final ContentUserService contentUserService;

    /**
     * 查询当前登录用户的全局刷题统计汇总。
     *
     * @param request 当前 HTTP 请求
     * @return 全局刷题统计视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @GetMapping("/summary")
    public BaseResponse<PracticeSummaryVO> getSummary(HttpServletRequest request) {
        User loginUser = contentUserService.getLoginUser(request);
        return ResultUtils.success(practiceService.getSummary(loginUser));
    }

    /**
     * 批量查询当前登录用户在指定题目 ID 列表上的练习状态摘要。
     *
     * @param request 当前 HTTP 请求
     * @param queryRequest 题目 ID 列表请求体
     * @return 题目练习状态摘要列表
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @PostMapping("/states/query")
    public BaseResponse<List<QuestionPracticeStateVO>> queryStates(
            HttpServletRequest request,
            @Valid @RequestBody PracticeStatesQueryRequest queryRequest) {
        User loginUser = contentUserService.getLoginUser(request);
        return ResultUtils.success(practiceService.queryStates(loginUser, queryRequest.getQuestionIds()));
    }

    /**
     * 查询当前登录用户在单道题目上的完整练习状态与个人笔记。
     *
     * @param questionId 题目 ID
     * @param request 当前 HTTP 请求
     * @return 单题练习详情视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @GetMapping("/questions/{questionId}")
    public BaseResponse<QuestionPracticeDetailVO> getQuestionPractice(
            @PathVariable Long questionId,
            HttpServletRequest request) {
        User loginUser = contentUserService.getLoginUser(request);
        return ResultUtils.success(practiceService.getQuestionPractice(loginUser, questionId));
    }

    /**
     * 幂等部分更新当前登录用户在单道题目上的收藏、错题、掌握度与个人笔记。
     *
     * @param questionId 题目 ID
     * @param updateRequest 部分更新请求体
     * @param request 当前 HTTP 请求
     * @return 更新后的单题练习详情视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @PutMapping("/questions/{questionId}")
    public BaseResponse<QuestionPracticeDetailVO> updateQuestionPractice(
            @PathVariable Long questionId,
            @Valid @RequestBody QuestionPracticeUpdateRequest updateRequest,
            HttpServletRequest request) {
        User loginUser = contentUserService.getLoginUser(request);
        return ResultUtils.success(practiceService.updateQuestionPractice(loginUser, questionId, updateRequest));
    }

    /**
     * 分页查询当前登录用户的收藏夹或错题本条目（自动关联真实题目标题与可见题库 ID）。
     *
     * @param type 集合类型（FAVORITE 或 MISTAKE）
     * @param keyword 可选题目标题模糊筛选词
     * @param page 页码，默认 1
     * @param size 每页条数，默认 20，最大 50
     * @param request 当前 HTTP 请求
     * @return 收藏或错题条目分页结果
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @GetMapping("/collections")
    public BaseResponse<Page<PracticeCollectionItemVO>> listCollections(
            @RequestParam String type,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        User loginUser = contentUserService.getLoginUser(request);
        return ResultUtils.success(practiceService.listCollections(loginUser, type, keyword, page, size));
    }
}
