package com.interviewstar.platform.service.users;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.IService;
import com.interviewstar.platform.model.dto.users.UserQueryRequest;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.users.LoginUserVO;
import com.interviewstar.platform.model.vo.users.UserVO;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 用户服务，保留答案宇宙的注册、登录、当前用户和视图转换契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface UserService extends IService<User> {

    /**
     * 校验两次密码并注册新用户。
     *
     * @param userAccount 用户账号
     * @param userPassword 用户密码
     * @param checkPassword 确认密码
     * @return 新用户 ID
     */
    long userRegister(String userAccount, String userPassword, String checkPassword);

    /**
     * 校验用户凭据并返回脱敏用户信息和 JWT。
     *
     * @param userAccount 用户账号
     * @param userPassword 用户密码
     * @return 已登录用户视图
     */
    LoginUserVO userLogin(String userAccount, String userPassword);

    /**
     * 从安全上下文获取当前登录用户。
     *
     * @param request 当前 HTTP 请求，保留旧接口签名
     * @return 当前用户实体
     */
    User getLoginUser(HttpServletRequest request);

    /**
     * 判断用户是否为管理员。
     *
     * @param user 用户实体
     * @return 是管理员时返回 true
     */
    boolean isAdmin(User user);

    /**
     * 根据当前请求中的用户主体判断是否为管理员。
     *
     * @param request 当前 HTTP 请求
     * @return 当前用户是管理员时返回 true
     */
    boolean isAdmin(HttpServletRequest request);

    /**
     * 将用户实体转换为脱敏登录用户视图。
     *
     * @param user 用户实体
     * @return 已登录用户视图
     */
    LoginUserVO getLoginUserVO(User user);

    /**
     * 获取当前用户，未登录时返回 null。
     *
     * @param request 当前 HTTP 请求
     * @return 当前用户或 null
     */
    User getLoginUserPermitNull(HttpServletRequest request);

    /**
     * 注销当前 token，并将其加入 Redis 黑名单。
     *
     * @param request 当前 HTTP 请求
     * @return 注销成功时返回 true
     */
    boolean userLogout(HttpServletRequest request);

    /**
     * 校验原密码后修改当前用户密码。
     *
     * @param userId 用户 ID
     * @param oldPassword 原密码
     * @param newPassword 新密码
     * @param checkPassword 确认新密码
     * @return 修改成功时返回 true
     */
    boolean updateUserPassword(long userId, String oldPassword, String newPassword, String checkPassword);

    /**
     * 获取单个用户的脱敏视图。
     *
     * @param user 用户实体
     * @return 用户视图
     */
    UserVO getUserVO(User user);

    /**
     * 批量获取用户脱敏视图。
     *
     * @param userList 用户实体列表
     * @return 用户视图列表
     */
    List<UserVO> getUserVO(List<User> userList);

    /**
     * 按当前数据库字段构造用户查询条件。
     *
     * @param userQueryRequest 查询请求
     * @return MyBatis-Plus 查询条件
     */
    QueryWrapper<User> getQueryWrapper(UserQueryRequest userQueryRequest);

    /**
     * 记录用户当日签到。
     *
     * @param userId 用户 ID
     * @return 操作成功时返回 true
     */
    boolean addUserSignIn(long userId);

    /**
     * 获取用户指定年度的签到日期列表。
     *
     * @param userId 用户 ID
     * @param year 年份，为空表示当前年份
     * @return 年内第几天已签到的列表
     */
    List<Integer> getUserSignInRecord(long userId, Integer year);
}
