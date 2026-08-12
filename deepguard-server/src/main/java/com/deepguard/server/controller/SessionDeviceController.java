package com.deepguard.server.controller;

import com.deepguard.server.dto.agent.AgentSessionResponse;
import com.deepguard.server.dto.agent.UpdateSessionDeviceRequest;
import com.deepguard.server.service.SessionContextService;
import com.deepguard.server.session.SessionContext;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agent/sessions")
public class SessionDeviceController {

    private final SessionContextService sessionContextService;

    public SessionDeviceController(SessionContextService sessionContextService) {
        this.sessionContextService = sessionContextService;
    }

    @PutMapping(
            value = "/{sessionId}/device",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = "application/json;charset=UTF-8"
    )
    public AgentSessionResponse updateDevice(
            @PathVariable String sessionId,
            @RequestBody UpdateSessionDeviceRequest request
    ) {
        if (request == null || request.device() == null || request.device().isBlank()) {
            throw new IllegalArgumentException("device must not be blank.");
        }

        SessionContext context = sessionContextService.updateDevice(sessionId, request.device());
        return AgentSessionResponse.from(context);
    }
}
