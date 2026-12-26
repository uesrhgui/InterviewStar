package com.interviewstar.content.service.users;

import com.interviewstar.content.common.exception.BusinessException;
import com.interviewstar.content.common.exception.ErrorCode;
import com.interviewstar.content.mapper.users.UserMapper;
import com.interviewstar.content.model.entity.users.User;
import com.interviewstar.content.model.enums.users.UserRoleEnum;
import com.interviewstar.content.model.vo.users.UserVO;
import com.interviewstar.content.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Content 服务用户只读与会员权益适配服务，过渡期读取共享 users 表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class ContentUserService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String STATUS_DISABLED = "DISABLED";

    private final UserMapper userMapper;

    /**
     * 从 Spring Security 上下文获取当前用户 ID 并实时校验账号状态。
     *
     * @param request 当前 HTTP 请求，保留既有控制器签名
     * @return 当前有效用户
     */
    public User getLoginUser(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        User currentUser = userMapper.selectById(principal.userId());
        if (currentUser == null
                || UserRoleEnum.BAN.getValue().equals(currentUser.getUserRole())
                || STATUS_DISABLED.equals(currentUser.getStatus())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }
        return currentUser;
    }

    /**
     * 获取当前登录用户，未登录时返回 null。
     *
     * @param request 当前 HTTP 请求
     * @return 当前用户或 null
     */
    public User getLoginUserPermitNull(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            return null;
        }
        return userMapper.selectById(principal.userId());
    }

    /**
     * 按 ID 读取用户信息。
     *
     * @param userId 用户 ID
     * @return 用户实体，不存在时返回 null
     */
    public User getById(Long userId) {
        return userId == null ? null : userMapper.selectById(userId);
    }

    /**
     * 批量按 ID 查询用户信息，避免题库与题目列表产生 N+1 查询。
     *
     * @param userIds 用户 ID 集合
     * @return 用户实体列表
     */
    public List<User> listByIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        return userMapper.selectByIds(userIds);
    }

    /**
     * 判断指定用户是否为管理员。
     *
     * @param user 用户实体
     * @return 管理员返回 true
     */
    public boolean isAdmin(User user) {
        return user != null && UserRoleEnum.ADMIN.getValue().equals(user.getUserRole());
    }

    /**
     * 判断用户是否拥有有效会员内容访问权，管理员或会员未过期均放行。
     *
     * @param user 用户实体，可为空
     * @return 可访问会员内容返回 true
     */
    public boolean hasMemberAccess(User user) {
        return isAdmin(user) || isActiveMember(user);
    }

    /**
     * 将用户实体转换为脱敏视图对象。
     *
     * @param user 用户实体
     * @return 脱敏用户视图，输入为空时返回 null
     */
    public UserVO getUserVO(User user) {
        if (user == null) {
            return null;
        }
        UserVO view = new UserVO();
        BeanUtils.copyProperties(user, view);
        view.setCreateTime(user.getCreatedAt());
        return view;
    }

    /**
     * 按旧答案宇宙爬虫检测规则更新用户状态，保留过渡期兼容。
     *
     * @param user 更新后的用户实体
     * @return 是否更新成功
     */
    public boolean updateById(User user) {
        // TODO(M8)：待 Identity 暴露内部封禁契约后，将爬虫检测封禁改为 OpenFeign 调用。
        return user != null && userMapper.updateById(user) == 1;
    }

    /**
     * 判断用户会员到期时间是否晚于当前业务时间。
     *
     * @param user 用户实体，可为空
     * @return 有效会员返回 true
     */
    private boolean isActiveMember(User user) {
        return user != null && user.getMemberExpireAt() != null
                && user.getMemberExpireAt().isAfter(LocalDateTime.now(BUSINESS_ZONE));
    }
}
