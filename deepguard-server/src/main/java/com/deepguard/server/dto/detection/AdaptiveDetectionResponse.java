package com.deepguard.server.dto.detection;

import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record AdaptiveDetectionResponse(
        String mode,

        @JsonProperty("decision_mode")
        String decisionMode,

        String label,

        @JsonProperty("ensemble_triggered")
        boolean ensembleTriggered,

        boolean ambiguous,

        @JsonProperty("primary_margin")
        double primaryMargin,

        @JsonProperty("real_votes")
        int realVotes,

        @JsonProperty("fake_votes")
        int fakeVotes,

        @JsonProperty("total_votes")
        int totalVotes,

        @JsonProperty("primary_detection")
        InferenceDetectionResponse primaryDetection,

        List<ModelVoteResponse> votes
) {
}
