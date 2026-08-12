package com.deepguard.server.service;

import com.deepguard.server.dto.detection.AdaptiveDetectionResponse;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SessionDetectionDecisionStore {

    private final ConcurrentHashMap<String, StoredDetectionDecision> store = new ConcurrentHashMap<>();

    public void save(
            String sessionId,
            String fileId,
            String primaryModelId,
            AdaptiveDetectionResponse decision
    ) {
        Objects.requireNonNull(sessionId, "sessionId must not be null.");
        Objects.requireNonNull(fileId, "fileId must not be null.");
        Objects.requireNonNull(primaryModelId, "primaryModelId must not be null.");
        Objects.requireNonNull(decision, "decision must not be null.");

        store.put(
                sessionId,
                new StoredDetectionDecision(
                        fileId,
                        primaryModelId,
                        decision
                )
        );
    }

    public Optional<AdaptiveDetectionResponse> find(
            String sessionId,
            String fileId,
            String primaryModelId
    ) {
        StoredDetectionDecision stored = store.get(sessionId);

        if (stored == null) {
            return Optional.empty();
        }

        if (!Objects.equals(stored.fileId(), fileId)
                || !Objects.equals(stored.primaryModelId(), primaryModelId)) {
            return Optional.empty();
        }

        return Optional.of(stored.decision());
    }

    public void remove(String sessionId) {
        if (sessionId != null) {
            store.remove(sessionId);
        }
    }

    private record StoredDetectionDecision(
            String fileId,
            String primaryModelId,
            AdaptiveDetectionResponse decision
    ) {
    }
}
