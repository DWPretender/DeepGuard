from __future__ import annotations

from pathlib import Path

import torch
from safetensors.torch import load_file
from external.model.Wav2Vec_Mamba import Model


CHECKPOINT_PATH = Path("DeepGuard/checkpoint/XLSR+Mamba/model.safetensors")


def build_model() -> torch.nn.Module:
    """
    必须使用与训练阶段完全一致的初始化方式。

    下面的 Model() 只是占位写法，需要根据
    Wav2Vec_Mamba.py 中的 __init__ 参数进行修改。
    """
    args = None
    device = 0
    model = Model(args=args, device=device)
    return model


def main() -> None:
    if not CHECKPOINT_PATH.is_file():
        raise FileNotFoundError(
            f"Checkpoint not found: {CHECKPOINT_PATH}"
        )

    print("Building model...")
    model = build_model()

    print("Loading safetensors checkpoint...")
    state_dict = load_file(
        str(CHECKPOINT_PATH),
        device="cpu",
    )

    print(f"Checkpoint tensor count: {len(state_dict)}")
    print(f"Model tensor count: {len(model.state_dict())}")

    load_result = model.load_state_dict(
        state_dict,
        strict=False,
    )

    print("\nMissing keys:")
    if load_result.missing_keys:
        for key in load_result.missing_keys:
            print(f"  {key}")
    else:
        print("  None")

    print("\nUnexpected keys:")
    if load_result.unexpected_keys:
        for key in load_result.unexpected_keys:
            print(f"  {key}")
    else:
        print("  None")

    if load_result.missing_keys or load_result.unexpected_keys:
        print(
            "\nThe checkpoint and model structure do not fully match. "
            "Do not perform formal inference yet."
        )
        return

    model.eval()

    print("\nCheckpoint loaded successfully.")
    print("Model is ready for inference.")


if __name__ == "__main__":
    main()