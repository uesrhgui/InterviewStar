package com.interviewstar.identity.controller.identity;

import com.interviewstar.contracts.identity.UserAccessContextDTO;
import com.interviewstar.identity.service.identity.IdentityAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Identity 内部访问上下文接口，按既有 IdentityAccessClient 契约返回裸 DTO。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/internal/v1/identity")
@RequiredArgsConstructor
public class IdentityAccessInternalController {

    private final IdentityAccessService identityAccessService;

    /**
     * 查询指定用户角色、状态和当前会员权益。
     *
     * @param userId 用户 ID
     * @return 用户访问上下文
     */
    @GetMapping("/users/{userId}/access-context")
    public UserAccessContextDTO getAccessContext(@PathVariable Long userId) {
        return identityAccessService.getAccessContext(userId);
    }
}
