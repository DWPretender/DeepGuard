from __future__ import annotations

from dataclasses import dataclass
from typing import Literal

import torch


LabelName = Literal["real", "fake"]
OutputType = Literal["single_logit", "two_logits"]


@dataclass(frozen=True)
class BinaryPrediction:
    label: LabelName
    real_probability: float
    fake_probability: float
    raw_score: float


def convert_binary_output(
    output: torch.Tensor,
    *,
    output_type: OutputType,
    single_positive_label: LabelName = "fake",
    two_logit_class_order: tuple[LabelName, LabelName] = ("fake", "real"),
    threshold: float = 0.5
) -> BinaryPrediction:
    """
    Convert model-specific binary outputs into a unified result.

    Supported outputs:
    - single_logit: [B], [B, 1]
    - two_logits: [B, 2]
    """
    if not isinstance(output, torch.Tensor):
        raise TypeError(f"Model output must be a torch.Tensor, received {type(output).__name__}.")

    output = output.detach().float().cpu()

    if output_type == "single_logit":
        flattened = output.reshape(-1)

        if flattened.numel() != 1:
            raise ValueError(f"Single-logit inference currently expects one sample, "
                             f"but received shape {tuple(output.shape)}.")

        raw_score = flattened[0].item()
        positive_probability = torch.sigmoid(flattened[0]).item()

        if single_positive_label == "fake":
            fake_probability = positive_probability
            real_probability = 1.0 - positive_probability

            label: LabelName = ("fake" if positive_probability >= threshold else "real")
        else:
            real_probability = positive_probability
            fake_probability = 1.0 - positive_probability

            label = ("real" if positive_probability >= threshold else "fake")

    elif output_type == "two_logits":
        if output.ndim == 1:
            output = output.unsqueeze(0)

        if output.ndim != 2 or output.shape != (1, 2):
            raise ValueError(f"Two-logit inference expects shape [1, 2], but received {tuple(output.shape)}.")

        probabilities = torch.softmax(output[0], dim=-1)
        probability_map = {class_name: probabilities[index].item() for index, class_name in enumerate(two_logit_class_order)}

        real_probability = probability_map["real"]
        fake_probability = probability_map["fake"]
        # raw_score = output[0].max().item()

        fake_index = two_logit_class_order.index("fake")
        real_index = two_logit_class_order.index("real")
        raw_score = (output[0, fake_index] - output[0, real_index]).item()
        label = ("fake"  if fake_probability >= real_probability else "real")
    else:
        raise ValueError(f"Unsupported output type: {output_type}")

    return BinaryPrediction(
        label=label,
        real_probability=float(real_probability),
        fake_probability=float(fake_probability),
        raw_score=float(raw_score),
    )