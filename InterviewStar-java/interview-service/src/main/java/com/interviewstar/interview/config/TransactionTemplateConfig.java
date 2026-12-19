package com.interviewstar.interview.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 编程式事务配置，为需要在长耗时校验之后开启短事务的业务提供统一模板。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class TransactionTemplateConfig {

    /**
     * 创建使用当前平台事务管理器的默认事务模板。
     *
     * @param transactionManager Spring 事务管理器
     * @return 事务模板
     */
    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
