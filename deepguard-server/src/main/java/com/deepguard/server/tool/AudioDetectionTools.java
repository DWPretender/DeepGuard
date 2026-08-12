package com.deepguard.server.tool;

import com.deepguard.server.client.InferenceClient;
import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.deepguard.server.dto.agent.AgentToolResultCapture;
import com.deepguard.server.service.TemporaryAudioStorageService;
import com.deepguard.server.storage.StoredAudioFile;
import com.deepguard.server.storage.StoredAudioMultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.Map;

/**
 * 提供给 DeepGuard Agent 的音频检测工具。
 *
 * 模型只负责决定是否调用 detect_audio。
 *
 * file_id、model_id 和 device 由 Spring Boot 通过
 * ToolContext 提供，不由模型生成。
 */
@Component
public class AudioDetectionTools {

    public static final String CONTEXT_FILE_ID = "file_id";
    public static final String CONTEXT_MODEL_ID = "model_id";
    public static final String CONTEXT_DEVICE = "device";
    public static final String CONTEXT_RESULT_CAPTURE = "result_capture";

    private static final Logger log = LoggerFactory.getLogger(AudioDetectionTools.class);
    private static final String DEFAULT_DEVICE = "cuda:0";
    private final TemporaryAudioStorageService audioStorageService;

    private final InferenceClient inferenceClient;

    public AudioDetectionTools(TemporaryAudioStorageService audioStorageService,
                               InferenceClient inferenceClient)
    {
        this.audioStorageService = audioStorageService;
        this.inferenceClient = inferenceClient;
    }

    /**
     * 检测当前请求中由 Spring Boot 绑定的音频文件。
     *
     * ToolContext 不会成为模型生成的工具参数。
     */
    @Tool(
            name = "detect_audio",
            description = """
                    检测当前请求中已经绑定的音频文件，
                    判断音频检测模型将其预测为真实音频还是伪造音频。

                    当用户明确要求检测、判断或分析当前上传的音频时，
                    调用本工具。

                    文件标识、模型标识和执行设备由 Spring Boot 后端
                    通过可信上下文提供，不需要从用户自然语言中提取，
                    也不得自行生成这些标识。

                    工具会找到后端临时保存的音频文件，
                    并调用 FastAPI 执行真实模型推理。
                    """
    )
    public InferenceDetectionResponse detectAudio(ToolContext toolContext)
    {
        String fileId = requireContextString(toolContext, CONTEXT_FILE_ID);

        String modelId = normalizeModelId(requireContextString(toolContext, CONTEXT_MODEL_ID));

        String device = normalizeDevice(getOptionalContextString(toolContext, CONTEXT_DEVICE));

        AgentToolResultCapture resultCapture = requireResultCapture(toolContext);

        log.info("Agent requested detect_audio tool: " + "fileId={}, modelId={}, device={}",
                fileId,
                modelId,
                device
        );

        /*
         * 第一步：
         * 使用后端传入的原始 file_id 查找临时文件。
         */
        StoredAudioFile storedFile = audioStorageService.getRequired(fileId);

        /*
         * 第二步：
         * 将磁盘文件适配为 InferenceClient 接受的
         * MultipartFile。
         */
        MultipartFile multipartFile = new StoredAudioMultipartFile(storedFile);

        /*
         * 第三步：
         * 调用 FastAPI 执行真实模型推理。
         */
        InferenceDetectionResponse detection = inferenceClient.detect(modelId, device, multipartFile);

        resultCapture.setDetection(detection);


        log.info("detect_audio tool completed: " + "fileId={}, modelId={}, label={}, " + "device={}, filename={}",
                fileId,
                detection.modelId(),
                detection.label(),
                detection.device(),
                detection.filename()
        );

        return detection;
    }
    private AgentToolResultCapture requireResultCapture(ToolContext toolContext){
        if (toolContext == null){
            throw new IllegalArgumentException("Tool context is required.");
        }

        Object value = toolContext.getContext().get(CONTEXT_RESULT_CAPTURE);

        if (!(value instanceof AgentToolResultCapture capture)){
            throw new IllegalArgumentException("Tool result capture is missing from tool context.");
        }

        return capture;
    }
    private String requireContextString(ToolContext toolContext, String key){
        if (toolContext == null) {
            throw new IllegalArgumentException("Tool context is required.");
        }

        Map<String, Object> context = toolContext.getContext();

        Object value = context.get(key);

        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("Required tool context is missing: " + key);
        }

        return text.trim();
    }

    private String getOptionalContextString(ToolContext toolContext, String key)
    {
        if (toolContext == null) {
            return null;
        }

        Object value = toolContext.getContext().get(key);

        if (!(value instanceof String text)|| text.isBlank())
        {
            return null;
        }

        return text.trim();
    }

    private String normalizeModelId(String modelId)
    {
        String normalized = modelId.trim();

        if (normalized.length() > 100) {
            throw new IllegalArgumentException("model_id must not exceed 100 characters.");
        }

        if (!normalized.matches("[A-Za-z0-9._-]+"))
        {
            throw new IllegalArgumentException(
                    "model_id contains unsupported characters."
            );
        }

        return normalized;
    }

    private String normalizeDevice(String device)
    {
        if (device == null || device.isBlank()) {
            return DEFAULT_DEVICE;
        }

        String normalized = device.trim().toLowerCase(Locale.ROOT);

        if ("cpu".equals(normalized)) {
            return normalized;
        }

        if (normalized.matches("cuda:\\d+")) {
            return normalized;
        }

        throw new IllegalArgumentException("device must be cpu or cuda:<index>.");
    }
}