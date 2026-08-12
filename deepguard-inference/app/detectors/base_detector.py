from __future__ import annotations
from abc import ABC, abstractmethod
from dataclasses import dataclass
from pathlib import Path
import torch

@dataclass(frozen=True)
class DetectionResult:
    model_id: str
    label: str
    real_probability: float
    fake_probability: float
    raw_score: float
    device: str
    inference_time_ms: float


class BaseDetector(ABC):
    def __init__(self, *, model_id: str, checkpoint_path: str | Path, device: str | torch.device) -> None:
        self.model_id = model_id
        self.checkpoint_path = Path(checkpoint_path)
        self.device = torch.device(device)
        self.model: torch.nn.Module | None = None

    @abstractmethod
    def load(self) -> None:
        """Build the model and load its trained checkpoint."""

    @abstractmethod
    def predict(self, audio_path: str | Path) -> DetectionResult:
        """Run one-audio inference and return a unified result."""

    @property
    def is_loaded(self) -> bool:
        return self.model is not None

    def ensure_loaded(self) -> None:
        if not self.is_loaded:
            self.load()