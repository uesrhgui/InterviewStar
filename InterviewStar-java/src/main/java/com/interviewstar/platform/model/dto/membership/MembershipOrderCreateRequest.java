package com.interviewstar.platform.model.dto.membership;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;
import lombok.Data;

/**
 * 会员订单创建请求，只允许客户端选择服务端已配置的套餐编码。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class MembershipOrderCreateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "会员套餐编码不能为空")
    private String planCode;
}
