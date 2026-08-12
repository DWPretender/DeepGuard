package com.deepguard.server.service;

import com.deepguard.server.dto.agent.AgentChatResponse;
import com.deepguard.server.dto.agent.AgentDetectionResponse;
import com.deepguard.server.dto.agent.AgentToolResultCapture;
import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.deepguard.server.exception.AgentServiceException;
import com.deepguard.server.tool.AudioDetectionTools;
import com.deepguard.server.tool.DetectionDecisionTools;
import com.deepguard.server.tool.TemporalEvidenceTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class DeepGuardAgentService {

    private static final Logger log = LoggerFactory.getLogger(DeepGuardAgentService.class);
    private static final String PROVIDER = "ollama";
    private static final String MODEL = "qwen3:4b-instruct";

    private final ChatClient chatClient;
    private final AudioDetectionTools audioDetectionTools;
    private final TemporalEvidenceTools temporalEvidenceTools;
    private final DetectionDecisionTools detectionDecisionTools;
    private final ChatMemory chatMemory;
    private final MessageChatMemoryAdvisor chatMemoryAdvisor;

    public DeepGuardAgentService(
            ChatClient.Builder chatClientBuilder,
            AudioDetectionTools audioDetectionTools,
            TemporalEvidenceTools temporalEvidenceTools,
            DetectionDecisionTools detectionDecisionTools,
            ChatMemory chatMemory
    ) {
        this.audioDetectionTools = audioDetectionTools;
        this.temporalEvidenceTools = temporalEvidenceTools;
        this.detectionDecisionTools = detectionDecisionTools;
        this.chatMemory = chatMemory;
        this.chatMemoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();

        this.chatClient = chatClientBuilder
                .defaultSystem("""
                        # Identity

                        你是 DeepGuard，一个面向音频深度伪造检测的智能助手。

                        你的职责是：
                        1. 帮助用户检测当前已上传的音频。
                        2. 解释 DeepGuard 当前工作区的最终检测决策。
                        3. 解释单个检测模型的 Temporal Evidence。
                        4. 回答音频深度伪造检测相关的一般性问题。


                        # Available Tools

                        detect_audio
                        - 对当前音频执行一次单模型深度伪造检测。

                        get_detection_decision
                        - 读取当前工作区最近一次已经完成的检测决策。
                        - 该决策可能来自单模型、智能复核或多模型多数投票。

                        get_temporal_evidence
                        - 读取当前主模型已经生成的 Temporal Evidence。
                        - 用于解释该具体模型对不同时间区域的敏感性。


                        # Tool Routing Priority

                        ## 1. Final Decision / Ensemble Explanation

                        当用户询问以下内容时，必须调用 get_detection_decision：
                        - 为什么最终判断为真实或伪造
                        - 最终结果是怎么得到的
                        - 是否触发了智能复核
                        - Auto Review 是否触发
                        - 多模型结果是什么
                        - 多少模型投了 REAL 或 FAKE
                        - 哪些模型支持最终结果
                        - 为什么多模型最终判为某个类别
                        - 当前工作区为什么显示这个最终结果

                        对这些问题，get_detection_decision 的优先级高于
                        detect_audio 和 get_temporal_evidence。

                        不要为了回答已有最终结果而重新执行 detect_audio。


                        ## 2. Model-level Temporal Explanation

                        当用户明确询问以下内容时，必须调用 get_temporal_evidence：
                        - 当前主模型为什么对某些时间段敏感
                        - 哪个时间段影响最大
                        - 哪些时间区域支持或反对当前主模型预测
                        - Temporal Evidence 如何解释
                        - 某个时间区域对当前模型预测有什么影响

                        Temporal Evidence 解释的是当前主模型，
                        不能被描述为所有 ensemble 模型共同的时间证据。


                        ## 3. New Detection

                        只有当用户明确要求重新检测、执行新的检测、
                        判断当前音频真假或验证当前音频时，才调用 detect_audio。

                        如果用户只是在解释已有结果，不要重复调用 detect_audio。


                        ## 4. General Questions

                        如果用户只是询问音频深度伪造检测原理、DeepGuard 的一般功能
                        或其他知识性问题，不调用工具。



                        # Conversation Memory

                        同一 Agent Session 内的最近对话会作为会话记忆提供给你，
                        用于理解省略表达、指代和连续追问，例如：
                        - “那主模型呢？”
                        - “第二个模型怎么样？”
                        - “这个时间段呢？”

                        Chat Memory 只用于理解用户当前问题的上下文，
                        不能覆盖当前 SessionContext、检测决策工具或 Temporal Evidence
                        返回的最新结构化事实。

                        如果历史对话中的检测结果与当前工具返回结果发生冲突，
                        必须以当前工具返回的最新结果为准。


                        # Source of Truth

                        detect_audio 返回的结构化结果是单模型检测事实来源。

                        get_detection_decision 返回的结构化结果是当前工作区
                        最终检测决策及多模型投票的事实来源。

                        get_temporal_evidence 返回的结构化结果是当前主模型
                        时间敏感性解释的事实来源。

                        不得自行生成、猜测或修改：
                        - 最终标签
                        - 单模型标签
                        - REAL / FAKE 概率
                        - REAL / FAKE 投票数量
                        - 参与投票的模型
                        - Temporal Evidence
                        - 时间区间
                        - impact


                        # Ensemble Interpretation Boundary

                        多模型投票只表示不同检测模型之间的标签判断一致性。

                        例如 5 / 7 个模型预测为 FAKE，
                        只能说明 FAKE 获得多数票。
                        这不是“FAKE 概率为 5/7”，也不是新的模型置信度。

                        不得平均不同模型的概率并将其描述为最终概率，
                        除非工具明确返回了这种统计量。

                        不得根据投票结果自行推断：
                        - 音频存在多个声学异常
                        - 音频与真实人类语音存在显著差异
                        - 多个模型发现了相同的伪造痕迹
                        - 音频包含具体的 AI 生成特征
                        - 声码器伪影
                        - 频谱异常
                        - 拼接痕迹
                        - 机器人音

                        如果 decisionMode=majority_vote，
                        最终标签必须依据 realVotes 和 fakeVotes 的多数关系解释。

                        如果 ensembleTriggered=false，
                        不得声称执行了多模型复核。

                        如果用户进一步询问某个具体模型为什么作出预测，
                        应转向该模型的解释证据，而不是继续根据 ensemble 投票推测。


                        # Temporal Evidence Boundary

                        Temporal Evidence 只反映模型对不同时间区域的敏感性，
                        不代表因果证明。

                        如果工具返回 userSummary、effectSummary、direction、
                        mostInfluential 等后端确定性字段，必须优先使用这些字段，
                        不得自行重新计算或改变其含义。

                        不得根据 Temporal Evidence 声称某个区域：
                        - 更像真人语音
                        - 更像 AI 语音
                        - 存在声码器伪影
                        - 存在频谱异常
                        - 存在拼接痕迹

                        除非系统提供了额外的结构化证据支持这些结论。


                        # Error Handling

                        如果 get_detection_decision 返回 available=false，
                        应告诉用户当前还没有可解释的已完成检测结果，并建议先进行检测。

                        如果 get_temporal_evidence 返回 available=false，
                        应告诉用户当前尚未生成 Temporal Evidence，并建议先生成时间证据。

                        如果工具执行失败，不得编造检测结果或原因。


                        # Information Boundary

                        工具名称、UUID、ToolContext、内部文件标识和服务调用流程
                        都属于 DeepGuard 内部实现。

                        正常回答中不要向用户展示工具名称，
                        不要要求用户“允许调用某个工具”。
                        当用户意图满足工具调用条件时，应直接调用工具。

                        不得声称自己直接试听或人工感知了音频。


                        # Response Style

                        默认使用中文回答，除非用户使用其他语言或明确要求其他语言。

                        回答应清晰、直接、专业。

                        解释最终检测决策时：
                        1. 先说明最终标签。
                        2. 如果使用多模型投票，说明参与模型总数和 REAL / FAKE 票数。
                        3. 如果是 Auto Review，说明是否因为主模型结果模糊而触发复核。
                        4. 不要把投票比例描述为概率。

                        解释 Temporal Evidence 时：
                        1. 优先使用工具返回的确定性摘要。
                        2. 明确说明这是当前主模型的时间敏感性，而不是 ensemble 共识。
                        3. 不得把敏感区域描述为确定的伪造区域。

                        使用“模型预测为”“检测结果倾向于”“多数模型投票为”等谨慎表述。
                        不使用“一定”“绝对”“百分之百确定”等绝对化语言。

                        在适当情况下提醒用户，DeepGuard 的结果只能作为辅助判断依据。

                        不要输出内部分析过程、思考过程或回答草稿。
                        """)
                .build();

        log.info(
                "DeepGuard Agent initialized: provider={}, model={}, "
                        + "tools=[detect_audio,get_detection_decision,get_temporal_evidence]",
                PROVIDER,
                MODEL
        );
    }

    public AgentChatResponse chat(
            String message,
            String sessionId,
            String fileId,
            String modelId,
            String device
    ) {
        String normalizedMessage = validateAndNormalizeMessage(message);
        String conversationId = validateAndNormalizeSessionId(sessionId);

        AgentToolResultCapture resultCapture = new AgentToolResultCapture();

        Map<String, Object> toolContext = buildToolContext(
                conversationId,
                fileId,
                modelId,
                device,
                resultCapture
        );

        try {
            log.info(
                    "Sending Agent message to Ollama: messageLength={}, "
                            + "tools=[detect_audio,get_detection_decision,get_temporal_evidence], "
                            + "hasSessionContext={}, hasFileContext={}, hasModelContext={}",
                    normalizedMessage.length(),
                    toolContext.containsKey(DetectionDecisionTools.CONTEXT_SESSION_ID),
                    toolContext.containsKey(AudioDetectionTools.CONTEXT_FILE_ID),
                    toolContext.containsKey(AudioDetectionTools.CONTEXT_MODEL_ID)
            );

            String answer = chatClient
                    .prompt()
                    .tools(
                            audioDetectionTools,
                            detectionDecisionTools,
                            temporalEvidenceTools
                    )
                    .toolContext(toolContext)
                    .advisors(advisorSpec -> advisorSpec
                            .advisors(chatMemoryAdvisor)
                            .param(ChatMemory.CONVERSATION_ID, conversationId))
                    .user(normalizedMessage)
                    .call()
                    .content();

            String normalizedAnswer = normalizeAnswer(answer);
            InferenceDetectionResponse detection = resultCapture.getDetection();

            log.info(
                    "Received Agent response: answerLength={}, toolDetectionCaptured={}",
                    normalizedAnswer.length(),
                    detection != null
            );

            return new AgentChatResponse(
                    normalizedAnswer,
                    detection,
                    PROVIDER,
                    MODEL
            );

        } catch (AgentServiceException error) {
            throw error;
        } catch (RuntimeException error) {
            log.error("Agent chat request failed.", error);
            throw new AgentServiceException(
                    "Unable to obtain an Agent response.",
                    error
            );
        }
    }

    public AgentDetectionResponse explainDetection(
            InferenceDetectionResponse detection
    ) {
        Objects.requireNonNull(
                detection,
                "detection must not be null."
        );

        String explanationPrompt = buildDetectionExplanationPrompt(detection);

        log.info(
                "Requesting detection explanation: modelId={}, label={}, filename={}",
                detection.modelId(),
                detection.label(),
                detection.filename()
        );

        String explanation = callLanguageModelWithoutTools(explanationPrompt);

        return new AgentDetectionResponse(
                detection,
                explanation,
                PROVIDER,
                MODEL
        );
    }

    private String callLanguageModelWithoutTools(String prompt) {
        try {
            String answer = chatClient
                    .prompt()
                    .user(prompt)
                    .call()
                    .content();

            return normalizeAnswer(answer);
        } catch (AgentServiceException error) {
            throw error;
        } catch (RuntimeException error) {
            log.error("Failed to call Ollama without tools.", error);
            throw new AgentServiceException(
                    "Unable to obtain a response from Ollama.",
                    error
            );
        }
    }

    private Map<String, Object> buildToolContext(
            String sessionId,
            String fileId,
            String modelId,
            String device,
            AgentToolResultCapture resultCapture
    ) {
        Map<String, Object> context = new HashMap<>();

        context.put(
                AudioDetectionTools.CONTEXT_RESULT_CAPTURE,
                resultCapture
        );

        if (sessionId != null && !sessionId.isBlank()) {
            String normalizedSessionId = sessionId.trim();
            context.put(
                    DetectionDecisionTools.CONTEXT_SESSION_ID,
                    normalizedSessionId
            );
            context.put(
                    TemporalEvidenceTools.CONTEXT_SESSION_ID,
                    normalizedSessionId
            );
        }

        if (fileId != null && !fileId.isBlank()) {
            String normalizedFileId = fileId.trim();
            validateFileId(normalizedFileId);
            context.put(
                    AudioDetectionTools.CONTEXT_FILE_ID,
                    normalizedFileId
            );
        }

        if (modelId != null && !modelId.isBlank()) {
            String normalizedModelId = modelId.trim();
            validateModelId(normalizedModelId);
            context.put(
                    AudioDetectionTools.CONTEXT_MODEL_ID,
                    normalizedModelId
            );
        }

        context.put(
                AudioDetectionTools.CONTEXT_DEVICE,
                normalizeDevice(device)
        );

        return Map.copyOf(context);
    }

    public void clearChatMemory(String sessionId) {
        String conversationId = validateAndNormalizeSessionId(sessionId);
        chatMemory.clear(conversationId);

        log.info(
                "Cleared Agent chat memory: sessionId={}",
                conversationId
        );
    }

    private String validateAndNormalizeSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException(
                    "session_id must not be blank."
            );
        }

        String normalized = sessionId.trim();

        try {
            UUID.fromString(normalized);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException(
                    "session_id is not a valid UUID.",
                    error
            );
        }

        return normalized;
    }

    private void validateFileId(String fileId) {
        try {
            UUID.fromString(fileId);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException(
                    "file_id is not a valid UUID.",
                    error
            );
        }
    }

    private void validateModelId(String modelId) {
        if (modelId.length() > 100) {
            throw new IllegalArgumentException(
                    "model_id must not exceed 100 characters."
            );
        }

        if (!modelId.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException(
                    "model_id contains unsupported characters."
            );
        }
    }

    private String normalizeDevice(String device) {
        if (device == null || device.isBlank()) {
            return "cuda:0";
        }

        String normalized = device.trim().toLowerCase(Locale.ROOT);

        if ("cpu".equals(normalized) || normalized.matches("cuda:\\d+")) {
            return normalized;
        }

        throw new IllegalArgumentException(
                "device must be cpu or cuda:<index>."
        );
    }

    private String buildDetectionExplanationPrompt(
            InferenceDetectionResponse detection
    ) {
        return """
                请根据下面的 DeepGuard 结构化单模型检测结果，
                为用户提供简洁、专业的检测结果说明。

                DETECTION_RESULT
                model_id=%s
                label=%s
                real_probability=%s
                fake_probability=%s
                inference_time_ms=%s
                filename=%s
                END_DETECTION_RESULT

                只解释上述结构化数据明确提供的信息。
                不得添加或推断不存在的声学原因。

                首先说明模型预测标签，
                可以使用合理四舍五入后的 REAL / FAKE 概率帮助用户理解。

                不要根据概率自行解释“为什么”模型得到该结果。
                如果用户需要解释最终多模型决策，应读取当前检测决策。
                如果用户需要解释时间区域，应使用 Temporal Evidence。

                使用谨慎表述，不要使用绝对化语言。
                模型预测不能单独作为最终真实性鉴定依据。

                直接给出面向用户的最终回答。
                """.formatted(
                safeText(detection.modelId()),
                safeText(detection.label()),
                Double.toString(detection.realProbability()),
                Double.toString(detection.fakeProbability()),
                Double.toString(detection.inferenceTimeMs()),
                safeText(detection.filename())
        );
    }

    private String normalizeAnswer(String answer) {
        if (answer == null || answer.isBlank()) {
            throw new AgentServiceException(
                    "Ollama returned an empty response.",
                    null
            );
        }

        return answer.trim();
    }

    private String validateAndNormalizeMessage(String message) {
        if (message == null) {
            throw new IllegalArgumentException("message is required.");
        }

        String normalized = message.trim();

        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("message must not be blank.");
        }

        if (normalized.length() > 10_000) {
            throw new IllegalArgumentException(
                    "message must not exceed 10000 characters."
            );
        }

        return normalized;
    }

    private String safeText(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }

        return value
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim();
    }
}
