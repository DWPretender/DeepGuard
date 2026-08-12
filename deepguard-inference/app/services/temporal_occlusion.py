from __future__ import annotations

import math
import time
from pathlib import Path

from app.detectors.base_detector import DetectionResult
from app.detectors.generic_detector import GenericDetector
from app.schemas.temporal_analysis import TemporalAnalysisResponse, TemporalSegmentResponse


class TemporalOcclusionAnalyzer:
    """Model-agnostic temporal occlusion analysis for the detector's effective input region."""

    def analyze(
        self,
        *,
        detector: GenericDetector,
        audio_path: str | Path,
        window_seconds: float = 1.0,
    ) -> TemporalAnalysisResponse:
        if window_seconds <= 0:
            raise ValueError("window_seconds must be greater than 0.")

        if detector.config.padding_mode != "zero":
            raise ValueError("Temporal occlusion currently requires zero padding.")

        analysis_start = time.perf_counter()
        prepared = detector.prepare_audio(audio_path)
        baseline = detector.predict_waveform(prepared.waveform)
        target_class = baseline.label.lower()
        baseline_probability = self._get_target_probability(baseline, target_class)
        window_samples = max(1, int(round(window_seconds * prepared.sample_rate)))

        full_windows, remainder = divmod(prepared.valid_samples, window_samples)

        segment_ranges = [
            (index * window_samples, (index + 1) * window_samples)
            for index in range(full_windows)
        ]

        if remainder > 0:
            tail_start = full_windows * window_samples
            tail_end = prepared.valid_samples

            absolute_threshold = int(round(0.1 * prepared.sample_rate))
            relative_threshold = int(round(0.25 * window_samples))
            merge_threshold = max(1, min(absolute_threshold, relative_threshold))

            if segment_ranges and remainder < merge_threshold:
                previous_start, _ = segment_ranges[-1]
                segment_ranges[-1] = (previous_start, tail_end)
            else:
                segment_ranges.append((tail_start, tail_end))

        segments = []

        for index, (start_sample, end_sample) in enumerate(segment_ranges):
            masked_waveform = prepared.waveform.clone()
            masked_waveform[..., start_sample:end_sample] = 0.0

            masked_result = detector.predict_waveform(masked_waveform)
            masked_probability = self._get_target_probability(masked_result, target_class)
            impact = baseline_probability - masked_probability

            segments.append(
                TemporalSegmentResponse(
                    index=index,
                    start=start_sample / prepared.sample_rate,
                    end=end_sample / prepared.sample_rate,
                    masked_probability=float(masked_probability),
                    impact=float(impact),
                )
            )

        total_analysis_time_ms = (time.perf_counter() - analysis_start) * 1000.0

        return TemporalAnalysisResponse(
            model_id=baseline.model_id,
            label=baseline.label,
            target_class=target_class,
            baseline_probability=float(baseline_probability),
            original_duration=float(prepared.original_duration_seconds),
            analysis_duration=float(prepared.analysis_duration_seconds),
            model_input_duration=float(prepared.model_input_duration_seconds),
            window_seconds=float(window_seconds),
            truncated=prepared.truncated,
            padded=prepared.padded,
            segments=segments,
            total_analysis_time_ms=float(total_analysis_time_ms),
        )

    @staticmethod
    def _get_target_probability(result: DetectionResult, target_class: str) -> float:
        if target_class == "real":
            return float(result.real_probability)
        if target_class == "fake":
            return float(result.fake_probability)
        raise ValueError(f"Unsupported target class: {target_class}")