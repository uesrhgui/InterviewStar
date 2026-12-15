package com.interviewstar.contracts.identity;

import com.interviewstar.contracts.common.InterviewStarFeignConfiguration;
import com.interviewstar.contracts.common.InternalServiceNames;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Identity 服务内部用户访问上下文契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@FeignClient(
        name = InternalServiceNames.IDENTITY,
        configuration = InterviewStarFeignConfiguration.class)
public interface IdentityAccessClient {

    /**
     * 查询用户角色、状态和当前会员权益。
     *
     * @param userId 用户 ID
     * @return 用户访问上下文
     */
    @GetMapping("/internal/v1/identity/users/{userId}/access-context")
    UserAccessContextDTO getAccessContext(@PathVariable("userId") Long userId);
}
