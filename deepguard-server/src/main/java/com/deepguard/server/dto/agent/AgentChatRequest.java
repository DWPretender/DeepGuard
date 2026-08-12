package com.deepguard.server.dto.agent;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Agent 聊天请求。
 *
 * message 会发送给大语言模型。
 *
 * fileId、modelId 和 device 是 Spring Boot 后端提供给
 * ToolContext 的可信业务参数，不要求模型复制这些字符串。
 */
public record AgentChatRequest(
        @JsonProperty("session_id")
        String sessionId,

        @JsonProperty("message")
        String message
) {
}