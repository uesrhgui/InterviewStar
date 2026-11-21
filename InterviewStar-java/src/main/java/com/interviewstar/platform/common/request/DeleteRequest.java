package com.interviewstar.platform.common.request;

import java.io.Serializable;
import lombok.Getter;
import lombok.Setter;

/**
 * 通用删除请求参数，携带待删除记录的主键。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@Setter
public class DeleteRequest implements Serializable {

    private Long id;
}
