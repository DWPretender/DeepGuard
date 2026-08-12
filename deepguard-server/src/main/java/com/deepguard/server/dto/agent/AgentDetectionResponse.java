package com.deepguard.server.dto.agent;

import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.fasterxml.jackson.annotation.JsonProperty;

public record AgentDetectionResponse(
        @JsonProperty("detection")
        InferenceDetectionResponse detection,

        @JsonProperty("explanation")
        String explanation,

        @JsonProperty("provider")
        String provider,

        @JsonProperty("llm_model")
        String llmModel

){}
