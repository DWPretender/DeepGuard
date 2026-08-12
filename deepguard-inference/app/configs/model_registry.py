from __future__ import annotations
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Literal


LabelName = Literal["real", "fake"]
OutputType = Literal['single_logit', 'two_logits']
PaddingMode = Literal["none", "zero", "repeat"]

@dataclass(frozen=True)
class ModelConfig:
    model_id: str # 对外使用的唯一模型标识
    display_name: str # 网页展示名称
    module_path: str # 模型导入的包名：external.model.
    class_name: str
    checkpoint_path: str

    init_kwargs: dict[str, Any] = field(default_factory=dict)
    namespace_args: dict[str, Any] | None = None # 有些旧模型要求 argparse.Namespace
    pass_device: bool = False     # 是否在构造模型时传入 device

    # 音频预处理配置
    sample_rate: int = 16000
    target_length: int | None = None
    padding_mode: PaddingMode = "none"

    output_type: OutputType = "two_logits"
    positive_label: LabelName | None = None
    class_order: tuple[LabelName, LabelName] | None = None
    threshold: float = 0.5


MODEL_REGISTRY: dict[str, ModelConfig] = {
    "xlsr-mamba": ModelConfig(
        model_id="xlsr-mamba",
        display_name="XLS-R+Mamba",
        module_path="external.model.Wav2Vec_Mamba",
        class_name="Model",
        checkpoint_path=Path("DeepGuard/checkpoint/XLSR+Mamba/XLSR+Mamba.safetensors"),
        init_kwargs={},
        namespace_args=None,
        pass_device=True,
        sample_rate=16000,
        target_length=64640,
        padding_mode="zero",
        output_type="two_logits",
        positive_label=None,
        class_order=("fake", "real"),
        threshold=0.5,
    ),

    "wavlm-nes2net": ModelConfig(
        model_id="wavlm-nes2net",
        display_name="WavLM+Nes2Net",
        module_path="external.model.WavLM_Nes2Net",
        class_name="WavLM_Nes2Net_noRes",
        checkpoint_path=Path("DeepGuard/checkpoint/WavLM+Nes2Net/WavLM+Nes2Net.pt"),
        init_kwargs={},
        namespace_args={
            "agg": "SEA",
            "dilation": 1,
            "pool_func": "mean",
            "SE_ratio": [1],
            "Nes_ratio": [8, 8],
        },
        pass_device=True,
        sample_rate=16000,
        target_length=64000,
        padding_mode="zero",
        output_type="single_logit",
        positive_label="real",
        class_order=None,
        threshold=0.5,
    ),

    "wavlm-nes2netx": ModelConfig(
            model_id="wavlm-nes2netx",
            display_name="WavLM+Nes2NetX",
            module_path="external.model.WavLM_Nes2NetX",
            class_name="WavLM_Nes2Net_noRes_w_allT",
            checkpoint_path=Path("DeepGuard/checkpoint/WavLM+Nes2NetX/WavLM+Nes2NetX.pt"),
            init_kwargs={},
            namespace_args={
                "agg": "SEA",
                "dilation": 1,
                "pool_func": "mean",
                "SE_ratio": [1],
                "Nes_ratio": [8, 8],
            },
            pass_device=True,
            sample_rate=16000,
            target_length=64000,
            padding_mode="zero",
            output_type="single_logit",
            positive_label="real",
            class_order=None,
            threshold=0.5,
        ),

    "wav2vec-aasist": ModelConfig(
        model_id="wav2vec-aasist",
        display_name="Wav2Vec+AASIST",
        module_path="external.model.Wav2Vec_AASIST",
        class_name="Model",
        checkpoint_path=Path("DeepGuard/checkpoint/Wav2Vec+AASIST/Wav2Vec+AASIST.pth"),
        init_kwargs={},
        namespace_args=None,
        pass_device=True,
        sample_rate=16000,
        target_length=64640,
        padding_mode="zero",
        output_type="two_logits",
        positive_label=None,
        class_order=("fake", "real"),
        threshold=0.5,
    ),

    "wav2vec-sls": ModelConfig(
        model_id="wav2vec-sls",
        display_name="Wav2Vec+SLS",
        module_path="external.model.Wav2Vec_SLS",
        class_name="Model",
        checkpoint_path=Path("DeepGuard/checkpoint/Wav2Vec+SLS/Wav2Vec+SLS.pth"),
        init_kwargs={},
        namespace_args=None,
        pass_device=True,
        sample_rate=16000,
        target_length=64640,
        padding_mode="zero",
        output_type="two_logits",
        positive_label=None,
        class_order=("fake", "real"),
        threshold=0.5,
    ),

    # "wav2vec-conformer": ModelConfig(
    #     model_id="wav2vec-conformer",
    #     display_name="Wav2Vec+Conformer",
    #     module_path="external.model.Wav2Vec_Conformer",
    #     class_name="Model",
    #     checkpoint_path=Path("DeepGuard/checkpoint/Wav2Vec+Conformer/Wav2Vec+Conformer.pth"),
    #     init_kwargs={},
    #     namespace_args=None,
    #     pass_device=True,
    #     sample_rate=16000,
    #     target_length=64640,
    #     padding_mode="zero",
    #     output_type="two_logits",
    #     positive_label=None,
    #     class_order=("fake", "real"),
    #     threshold=0.5,
    # ),

    "aasist": ModelConfig(
        model_id="aasist",
        display_name="AASIST",
        module_path="external.model.AASIST",
        class_name="Model",
        checkpoint_path=Path("DeepGuard/checkpoint/AASIST/AASIST.pth"),
        init_kwargs={},
        namespace_args=None,
        pass_device=True,
        sample_rate=16000,
        target_length=64640,
        padding_mode="zero",
        output_type="two_logits",
        positive_label=None,
        class_order=("fake", "real"),
        threshold=0.5,
    ),

    "rawnet2": ModelConfig(
        model_id="rawnet2",
        display_name="RawNet2",
        module_path="external.model.RawNet2",
        class_name="Model",
        checkpoint_path=Path("DeepGuard/checkpoint/RawNet2/RawNet2.pth"),
        init_kwargs={},
        namespace_args=None,
        pass_device=True,
        sample_rate=16000,
        target_length=64640,
        padding_mode="zero",
        output_type="two_logits",
        positive_label=None,
        class_order=("fake", "real"),
        threshold=0.5,
    ),
}


def get_model_config(model_id: str) -> ModelConfig:
    """根据模型 ID 获取配置。"""
    try:
        return MODEL_REGISTRY[model_id]
    except KeyError as error:
        available_models = ", ".join(sorted(MODEL_REGISTRY.keys()))
        raise ValueError(f"Unknown model ID: {model_id}. Available models: {available_models}") from error


def list_model_configs() -> list[ModelConfig]:
    """返回所有已注册模型配置。"""
    return list(MODEL_REGISTRY.values())