package com.interviewstar.platform.interview.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * WebSocket 客户端消息，保留旧面试字段并增加 interviewId 绑定。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientMsg {
    private String type;
    private String content;
    private String jd;
    private String resume;
    private String filename;
    private String data;
    private Long interviewId;
}
