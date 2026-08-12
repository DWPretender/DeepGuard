package com.deepguard.server.dto.agent;

import com.deepguard.server.session.SessionContext;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

public record AgentSessionResponse(

        @JsonProperty("session_id")
        String sessionId,

        @JsonProperty("latest_file_id")
        String latestFileId,

        @JsonProperty("model_id")
        String modelId,

        @JsonProperty("device")
        String device,

        @JsonProperty("created_at")
        Instant createdAt,

        @JsonProperty("updated_at")
        Instant updatedAt
) {

    public static AgentSessionResponse from(
            SessionContext context
    ) {
        return new AgentSessionResponse(
                context.sessionId(),
                context.latestFileId(),
                context.modelId(),
                context.device(),
                context.createdAt(),
                context.updatedAt()
        );
    }
}