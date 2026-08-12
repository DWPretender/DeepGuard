package com.deepguard.server.exception;

import com.deepguard.server.dto.agent.AgentErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.OffsetDateTime;

@RestControllerAdvice(
        basePackages = "com.deepguard.server.controller"
)
public class AgentExceptionHandler {

    /**
     * 客户端参数错误。
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<AgentErrorResponse>
    handleIllegalArgument(IllegalArgumentException error, HttpServletRequest request)
    {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        AgentErrorResponse response = new AgentErrorResponse(
                OffsetDateTime.now(),
                status.value(),status.getReasonPhrase(),
                error.getMessage(),
                request.getRequestURI()
                );

        return ResponseEntity.status(status).body(response);
    }

    /**
     * Ollama 不可用、模型不存在或模型调用失败。
     */
    @ExceptionHandler(AgentServiceException.class)
    public ResponseEntity<AgentErrorResponse>
    handleAgentServiceException(AgentServiceException error, HttpServletRequest request)
    {
        HttpStatus status = HttpStatus.BAD_GATEWAY;

        AgentErrorResponse response = new AgentErrorResponse(
                OffsetDateTime.now(),
                status.value(),
                status.getReasonPhrase(),
                error.getMessage(),
                request.getRequestURI()
                );

        return ResponseEntity.status(status).body(response);
    }
}
