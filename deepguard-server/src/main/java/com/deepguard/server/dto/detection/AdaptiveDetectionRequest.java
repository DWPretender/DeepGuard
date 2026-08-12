package com.deepguard.server.dto.detection;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record AdaptiveDetectionRequest(
        String mode,

        @JsonProperty("model_ids")
        List<String> modelIds
) {
}
