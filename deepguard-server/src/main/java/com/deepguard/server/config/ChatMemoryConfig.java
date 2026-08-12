package com.deepguard.server.config;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatMemoryConfig {

    /**
     * 保留最近 20 条消息，通常约等于最近 10 轮 User / Assistant 对话。
     *
     * 当前使用内存实现，与现有 SessionContext 的开发阶段策略一致。
     * Spring Boot 重启后记忆会清空。
     */
    @Bean
    public ChatMemory chatMemory() {
        return MessageWindowChatMemory.builder()
                .maxMessages(20)
                .build();
    }
}
