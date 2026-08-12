package com.deepguard.server.dto.inference;

import com.fasterxml.jackson.annotation.JsonProperty;

public record InferenceDetectionResponse(
        @JsonProperty("model_id")
        String modelId,

        @JsonProperty("label")
        String label,

        @JsonProperty("real_probability")
        double realProbability,

        @JsonProperty("fake_probability")
        double fakeProbability,

        @JsonProperty("raw_score")
        double rawScore,

        @JsonProperty("device")
        String device,

        @JsonProperty("inference_time_ms")
        double inferenceTimeMs,

        String filename,

        @JsonProperty("execution_mode")
        String executionMode
) {}
