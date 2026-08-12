package com.deepguard.server.controller;

import com.deepguard.server.dto.agent.AgentChatRequest;
import com.deepguard.server.dto.agent.AgentChatResponse;
import com.deepguard.server.dto.agent.AgentDetectionResponse;
import com.deepguard.server.dto.agent.AgentSessionResponse;
import com.deepguard.server.dto.agent.AudioUploadResponse;
import com.deepguard.server.dto.agent.UpdateSessionModelRequest;
import com.deepguard.server.dto.detection.AdaptiveDetectionRequest;
import com.deepguard.server.dto.detection.AdaptiveDetectionResponse;
import com.deepguard.server.dto.inference.TemporalAnalysisResponse;
import com.deepguard.server.service.AdaptiveDetectionService;
import com.deepguard.server.service.DeepGuardAgentService;
import com.deepguard.server.service.DeepGuardOrchestrationService;
import com.deepguard.server.service.SessionContextService;
import com.deepguard.server.service.SessionDetectionDecisionStore;
import com.deepguard.server.service.TemporaryAudioStorageService;
import com.deepguard.server.service.TemporalAnalysisService;
import com.deepguard.server.session.SessionContext;
import com.deepguard.server.storage.StoredAudioFile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private static final String JSON_UTF8 = "application/json;charset=UTF-8";

    private final DeepGuardAgentService agentService;
    private final DeepGuardOrchestrationService orchestrationService;
    private final TemporaryAudioStorageService audioStorageService;
    private final SessionContextService sessionContextService;
    private final TemporalAnalysisService temporalAnalysisService;
    private final AdaptiveDetectionService adaptiveDetectionService;
    private final SessionDetectionDecisionStore detectionDecisionStore;

    public AgentController(
            DeepGuardAgentService agentService,
            DeepGuardOrchestrationService orchestrationService,
            TemporaryAudioStorageService audioStorageService,
            SessionContextService sessionContextService,
            TemporalAnalysisService temporalAnalysisService,
            AdaptiveDetectionService adaptiveDetectionService,
            SessionDetectionDecisionStore detectionDecisionStore
    ) {
        this.agentService = agentService;
        this.orchestrationService = orchestrationService;
        this.audioStorageService = audioStorageService;
        this.sessionContextService = sessionContextService;
        this.temporalAnalysisService = temporalAnalysisService;
        this.adaptiveDetectionService = adaptiveDetectionService;
        this.detectionDecisionStore = detectionDecisionStore;
    }

    @PostMapping(value = "/sessions", produces = JSON_UTF8)
    @ResponseStatus(HttpStatus.CREATED)
    public AgentSessionResponse createSession() {
        SessionContext context = sessionContextService.createSession();
        return AgentSessionResponse.from(context);
    }

    @GetMapping(value = "/sessions/{sessionId}", produces = JSON_UTF8)
    public AgentSessionResponse getSession(@PathVariable String sessionId) {
        SessionContext context = sessionContextService.getRequired(sessionId);
        return AgentSessionResponse.from(context);
    }

    @PostMapping(
            value = "/chat",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = JSON_UTF8
    )
    public AgentChatResponse chat(@RequestBody AgentChatRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request body is required.");
        }

        SessionContext context = sessionContextService.getRequired(request.sessionId());

        return agentService.chat(
                request.message(),
                context.sessionId(),
                context.latestFileId(),
                context.modelId(),
                context.device()
        );
    }

    @PostMapping(
            value = "/detect-and-explain",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = JSON_UTF8
    )
    public AgentDetectionResponse detectAndExplain(
            @RequestParam("model_id") String modelId,
            @RequestParam(value = "device", required = false) String device,
            @RequestPart("file") MultipartFile file
    ) {
        return orchestrationService.detectAndExplain(modelId, device, file);
    }

    @PostMapping(
            value = "/audio-files",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = JSON_UTF8
    )
    @ResponseStatus(HttpStatus.CREATED)
    public AudioUploadResponse uploadAudio(
            @RequestParam("session_id") String sessionId,
            @RequestPart("file") MultipartFile file
    ) {
        sessionContextService.getRequired(sessionId);

        StoredAudioFile storedFile = audioStorageService.store(file);
        sessionContextService.bindLatestFile(sessionId, storedFile.fileId());

        return AudioUploadResponse.from(storedFile);
    }

    /**
     * 主检测入口。
     * 支持 single / auto / ensemble 三种策略。
     */
    @PostMapping(
            value = "/sessions/{sessionId}/detection",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = JSON_UTF8
    )
    public AdaptiveDetectionResponse detect(
            @PathVariable String sessionId,
            @RequestBody(required = false) AdaptiveDetectionRequest request
    ) {
        return adaptiveDetectionService.detect(sessionId, request);
    }

    @PostMapping(
            value = "/sessions/{sessionId}/analysis/temporal",
            produces = JSON_UTF8
    )
    public TemporalAnalysisResponse analyzeTemporal(
            @PathVariable String sessionId,
            @RequestParam(value = "window_seconds", required = false, defaultValue = "1.0") double windowSeconds
    ) {
        return temporalAnalysisService.analyze(sessionId, windowSeconds);
    }

    @GetMapping(value = "/audio-files/{fileId}", produces = JSON_UTF8)
    public AudioUploadResponse getAudioMetadata(@PathVariable String fileId) {
        StoredAudioFile storedFile = audioStorageService.getRequired(fileId);
        return AudioUploadResponse.from(storedFile);
    }

    @DeleteMapping(value = "/audio-files/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAudio(@PathVariable String fileId) {
        audioStorageService.delete(fileId);
    }

    @DeleteMapping(value = "/sessions/{sessionId}/chat-memory")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearChatMemory(@PathVariable String sessionId) {
        sessionContextService.getRequired(sessionId);
        agentService.clearChatMemory(sessionId);
    }

    @DeleteMapping(value = "/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSession(@PathVariable String sessionId) {
        detectionDecisionStore.remove(sessionId);
        agentService.clearChatMemory(sessionId);
        sessionContextService.deleteSession(sessionId);
    }

    @PutMapping(
            value = "/sessions/{sessionId}/model",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = JSON_UTF8
    )
    public AgentSessionResponse updateSessionModel(
            @PathVariable String sessionId,
            @RequestBody UpdateSessionModelRequest request
    ) {
        if (request == null || request.modelId() == null || request.modelId().isBlank()) {
            throw new IllegalArgumentException("model_id must not be blank.");
        }

        SessionContext context = sessionContextService.updateModel(sessionId, request.modelId());
        return AgentSessionResponse.from(context);
    }
}
