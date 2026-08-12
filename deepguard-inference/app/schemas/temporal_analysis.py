from __future__ import annotations

from pydantic import BaseModel


class TemporalSegmentResponse(BaseModel):
    index: int
    start: float
    end: float
    masked_probability: float
    impact: float


class TemporalAnalysisResponse(BaseModel):
    model_id: str
    label: str
    target_class: str
    baseline_probability: float
    original_duration: float
    analysis_duration: float
    model_input_duration: float
    window_seconds: float
    truncated: bool
    padded: bool
    segments: list[TemporalSegmentResponse]
    total_analysis_time_ms: float
