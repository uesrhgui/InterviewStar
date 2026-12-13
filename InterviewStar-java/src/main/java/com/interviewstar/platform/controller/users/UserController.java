package com.interviewstar.platform.controller.users;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.aop.AuditLog;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.common.request.DeleteRequest;
import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.mapper.users.UserMapper;
import com.interviewstar.platform.model.dto.users.UserAddRequest;
import com.interviewstar.platform.model.dto.users.UserEditRequest;
import com.interviewstar.platform.model.dto.users.UserLoginRequest;
import com.interviewstar.platform.model.dto.users.UserPasswordUpdateRequest;
import com.interviewstar.platform.model.dto.users.UserQueryRequest;
import com.interviewstar.platform.model.dto.users.UserRegisterRequest;
import com.interviewstar.platform.model.dto.users.UserUpdateMyRequest;
import com.interviewstar.platform.model.dto.users.UserUpdateRequest;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.enums.users.UserRoleEnum;
import com.interviewstar.platform.model.vo.users.LoginUserVO;
import com.interviewstar.platform.model.vo.users.UserVO;
import com.interviewstar.platform.service.users.UserService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户接口，完整保留答案宇宙的认证、用户管理、资料维护与签到端点。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/user")
public class UserController {

    private static final String DEFAULT_PASSWORD = "12345678";

    @Resource
    private UserService userService;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Resource
    private UserMapper userMapper;

