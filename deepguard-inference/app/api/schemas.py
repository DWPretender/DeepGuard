from __future__ import annotations
from typing import Literal
from pydantic import BaseModel, Field

class HealthResponse(BaseModel):
    status: Literal["ok"]
    service: str
    device: str

class ModelInfoResponse(BaseModel):
    model_id: str
    display_name: str
    loaded: bool
    loaded_devices: list[str]
    sample_rate: int
    output_type: str


class DetectionResponse(BaseModel):
    model_id: str
    label: Literal["real", "fake"]

    real_probability: float = Field(ge=0.0, le=1.0)
    fake_probability: float = Field(ge=0.0, le=1.0)

    raw_score: float
    device: str

    inference_time_ms: float = Field(ge=0.0)

    filename: str
    execution_mode: Literal["real"] = "real"