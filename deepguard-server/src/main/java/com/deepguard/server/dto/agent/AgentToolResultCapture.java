package com.deepguard.server.dto.agent;

import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import java.util.concurrent.atomic.AtomicReference;

public final class AgentToolResultCapture {
    private final AtomicReference<InferenceDetectionResponse> detection = new AtomicReference<>();

    public void setDetection(InferenceDetectionResponse detection){
        this.detection.set(detection);
    }

    public InferenceDetectionResponse getDetection(){
        return detection.get();
    }

    public boolean hasDetection(){
        return detection.get() != null;
    }
}