    /**
     * 注册用户并返回新用户 ID。
     *
     * @param userRegisterRequest 注册请求
     * @return 新用户 ID 的统一响应
     */
    @PostMapping("/register")
    public BaseResponse<Long> userRegister(@RequestBody UserRegisterRequest userRegisterRequest) {
        if (userRegisterRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        String userAccount = userRegisterRequest.getUserAccount();
        String userPassword = userRegisterRequest.getUserPassword();
        String checkPassword = userRegisterRequest.getCheckPassword();
        if (StringUtils.isAnyBlank(userAccount, userPassword, checkPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "参数为空");
        }
        long result = userService.userRegister(userAccount, userPassword, checkPassword);
        return ResultUtils.success(result);
    }

    /**
     * 校验用户凭据并返回脱敏用户信息和 JWT。
     *
     * @param userLoginRequest 登录请求
     * @return 已登录用户视图的统一响应
     */
    @PostMapping("/login")
    public BaseResponse<LoginUserVO> userLogin(@RequestBody UserLoginRequest userLoginRequest) {
        if (userLoginRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        String userAccount = userLoginRequest.getUserAccount();
        String userPassword = userLoginRequest.getUserPassword();
        if (StringUtils.isAnyBlank(userAccount, userPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "参数为空");
        }
        LoginUserVO loginUserVO = userService.userLogin(userAccount, userPassword);
        return ResultUtils.success(loginUserVO);
    }

    /**
     * 注销当前 token 并加入 Redis 黑名单。
     *
     * @param request 当前 HTTP 请求
     * @return 注销结果的统一响应
     */
    @PostMapping("/logout")
    public BaseResponse<Boolean> userLogout(HttpServletRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        boolean result = userService.userLogout(request);
        return ResultUtils.success(result);
    }

    /**
     * 获取当前登录用户的脱敏信息。
     *
     * @param request 当前 HTTP 请求
     * @return 当前登录用户视图的统一响应
     */
    @GetMapping("/get/login")
    public BaseResponse<LoginUserVO> getLoginUser(HttpServletRequest request) {
        User user = userService.getLoginUser(request);
        return ResultUtils.success(userService.getLoginUserVO(user));
    }

    /**
     * 管理员创建用户，并设置旧业务默认密码的 BCrypt 哈希。
     *
     * @param userAddRequest 用户创建请求
     * @return 新用户 ID 的统一响应
     */
    @PostMapping("/add")
    @AuditLog(action = "CREATE", resource = "USER", description = "新增用户")
    public BaseResponse<Long> addUser(@Valid @RequestBody UserAddRequest userAddRequest) {
        if (userAddRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        String userAccount = userAddRequest.getUserAccount();
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username",userAccount);
        Long l = userMapper.selectCount(userQueryWrapper);
        ThrowUtils.throwIf(l != 0 ,ErrorCode.PARAMS_ERROR,"用户账号重复");
        User user = new User();
        BeanUtils.copyProperties(userAddRequest, user);
        user.setUserPassword(passwordEncoder.encode(DEFAULT_PASSWORD));
        if (StringUtils.isBlank(user.getUserRole())) {
            user.setUserRole(UserRoleEnum.USER.getValue());
        }
        user.setStatus("ENABLED");
        boolean result = userService.save(user);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR,"操作失败，检查信息是否正确");
        return ResultUtils.success(user.getId());
    }

    /**
     * 管理员按 ID 逻辑删除用户。
     *
     * @param deleteRequest 删除请求
     * @return 删除结果的统一响应
     */
    @PostMapping("/delete")
    @AuditLog(action = "DELETE", resource = "USER", description = "删除用户")
    public BaseResponse<Boolean> deleteUser(@RequestBody DeleteRequest deleteRequest) {
        if (deleteRequest == null || deleteRequest.getId() == null || deleteRequest.getId() <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        boolean result = userService.removeById(deleteRequest.getId());
        return ResultUtils.success(result);
    }

    /**
     * 管理员更新用户资料和角色。
     *
     * @param userUpdateRequest 用户更新请求
     * @return 更新结果的统一响应
     */
    @PostMapping("/update")
    @AuditLog(action = "UPDATE", resource = "USER", description = "更新用户信息")
    public BaseResponse<Boolean> updateUser(@Valid @RequestBody UserUpdateRequest userUpdateRequest) {
        if (userUpdateRequest == null || userUpdateRequest.getId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        ThrowUtils.throwIf(userService.getById(userUpdateRequest.getId()) == null, ErrorCode.NOT_FOUND_ERROR);
        User user = new User();
        BeanUtils.copyProperties(userUpdateRequest, user);
        boolean result = userService.updateById(user);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        return ResultUtils.success(true);
    }

    /**
     * 编辑当前登录用户自己的详细资料，强制使用当前用户 ID。
     *
     * @param userEditRequest 资料编辑请求
     * @param request 当前 HTTP 请求
     * @return 编辑结果的统一响应
     */
    @PostMapping("/edit")
    public BaseResponse<Boolean> editUser(
            @RequestBody UserEditRequest userEditRequest, HttpServletRequest request) {
        if (userEditRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        User loginUser = userService.getLoginUser(request);
        User user = new User();
        BeanUtils.copyProperties(userEditRequest, user);
        user.setId(loginUser.getId());
        boolean result = userService.updateById(user);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        return ResultUtils.success(result);
    }

    /**
     * 管理员按 ID 获取用户，密码哈希由实体序列化规则屏蔽。
     *
     * @param id 用户 ID
     * @return 用户实体的统一响应
     */
    @GetMapping("/get")
    public BaseResponse<User> getUserById(long id) {
        if (id <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        User user = userService.getById(id);
        ThrowUtils.throwIf(user == null, ErrorCode.NOT_FOUND_ERROR);
        return ResultUtils.success(user);
    }

    /**
     * 管理员按 ID 获取用户脱敏视图。
     *
     * @param id 用户 ID
     * @return 用户视图的统一响应
     */
    @GetMapping("/get/vo")
    public BaseResponse<UserVO> getUserVOById(long id) {
        BaseResponse<User> response = getUserById(id);
        User user = response.getData();
        return ResultUtils.success(userService.getUserVO(user));
    }

    /**
     * 管理员分页获取用户实体列表。
     *
     * @param userQueryRequest 用户查询请求
     * @return 用户分页结果的统一响应
     */
    @PostMapping("/list/page")
    public BaseResponse<Page<User>> listUserByPage(@Valid @RequestBody UserQueryRequest userQueryRequest) {
        if (userQueryRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        long current = userQueryRequest.getCurrent();
        long size = userQueryRequest.getPageSize();
        Page<User> userPage = userService.page(new Page<>(current, size),
                userService.getQueryWrapper(userQueryRequest));
        return ResultUtils.success(userPage);
    }

    /**
     * 管理员分页获取用户脱敏视图列表。
     *
     * @param userQueryRequest 用户查询请求
     * @return 用户视图分页结果的统一响应
     */
    @PostMapping("/list/page/vo")
    public BaseResponse<Page<UserVO>> listUserVOByPage(@Valid @RequestBody UserQueryRequest userQueryRequest) {
        if (userQueryRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        long current = userQueryRequest.getCurrent();
        long size = userQueryRequest.getPageSize();
        ThrowUtils.throwIf(size > 20, ErrorCode.PARAMS_ERROR);
        Page<User> userPage = userService.page(new Page<>(current, size),
                userService.getQueryWrapper(userQueryRequest));
        Page<UserVO> userVOPage = new Page<>(current, size, userPage.getTotal());
        List<UserVO> userVO = userService.getUserVO(userPage.getRecords());
        userVOPage.setRecords(userVO);
        return ResultUtils.success(userVOPage);
    }

    /**
     * 更新当前登录用户的昵称、头像和简介。
     *
     * @param userUpdateMyRequest 个人资料更新请求
     * @param request 当前 HTTP 请求
     * @return 更新结果的统一响应
     */
    @PostMapping("/update/my")
    public BaseResponse<Boolean> updateMyUser(
            @RequestBody UserUpdateMyRequest userUpdateMyRequest, HttpServletRequest request) {
        if (userUpdateMyRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        User loginUser = userService.getLoginUser(request);
        User user = new User();
        BeanUtils.copyProperties(userUpdateMyRequest, user);
        user.setId(loginUser.getId());
        boolean result = userService.updateById(user);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        return ResultUtils.success(result);
    }

    /**
     * 校验原密码并修改当前用户密码。
     *
     * @param userPasswordUpdateRequest 修改密码请求
     * @param request 当前 HTTP 请求
     * @return 修改结果的统一响应
     */
    @PostMapping("/update/password")
    public BaseResponse<Boolean> updateMyPassword(
            @RequestBody UserPasswordUpdateRequest userPasswordUpdateRequest, HttpServletRequest request) {
        if (userPasswordUpdateRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        User loginUser = userService.getLoginUser(request);
        boolean result = userService.updateUserPassword(loginUser.getId(),
                userPasswordUpdateRequest.getOldPassword(),
                userPasswordUpdateRequest.getNewPassword(),
                userPasswordUpdateRequest.getCheckPassword());
        return ResultUtils.success(result);
    }

    /**
     * 记录当前用户当日签到。
     *
     * @param request 当前 HTTP 请求
     * @return 签到结果的统一响应
     */
    @PostMapping("/add/sign_in")
    public BaseResponse<Boolean> addUserSignIn(HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        boolean result = userService.addUserSignIn(loginUser.getId());
        return ResultUtils.success(result);
    }

    /**
     * 获取当前用户指定年度的签到日期列表。
     *
     * @param year 年份，为空表示当前年份
     * @param request 当前 HTTP 请求
     * @return 签到日期列表的统一响应
     */
    @GetMapping("/get/sign_in")
    public BaseResponse<List<Integer>> getUserSignInRecord(Integer year, HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        List<Integer> userSignInRecord = userService.getUserSignInRecord(loginUser.getId(), year);
        return ResultUtils.success(userSignInRecord);
    }
}
