package com.deepguard.server.client;

import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.deepguard.server.dto.inference.InferenceHealthResponse;
import com.deepguard.server.dto.inference.InferenceModelResponse;
import com.deepguard.server.dto.inference.TemporalAnalysisResponse;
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
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Locale;

@Service
public class InferenceClient {

    private static final Logger log = LoggerFactory.getLogger(InferenceClient.class);

    private final RestClient restClient;

    public InferenceClient(@Qualifier("inferenceRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * 获取 FastAPI 服务健康状态。
     */
    public InferenceHealthResponse getHealth() {
        try {
            InferenceHealthResponse response = restClient.get()
                    .uri("/health")
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(InferenceHealthResponse.class);

            if (response == null) {
                throw new IllegalStateException("FastAPI returned an empty health response.");
            }

            return response;

        } catch (RestClientResponseException error) {
            throw createFastApiException("health", error);
        } catch (ResourceAccessException error) {
            log.error("Unable to connect to FastAPI health endpoint.", error);
            throw new IllegalStateException("Unable to connect to FastAPI.", error);
        } catch (RestClientException error) {
            log.error("FastAPI health request failed.", error);
            throw new IllegalStateException("FastAPI health request failed.", error);
        }
    }

    /**
     * 获取 FastAPI 支持的模型列表。
     */
    public List<InferenceModelResponse> getModels() {
        try {
            List<InferenceModelResponse> models = restClient.get()
                    .uri("/api/models")
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<InferenceModelResponse>>() {});

            return models == null ? List.of() : models;

        } catch (RestClientResponseException error) {
            throw createFastApiException("model list", error);
        } catch (ResourceAccessException error) {
            log.error("Unable to connect to FastAPI model endpoint.", error);
            throw new IllegalStateException("Unable to connect to FastAPI.", error);
        } catch (RestClientException error) {
            log.error("FastAPI model list request failed.", error);
            throw new IllegalStateException("FastAPI model list request failed.", error);
        }
    }

    /**
     * 将 Spring Boot 收到的音频转发给 FastAPI。
     *
     * multipart 的 boundary、Content-Length 和各 part
     * 均由 Spring 的 FormHttpMessageConverter 自动生成。
     */
    public InferenceDetectionResponse detect(String modelId, String device, MultipartFile file) {
        validateDetectionRequest(modelId, file);

        String resolvedDevice = resolveDevice(device);
        String filename = resolveFilename(file);
        MediaType contentType = resolveContentType(file);

        try {
            /*
             * 不再调用 file.getBytes()。
             *
             * MultipartFile.getResource() 会提供：
             * - 文件输入流
             * - 文件长度
             * - 文件名
             *
             * Spring 可以直接将 Resource 写入文件 part。
             */
            Resource fileResource = file.getResource();

            HttpHeaders fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(contentType);
            fileHeaders.setContentDispositionFormData("file", filename);

            HttpEntity<Resource> filePart = new HttpEntity<>(fileResource, fileHeaders);

            MultiValueMap<String, Object> requestBody = new LinkedMultiValueMap<>();
            requestBody.add("model_id", modelId);
            requestBody.add("device", resolvedDevice);
            requestBody.add("file", filePart);

            log.info("Forwarding inference request with Apache HttpClient: "
                            + "modelId={}, device={}, filename={}, "
                            + "fileSize={}, contentType={}, parts={}",
                    modelId, resolvedDevice, filename, file.getSize(), contentType, requestBody.keySet());

            InferenceDetectionResponse response = restClient.post()
                    .uri("/api/detect")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(InferenceDetectionResponse.class);

            if (response == null) {
                throw new IllegalStateException("FastAPI returned an empty detection response.");
            }

            log.info("Inference completed: modelId={}, label={}, filename={}, device={}, inferenceTimeMs={}",
                    response.modelId(), response.label(), response.filename(),
                    response.device(), response.inferenceTimeMs());

            return response;

        } catch (RestClientResponseException error) {
            throw createFastApiException("detection", error);
        } catch (ResourceAccessException error) {
            log.error("Unable to connect to FastAPI detection endpoint.", error);
            throw new IllegalStateException("Unable to connect to FastAPI at the configured inference base URL.", error);
        } catch (RestClientException error) {
            log.error("FastAPI detection request failed.", error);
            throw new IllegalStateException("FastAPI detection request failed.", error);
        }
    }

    /**
     *
     * 新增波形图mask分析功能
     *
     */
    public TemporalAnalysisResponse temporalAnalysis(String modelId,
                                                     String device,
                                                     MultipartFile file,
                                                     double windowSeconds)
    {
        validateDetectionRequest(modelId, file);

        if (!Double.isFinite(windowSeconds) || windowSeconds <= 0.0) {
            throw new IllegalArgumentException("window_seconds must be greater than 0.");
        }

        String resolvedDevice = resolveDevice(device);
        String filename = resolveFilename(file);
        MediaType contentType = resolveContentType(file);

        try {
            Resource fileResource = file.getResource();

            HttpHeaders fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(contentType);
            fileHeaders.setContentDispositionFormData("file", filename);

            HttpEntity<Resource> filePart = new HttpEntity<>(fileResource, fileHeaders);

            MultiValueMap<String, Object> requestBody = new LinkedMultiValueMap<>();
            requestBody.add("model_id", modelId);
            requestBody.add("device", resolvedDevice);
            requestBody.add("window_seconds", Double.toString(windowSeconds));
            requestBody.add("file", filePart);

            log.info(
                    "Forwarding temporal analysis request: modelId={}, device={}, " +
                            "filename={}, fileSize={}, windowSeconds={}",
                    modelId,
                    resolvedDevice,
                    filename,
                    file.getSize(),
                    windowSeconds
            );

            TemporalAnalysisResponse response = restClient
                    .post()
                    .uri("/api/explain/temporal")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(TemporalAnalysisResponse.class);

            if (response == null) {
                throw new IllegalStateException("FastAPI returned an empty temporal analysis response.");
            }

            log.info(
                    "Temporal analysis completed: modelId={}, label={}, segments={}, " +
                            "originalDuration={}, analysisDuration={}, totalAnalysisTimeMs={}",
                    response.modelId(),
                    response.label(),
                    response.segments().size(),
                    response.originalDuration(),
                    response.analysisDuration(),
                    response.totalAnalysisTimeMs()
            );

            return response;

        } catch (RestClientResponseException error) {
            throw createFastApiException("temporal analysis", error);

        } catch (ResourceAccessException error) {
            log.error("Unable to connect to FastAPI temporal analysis endpoint.", error);
            throw new IllegalStateException("Unable to connect to FastAPI at the configured inference base URL.", error);

        } catch (RestClientException error) {
            log.error("FastAPI temporal analysis request failed.", error);
            throw new IllegalStateException("FastAPI temporal analysis request failed.", error);
        }
    }


    private void validateDetectionRequest(String modelId, MultipartFile file) {
        if (modelId == null || modelId.isBlank()) {
            throw new IllegalArgumentException("model_id must not be blank.");
        }
        if (file == null) {
            throw new IllegalArgumentException("Uploaded audio file is required.");
        }
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded audio file must not be empty.");
        }
    }

