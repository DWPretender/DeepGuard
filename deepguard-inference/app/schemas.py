from typing import Literal
from pydantic import BaseModel, Field


class ModelInfo(BaseModel):
    """Available detection model."""

    model_id: str
    model_name: str
    description: str
    available: bool = True


class ModelPrediction(BaseModel):
    """Prediction result produced by one detector."""

    model_id: str
    model_name: str

    label: Literal["real", "fake"]

    real_probability: float = Field(ge=0.0, le=1.0)
    fake_probability: float = Field(ge=0.0, le=1.0)

    requested_device: Literal["auto", "cpu", "gpu"]
    resolved_device: Literal["cpu", "gpu"]

    inference_time_ms: float = Field(ge=0.0)
    execution_mode: Literal["mock", "real"]


class DetectionResponse(BaseModel):
    """Complete response for one uploaded audio file."""

    filename: str
    results: list[ModelPrediction]