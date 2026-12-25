package com.interviewstar.identity.aop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 管理员操作审计注解，标记需要向 Admin Service 上报审计事件的控制器方法。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditLog {

    /**
     * 操作动作标识，如创建、更新或删除。
     *
     * @return 动作名称
     */
    String action();

    /**
     * 被操作资源标识，用于审计记录中区分业务对象。
     *
     * @return 资源类型
     */
    String resource();

    /**
     * 面向管理员操作日志展示的中文操作摘要。
     *
     * @return 操作摘要
     */
    String description() default "";
}
