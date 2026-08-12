package com.deepguard.server.dto.inference;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record TemporalAnalysisResponse(
        @JsonProperty("model_id") String modelId,
        String label,
        @JsonProperty("target_class") String targetClass,
        @JsonProperty("baseline_probability") double baselineProbability,
        @JsonProperty("original_duration") double originalDuration,
        @JsonProperty("analysis_duration") double analysisDuration,
        @JsonProperty("model_input_duration") double modelInputDuration,
        @JsonProperty("window_seconds") double windowSeconds,
        boolean truncated,
        boolean padded,
        List<TemporalSegmentResponse> segments,
        @JsonProperty("total_analysis_time_ms") double totalAnalysisTimeMs
) {
}