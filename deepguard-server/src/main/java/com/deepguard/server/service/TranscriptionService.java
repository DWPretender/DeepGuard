package com.deepguard.server.service;

import com.deepguard.server.client.InferenceUtilityClient;
import com.deepguard.server.dto.inference.TranscriptionResponse;
import com.deepguard.server.session.SessionContext;
import com.deepguard.server.storage.StoredAudioFile;
import com.deepguard.server.storage.StoredAudioMultipartFile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class TranscriptionService {

    private final SessionContextService sessionContextService;
    private final TemporaryAudioStorageService audioStorageService;
    private final InferenceUtilityClient inferenceUtilityClient;

    public TranscriptionService(
            SessionContextService sessionContextService,
            TemporaryAudioStorageService audioStorageService,
            InferenceUtilityClient inferenceUtilityClient
    ) {
        this.sessionContextService = sessionContextService;
        this.audioStorageService = audioStorageService;
        this.inferenceUtilityClient = inferenceUtilityClient;
    }

    public TranscriptionResponse transcribe(String sessionId) {
        SessionContext context = sessionContextService.getRequired(sessionId);
        String fileId = context.latestFileId();

        if (fileId == null || fileId.isBlank()) {
            throw new IllegalStateException("No audio file is currently bound to this session.");
        }

        StoredAudioFile storedAudio = audioStorageService.getRequired(fileId);
        MultipartFile multipartFile = new StoredAudioMultipartFile(storedAudio);

        return inferenceUtilityClient.transcribe(context.device(), multipartFile);
    }
}
