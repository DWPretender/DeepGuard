package com.deepguard.server.tool;

import com.deepguard.server.dto.inference.TemporalAnalysisResponse;
import com.deepguard.server.dto.inference.TemporalSegmentResponse;
import com.deepguard.server.service.SessionTemporalEvidenceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class TemporalEvidenceTools {

    private static final Logger log = LoggerFactory.getLogger(TemporalEvidenceTools.class);

    public static final String CONTEXT_SESSION_ID = "deepguard.session_id";

    /*
     * 仅用于过滤浮点数计算产生的极小误差。
     * 这不是用于区分 weak / strong 的业务阈值。
     */
    private static final double DIRECTION_EPSILON = 1e-6;

    private final SessionTemporalEvidenceStore temporalEvidenceStore;

    public TemporalEvidenceTools(SessionTemporalEvidenceStore temporalEvidenceStore) {
        this.temporalEvidenceStore = temporalEvidenceStore;
    }

    @Tool(
            name = "get_temporal_evidence",
            description = """
                    获取当前音频和当前检测模型已经生成的 Temporal Evidence，
                    用于解释模型为什么得到当前预测以及不同时间区域对预测的影响。

                    当用户询问为什么模型这样判断、判断依据是什么、
                    哪个时间区域最重要、哪些时间区域支持或反对当前预测，
                    或询问 Temporal Evidence、时间敏感性时，必须调用本工具。

                    即使不确定 Temporal Evidence 是否已经生成，
                    也应调用本工具检查，不得自行假设结果不存在。

                    本工具不会重新执行音频真假检测，
                    只读取当前音频和当前模型已经生成的时间遮挡分析结果。

                    工具返回的 userSummary、direction、effectSummary、
                    impactPercentagePoints 和 mostInfluential
                    均由 DeepGuard 后端确定性计算。

                    回答时应优先依据这些字段，
                    不得自行重新计算、改变其方向或添加不存在的声学原因。
                    """
    )
    public TemporalEvidenceToolResult getTemporalEvidence(ToolContext toolContext) {
        log.info(">>> get_temporal_evidence TOOL CALLED");

        Map<String, Object> context = toolContext.getContext();

        String sessionId = requireContext(context, CONTEXT_SESSION_ID);
        String fileId = requireContext(context, AudioDetectionTools.CONTEXT_FILE_ID);
        String modelId = requireContext(context, AudioDetectionTools.CONTEXT_MODEL_ID);

        log.info(
                "Reading temporal evidence: sessionId={}, fileId={}, modelId={}",
                sessionId,
                fileId,
                modelId
        );

        return temporalEvidenceStore
                .find(sessionId, fileId, modelId)
                .map(this::buildToolResult)
                .orElseGet(() -> {
                    log.info(
                            "No temporal evidence found: sessionId={}, fileId={}, modelId={}",
                            sessionId,
                            fileId,
                            modelId
                    );

                    return TemporalEvidenceToolResult.unavailable(
                            "当前音频和当前模型尚未生成 Temporal Evidence。"
                    );
                });
    }

    private TemporalEvidenceToolResult buildToolResult(TemporalAnalysisResponse analysis) {
        List<TemporalSegmentResponse> rawSegments = analysis.segments();

        if (rawSegments == null || rawSegments.isEmpty()) {
            return TemporalEvidenceToolResult.unavailable(
                    "当前 Temporal Evidence 不包含可解释的时间区域。"
            );
        }

        TemporalSegmentResponse mostInfluentialRaw = findMostInfluential(rawSegments);

        List<TemporalEvidenceSegment> segments = new ArrayList<>(rawSegments.size());

        for (TemporalSegmentResponse segment : rawSegments) {
            String direction = determineDirection(segment.impact());
            boolean mostInfluential = segment.index() == mostInfluentialRaw.index();

            segments.add(
                    new TemporalEvidenceSegment(
                            segment.index(),
                            segment.start(),
                            segment.end(),
                            segment.maskedProbability(),
                            toPercentage(segment.maskedProbability()),
                            segment.impact(),
                            toPercentagePoints(segment.impact()),
                            Math.abs(segment.impact()),
                            direction,
                            mostInfluential,
                            buildSegmentEffectSummary(
                                    analysis.targetClass(),
                                    analysis.baselineProbability(),
                                    segment,
                                    direction,
                                    mostInfluential
                            )
                    )
            );
        }

        TemporalEvidenceSegment mostInfluential = segments.stream()
                .filter(TemporalEvidenceSegment::mostInfluential)
                .findFirst()
                .orElseThrow();

        String userSummary = buildUserSummary(
                analysis,
                mostInfluential
        );

        log.info(
                "Temporal evidence prepared: modelId={}, targetClass={}, "
                        + "baselineProbability={}, mostInfluentialSegment={}, "
                        + "direction={}, impact={}",
                analysis.modelId(),
                analysis.targetClass(),
                analysis.baselineProbability(),
                mostInfluential.index(),
                mostInfluential.direction(),
                mostInfluential.impact()
        );

        return new TemporalEvidenceToolResult(
                true,
                null,
                userSummary,
                analysis.modelId(),
                analysis.label(),
                analysis.targetClass(),
                analysis.baselineProbability(),
                toPercentage(analysis.baselineProbability()),
                analysis.originalDuration(),
                analysis.analysisDuration(),
                analysis.modelInputDuration(),
                analysis.truncated(),
                analysis.padded(),
                mostInfluential,
                segments
        );
    }

    private TemporalSegmentResponse findMostInfluential(
            List<TemporalSegmentResponse> segments
    ) {
        TemporalSegmentResponse mostInfluential = segments.getFirst();

        for (TemporalSegmentResponse segment : segments) {
            if (Math.abs(segment.impact()) > Math.abs(mostInfluential.impact())) {
                mostInfluential = segment;
            }
        }

        return mostInfluential;
    }

    private String determineDirection(double impact) {
        if (impact > DIRECTION_EPSILON) {
            return "supporting";
        }

        if (impact < -DIRECTION_EPSILON) {
            return "opposing";
        }

        return "neutral";
    }

    private String buildSegmentEffectSummary(
            String targetClass,
            double baselineProbability,
            TemporalSegmentResponse segment,
            String direction,
            boolean mostInfluential
    ) {
        String target = normalizeTargetClass(targetClass);

        double baselinePercentage = toPercentage(baselineProbability);
        double maskedPercentage = toPercentage(segment.maskedProbability());
        double impactPercentagePoints = Math.abs(toPercentagePoints(segment.impact()));

        String influencePrefix = mostInfluential
                ? "该区域是本次 Temporal Evidence 中模型最敏感的时间区域。"
                : "";

        if ("supporting".equals(direction)) {
            return String.format(
                    Locale.ROOT,
                    "%s遮挡 %.2f–%.2f 秒后，%s 类概率由 %.2f%% 降至 %.2f%%，"
                            + "下降 %.2f 个百分点。因此该区域支持当前 %s 预测。"
                            + "该结论仅表示模型敏感性，不代表该区域存在具体伪造痕迹。",
                    influencePrefix,
                    segment.start(),
                    segment.end(),
                    target,
                    baselinePercentage,
                    maskedPercentage,
                    impactPercentagePoints,
                    target
            );
        }

        if ("opposing".equals(direction)) {
            return String.format(
                    Locale.ROOT,
                    "%s遮挡 %.2f–%.2f 秒后，%s 类概率由 %.2f%% 上升至 %.2f%%，"
                            + "上升 %.2f 个百分点。因此该区域对当前 %s 预测起反向作用。"
                            + "这不能被解释为该区域更像真实音频或更像伪造音频。",
                    influencePrefix,
                    segment.start(),
                    segment.end(),
                    target,
                    baselinePercentage,
                    maskedPercentage,
                    impactPercentagePoints,
                    target
            );
        }

        return String.format(
                Locale.ROOT,
                "%s遮挡 %.2f–%.2f 秒后，%s 类概率变化接近于零，"
                        + "因此该区域对当前预测没有明显方向性影响。",
                influencePrefix,
                segment.start(),
                segment.end(),
                target
        );
    }

    private String buildUserSummary(
            TemporalAnalysisResponse analysis,
            TemporalEvidenceSegment mostInfluential
    ) {
        String target = normalizeTargetClass(analysis.targetClass());

        double baselinePercentage = toPercentage(analysis.baselineProbability());
        double maskedPercentage = mostInfluential.maskedProbabilityPercentage();
        double change = Math.abs(mostInfluential.impactPercentagePoints());

        String mainEffect;

        if ("supporting".equals(mostInfluential.direction())) {
            mainEffect = String.format(
                    Locale.ROOT,
                    "遮挡该区域后，%s 类概率由 %.2f%% 降至 %.2f%%，"
                            + "下降 %.2f 个百分点，因此该区域支持当前 %s 预测。",
                    target,
                    baselinePercentage,
                    maskedPercentage,
                    change,
                    target
            );

        } else if ("opposing".equals(mostInfluential.direction())) {
            mainEffect = String.format(
                    Locale.ROOT,
                    "遮挡该区域后，%s 类概率由 %.2f%% 上升至 %.2f%%，"
                            + "上升 %.2f 个百分点，因此该区域对当前 %s 预测起反向作用。",
                    target,
                    baselinePercentage,
                    maskedPercentage,
                    change,
                    target
            );

        } else {
            mainEffect = String.format(
                    Locale.ROOT,
                    "遮挡该区域后，%s 类概率变化接近于零。",
                    target
            );
        }

        return String.format(
                Locale.ROOT,
                "DeepGuard 当前的目标预测类别为 %s，基线概率为 %.2f%%。"
                        + "本次 Temporal Evidence 中模型最敏感的时间区域是 %.2f–%.2f 秒。"
                        + "%s"
                        + "Temporal Evidence 仅反映模型对不同时间区域的敏感性，"
                        + "不能据此认定某个区域更像真实语音、更像 AI 生成语音，"
                        + "也不能证明其中存在某种具体的伪造声学痕迹。",
                target,
                baselinePercentage,
                mostInfluential.start(),
                mostInfluential.end(),
                mainEffect
        );
    }

    private String normalizeTargetClass(String targetClass) {
        if (targetClass == null) {
            return "UNKNOWN";
        }

        return targetClass.trim().toUpperCase(Locale.ROOT);
    }

    private double toPercentage(double probability) {
        return probability * 100.0;
    }

    private double toPercentagePoints(double impact) {
        return impact * 100.0;
    }

    private String requireContext(
            Map<String, Object> context,
            String key
    ) {
        Object value = context.get(key);

        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalStateException(
                    "Missing trusted tool context: " + key
            );
        }

        return text;
    }

    public record TemporalEvidenceToolResult(
            boolean available,
            String message,

            /*
             * Java 已经生成好的安全事实摘要。
             * LLM 应优先依据这个字段回答。
             */
            String userSummary,

            String modelId,
            String label,
            String targetClass,

            double baselineProbability,
            double baselinePercentage,

            double originalDuration,
            double analysisDuration,
            double modelInputDuration,

            boolean truncated,
            boolean padded,

            TemporalEvidenceSegment mostInfluentialSegment,
            List<TemporalEvidenceSegment> segments
    ) {
        public static TemporalEvidenceToolResult unavailable(String message) {
            return new TemporalEvidenceToolResult(
                    false,
                    message,
                    null,
                    null,
                    null,
                    null,
                    0.0,
                    0.0,
                    0.0,
                    0.0,
                    0.0,
                    false,
                    false,
                    null,
                    List.of()
            );
        }
    }

    public record TemporalEvidenceSegment(
            int index,
            double start,
            double end,

            double maskedProbability,
            double maskedProbabilityPercentage,

            double impact,
            double impactPercentagePoints,
            double absoluteImpact,

            String direction,
            boolean mostInfluential,

            /*
             * 每个 segment 的确定性自然语言事实。
             */
            String effectSummary
    ) {
    }
}