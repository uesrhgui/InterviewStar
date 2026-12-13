package com.interviewstar.platform.service.users.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.constant.CommonConstant;
import com.interviewstar.platform.constant.RedisConstant;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.mapper.users.UserMapper;
import com.interviewstar.platform.model.dto.users.UserQueryRequest;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.enums.users.UserRoleEnum;
import com.interviewstar.platform.model.vo.users.LoginUserVO;
import com.interviewstar.platform.model.vo.users.UserVO;
import com.interviewstar.platform.security.JwtBlacklistService;
import com.interviewstar.platform.security.JwtService;
import com.interviewstar.platform.security.UserPrincipal;
import com.interviewstar.platform.service.users.UserService;
import com.interviewstar.platform.utils.SqlUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 用户服务实现，沿用答案宇宙业务流程并适配当前数据库、BCrypt 和 JWT。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    private static final String STATUS_ENABLED = "ENABLED";
    private static final String STATUS_DISABLED = "DISABLED";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Map<String, String> SORT_FIELD_COLUMNS = Map.ofEntries(
            Map.entry("id", "id"),
            Map.entry("createTime", "created_at"),
            Map.entry("updateTime", "updated_at"),
            Map.entry("userName", "nickname"),
            Map.entry("userRole", "role"),
            Map.entry("userProfile", "profile"),
            Map.entry("userAccount", "username"),
            Map.entry("status", "status"),
            Map.entry("created_at", "created_at"),
            Map.entry("updated_at", "updated_at"),
            Map.entry("nickname", "nickname"),
            Map.entry("role", "role"),
            Map.entry("profile", "profile"),
            Map.entry("username", "username"));

    @Resource
    private PasswordEncoder passwordEncoder;

    @Resource
    private JwtService jwtService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private JwtBlacklistService jwtBlacklistService;

    @Resource
    private PlatformProperties properties;

    /**
     * 按旧注册流程校验参数、检查账号唯一性、写入新用户会员赠送并保存，返回新用户 ID。
     *
     * @param userAccount 用户账号
     * @param userPassword 用户密码
     * @param checkPassword 确认密码
     * @return 新用户 ID
     */
    @Override
    public long userRegister(String userAccount, String userPassword, String checkPassword) {
        if (StringUtils.isAnyBlank(userAccount, userPassword, checkPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "参数为空");
        }
        if (userAccount.length() < 4) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "用户账号过短");
        }
        if (userPassword.length() < 8 || checkPassword.length() < 8) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "用户密码过短");
        }
        if (!userPassword.equals(checkPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "两次输入的密码不一致");
        }
        if (exceedsBcryptLimit(userPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "密码 UTF-8 编码后不能超过 72 字节");
        }
        synchronized (userAccount.intern()) {
            QueryWrapper<User> queryWrapper = new QueryWrapper<>();
            queryWrapper.eq("username", userAccount);
            long count = this.baseMapper.selectCount(queryWrapper);
            if (count > 0) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "账号重复");
            }
            User user = new User();
            user.setUserAccount(userAccount);
            user.setUserPassword(passwordEncoder.encode(userPassword));
            user.setUserRole(UserRoleEnum.USER.getValue());
            user.setStatus(STATUS_ENABLED);
            int giftDays = properties.getMembership().getRegistrationGiftDays();
            if (giftDays > 0) {
                user.setMemberExpireAt(LocalDateTime.now(BUSINESS_ZONE).plusDays(giftDays));
            }
            boolean saveResult;
            try {
                saveResult = this.save(user);
            } catch (DuplicateKeyException exception) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "账号重复");
            }
            if (!saveResult) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "注册失败，数据库错误");
            }
            return user.getId();
        }
    }

    /**
     * 按旧登录流程校验凭据，使用 BCrypt 验证密码并在通过后签发 JWT。
     *
     * @param userAccount 用户账号
     * @param userPassword 用户密码
     * @return 包含 JWT 的已登录用户视图
     */
    @Override
    public LoginUserVO userLogin(String userAccount, String userPassword) {
        if (StringUtils.isAnyBlank(userAccount, userPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "参数为空");
        }
        if (userAccount.length() < 4) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "账号错误");
        }
        if (userPassword.length() < 8) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "密码错误");
        }
        if (exceedsBcryptLimit(userPassword)) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "用户不存在或密码错误");
        }
        QueryWrapper<User> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("username", userAccount);
        User user = this.baseMapper.selectOne(queryWrapper);
        if (user == null || !passwordEncoder.matches(userPassword, user.getUserPassword())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "用户不存在或密码错误");
        }
        if (UserRoleEnum.BAN.getValue().equals(user.getUserRole())
                || STATUS_DISABLED.equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, "账号已被封禁或禁用");
        }
        LoginUserVO loginUserVO = this.getLoginUserVO(user);
        UserPrincipal principal = new UserPrincipal(user.getId(), user.getUserAccount(), user.getUserRole());
        loginUserVO.setToken(jwtService.generateToken(principal));
        loginUserVO.setTokenType("Bearer");
        loginUserVO.setExpiresIn(jwtService.getExpirationSeconds());
        return loginUserVO;
    }

    /**
     * 从 Spring Security 上下文取得用户 ID，并重新加载当前有效用户。
     *
     * @param request 当前 HTTP 请求，保留旧接口签名
     * @return 当前登录用户
     */
    @Override
    public User getLoginUser(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        User currentUser = this.getById(principal.userId());
        if (currentUser == null
                || UserRoleEnum.BAN.getValue().equals(currentUser.getUserRole())
                || STATUS_DISABLED.equals(currentUser.getStatus())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }
        return currentUser;
    }

    /**
     * 判断用户角色是否为管理员。
     *
     * @param user 用户实体
     * @return 是管理员时返回 true
     */
    @Override
    public boolean isAdmin(User user) {
        return user != null && UserRoleEnum.ADMIN.getValue().equals(user.getUserRole());
    }

    /**
     * 获取当前请求对应的用户并判断其管理员角色。
     *
     * @param request 当前 HTTP 请求
     * @return 当前用户是管理员时返回 true
     */
    @Override
    public boolean isAdmin(HttpServletRequest request) {
        return isAdmin(getLoginUserPermitNull(request));
    }

    /**
     * 将用户实体复制为脱敏登录视图，隐藏密码哈希。
     *
     * @param user 用户实体
     * @return 已登录用户视图
     */
    @Override
    public LoginUserVO getLoginUserVO(User user) {
        if (user == null) {
            return null;
        }
        LoginUserVO loginUserVO = new LoginUserVO();
        BeanUtils.copyProperties(user, loginUserVO);
        loginUserVO.setCreateTime(user.getCreatedAt());
        loginUserVO.setUpdateTime(user.getUpdatedAt());
        return loginUserVO;
    }

    /**
     * 获取当前用户，未登录时返回 null。
     *
     * @param request 当前 HTTP 请求
     * @return 当前用户或 null
     */
    @Override
    public User getLoginUserPermitNull(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            return null;
        }
        return this.getById(principal.userId());
    }

    /**
     * 将当前 Bearer token 加入黑名单并清理安全上下文。
     *
     * @param request 当前 HTTP 请求
     * @return 注销成功时返回 true
     */
    @Override
    public boolean userLogout(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        jwtBlacklistService.revoke(authorization.substring("Bearer ".length()));
        SecurityContextHolder.clearContext();
        return true;
    }

    /**
     * 按旧流程校验原密码、两次新密码并更新密码哈希。
     *
     * @param userId 用户 ID
     * @param oldPassword 原密码
     * @param newPassword 新密码
     * @param checkPassword 确认新密码
     * @return 修改成功时返回 true
     */
    @Override
    public boolean updateUserPassword(long userId, String oldPassword, String newPassword, String checkPassword) {
        if (StringUtils.isAnyBlank(oldPassword, newPassword, checkPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "参数为空");
        }
        if (newPassword.length() < 8 || checkPassword.length() < 8) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "新密码过短");
        }
        if (!newPassword.equals(checkPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "两次输入的新密码不一致");
        }
        if (newPassword.equals(oldPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "新密码不能与原密码相同");
        }
        if (exceedsBcryptLimit(newPassword)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "密码 UTF-8 编码后不能超过 72 字节");
        }
        User user = this.getById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        if (exceedsBcryptLimit(oldPassword)
                || !passwordEncoder.matches(oldPassword, user.getUserPassword())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "原密码错误");
        }
        User updateUser = new User();
        updateUser.setId(userId);
        updateUser.setUserPassword(passwordEncoder.encode(newPassword));
        boolean result = this.updateById(updateUser);
        if (!result) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "修改密码失败");
        }
        return true;
    }

    /**
     * 获取单个用户的脱敏视图。
     *
     * @param user 用户实体
     * @return 用户视图
     */
    @Override
    public UserVO getUserVO(User user) {
        if (user == null) {
            return null;
        }
        UserVO userVO = new UserVO();
        BeanUtils.copyProperties(user, userVO);
        userVO.setCreateTime(user.getCreatedAt());
        return userVO;
    }

    /**
     * 批量获取用户脱敏视图。
     *
     * @param userList 用户实体列表
     * @return 用户视图列表
     */
    @Override
    public List<UserVO> getUserVO(List<User> userList) {
        if (userList == null || userList.isEmpty()) {
            return new ArrayList<>();
        }
        return userList.stream().map(this::getUserVO).toList();
    }

    /**
     * 按当前数据库字段构造用户分页查询条件。
     *
     * @param userQueryRequest 查询请求
     * @return MyBatis-Plus 查询条件
     */
    @Override
    public QueryWrapper<User> getQueryWrapper(UserQueryRequest userQueryRequest) {
        if (userQueryRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请求参数为空");
        }
        Long id = userQueryRequest.getId();
        String userAccount = userQueryRequest.getUserAccount();
        String userName = userQueryRequest.getUserName();
        String userProfile = userQueryRequest.getUserProfile();
        String userRole = userQueryRequest.getUserRole();
        String sortField = userQueryRequest.getSortField();
        String sortOrder = userQueryRequest.getSortOrder();
        QueryWrapper<User> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq(id != null, "id", id);
        queryWrapper.eq(StringUtils.isNotBlank(userRole), "role", userRole);
        queryWrapper.like(StringUtils.isNotBlank(userAccount), "username", userAccount);
        queryWrapper.like(StringUtils.isNotBlank(userProfile), "profile", userProfile);
        queryWrapper.like(StringUtils.isNotBlank(userName), "nickname", userName);
        String sortColumn = resolveSortColumn(sortField);
        queryWrapper.orderBy(sortColumn != null && SqlUtils.validSortField(sortField),
                sortOrder.equals(CommonConstant.SORT_ORDER_ASC), sortColumn);
        return queryWrapper;
    }

    /**
     * 使用 Redis Bitmap 记录用户当日签到，重复签到不重复写入。
     *
     * @param userId 用户 ID
     * @return 操作成功时返回 true
     */
    @Override
    public boolean addUserSignIn(long userId) {
        LocalDate date = LocalDate.now();
        String key = RedisConstant.getUserSignInRedisKey(date.getYear(), userId);
        int offset = date.getDayOfYear();
        Boolean signed = stringRedisTemplate.opsForValue().getBit(key, offset);
        if (!Boolean.TRUE.equals(signed)) {
            stringRedisTemplate.opsForValue().setBit(key, offset, true);
        }
        return true;
    }

    /**
     * 读取年度签到 Bitmap 并返回已签到的年内日期序号。
     *
     * @param userId 用户 ID
     * @param year 年份，为空表示当前年份
     * @return 已签到日期序号列表
     */
    @Override
    public List<Integer> getUserSignInRecord(long userId, Integer year) {
        if (year == null) {
            year = LocalDate.now().getYear();
        }
        String key = RedisConstant.getUserSignInRedisKey(year, userId);
        byte[] bitmap = stringRedisTemplate.execute((RedisCallback<byte[]>) connection ->
                connection.get(key.getBytes(StandardCharsets.UTF_8)));
        BitSet bitSet = toBitSet(bitmap);
        List<Integer> dayList = new ArrayList<>();
        int index = bitSet.nextSetBit(0);
        while (index >= 0) {
            dayList.add(index);
            index = bitSet.nextSetBit(index + 1);
        }
        return dayList;
    }

    /**
     * 将旧项目排序属性名映射为当前数据库列名，未配置的字段不用于排序。
     *
     * @param sortField 旧项目排序属性名
     * @return 当前数据库列名，不支持时返回 null
     */
    private String resolveSortColumn(String sortField) {
        if (StringUtils.isBlank(sortField)) {
            return null;
        }
        return SORT_FIELD_COLUMNS.get(sortField);
    }

    /**
     * 将 Redis 的字节内高位优先位序转换为 Java BitSet 的低位优先位序。
     *
     * @param redisBitmap Redis 原始 Bitmap 字节，键不存在时为 null
     * @return 与 Redis 位偏移一致的 Java BitSet
     */
    private BitSet toBitSet(byte[] redisBitmap) {
        if (redisBitmap == null) {
            return new BitSet();
        }
        byte[] littleEndianBytes = new byte[redisBitmap.length];
        for (int i = 0; i < redisBitmap.length; i++) {
            littleEndianBytes[i] = (byte) (Integer.reverse(redisBitmap[i] & 0xFF) >>> 24);
        }
        return BitSet.valueOf(littleEndianBytes);
    }

    /**
     * 判断密码的 UTF-8 字节数是否超过 BCrypt 上限。
     *
     * @param password 原始密码
     * @return 超过 72 字节时返回 true
     */
    private boolean exceedsBcryptLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > 72;
    }
}
