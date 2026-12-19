package com.interviewstar.interview.model.enums.users;

import java.util.Arrays;
import java.util.List;

/**
 * 用户角色枚举，保留答案宇宙的枚举结构并适配当前数据库的大写角色值。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public enum UserRoleEnum {

    USER("用户", "USER"),
    ADMIN("管理员", "ADMIN"),
    BAN("被封号", "BAN");

    private final String text;

    private final String value;

    /**
     * 创建用户角色枚举。
     *
     * @param text 角色中文描述
     * @param value 数据库角色值
     */
    UserRoleEnum(String text, String value) {
        this.text = text;
        this.value = value;
    }

    /**
     * 获取全部角色值。
     *
     * @return 角色值列表
     */
    public static List<String> getValues() {
        return Arrays.stream(values()).map(item -> item.value).toList();
    }

    /**
     * 根据数据库角色值查找枚举。
     *
     * @param value 角色值
     * @return 匹配的角色枚举，未匹配时返回 null
     */
    public static UserRoleEnum getEnumByValue(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        for (UserRoleEnum anEnum : UserRoleEnum.values()) {
            if (anEnum.value.equals(value)) {
                return anEnum;
            }
        }
        return null;
    }

    /**
     * 获取数据库角色值。
     *
     * @return 角色值
     */
    public String getValue() {
        return value;
    }

    /**
     * 获取角色中文描述。
     *
     * @return 角色描述
     */
    public String getText() {
        return text;
    }
}
