package com.interviewstar.platform.interview.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.platform.common.exception.BusinessException;
import java.lang.reflect.InvocationTargetException;
import java.time.Duration;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * WebSocket 票据测试，验证 60 秒短时绑定、哈希存储、原子一次性消费与终态拒绝。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class WebSocketTicketServiceTest {

    private static final String TICKET_SERVICE =
            "com.interviewstar.platform.interview.handler.WebSocketTicketService";
    private static final String INTERVIEW_SERVICE =
            "com.interviewstar.platform.interview.service.InterviewService";
    private static final String SESSION_VO =
            "com.interviewstar.platform.interview.model.InterviewSessionVO";

    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private Object interviewService;
    private Object ticketService;

    /**
     * 创建真实票据服务与可控 Redis、所有权门面。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        Class<?> serviceType = required(TICKET_SERVICE);
        Class<?> interviewType = required(INTERVIEW_SERVICE);
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        interviewService = mock(interviewType);
        ticketService = serviceType.getConstructor(interviewType, StringRedisTemplate.class)
                .newInstance(interviewService, redis);
    }

    /**
     * 验证签发票据时校验所有权，Redis 仅保存哈希键和用户/面试绑定，TTL 为 60 秒。
     */
    @Test
    void issueStoresHashedBindingForSixtySeconds() throws Exception {
        stubOwned("INIT");
        String ticket = (String) call(ticketService, "issue", new Class<?>[] {Long.class, Long.class}, 7L, 11L);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), eq("7:11"), eq(Duration.ofSeconds(60)));
        assertThat(ticket).isNotBlank();
        assertThat(key.getValue()).startsWith("interview:ws-ticket:").doesNotContain(ticket);
    }

    /**
     * 验证 GETDEL 一次性消费返回正确绑定，第二次使用同一票据必须失败。
     */
    @Test
    void consumeIsAtomicAndOneTime() throws Exception {
        when(values.getAndDelete(anyString())).thenReturn("7:11", null);
        Class<?> bindingType = required(TICKET_SERVICE + "$TicketBinding");

        Object binding = call(ticketService, "consume", new Class<?>[] {String.class}, "ticket");

        assertThat(call(binding, "userId")).isEqualTo(7L);
        assertThat(call(binding, "interviewId")).isEqualTo(11L);
        assertThatThrownBy(() -> call(ticketService, "consume", new Class<?>[] {String.class}, "ticket"))
                .isInstanceOf(BusinessException.class);
    }

    /**
     * 验证不存在或已过期的票据被明确拒绝。
     */
    @Test
    void missingOrExpiredTicketIsRejected() {
        when(values.getAndDelete(anyString())).thenReturn(null);
        assertThatThrownBy(() -> call(ticketService, "consume", new Class<?>[] {String.class}, "expired"))
                .isInstanceOf(BusinessException.class);
    }

    /**
     * 验证 EVALUATING 表示问答已结束，不能签发新票据重跑并破坏快照唯一键。
     */
    @Test
    void evaluatingInterviewCannotIssueTicket() throws Exception {
        stubOwned("EVALUATING");
        assertThatThrownBy(() -> call(ticketService, "issue", new Class<?>[] {Long.class, Long.class}, 7L, 11L))
                .isInstanceOf(BusinessException.class);
    }

    /**
     * 验证终态面试不能继续签发可用于重连的票据。
     */
    @Test
    void terminalInterviewCannotIssueTicket() throws Exception {
        stubOwned("TERMINATED");
        assertThatThrownBy(() -> call(ticketService, "issue", new Class<?>[] {Long.class, Long.class}, 7L, 11L))
                .isInstanceOf(BusinessException.class);
    }

    /**
     * 设置所有权门面返回指定状态的会话。
     *
     * @param status 会话状态
     * @throws Exception 反射配置失败时抛出
     */
    private void stubOwned(String status) throws Exception {
        Object session = required(SESSION_VO).getConstructor().newInstance();
        call(session, "setStatus", new Class<?>[] {String.class}, status);
        java.lang.reflect.Method getOwned = interviewService.getClass().getMethod("getOwned", Long.class, Long.class);
        when(getOwned.invoke(interviewService, new Object[] {7L, 11L})).thenReturn(session);
    }

    /**
     * 调用生产方法并透传业务异常。
     *
     * @param target 目标对象
     * @param name 方法名
     * @return 返回值
     * @throws Exception 调用失败时抛出
     */
    private Object call(Object target, String name) throws Exception {
        return call(target, name, new Class<?>[0]);
    }

    /**
     * 调用生产方法并透传业务异常。
     *
     * @param target 目标对象
     * @param name 方法名
     * @param parameterTypes 参数类型
     * @param arguments 实参
     * @return 返回值
     * @throws Exception 调用失败时抛出
     */
    private Object call(Object target, String name, Class<?>[] parameterTypes, Object... arguments) throws Exception {
        try {
            return target.getClass().getMethod(name, parameterTypes).invoke(target, arguments);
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
     * 加载必须存在的类型。
     *
     * @param name 完整类名
     * @return 类型
     */
    private Class<?> required(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少待实现的票据类型: " + name, exception);
        }
    }
}
