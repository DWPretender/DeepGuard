package com.deepguard.server.client;

import com.deepguard.server.dto.inference.InferenceDeviceResponse;
import com.deepguard.server.dto.inference.TranscriptionResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Service
public class InferenceUtilityClient {

    private static final Logger log = LoggerFactory.getLogger(InferenceUtilityClient.class);

    private final RestClient restClient;

    public InferenceUtilityClient(@Qualifier("inferenceRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public List<InferenceDeviceResponse> getDevices() {
        List<InferenceDeviceResponse> devices = restClient
                .get()
                .uri("/api/devices")
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(new ParameterizedTypeReference<List<InferenceDeviceResponse>>() {});

        return devices == null ? List.of() : devices;
    }

    public TranscriptionResponse transcribe(String device, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded audio file must not be empty.");
        }

        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank()) {
            filename = "uploaded_audio.wav";
        }

        Resource resource = file.getResource();

        HttpHeaders fileHeaders = new HttpHeaders();
        MediaType contentType = MediaType.APPLICATION_OCTET_STREAM;
        if (file.getContentType() != null && !file.getContentType().isBlank()) {
            try {
                contentType = MediaType.parseMediaType(file.getContentType());
            } catch (IllegalArgumentException ignored) {
            }
        }
        fileHeaders.setContentType(contentType);
        fileHeaders.setContentDispositionFormData("file", filename);

        MultiValueMap<String, Object> requestBody = new LinkedMultiValueMap<>();
        requestBody.add("device", device == null || device.isBlank() ? "cuda:0" : device);
        requestBody.add("file", new HttpEntity<>(resource, fileHeaders));

        log.info("Forwarding transcription request: device={}, filename={}", device, filename);

        TranscriptionResponse response = restClient
                .post()
                .uri("/api/transcribe")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .accept(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(TranscriptionResponse.class);

        if (response == null) {
            throw new IllegalStateException("FastAPI returned an empty transcription response.");
        }

        return response;
    }
}
