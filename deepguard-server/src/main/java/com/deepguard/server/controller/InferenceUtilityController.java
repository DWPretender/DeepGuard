package com.deepguard.server.controller;

import com.deepguard.server.client.InferenceUtilityClient;
import com.deepguard.server.dto.inference.InferenceDeviceResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/inference")
public class InferenceUtilityController {

    private final InferenceUtilityClient inferenceUtilityClient;

    public InferenceUtilityController(InferenceUtilityClient inferenceUtilityClient) {
        this.inferenceUtilityClient = inferenceUtilityClient;
    }

    @GetMapping("/devices")
    public List<InferenceDeviceResponse> getDevices() {
        return inferenceUtilityClient.getDevices();
    }
}
