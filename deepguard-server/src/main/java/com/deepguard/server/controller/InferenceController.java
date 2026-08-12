package com.deepguard.server.controller;

import com.deepguard.server.client.InferenceClient;
import com.deepguard.server.dto.inference.InferenceHealthResponse;
import com.deepguard.server.dto.inference.InferenceModelResponse;
import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@RestController
@RequestMapping("/api/inference")
public class InferenceController {
    private final InferenceClient inferenceClient;
    public InferenceController(InferenceClient inferenceClient) {
        this.inferenceClient = inferenceClient;
    }

    @GetMapping("/health")
    public InferenceHealthResponse getInferenceHealth() {
        return inferenceClient.getHealth();
    }

    @GetMapping("/models")
    public List<InferenceModelResponse> getInferenceModels() {
        return inferenceClient.getModels();
    }

    @PostMapping(value = "/detect", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public InferenceDetectionResponse detect(@RequestParam("model_id")String modelId,
                                             @RequestParam(value="device", required = false)String device,
                                             @RequestPart("file")MultipartFile file) {
        if(modelId == null || modelId.isBlank()){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "model_id must not be empty");
        }

        if(file.isEmpty()){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded audio file must not be empty");
        }

        return inferenceClient.detect(modelId, device, file);
    }
}
