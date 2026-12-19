package com.interviewstar.interview.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.model.InterviewSessionVO;
import com.interviewstar.interview.service.InterviewService;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * WebSocket 一次性票据测试，验证 60 秒哈希存储、原子消费和终态拒绝。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class WebSocketTicketServiceTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private InterviewService interviewService;
    private WebSocketTicketService ticketService;

    /**
     * 创建使用可控 Redis 和所有权门面的票据服务。
     */
    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        interviewService = mock(InterviewService.class);
        ticketService = new WebSocketTicketService(interviewService, redis);
    }

    /**
     * 验证签发票据时校验所有权，Redis 只存哈希键和用户/面试绑定，TTL 为 60 秒。
     */
    @Test
    void issueStoresHashedBindingForSixtySeconds() {
        stubOwned("INIT");

        String ticket = ticketService.issue(7L, 11L);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), eq("7:11"), eq(Duration.ofSeconds(60)));
        assertThat(ticket).isNotBlank();
        assertThat(key.getValue()).startsWith("interview:ws-ticket:").doesNotContain(ticket);
    }

    /**
     * 验证 GETDEL 原子消费返回绑定，第二次使用同一票据必须失败。
     */
    @Test
    void consumeIsAtomicAndOneTime() {
        when(values.getAndDelete(anyString())).thenReturn("7:11", (String) null);

        WebSocketTicketService.TicketBinding binding = ticketService.consume("ticket");

        assertThat(binding.userId()).isEqualTo(7L);
        assertThat(binding.interviewId()).isEqualTo(11L);
        assertThatThrownBy(() -> ticketService.consume("ticket"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("无效或已过期");
    }

    /**
     * 验证缺失、评估中和终态面试都不能签发新票据。
     */
    @Test
    void invalidOrTerminalInterviewCannotIssueTicket() {
        stubOwned("EVALUATING");
        assertThatThrownBy(() -> ticketService.issue(7L, 11L)).isInstanceOf(BusinessException.class);

        stubOwned("TERMINATED");
        assertThatThrownBy(() -> ticketService.issue(7L, 11L)).isInstanceOf(BusinessException.class);

        when(values.getAndDelete(anyString())).thenReturn(null);
        assertThatThrownBy(() -> ticketService.consume("expired")).isInstanceOf(BusinessException.class);
    }

    /**
     * 设置所有权门面返回指定状态的会话。
     *
     * @param status 会话状态
     */
    private void stubOwned(String status) {
        InterviewSessionVO session = new InterviewSessionVO();
        session.setStatus(status);
        when(interviewService.getOwned(7L, 11L)).thenReturn(session);
    }
}
