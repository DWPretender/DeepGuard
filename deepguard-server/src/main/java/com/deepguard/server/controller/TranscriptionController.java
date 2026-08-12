package com.deepguard.server.controller;

import com.deepguard.server.dto.inference.TranscriptionResponse;
import com.deepguard.server.service.TranscriptionService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agent/sessions")
public class TranscriptionController {

    private final TranscriptionService transcriptionService;

    public TranscriptionController(TranscriptionService transcriptionService) {
        this.transcriptionService = transcriptionService;
    }

    @PostMapping(value = "/{sessionId}/transcription", produces = "application/json;charset=UTF-8")
    public TranscriptionResponse transcribe(@PathVariable String sessionId) {
        return transcriptionService.transcribe(sessionId);
    }
}
