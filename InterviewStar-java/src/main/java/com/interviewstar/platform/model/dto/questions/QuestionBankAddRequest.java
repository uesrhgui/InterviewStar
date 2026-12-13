package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import lombok.Data;

/**
 * 创建题库请求，保留旧标题、描述和图片字段并支持初始状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankAddRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private String title;

    private String description;

    private String picture;

    private String status;

    private Boolean memberOnly;
}
