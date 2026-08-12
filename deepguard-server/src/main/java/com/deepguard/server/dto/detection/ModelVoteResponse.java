package com.deepguard.server.dto.detection;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ModelVoteResponse(
        @JsonProperty("model_id")
        String modelId,

        String label,

        @JsonProperty("real_probability")
        double realProbability,

        @JsonProperty("fake_probability")
        double fakeProbability,

        @JsonProperty("inference_time_ms")
        double inferenceTimeMs
) {
}
