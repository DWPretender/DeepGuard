package com.deepguard.server.dto.inference;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TemporalSegmentResponse(
    int index,
    double start,
    double end,
    @JsonProperty("masked_probability") double maskedProbability,
    double impact
) {}
