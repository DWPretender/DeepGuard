package com.deepguard.server.session;

import java.time.Instant;

public record SessionContext(
        String sessionId,
        String latestFileId,
        String modelId,
        String device,
        Instant createdAt,
        Instant updatedAt
) {
    public SessionContext withLatestFileId(String fileId) {
        return new SessionContext(sessionId, fileId, modelId, device, createdAt, Instant.now());
    }

    public SessionContext withModelId(String nextModelId) {
        return new SessionContext(sessionId, latestFileId, nextModelId, device, createdAt, Instant.now());
    }

    public SessionContext withDevice(String nextDevice) {
        return new SessionContext(sessionId, latestFileId, modelId, nextDevice, createdAt, Instant.now());
    }
}
