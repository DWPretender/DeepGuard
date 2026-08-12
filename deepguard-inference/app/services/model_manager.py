from __future__ import annotations

import gc
from pathlib import Path
from threading import Lock, RLock
from typing import Any

import torch

from app.configs.model_registry import get_model_config, list_model_configs
from app.detectors.base_detector import DetectionResult
from app.detectors.generic_detector import GenericDetector
from app.schemas.temporal_analysis import TemporalAnalysisResponse
from app.services.temporal_occlusion import TemporalOcclusionAnalyzer


class ModelManager:
    """Manage registered detectors, cached model instances, inference locking, and explainability analysis."""

    def __init__(self, *, default_device: str = "cuda:0") -> None:
        self.default_device = self._resolve_device(default_device)
        self._detectors: dict[tuple[str, str], GenericDetector] = {}
        self._inference_locks: dict[tuple[str, str], Lock] = {}
        self._manager_lock = RLock()
        self._temporal_analyzer = TemporalOcclusionAnalyzer()

    @staticmethod
    def _resolve_device(device: str | torch.device) -> torch.device:
        device_text = str(device).lower()

        if device_text == "auto":
            return torch.device("cuda:0" if torch.cuda.is_available() else "cpu")

        resolved_device = torch.device(device)

        if resolved_device.type == "cuda" and not torch.cuda.is_available():
            raise RuntimeError(f"CUDA device '{resolved_device}' was requested, but CUDA is not available.")

        if resolved_device.type == "cuda":
            device_index = resolved_device.index if resolved_device.index is not None else 0
            if device_index >= torch.cuda.device_count():
                raise RuntimeError(f"CUDA device index {device_index} is invalid. Available CUDA device count: {torch.cuda.device_count()}.")
            return torch.device(f"cuda:{device_index}")

        return resolved_device

    def _make_key(self, model_id: str, device: str | torch.device) -> tuple[str, str]:
        resolved_device = self._resolve_device(device)
        return model_id, str(resolved_device)

    def get_detector(self, model_id: str, *, device: str | torch.device | None = None) -> GenericDetector:
        get_model_config(model_id)
        resolved_device = self.default_device if device is None else self._resolve_device(device)
        key = (model_id, str(resolved_device))

        with self._manager_lock:
            detector = self._detectors.get(key)
            if detector is None:
                detector = GenericDetector(model_id=model_id, device=resolved_device)
                self._detectors[key] = detector
                self._inference_locks[key] = Lock()

        return detector

    def predict(self, *, model_id: str, audio_path: str | Path, device: str | torch.device | None = None) -> DetectionResult:
        detector = self.get_detector(model_id, device=device)
        key = (detector.model_id, str(detector.device))

        with self._inference_locks[key]:
            return detector.predict(audio_path)

    def analyze_temporal(
        self,
        *,
        model_id: str,
        audio_path: str | Path,
        device: str | torch.device | None = None,
        window_seconds: float = 1.0,
    ) -> TemporalAnalysisResponse:
        detector = self.get_detector(model_id, device=device)
        key = (detector.model_id, str(detector.device))

        with self._inference_locks[key]:
            return self._temporal_analyzer.analyze(detector=detector,
                                                   audio_path=audio_path,
                                                   window_seconds=window_seconds)

    def list_models(self) -> list[dict[str, Any]]:
        models: list[dict[str, Any]] = []

        with self._manager_lock:
            for config in list_model_configs():
                loaded_devices = [device for (model_id, device), detector in self._detectors.items()
                                  if model_id == config.model_id and detector.is_loaded]
                models.append(
                    {
                        "model_id": config.model_id,
                        "display_name": config.display_name,
                        "loaded": bool(loaded_devices),
                        "loaded_devices": loaded_devices,
                        "sample_rate": config.sample_rate,
                        "output_type": config.output_type,
                    }
                )

        return models

    def unload(self, model_id: str, *, device: str | torch.device | None = None) -> bool:
        resolved_device = self.default_device if device is None else self._resolve_device(device)
        key = (model_id, str(resolved_device))

        with self._manager_lock:
            detector = self._detectors.pop(key, None)
            self._inference_locks.pop(key, None)

        if detector is None:
            return False

        detector.model = None
        del detector
        gc.collect()

        if resolved_device.type == "cuda":
            torch.cuda.empty_cache()

        return True

    def unload_all(self) -> None:
        with self._manager_lock:
            detectors = list(self._detectors.values())
            self._detectors.clear()
            self._inference_locks.clear()

        for detector in detectors:
            detector.model = None

        detectors.clear()
        gc.collect()

        if torch.cuda.is_available():
            torch.cuda.empty_cache()
