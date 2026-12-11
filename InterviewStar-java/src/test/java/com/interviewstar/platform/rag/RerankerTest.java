package com.interviewstar.platform.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Reranker 分派器测试，迁移旧策略选择、大小写不敏感和未知类型回退场景。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class RerankerTest {

    /**
     * 验证按配置选择 cross-encoder 策略。
     */
    @Test
    void selectsConfiguredStrategy() throws Exception {
        Object reranker = reranker("cross-encoder", fake("llm"), fake("cross-encoder"), fake("none"));
        assertThat(RagTestSupport.call(reranker, "activeType", new Class<?>[0])).isEqualTo("cross-encoder");
    }

    /**
     * 验证策略类型大小写不敏感。
     */
    @Test
    void caseInsensitive() throws Exception {
        Object reranker = reranker("Cross-Encoder", fake("llm"), fake("cross-encoder"));
        assertThat(RagTestSupport.call(reranker, "activeType", new Class<?>[0])).isEqualTo("cross-encoder");
    }

    /**
     * 验证未知类型按旧行为回退到 llm。
     */
    @Test
    void fallsBackToLlmOnUnknownType() throws Exception {
        Object reranker = reranker("bogus", fake("llm"), fake("none"));
        assertThat(RagTestSupport.call(reranker, "activeType", new Class<?>[0])).isEqualTo("llm");
    }

    /**
     * 创建指定类型策略的动态代理，仅替代策略选择所依赖的外部算法实现。
     *
     * @param type 策略类型
     * @return 策略代理
     */
    private Object fake(String type) {
        Class<?> strategyType = RagTestSupport.required("RerankStrategy");
        return Proxy.newProxyInstance(strategyType.getClassLoader(), new Class<?>[] {strategyType},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "type" -> type;
                    case "rerank" -> arguments[1];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /**
     * 创建真实 Reranker 分派器。
     *
     * @param configuredType 配置类型
     * @param strategies 候选策略
     * @return 分派器
     * @throws Exception 反射创建失败时抛出
     */
    private Object reranker(String configuredType, Object... strategies) throws Exception {
        return RagTestSupport.construct("Reranker", new Class<?>[] {List.class, String.class},
                List.of(strategies), configuredType);
    }
}
