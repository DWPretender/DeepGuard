package com.deepguard.server.dto.inference;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record InferenceModelResponse(
        @JsonProperty("model_id")
        String modelId,

        @JsonProperty("display_name")
        String displayName,

        boolean loaded,

        @JsonProperty("loaded_device")
        List<String> loadedDevices,

        @JsonProperty("sample_rate")
        int sampleRate,

        @JsonProperty("output_type")
        String outputType
) {}
