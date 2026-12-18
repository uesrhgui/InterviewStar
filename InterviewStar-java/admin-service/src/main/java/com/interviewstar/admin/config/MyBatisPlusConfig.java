package com.interviewstar.admin.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Admin 服务 MyBatis-Plus 配置，扫描 Mapper 并启用 MySQL 分页插件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
@MapperScan("com.interviewstar.admin.mapper")
public class MyBatisPlusConfig {

    /**
     * 创建 MyBatis-Plus 拦截器并注册 MySQL 分页插件。
     *
     * @return MyBatis-Plus 拦截器
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
