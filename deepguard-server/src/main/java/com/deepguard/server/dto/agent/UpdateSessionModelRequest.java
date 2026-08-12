package com.deepguard.server.dto.agent;

import com.fasterxml.jackson.annotation.JsonProperty;

public record UpdateSessionModelRequest(
        @JsonProperty("model_id") String modelId
){
}