    private String resolveDevice(String device) {
        if (device == null || device.isBlank()) {
            return "cuda:0";
        }
        return device;
    }

    private String resolveFilename(MultipartFile file) {
        String filename = file.getOriginalFilename();

        if (filename == null || filename.isBlank()) {
            return "uploaded_audio.wav";
        }

        /*
         * 清除客户端可能携带的完整目录路径。
         */
        filename = filename.replace("\\", "/");
        int separatorIndex = filename.lastIndexOf('/');

        if (separatorIndex >= 0) {
            filename = filename.substring(separatorIndex + 1);
        }

        if (filename.isBlank()) {
            return "uploaded_audio.wav";
        }

        return filename;
    }

    private MediaType resolveContentType(MultipartFile file) {
        String contentType = file.getContentType();

        if (contentType != null && !contentType.isBlank()) {
            try {
                return MediaType.parseMediaType(contentType);
            } catch (IllegalArgumentException error) {
                log.warn("Invalid uploaded content type '{}'.", contentType);
            }
        }

        String filename = file.getOriginalFilename();

        if (filename != null) {
            String lowercaseFilename = filename.toLowerCase(Locale.ROOT);

            if (lowercaseFilename.endsWith(".wav")) {
                return MediaType.parseMediaType("audio/wav");
            }
            if (lowercaseFilename.endsWith(".mp3")) {
                return MediaType.parseMediaType("audio/mpeg");
            }
            if (lowercaseFilename.endsWith(".flac")) {
                return MediaType.parseMediaType("audio/flac");
            }
        }

        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private IllegalStateException createFastApiException(String operation, RestClientResponseException error) {
        String responseBody = error.getResponseBodyAsString();

        log.error("FastAPI {} request failed: status={}, response={}",
                operation, error.getStatusCode(), responseBody, error);

        return new IllegalStateException("FastAPI " + operation + " request failed with status "
                + error.getStatusCode() + ": " + responseBody, error);
    }
}