package com.interviewstar.platform.common.page;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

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

    public PageRequest normalized() {
        current = Math.max(1, current);
        pageSize = Math.min(MAX_PAGE_SIZE, Math.max(1, pageSize));
        return this;
    }
}
