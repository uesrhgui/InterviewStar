package com.interviewstar.content.model.dto.practice;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 批量查询题目刷题状态请求参数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class PracticeStatesQueryRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "题目 ID 列表不能为空")
    @Size(max = 200, message = "单次最多查询 200 道题目的刷题状态")
    private List<Long> questionIds;
}
