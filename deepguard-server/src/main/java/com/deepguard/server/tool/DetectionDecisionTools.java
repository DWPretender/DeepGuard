package com.deepguard.server.tool;

import com.deepguard.server.dto.detection.AdaptiveDetectionResponse;
import com.deepguard.server.dto.detection.ModelVoteResponse;
import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.deepguard.server.service.SessionDetectionDecisionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class DetectionDecisionTools {

    private static final Logger log = LoggerFactory.getLogger(DetectionDecisionTools.class);

    /**
     * 与 TemporalEvidenceTools 使用同一个可信 Session ToolContext key。
     */
    public static final String CONTEXT_SESSION_ID = "deepguard.session_id";

    private final SessionDetectionDecisionStore decisionStore;

    public DetectionDecisionTools(SessionDetectionDecisionStore decisionStore) {
        this.decisionStore = decisionStore;
    }

    @Tool(
            name = "get_detection_decision",
            description = """
                    获取 DeepGuard 当前工作区最近一次已经完成的检测决策结果。

                    当用户询问以下内容时必须调用本工具：
                    - 为什么最终判断为真实或伪造
                    - 最终结果是如何得到的
                    - 是否触发了智能复核或 Auto Review
                    - 多模型投票结果是什么
                    - 有多少模型判断为真实或伪造
                    - 哪些模型支持当前最终结果
                    - 为什么多模型最终得到当前标签

                    本工具只读取已经完成并保存的检测决策，不重新执行模型推理。

                    工具返回的 userSummary、finalLabel、vote counts、decisionMode
                    和各模型 vote 均由 DeepGuard 后端确定性产生。
                    回答时必须优先依据这些字段，不得自行修改投票数量、最终标签，
                    也不得把多数投票比例解释为概率或模型置信度。
                    
                    多数投票只能说明不同检测模型之间的标签一致性。
                                        
                    不得根据投票结果自行推断：
                    - 音频存在多个声学异常
                    - 音频与真实人类语音存在显著声学差异
                    - 音频包含声码器伪影、频谱异常或其他具体伪造痕迹
                    - 某些模型发现了相同的伪造特征
                                        
                    如果用户询问具体模型的判断原因，
                    应依赖该模型的解释证据，而不是根据多数投票自行推测。
                    """
    )
    public DetectionDecisionToolResult getDetectionDecision(ToolContext toolContext) {
        log.info(">>> get_detection_decision TOOL CALLED");

        Map<String, Object> context = toolContext.getContext();

        String sessionId = requireContext(context, CONTEXT_SESSION_ID);
        String fileId = requireContext(context, AudioDetectionTools.CONTEXT_FILE_ID);
        String primaryModelId = requireContext(context, AudioDetectionTools.CONTEXT_MODEL_ID);

        return decisionStore
                .find(sessionId, fileId, primaryModelId)
                .map(this::buildToolResult)
                .orElseGet(() -> DetectionDecisionToolResult.unavailable(
                        "当前音频和当前主模型尚没有可解释的检测决策结果。请先完成一次检测。"
                ));
    }

    private DetectionDecisionToolResult buildToolResult(AdaptiveDetectionResponse decision) {
        InferenceDetectionResponse primary = decision.primaryDetection();

        List<DetectionVote> votes = decision.votes() == null
                ? List.of()
                : decision.votes().stream()
                .map(this::toToolVote)
                .toList();

        String userSummary = buildUserSummary(decision, primary);

        return new DetectionDecisionToolResult(
                true,
                null,
                userSummary,
                decision.mode(),
                decision.decisionMode(),
                normalizeLabel(decision.label()),
                decision.ensembleTriggered(),
                decision.ambiguous(),
                decision.primaryMargin(),
                primary == null ? null : primary.modelId(),
                primary == null ? null : normalizeLabel(primary.label()),
                primary == null ? null : toPercentage(primary.realProbability()),
                primary == null ? null : toPercentage(primary.fakeProbability()),
                decision.realVotes(),
                decision.fakeVotes(),
                decision.totalVotes(),
                votes
        );
    }

    private String buildUserSummary(
            AdaptiveDetectionResponse decision,
            InferenceDetectionResponse primary
    ) {
        String finalLabel = normalizeLabel(decision.label()).toUpperCase(Locale.ROOT);
        String primaryModel = primary == null || primary.modelId() == null
                ? "unknown"
                : primary.modelId();

        if ("majority_vote".equalsIgnoreCase(decision.decisionMode())) {
            String triggerText = "auto".equalsIgnoreCase(decision.mode())
                    ? "主模型结果接近决策边界，因此 DeepGuard 自动启动了多模型复核。"
                    : "本次检测采用了用户选择的多模型多数投票策略。";

            return String.format(
                    Locale.ROOT,
                    "%s共 %d 个模型参与投票，其中 %d 个预测为 FAKE，%d 个预测为 REAL。"
                            + "因为 %s 的票数严格多于另一类别，所以 DeepGuard 的最终决策为 %s。"
                            + "多数投票结果表示不同检测模型之间的决策一致性，不是新的概率值，也不能单独作为最终真实性鉴定依据。"
                            + "它不能说明音频存在某种具体声学异常，也不能说明音频在多个声学维度上与真实语音存在显著差异。"
                            + "投票比例不是新的分类概率或模型置信度。"
                            + "如果需要解释某个具体模型为什么作出预测，应使用该模型对应的解释证据，而不是根据投票结果推断原因。",
                    triggerText,
                    decision.totalVotes(),
                    decision.fakeVotes(),
                    decision.realVotes(),
                    finalLabel,
                    finalLabel
            );
        }

        if ("auto".equalsIgnoreCase(decision.mode())) {
            return String.format(
                    Locale.ROOT,
                    "本次使用智能复核模式。主模型 %s 的结果没有落入需要多模型复核的模糊区域，"
                            + "因此未触发多模型投票，最终结果直接沿用主模型预测：%s。"
                            + "该结果属于单模型预测，不应描述为多模型共识。",
                    primaryModel,
                    finalLabel
            );
        }

        return String.format(
                Locale.ROOT,
                "本次使用单模型检测，主模型为 %s，最终结果为 %s。"
                        + "当前结果没有经过多模型投票。",
                primaryModel,
                finalLabel
        );
    }

    private DetectionVote toToolVote(ModelVoteResponse vote) {
        String label = normalizeLabel(vote.label());
        double selectedProbability = "fake".equals(label) ? vote.fakeProbability() : vote.realProbability();

        return new DetectionVote(
                vote.modelId(),
                label,
                toPercentage(vote.realProbability()),
                toPercentage(vote.fakeProbability()),
                toPercentage(selectedProbability)
        );
    }

    private String normalizeLabel(String label) {
        if (label == null || label.isBlank()) {
            return "unknown";
        }

        return label.trim().toLowerCase(Locale.ROOT);
    }

    private double toPercentage(double probability) {
        return probability * 100.0;
    }

    private String requireContext(Map<String, Object> context, String key) {
        Object value = context.get(key);

        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalStateException("Missing trusted tool context: " + key);
        }

        return text;
    }

    public record DetectionDecisionToolResult(
            boolean available,
            String message,
            String userSummary,
            String mode,
            String decisionMode,
            String finalLabel,
            boolean ensembleTriggered,
            boolean ambiguous,
            double primaryMargin,
            String primaryModelId,
            String primaryLabel,
            Double primaryRealPercentage,
            Double primaryFakePercentage,
            int realVotes,
            int fakeVotes,
            int totalVotes,
            List<DetectionVote> votes
    ) {
        public static DetectionDecisionToolResult unavailable(String message) {
            return new DetectionDecisionToolResult(
                    false,
                    message,
                    null,
                    null,
                    null,
                    null,
                    false,
                    false,
                    0.0,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    0,
                    List.of()
            );
        }
    }

    public record DetectionVote(
            String modelId,
            String label,
            double realPercentage,
            double fakePercentage,
            double predictedClassPercentage
    ) {
    }
}
