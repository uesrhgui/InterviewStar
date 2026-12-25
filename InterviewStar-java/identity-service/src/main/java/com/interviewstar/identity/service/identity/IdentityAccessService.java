package com.interviewstar.identity.service.identity;

import com.interviewstar.contracts.identity.UserAccessContextDTO;
import com.interviewstar.identity.common.exception.BusinessException;
import com.interviewstar.identity.common.exception.ErrorCode;
import com.interviewstar.identity.mapper.users.UserMapper;
import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.enums.users.UserRoleEnum;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 用户访问上下文服务，为其他微服务提供角色、启用状态和会员权益快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class IdentityAccessService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String ENABLED = "ENABLED";

    private final UserMapper userMapper;

    /**
     * 查询指定用户的访问上下文；不存在或已逻辑删除时返回 404。
     *
     * @param userId 用户 ID
     * @return 用户访问上下文
     */
    public UserAccessContextDTO getAccessContext(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        boolean enabled = ENABLED.equals(user.getStatus())
                && !UserRoleEnum.BAN.getValue().equals(user.getUserRole());
        boolean member = enabled && user.getMemberExpireAt() != null
                && user.getMemberExpireAt().isAfter(LocalDateTime.now(BUSINESS_ZONE));
        Instant memberExpireAt = user.getMemberExpireAt() == null
                ? null
                : user.getMemberExpireAt().atZone(BUSINESS_ZONE).toInstant();
        return new UserAccessContextDTO(
                user.getId(),
                user.getUserRole(),
                enabled,
                member,
                memberExpireAt);
    }
}
