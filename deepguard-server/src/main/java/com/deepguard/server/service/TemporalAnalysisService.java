package com.deepguard.server.service;

import com.deepguard.server.client.InferenceClient;
import com.deepguard.server.dto.inference.TemporalAnalysisResponse;
import com.deepguard.server.session.SessionContext;
import com.deepguard.server.storage.StoredAudioFile;
import com.deepguard.server.storage.StoredAudioMultipartFile;
import com.deepguard.server.service.SessionTemporalEvidenceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class TemporalAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(TemporalAnalysisService.class);
    private static final double DEFAULT_WINDOW_SECONDS = 1.0;

    private final SessionContextService sessionContextService;
    private final TemporaryAudioStorageService audioStorageService;
    private final InferenceClient inferenceClient;
    private final SessionTemporalEvidenceStore temporalEvidenceStore;

    public TemporalAnalysisService(
            SessionContextService sessionContextService,
            TemporaryAudioStorageService audioStorageService,
            InferenceClient inferenceClient,
            SessionTemporalEvidenceStore temporalEvidenceStore
    ) {
        this.sessionContextService = sessionContextService;
        this.audioStorageService = audioStorageService;
        this.inferenceClient = inferenceClient;
        this.temporalEvidenceStore = temporalEvidenceStore;
    }

    public TemporalAnalysisResponse analyze(String sessionId) {
        return analyze(sessionId, DEFAULT_WINDOW_SECONDS);
    }

    public TemporalAnalysisResponse analyze(String sessionId, double windowSeconds) {
        SessionContext context = sessionContextService.getRequired(sessionId);

        String fileId = context.latestFileId();

        if (fileId == null || fileId.isBlank()) {
            throw new IllegalStateException("No audio file is currently bound to this session.");
        }

        StoredAudioFile storedFile = audioStorageService.getRequired(fileId);
        MultipartFile multipartFile = new StoredAudioMultipartFile(storedFile);

        log.info(
                "Starting temporal analysis: sessionId={}, fileId={}, modelId={}, device={}, windowSeconds={}",
                sessionId,
                fileId,
                context.modelId(),
                context.device(),
                windowSeconds
        );

        TemporalAnalysisResponse response = inferenceClient.temporalAnalysis(
                context.modelId(),
                context.device(),
                multipartFile,
                windowSeconds
        );

        temporalEvidenceStore.save(sessionId, fileId, context.modelId(), response);

        log.info(
                "Temporal analysis finished: sessionId={}, modelId={}, label={}, segments={}",
                sessionId,
                response.modelId(),
                response.label(),
                response.segments().size()
        );

        return response;
    }
}