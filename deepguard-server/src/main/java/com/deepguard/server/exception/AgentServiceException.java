package com.deepguard.server.exception;

public class AgentServiceException extends RuntimeException {
    public AgentServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
