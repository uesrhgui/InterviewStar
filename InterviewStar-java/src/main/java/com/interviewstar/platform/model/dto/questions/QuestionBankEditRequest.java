package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import lombok.Data;

/**
 * 用户编辑题库请求，保留旧字段并允许按权限调整可见范围与状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankEditRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String title;

    private String description;

    private String picture;

    private String visibility;

    private String status;

    private Boolean memberOnly;
}
