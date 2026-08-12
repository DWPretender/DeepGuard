package com.deepguard.server.dto.agent;

import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AgentChatResponse(

        @JsonProperty("answer")
        String answer,

        @JsonProperty("detection")
        InferenceDetectionResponse detection,

        @JsonProperty("provider")
        String provider,

        @JsonProperty("model")
        String model
) {
}
