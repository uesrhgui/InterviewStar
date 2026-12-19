package com.interviewstar.interview.controller.reports;

import com.interviewstar.interview.common.response.BaseResponse;
import com.interviewstar.interview.common.response.ResultUtils;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.model.vo.reports.UserWeakPointVO;
import com.interviewstar.interview.service.reports.WeakPointService;
import com.interviewstar.interview.service.users.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前用户薄弱点查询控制器。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class WeakPointController {

    private final WeakPointService weakPointService;
    private final CurrentUserService currentUserService;

    /**
     * 查询当前用户最近 30 天的薄弱点。
     *
     * @param request HTTP 请求
     * @return 薄弱点列表
     */
    @GetMapping("/weak-points")
    public BaseResponse<List<UserWeakPointVO>> weakPoints(HttpServletRequest request) {
        User user = currentUserService.getLoginUser(request);
        return ResultUtils.success(weakPointService.listMine(user.getId()));
    }
}
