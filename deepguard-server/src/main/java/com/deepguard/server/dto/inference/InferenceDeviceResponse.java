package com.deepguard.server.dto.inference;

import com.fasterxml.jackson.annotation.JsonProperty;

public record InferenceDeviceResponse(
        String id,
        String type,
        String name,
        @JsonProperty("memory_gb") Double memoryGb
) {
}
