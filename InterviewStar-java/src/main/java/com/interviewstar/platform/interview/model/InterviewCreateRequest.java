package com.interviewstar.platform.interview.model;

import jakarta.validation.constraints.NotBlank;
import java.util.List;
import lombok.Data;

/**
 * 创建面试请求，沿用旧 jd/resume 字段并支持可选题库范围。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class InterviewCreateRequest {

    @NotBlank(message = "JD 不能为空")
    private String jd;

    @NotBlank(message = "简历不能为空")
    private String resume;

    private List<Long> selectedBankIds;
}
