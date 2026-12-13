package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import lombok.Data;

/**
 * 管理员更新题库请求，沿用旧更新字段并映射当前归属可见性和状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankUpdateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String title;

    private String description;

    private String picture;

    private String visibility;

    private String status;

    private Boolean memberOnly;
}
