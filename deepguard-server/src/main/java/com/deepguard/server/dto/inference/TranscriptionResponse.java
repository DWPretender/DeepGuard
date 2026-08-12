package com.deepguard.server.dto.inference;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record TranscriptionResponse(
        String text,
        String language,
        @JsonProperty("language_probability") double languageProbability,
        double duration,
        String device,
        String model,
        @JsonProperty("transcription_time_ms") double transcriptionTimeMs,
        List<TranscriptionSegmentResponse> segments
) {
}
