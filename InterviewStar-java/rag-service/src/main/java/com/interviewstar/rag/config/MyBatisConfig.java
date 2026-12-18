package com.interviewstar.rag.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * RAG 服务持久化配置，集中扫描只读事实 Mapper 与 outbox Mapper。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
@MapperScan("com.interviewstar.rag.mapper")
public class MyBatisConfig {
}
