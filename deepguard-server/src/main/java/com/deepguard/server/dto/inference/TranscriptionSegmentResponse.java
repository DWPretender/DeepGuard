package com.deepguard.server.dto.inference;

public record TranscriptionSegmentResponse(
        int index,
        double start,
        double end,
        String text
) {
}
