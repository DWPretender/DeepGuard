from __future__ import annotations

import importlib
import time
from argparse import Namespace
from collections.abc import Mapping
from pathlib import Path
from typing import Any

import torch
import torch.nn as nn

from app.audio.preprocessing import PreparedAudio, load_audio_with_metadata
from app.configs.model_registry import get_model_config
from app.detectors.base_detector import BaseDetector, DetectionResult
from app.utils.binary_output import convert_binary_output
from app.utils.checkpoint_loader import load_checkpoint_state_dict


class GenericDetector(BaseDetector):
    """Configuration-driven generic audio deepfake detector."""

    def __init__(self, *, model_id: str, device: str | torch.device = "cuda:0") -> None:
        self.config = get_model_config(model_id)
        self._warmed_up = False
        super().__init__(model_id=self.config.model_id, checkpoint_path=self.config.checkpoint_path, device=device)

    def _import_model_class(self) -> type[nn.Module]:
        try:
            module = importlib.import_module(self.config.module_path)
        except ImportError as error:
            raise ImportError(f"Failed to import module '{self.config.module_path}' for model '{self.model_id}'.") from error

        try:
            model_class = getattr(module, self.config.class_name)
        except AttributeError as error:
            raise ImportError(f"Class '{self.config.class_name}' was not found in module '{self.config.module_path}'.") from error

        if not isinstance(model_class, type):
            raise TypeError(f"'{self.config.class_name}' in '{self.config.module_path}' is not a class.")

        if not issubclass(model_class, nn.Module):
            raise TypeError(f"'{self.config.class_name}' must inherit from torch.nn.Module.")

        return model_class

    def build_model(self) -> nn.Module:
        model_class = self._import_model_class()
        kwargs: dict[str, Any] = dict(self.config.init_kwargs)
        kwargs["args"] = Namespace(**self.config.namespace_args) if self.config.namespace_args is not None else None

        if self.config.pass_device:
            kwargs["device"] = self.device

        try:
            return model_class(**kwargs)
        except TypeError as error:
            raise TypeError(f"Failed to instantiate model '{self.model_id}'. Constructor arguments: {kwargs}") from error

    def load(self) -> None:
        if not self.checkpoint_path.is_file():
            raise FileNotFoundError(f"Checkpoint not found for model '{self.model_id}': {self.checkpoint_path}")

        print(f"Loading model: {self.model_id}")
        print(f"Module: {self.config.module_path}")
        print(f"Class: {self.config.class_name}")
        print(f"Checkpoint: {self.checkpoint_path}")
        print(f"Device: {self.device}")

        model = self.build_model()
        state_dict = load_checkpoint_state_dict(self.checkpoint_path, trusted_pytorch_checkpoint=True)
        load_result = model.load_state_dict(state_dict, strict=True)

        if load_result.missing_keys:
            raise RuntimeError(f"Missing checkpoint keys for '{self.model_id}': {load_result.missing_keys}")

        if load_result.unexpected_keys:
            raise RuntimeError(f"Unexpected checkpoint keys for '{self.model_id}': {load_result.unexpected_keys}")

        model.to(self.device)
        model.eval()
        self.model = model
        print(f"Model loaded successfully: {self.model_id}")

    def prepare_audio(self, audio_path: str | Path) -> PreparedAudio:
        prepared = load_audio_with_metadata(
            audio_path,
            target_sample_rate=self.config.sample_rate,
            target_length=self.config.target_length,
            padding_mode=self.config.padding_mode,
        )
        waveform = prepared.waveform.to(self.device, dtype=torch.float32)

        if waveform.ndim != 2:
            raise ValueError(f"Expected prepared waveform shape [B, T], received {tuple(waveform.shape)}.")

        return PreparedAudio(
            waveform=waveform,
            sample_rate=prepared.sample_rate,
            original_sample_rate=prepared.original_sample_rate,
            original_duration_seconds=prepared.original_duration_seconds,
            valid_samples=prepared.valid_samples,
            total_samples=prepared.total_samples,
            truncated=prepared.truncated,
            padded=prepared.padded,
        )

    def _forward_model(self, waveform: torch.Tensor) -> Any:
        assert self.model is not None
        return self.model(waveform)

    def _extract_logits(self, model_output: Any) -> torch.Tensor:
        if isinstance(model_output, torch.Tensor):
            return model_output

        if isinstance(model_output, Mapping):
            for key in ("logits", "output", "outputs", "score", "scores"):
                value = model_output.get(key)
                if isinstance(value, torch.Tensor):
                    return value

            tensor_values = [value for value in model_output.values() if isinstance(value, torch.Tensor)]
            if len(tensor_values) == 1:
                return tensor_values[0]

            raise ValueError(f"Could not determine logits from dictionary output for model '{self.model_id}'"
                             f". Available keys: {list(model_output.keys())}")

        if isinstance(model_output, (tuple, list)):
            tensor_values = [value for value in model_output if isinstance(value, torch.Tensor)]
            if not tensor_values:
                raise ValueError(f"No tensor was found in the tuple/list output of model '{self.model_id}'.")
            return tensor_values[-1]

        raise TypeError(f"Unsupported output type from model '{self.model_id}': {type(model_output).__name__}")

    def _warm_up_if_needed(self, waveform: torch.Tensor) -> None:
        if self._warmed_up:
            return

        with torch.inference_mode():
            _ = self._forward_model(waveform)

        if self.device.type == "cuda":
            torch.cuda.synchronize(self.device)

        self._warmed_up = True

    def predict(self, audio_path: str | Path) -> DetectionResult:
        prepared = self.prepare_audio(audio_path)
        return self.predict_waveform(prepared.waveform)

    def predict_waveform(self, waveform: torch.Tensor) -> DetectionResult:
        self.ensure_loaded()

        if self.model is None:
            raise RuntimeError(f"Model '{self.model_id}' was not loaded.")

        if not isinstance(waveform, torch.Tensor):
            raise TypeError(f"waveform must be a torch.Tensor, received {type(waveform).__name__}.")

        if waveform.ndim != 2:
            raise ValueError(f"Expected waveform shape [B, T], received {tuple(waveform.shape)}.")

        waveform = waveform.to(self.device, dtype=torch.float32)
        self._warm_up_if_needed(waveform)

        if self.device.type == "cuda":
            torch.cuda.synchronize(self.device)

        start_time = time.perf_counter()

        with torch.inference_mode():
            model_output = self._forward_model(waveform)

        if self.device.type == "cuda":
            torch.cuda.synchronize(self.device)

        inference_time_ms = (time.perf_counter() - start_time) * 1000.0
        logits = self._extract_logits(model_output)
        prediction = convert_binary_output(
            logits,
            output_type=self.config.output_type,
            single_positive_label=self.config.positive_label or "fake",
            two_logit_class_order=self.config.class_order or ("fake", "real"),
            threshold=self.config.threshold,
        )

        return DetectionResult(
            model_id=self.model_id,
            label=prediction.label,
            real_probability=prediction.real_probability,
            fake_probability=prediction.fake_probability,
            raw_score=prediction.raw_score,
            device=str(self.device),
            inference_time_ms=float(inference_time_ms),
        )
