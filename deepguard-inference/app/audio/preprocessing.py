from __future__ import annotations
import torch
import torchaudio
import torch.nn.functional as F
from dataclasses import dataclass
from pathlib import Path
from typing import Literal
from app.core.exception import AudioDecodeError


@dataclass(frozen=True)
class PreparedAudio:
    waveform: torch.Tensor
    sample_rate: int
    original_sample_rate: int
    original_duration_seconds: float
    valid_samples: int
    total_samples: int
    truncated: bool
    padded: bool

    @property
    def analysis_duration_seconds(self) -> float:
        return self.valid_samples / self.sample_rate

    @property
    def model_input_duration_seconds(self) -> float:
        return self.total_samples / self.sample_rate


def preprocess_audio(x: torch.Tensor) -> torch.Tensor:
    x = torchaudio.compliance.kaldi.fbank(
        x,
        htk_compat=True,
        sample_frequency=16000,
        use_energy=False,
        window_type="hanning",
        num_mel_bins=128,
        dither=0.0,
        frame_shift=10,
    )
    return x.view(1, x.shape[0], x.shape[1])


def load_audio(
    audio_path: str | Path,
    *,
    target_sample_rate: int = 16000,
    target_length: int | None = None,
    padding_mode: Literal["zero", "repeat"] = "zero",
) -> torch.Tensor:
    prepared = load_audio_with_metadata(
        audio_path,
        target_sample_rate=target_sample_rate,
        target_length=target_length,
        padding_mode=padding_mode,
    )
    return prepared.waveform


def load_audio_with_metadata(
    audio_path: str | Path,
    *,
    target_sample_rate: int = 16000,
    target_length: int | None = None,
    padding_mode: Literal["zero", "repeat"] = "zero",
) -> PreparedAudio:
    path = Path(audio_path).expanduser().resolve()

    if not path.is_file():
        raise FileNotFoundError(f"Audio file not found: {path}")

    try:
        waveform, original_sample_rate = torchaudio.load(path)
    except Exception as exc:
        raise AudioDecodeError(f"Unable to decode audio file: {exc}") from exc

    if waveform.numel() == 0:
        raise ValueError(f"Audio file is empty: {path}")

    original_duration_seconds = waveform.shape[-1] / original_sample_rate

    if waveform.shape[0] > 1:
        waveform = waveform.mean(dim=0, keepdim=True)

    if original_sample_rate != target_sample_rate:
        waveform = torchaudio.functional.resample(
            waveform,
            orig_freq=original_sample_rate,
            new_freq=target_sample_rate,
        )

    waveform = waveform.to(torch.float32)
    resampled_length = waveform.shape[-1]
    truncated = False
    padded = False

    if target_length is None:
        valid_samples = resampled_length
    else:
        valid_samples = min(resampled_length, target_length)
        truncated = resampled_length > target_length
        padded = resampled_length < target_length
        waveform = _adjust_length(waveform, target_length=target_length, padding_mode=padding_mode)

    waveform = waveform.squeeze(0).unsqueeze(0)

    return PreparedAudio(
        waveform=waveform,
        sample_rate=target_sample_rate,
        original_sample_rate=original_sample_rate,
        original_duration_seconds=float(original_duration_seconds),
        valid_samples=valid_samples,
        total_samples=waveform.shape[-1],
        truncated=truncated,
        padded=padded,
    )


def _adjust_length(
    waveform: torch.Tensor,
    *,
    target_length: int,
    padding_mode: Literal["zero", "repeat"],
) -> torch.Tensor:
    current_length = waveform.shape[-1]

    if current_length == target_length:
        return waveform

    if current_length > target_length:
        return waveform[..., :target_length]

    padding_length = target_length - current_length

    if padding_mode == "zero":
        return F.pad(waveform, pad=(0, padding_length), mode="constant", value=0.0)

    if padding_mode == "repeat":
        if current_length == 0:
            raise ValueError("Cannot repeat-pad an empty waveform.")

        repeat_count = (target_length + current_length - 1) // current_length
        return waveform.repeat(1, repeat_count)[..., :target_length]

    raise ValueError(f"Unsupported padding mode: {padding_mode}")
