package com.deepguard.server.dto.inference;

public record InferenceHealthResponse(
        String status,
        String service,
        String device
){}