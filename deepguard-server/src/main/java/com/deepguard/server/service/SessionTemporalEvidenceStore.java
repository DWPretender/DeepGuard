package com.deepguard.server.service;

import com.deepguard.server.dto.inference.TemporalAnalysisResponse;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SessionTemporalEvidenceStore {

    private final ConcurrentHashMap<String, StoredTemporalEvidence> store = new ConcurrentHashMap<>();

    public void save(String sessionId, String fileId, String modelId, TemporalAnalysisResponse analysis) {
        Objects.requireNonNull(sessionId, "sessionId must not be null.");
        Objects.requireNonNull(fileId, "fileId must not be null.");
        Objects.requireNonNull(modelId, "modelId must not be null.");
        Objects.requireNonNull(analysis, "analysis must not be null.");

        store.put(sessionId, new StoredTemporalEvidence(fileId, modelId, analysis));
    }

    public Optional<TemporalAnalysisResponse> find(String sessionId, String fileId, String modelId) {
        StoredTemporalEvidence stored = store.get(sessionId);

        if (stored == null) {
            return Optional.empty();
        }

        if (!Objects.equals(stored.fileId(), fileId)
                || !Objects.equals(stored.modelId(), modelId)) {
            return Optional.empty();
        }

        return Optional.of(stored.analysis());
    }

    public void remove(String sessionId) {
        store.remove(sessionId);
    }

    private record StoredTemporalEvidence(
            String fileId,
            String modelId,
            TemporalAnalysisResponse analysis
    ) {
    }
}