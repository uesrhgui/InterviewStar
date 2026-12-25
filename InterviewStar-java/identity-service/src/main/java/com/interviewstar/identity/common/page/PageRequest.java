package com.interviewstar.identity.common.page;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

/**
 * 通用分页请求参数，包含页码、每页大小与排序设置，并提供边界归一化。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@Setter
public class PageRequest {

    public static final int MAX_PAGE_SIZE = 100;

    @Min(1)
    private int current = 1;

    @Min(1)
    @Max(MAX_PAGE_SIZE)
    private int pageSize = 10;

    private String sortField;
    private String sortOrder = "ascend";

    /**
     * 修正页码与每页大小的越界值，保证页码不小于 1、每页大小处于 1 至上限之间。
     *
     * @return 归一化后的当前对象
     */
    public PageRequest normalized() {
        current = Math.max(1, current);
        pageSize = Math.min(MAX_PAGE_SIZE, Math.max(1, pageSize));
        return this;
    }
}
