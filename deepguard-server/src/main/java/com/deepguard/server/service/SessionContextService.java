package com.deepguard.server.service;

import com.deepguard.server.session.SessionContext;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SessionContextService {

    private static final String DEFAULT_MODEL_ID = "xlsr-mamba";
    private static final String DEFAULT_DEVICE = "cuda:0";

    private final Map<String, SessionContext> sessions = new ConcurrentHashMap<>();

    public SessionContext createSession() {
        String sessionId = UUID.randomUUID().toString();
        Instant now = Instant.now();

        SessionContext context = new SessionContext(
                sessionId,
                null,
                DEFAULT_MODEL_ID,
                DEFAULT_DEVICE,
                now,
                now
        );

        sessions.put(sessionId, context);
        return context;
    }

    public SessionContext getRequired(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("session_id must not be blank.");
        }

        SessionContext context = sessions.get(sessionId.trim());
        if (context == null) {
            throw new IllegalArgumentException("Unknown session_id: " + sessionId);
        }

        return context;
    }

    public SessionContext bindLatestFile(String sessionId, String fileId) {
        if (fileId == null || fileId.isBlank()) {
            throw new IllegalArgumentException("file_id must not be blank.");
        }

        return update(sessionId, context -> context.withLatestFileId(fileId.trim()));
    }

    public SessionContext updateModel(String sessionId, String modelId) {
        if (modelId == null || modelId.isBlank()) {
            throw new IllegalArgumentException("model_id must not be blank.");
        }

        String normalized = modelId.trim();
        if (normalized.length() > 100 || !normalized.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("model_id contains unsupported characters.");
        }

        return update(sessionId, context -> context.withModelId(normalized));
    }

    public SessionContext updateDevice(String sessionId, String device) {
        String normalized = normalizeDevice(device);
        return update(sessionId, context -> context.withDevice(normalized));
    }

    public void deleteSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        sessions.remove(sessionId.trim());
    }

    private SessionContext update(String sessionId, java.util.function.UnaryOperator<SessionContext> updater) {
        String normalizedSessionId = getRequired(sessionId).sessionId();

        return sessions.compute(normalizedSessionId, (key, current) -> {
            if (current == null) {
                throw new IllegalArgumentException("Unknown session_id: " + sessionId);
            }
            return updater.apply(current);
        });
    }

    private String normalizeDevice(String device) {
        if (device == null || device.isBlank()) {
            return DEFAULT_DEVICE;
        }

        String normalized = device.trim().toLowerCase(Locale.ROOT);
        if ("cpu".equals(normalized) || normalized.matches("cuda:\\d+")) {
            return normalized;
        }

        throw new IllegalArgumentException("device must be cpu or cuda:<index>.");
    }
}
