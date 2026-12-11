package com.interviewstar.platform.rag;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import org.assertj.core.api.Assertions;

/**
 * RAG 测试反射辅助，在实现缺失时给出明确断言失败，并在实现后调用真实生产类型。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
final class RagTestSupport {

    static final String PACKAGE = "com.interviewstar.platform.rag.";

    /**
     * 禁止实例化测试工具类。
     */
    private RagTestSupport() {
    }

    /**
     * 加载必须存在的生产类型，缺失时以测试失败而非编译错误终止当前用例。
     *
     * @param simpleName 类型简单名
     * @return 生产类型
     */
    static Class<?> required(String simpleName) {
        try {
            return Class.forName(PACKAGE + simpleName);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少待实现的 RAG 类型: " + simpleName, exception);
        }
    }

    /**
     * 通过无参构造器创建生产组件。
     *
     * @param simpleName 类型简单名
     * @return 生产组件实例
     * @throws Exception 反射创建失败时抛出
     */
    static Object construct(String simpleName) throws Exception {
        return required(simpleName).getConstructor().newInstance();
    }

    /**
     * 通过指定构造器创建生产组件。
     *
     * @param simpleName 类型简单名
     * @param parameterTypes 构造器参数类型
     * @param arguments 构造器实参
     * @return 生产组件实例
     * @throws Exception 反射创建失败时抛出
     */
    static Object construct(String simpleName, Class<?>[] parameterTypes, Object... arguments) throws Exception {
        return required(simpleName).getConstructor(parameterTypes).newInstance(arguments);
    }

    /**
     * 调用生产对象方法并透传业务异常。
     *
     * @param target 目标对象
     * @param methodName 方法名
     * @param parameterTypes 方法参数类型
     * @param arguments 方法实参
     * @return 方法返回值
     * @throws Exception 被调方法或反射调用失败时抛出
     */
    static Object call(Object target, String methodName, Class<?>[] parameterTypes, Object... arguments)
            throws Exception {
        try {
            return target.getClass().getMethod(methodName, parameterTypes).invoke(target, arguments);
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof Exception cause) {
                throw cause;
            }
            if (exception.getCause() instanceof Error error) {
                throw error;
            }
            throw exception;
        }
    }

    /**
     * 读取 JavaBean 属性。
     *
     * @param target 目标对象
     * @param property 属性名
     * @return 属性值
     * @throws Exception 反射读取失败时抛出
     */
    static Object get(Object target, String property) throws Exception {
        String suffix = Character.toUpperCase(property.charAt(0)) + property.substring(1);
        return call(target, "get" + suffix, new Class<?>[0]);
    }

    /**
     * 写入 JavaBean 属性。
     *
     * @param target 目标对象
     * @param property 属性名
     * @param parameterType 属性类型
     * @param value 属性值
     * @throws Exception 反射写入失败时抛出
     */
    static void set(Object target, String property, Class<?> parameterType, Object value) throws Exception {
        String suffix = Character.toUpperCase(property.charAt(0)) + property.substring(1);
        call(target, "set" + suffix, new Class<?>[] {parameterType}, value);
    }

    /**
     * 创建带有完整权限与内容元数据的题目索引文档。
     *
     * @param questionId 题目 ID
     * @param ownerType 归属类型
     * @param ownerId 个人所有者 ID
     * @param bankIds 可见题库 ID
     * @param content 题目内容
     * @return 索引文档
     * @throws Exception 反射创建失败时抛出
     */
    static Object document(long questionId, String ownerType, Long ownerId, List<Long> bankIds, String content)
            throws Exception {
        Object document = construct("QuestionIndexDocument");
        set(document, "id", String.class, "q_" + questionId);
        set(document, "questionId", Long.class, questionId);
        set(document, "title", String.class, "题目标题 " + questionId);
        set(document, "content", String.class, content);
        set(document, "answer", String.class, "参考答案 " + questionId);
        set(document, "questionType", String.class, "BASIC");
        set(document, "difficulty", String.class, "MEDIUM");
        set(document, "skills", List.class, List.of("Java"));
        set(document, "ownerType", String.class, ownerType);
        set(document, "ownerId", Long.class, ownerId);
        set(document, "visibility", String.class, "SYSTEM".equals(ownerType) ? "PUBLIC" : "PRIVATE");
        set(document, "bankIds", List.class, bankIds);
        set(document, "contentHash", String.class, String.format("%064d", questionId));
        return document;
    }

    /**
     * 读取检索结果中的题目 ID，兼容文档和已授权题目视图。
     *
     * @param result 检索结果
     * @return 题目 ID
     * @throws Exception 反射读取失败时抛出
     */
    static long questionId(Object result) throws Exception {
        Object value = null;
        try {
            value = get(result, "questionId");
        } catch (NoSuchMethodException ignored) {
            // 检索结果视图通过 question 暴露题目 ID。
        }
        if (value instanceof Long id) {
            return id;
        }
        Object question = get(result, "question");
        if (question instanceof com.interviewstar.platform.model.dto.questions.QuestionDTO dto) {
            return dto.getId();
        }
        return ((Number) get(question, "id")).longValue();
    }
}
