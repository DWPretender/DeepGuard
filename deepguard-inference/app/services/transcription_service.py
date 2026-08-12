from __future__ import annotations

import os
import time
from pathlib import Path
from threading import Lock, RLock

from faster_whisper import WhisperModel

from app.schemas.transcription import (
    TranscriptionResponse,
    TranscriptionSegmentResponse,
)


class TranscriptionService:
    """Lazy-load and reuse a faster-whisper model per inference device."""

    def __init__(self) -> None:
        self.model_name_or_path = os.getenv(
            "DEEPGUARD_ASR_MODEL",
            "./models/faster-whisper-base"
        )
        self._models: dict[str, WhisperModel] = {}
        self._locks: dict[str, Lock] = {}
        self._manager_lock = RLock()

    @staticmethod
    def _parse_device(device: str | None) -> tuple[str, int, str]:
        normalized = (device or "cuda:0").strip().lower()

        if normalized == "cpu":
            return "cpu", 0, "cpu"

        if normalized.startswith("cuda:"):
            try:
                index = int(normalized.split(":", 1)[1])
            except (TypeError, ValueError) as error:
                raise ValueError("device must be cpu or cuda:<index>.") from error

            if index < 0:
                raise ValueError("CUDA device index must be non-negative.")

            return "cuda", index, normalized

        raise ValueError("device must be cpu or cuda:<index>.")

    def _get_model(self, device: str | None) -> tuple[WhisperModel, Lock, str]:
        device_type, device_index, device_key = self._parse_device(device)

        with self._manager_lock:
            model = self._models.get(device_key)
            if model is None:
                compute_type = "float16" if device_type == "cuda" else "int8"
                model = WhisperModel(
                    self.model_name_or_path,
                    device=device_type,
                    device_index=device_index,
                    compute_type=compute_type,
                )
                self._models[device_key] = model
                self._locks[device_key] = Lock()

            return model, self._locks[device_key], device_key

    def transcribe(self, audio_path: str | Path, *, device: str | None = None) -> TranscriptionResponse:
        model, lock, device_key = self._get_model(device)
        start_time = time.perf_counter()

        with lock:
            raw_segments, info = model.transcribe(
                str(audio_path),
                beam_size=5,
                vad_filter=True,
                word_timestamps=False,
            )
            raw_segments = list(raw_segments)

        segments = [
            TranscriptionSegmentResponse(
                index=index,
                start=float(segment.start),
                end=float(segment.end),
                text=segment.text.strip(),
            )
            for index, segment in enumerate(raw_segments)
            if segment.text and segment.text.strip()
        ]

        full_text = " ".join(segment.text for segment in segments).strip()
        duration = max((segment.end for segment in segments), default=0.0)
        elapsed_ms = (time.perf_counter() - start_time) * 1000.0

        return TranscriptionResponse(
            text=full_text,
            language=str(info.language or "unknown"),
            language_probability=float(info.language_probability or 0.0),
            duration=float(duration),
            device=device_key,
            model=str(self.model_name_or_path),
            transcription_time_ms=float(elapsed_ms),
            segments=segments,
        )
