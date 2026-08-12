package com.deepguard.server.dto.agent;

import java.time.OffsetDateTime;

public record AgentErrorResponse(
        OffsetDateTime timestamp,
        int status,
        String error,
        String message,
        String path
){
}
