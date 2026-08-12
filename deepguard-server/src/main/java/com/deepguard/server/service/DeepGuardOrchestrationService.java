package com.deepguard.server.service;

import com.deepguard.server.client.InferenceClient;
import com.deepguard.server.dto.agent.AgentDetectionResponse;
import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * DeepGuard 业务编排服务。(通过springboot来实现）
 *
 * 执行顺序：
 * 1. 调用 FastAPI 完成真实音频检测；
 * 2. 将结构化检测结果交给 Agent；
 * 3. 返回检测结果及自然语言解释。
 */
@Service
public class DeepGuardOrchestrationService {

    private static final Logger log =  LoggerFactory.getLogger(DeepGuardOrchestrationService.class);
    private final InferenceClient inferenceClient;
    private final DeepGuardAgentService agentService;

    public DeepGuardOrchestrationService(InferenceClient inferenceClient, DeepGuardAgentService agentService)
    {
        this.inferenceClient = inferenceClient;
        this.agentService = agentService;
    }

    public AgentDetectionResponse detectAndExplain(String modelId, String device, MultipartFile file)
    {
        log.info("Starting detect-and-explain workflow: "  + "modelId={}, device={}, filename={}",
                modelId,
                device,
                file == null ? null : file.getOriginalFilename()
        );

        /*
         * 第一步：FastAPI 执行真实模型推理。
         */
        InferenceDetectionResponse detection = inferenceClient.detect(modelId, device, file);

        /*
         * 第二步：Ollama Agent 解释结构化结果。
         */
        AgentDetectionResponse response = agentService.explainDetection(detection);

        log.info(
                "Detect-and-explain workflow completed: "
                        + "modelId={}, label={}, filename={}",
                detection.modelId(),
                detection.label(),
                detection.filename()
        );

        return response;
    }
}