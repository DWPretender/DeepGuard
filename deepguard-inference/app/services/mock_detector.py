import hashlib
from typing import Literal
# from app.schemas import ModelPrediction


def _generate_probability(audio_bytes: bytes, model_id: str) -> float:
    """
    Generate a deterministic mock probability.

    The same audio and model always produce the same result,
    which makes frontend debugging reproducible.
    """
    digest = hashlib.sha256(audio_bytes + model_id.encode("utf-8")).digest()

    raw_score = int.from_bytes(digest[:4], byteorder="big") / (2**32 - 1)

    # Avoid visually uninteresting probabilities too close to 0 or 1.
    fake_probability = 0.05 + raw_score * 0.90

    return round(fake_probability, 4)


def run_mock_detection(
    audio_bytes: bytes,
    model_id: str,
    model_name: str,
    requested_device: Literal["auto", "cpu", "gpu"],
) -> ModelPrediction:
    """
    Simulate one model inference result.

    No real neural network is loaded at this stage.
    """
    fake_probability = _generate_probability(audio_bytes, model_id)
    real_probability = round(1.0 - fake_probability, 4)

    label: Literal["real", "fake"] = (
        "fake" if fake_probability >= real_probability else "real"
    )

    # This is only a mock service.
    # Real CUDA availability will be checked after PyTorch is connected.
    resolved_device: Literal["cpu", "gpu"] = (
        "gpu" if requested_device == "gpu" else "cpu"
    )

    model_delay = {
        "xlsr-mamba": 312.6,
        "wav2vec-xls": 275.8,
        "wav2vec-conformer": 298.4,
    }

    return ModelPrediction(
        model_id=model_id,
        model_name=model_name,
        label=label,
        real_probability=real_probability,
        fake_probability=fake_probability,
        requested_device=requested_device,
        resolved_device=resolved_device,
        inference_time_ms=model_delay.get(model_id, 300.0),
        execution_mode="mock",
    )