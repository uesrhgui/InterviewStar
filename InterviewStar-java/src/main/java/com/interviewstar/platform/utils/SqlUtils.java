package com.interviewstar.platform.utils;

import org.apache.commons.lang3.StringUtils;

/**
 * SQL 工具，沿用答案宇宙的排序字段校验。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class SqlUtils {

    /**
     * 校验排序字段是否合法，防止 SQL 注入。
     *
     * @param sortField 排序字段
     * @return 字段可用于排序时返回 true
     */
    public static boolean validSortField(String sortField) {
        if (StringUtils.isBlank(sortField)) {
            return false;
        }
        return !StringUtils.containsAny(sortField, "=", "(", ")", " ");
    }
}
