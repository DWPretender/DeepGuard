package com.deepguard.server.service;

import com.deepguard.server.client.InferenceClient;
import com.deepguard.server.dto.detection.AdaptiveDetectionRequest;
import com.deepguard.server.dto.detection.AdaptiveDetectionResponse;
import com.deepguard.server.dto.detection.ModelVoteResponse;
import com.deepguard.server.dto.inference.InferenceDetectionResponse;
import com.deepguard.server.session.SessionContext;
import com.deepguard.server.storage.StoredAudioFile;
import com.deepguard.server.storage.StoredAudioMultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class AdaptiveDetectionService {

    private static final Logger log = LoggerFactory.getLogger(AdaptiveDetectionService.class);

    /**
     * 二分类下：
     * |P(fake) - P(real)| < 0.20
     * 等价于主模型概率大致落在 40%~60% 的模糊区间。
     */
    private static final double AMBIGUITY_MARGIN = 0.20;

    private final SessionContextService sessionContextService;
    private final TemporaryAudioStorageService audioStorageService;
    private final InferenceClient inferenceClient;
    private final SessionDetectionDecisionStore decisionStore;

    public AdaptiveDetectionService(
            SessionContextService sessionContextService,
            TemporaryAudioStorageService audioStorageService,
            InferenceClient inferenceClient,
            SessionDetectionDecisionStore decisionStore
    ) {
        this.sessionContextService = sessionContextService;
        this.audioStorageService = audioStorageService;
        this.inferenceClient = inferenceClient;
        this.decisionStore = decisionStore;
    }

    public AdaptiveDetectionResponse detect(
            String sessionId,
            AdaptiveDetectionRequest request
    ) {
        SessionContext context = sessionContextService.getRequired(sessionId);
        String fileId = context.latestFileId();

        if (fileId == null || fileId.isBlank()) {
            throw new IllegalStateException("No audio file is currently bound to this session.");
        }

        StoredAudioFile storedFile = audioStorageService.getRequired(fileId);
        MultipartFile multipartFile = new StoredAudioMultipartFile(storedFile);

        String mode = normalizeMode(request == null ? null : request.mode());
        List<String> requestedModels = normalizeModelIds(request == null ? null : request.modelIds());

        AdaptiveDetectionResponse response = switch (mode) {
            case "single" -> runSingle(context, multipartFile);
            case "auto" -> runAuto(context, multipartFile, requestedModels);
            case "ensemble" -> runManualEnsemble(context, multipartFile, requestedModels);
            default -> throw new IllegalArgumentException("Unsupported detection mode: " + mode);
        };

        /*
         * 保存当前工作区最近一次已完成的检测决策。
         * AI Assistant 后续只读取该结构化结果，不重新计算投票。
         */
        decisionStore.save(
                sessionId,
                fileId,
                context.modelId(),
                response
        );

        return response;
    }

    private AdaptiveDetectionResponse runSingle(
            SessionContext context,
            MultipartFile file
    ) {
        InferenceDetectionResponse primary = inferenceClient.detect(
                context.modelId(),
                context.device(),
                file
        );

        String label = normalizeBinaryLabel(primary.label());
        double margin = calculateMargin(primary);

        return new AdaptiveDetectionResponse(
                "single",
                "single_model",
                label,
                false,
                isAmbiguous(primary),
                margin,
                "real".equals(label) ? 1 : 0,
                "fake".equals(label) ? 1 : 0,
                1,
                primary,
                List.of(toVote(primary))
        );
    }

    private AdaptiveDetectionResponse runAuto(
            SessionContext context,
            MultipartFile file,
            List<String> requestedModels
    ) {
        // 先只运行当前主模型。
        InferenceDetectionResponse primary = inferenceClient.detect(
                context.modelId(),
                context.device(),
                file
        );

        String primaryLabel = normalizeBinaryLabel(primary.label());
        double margin = calculateMargin(primary);
        boolean ambiguous = isAmbiguous(primary);

        log.info(
                "Primary detection completed: modelId={}, label={}, real={}, fake={}, margin={}, ambiguous={}",
                primary.modelId(),
                primary.label(),
                primary.realProbability(),
                primary.fakeProbability(),
                margin,
                ambiguous
        );

        // 结果足够明确，不启动多模型复核。
        if (!ambiguous) {
            return new AdaptiveDetectionResponse(
                    "auto",
                    "single_model",
                    primaryLabel,
                    false,
                    false,
                    margin,
                    "real".equals(primaryLabel) ? 1 : 0,
                    "fake".equals(primaryLabel) ? 1 : 0,
                    1,
                    primary,
                    List.of(toVote(primary))
            );
        }

        /*
         * Auto Review 的前端不再让用户手工勾选模型，
         * 而是把当前 /api/inference/models 返回的全部模型 ID 传进来。
         * 后端仍然强制校验：至少 3 个且必须为奇数。
         * 当前 7 个模型时天然不会平票。
         */
        List<String> autoModels = prepareAutoModels(
                context.modelId(),
                requestedModels
        );

        validateOddVotingSet(autoModels, "Auto Review");

        return runVoting(
                "auto",
                primary,
                margin,
                true,
                context,
                file,
                autoModels
        );
    }

    private AdaptiveDetectionResponse runManualEnsemble(
            SessionContext context,
            MultipartFile file,
            List<String> requestedModels
    ) {
        List<String> ensembleModels = prepareManualModels(
                context.modelId(),
                requestedModels
        );

        validateOddVotingSet(ensembleModels, "Manual multi-model voting");

        InferenceDetectionResponse primary = inferenceClient.detect(
                context.modelId(),
                context.device(),
                file
        );

        return runVoting(
                "ensemble",
                primary,
                calculateMargin(primary),
                isAmbiguous(primary),
                context,
                file,
                ensembleModels
        );
    }

    private AdaptiveDetectionResponse runVoting(
            String mode,
            InferenceDetectionResponse primary,
            double primaryMargin,
            boolean primaryAmbiguous,
            SessionContext context,
            MultipartFile file,
            List<String> modelIds
    ) {
        List<ModelVoteResponse> votes = new ArrayList<>();
        int realVotes = 0;
        int fakeVotes = 0;

        for (String modelId : modelIds) {
            InferenceDetectionResponse detection;

            // 主模型已经执行过，不重复推理。
            if (modelId.equals(primary.modelId())) {
                detection = primary;
            } else {
                detection = inferenceClient.detect(
                        modelId,
                        context.device(),
                        file
                );
            }

            String label = normalizeBinaryLabel(detection.label());

            if ("real".equals(label)) {
                realVotes++;
            } else {
                fakeVotes++;
            }

            votes.add(toVote(detection));
        }

        int totalVotes = realVotes + fakeVotes;
        String finalLabel = resolveMajorityLabel(realVotes, fakeVotes);

        log.info(
                "Multi-model voting completed: mode={}, realVotes={}, fakeVotes={}, totalVotes={}, finalLabel={}, models={}",
                mode,
                realVotes,
                fakeVotes,
                totalVotes,
                finalLabel,
                modelIds
        );

        return new AdaptiveDetectionResponse(
                mode,
                "majority_vote",
                finalLabel,
                true,
                primaryAmbiguous,
                primaryMargin,
                realVotes,
                fakeVotes,
                totalVotes,
                primary,
                List.copyOf(votes)
        );
    }

    private List<String> prepareAutoModels(
            String primaryModelId,
            List<String> requestedModels
    ) {
        Set<String> unique = new LinkedHashSet<>();
        unique.add(primaryModelId);
        unique.addAll(requestedModels);
        return List.copyOf(unique);
    }

    private List<String> prepareManualModels(
            String primaryModelId,
            List<String> requestedModels
    ) {
        Set<String> unique = new LinkedHashSet<>();
        unique.add(primaryModelId);
        unique.addAll(requestedModels);
        return List.copyOf(unique);
    }

    private void validateOddVotingSet(
            List<String> modelIds,
            String operation
    ) {
        if (modelIds.size() < 3) {
            throw new IllegalArgumentException(
                    operation + " requires at least 3 models."
            );
        }

        if (modelIds.size() % 2 == 0) {
            throw new IllegalArgumentException(
                    operation + " requires an odd number of models to avoid tied votes. Current count: "
                            + modelIds.size()
            );
        }
    }

    private List<String> normalizeModelIds(List<String> modelIds) {
        if (modelIds == null) {
            return List.of();
        }

        return modelIds.stream()
                .filter(modelId -> modelId != null && !modelId.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    private double calculateMargin(InferenceDetectionResponse detection) {
        return Math.abs(
                detection.fakeProbability() - detection.realProbability()
        );
    }

    private boolean isAmbiguous(InferenceDetectionResponse detection) {
        return calculateMargin(detection) < AMBIGUITY_MARGIN;
    }

    private String resolveMajorityLabel(int realVotes, int fakeVotes) {
        if (fakeVotes > realVotes) {
            return "fake";
        }

        if (realVotes > fakeVotes) {
            return "real";
        }

        // 理论上在奇数模型约束下不会触发，保留作为防御性分支。
        return "inconclusive";
    }

    private String normalizeBinaryLabel(String label) {
        if (label == null) {
            throw new IllegalStateException("Detection model returned a null label.");
        }

        String normalized = label.trim().toLowerCase(Locale.ROOT);

        if (!"real".equals(normalized) && !"fake".equals(normalized)) {
            throw new IllegalStateException(
                    "Detection model returned an unsupported binary label: " + label
            );
        }

        return normalized;
    }

    private String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return "auto";
        }

        return mode.trim().toLowerCase(Locale.ROOT);
    }

    private ModelVoteResponse toVote(InferenceDetectionResponse detection) {
        return new ModelVoteResponse(
                detection.modelId(),
                normalizeBinaryLabel(detection.label()),
                detection.realProbability(),
                detection.fakeProbability(),
                detection.inferenceTimeMs()
        );
    }
}
