from __future__ import annotations
import warnings
warnings.filterwarnings("ignore", category=UserWarning)
import time
from pathlib import Path

import torch
from app.utils.checkpoint_loader import load_checkpoint_state_dict
from app.audio.preprocessing import load_audio
# from external.model.Wav2Vec_Conformer import Model
from external.model.WavLM_Nes2NetX import WavLM_Nes2Net_noRes_w_allT as Model
from argparse import Namespace

CHECKPOINT_PATH = Path(
    # "DeepGuard/checkpoint/XLSR+Mamba/model.safetensors"
    # "DeepGuard/checkpoint/Wav2Vec+Conformer/Wav2Vec+SLS.pth"
)

AUDIO_PATH = Path(
    ".5_3099_20170702161324_ogg.wav"
    # ".SSB07370032_straight_m4a.wav"
)


def extract_logits(output: object) -> torch.Tensor:
    """
    Adjust this function according to the actual forward output.
    """
    if isinstance(output, torch.Tensor):
        return output

    if isinstance(output, tuple):
        # 根据真实返回顺序修改。
        return output[-1]

    if isinstance(output, dict):
        if "logits" not in output:
            raise KeyError(f"Model output has no 'logits' key: {output.keys()}")
        return output["logits"]

    raise TypeError(f"Unsupported model output type: {type(output).__name__}")


def build_model(device) -> torch.nn.Module:
    args = Namespace(
        agg="SEA",
        dilation=1,
        pool_func="mean",
        SE_ratio=[1],
        Nes_ratio=[8, 8]
    )
    device = device
    return Model(args=args, device=device)


def main() -> None:
    device = torch.device("cuda:0" if torch.cuda.is_available() else "cpu")

    print(f"Using device: {device}")

    model = build_model(device=device)
    state_dict = load_checkpoint_state_dict(str(CHECKPOINT_PATH), trusted_pytorch_checkpoint=True)
    model.load_state_dict(state_dict, strict=True)

    model.to(device)
    model.eval()

    waveform = load_audio(
        AUDIO_PATH,
        target_sample_rate=16000,
        target_length=32000,   # 改成原测试代码中的长度
        padding_mode="zero",
    )

    print(f"Input shape: {tuple(waveform.shape)}")
    print(f"Input dtype: {waveform.dtype}")

    waveform = waveform.to(device)

    if device.type == "cuda":
        torch.cuda.synchronize()

    # start_time = time.perf_counter()

    with torch.inference_mode():
        _ = model(waveform)

    torch.cuda.synchronize()
    start_time = time.perf_counter()

    with torch.inference_mode():
        output = model(waveform)
        logits = extract_logits(output)
        probabilities = torch.softmax(logits, dim=-1)

    if device.type == "cuda":
        torch.cuda.synchronize()

    inference_time_ms = (time.perf_counter() - start_time) * 1000

    # print("Logits:", logits.detach().cpu())
    # print("Probabilities:", probabilities.detach().cpu())
    # print(f"Inference time: {inference_time_ms:.2f} ms")

    # real_probability = probabilities[0, 1].item()
    # fake_probability = probabilities[0, 0].item()

    # predicted_label = ("fake" if fake_probability >= real_probability else "real")
    # print(f"Prediction: {predicted_label}")
    # print(f"Real probability: {real_probability:.4f}")
    # print(f"Fake probability: {fake_probability:.4f}")
    logit = logits.reshape(-1)[0]

    negative_probability = torch.sigmoid(logit).item()

    # 根据训练标签定义进行映射
    real_probability = 1.0 - negative_probability
    fake_probability = negative_probability

    prediction = (
        "fake"
        if fake_probability >= real_probability
        else "real"
    )

    print(f"Logit: {logit.item():.4f}")
    print(f"Prediction: {prediction}")
    print(f"Real probability: {real_probability:.4f}")
    print(f"Fake probability: {fake_probability:.4f}")


if __name__ == "__main__":
    main()