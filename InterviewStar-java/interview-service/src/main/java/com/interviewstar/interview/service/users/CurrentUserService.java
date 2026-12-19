package com.interviewstar.interview.service.users;

import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.mapper.users.UserMapper;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.model.enums.users.UserRoleEnum;
import com.interviewstar.interview.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 当前登录用户查询服务，复用 core 的安全主体并读取共享 users 表确认账号状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class CurrentUserService {

    private final UserMapper userMapper;

    /**
     * 从安全上下文读取当前登录用户并再次校验账号状态。
     *
     * @param request 当前 HTTP 请求，保留既有控制器签名
     * @return 当前用户实体
     */
    public User getLoginUser(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        User currentUser = userMapper.selectById(principal.userId());
        if (currentUser == null
                || UserRoleEnum.BAN.getValue().equals(currentUser.getUserRole())
                || !"ENABLED".equals(currentUser.getStatus())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }
        return currentUser;
    }
}
