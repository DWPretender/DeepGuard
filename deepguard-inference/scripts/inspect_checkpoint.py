from __future__ import annotations

import argparse
import sys
from collections.abc import Mapping
from pathlib import Path
from typing import Any

import torch


PYTORCH_SUFFIXES = {".pth", ".pt", ".ckpt", ".bin"}
SAFETENSORS_SUFFIXES = {".safetensors"}

STATE_DICT_CANDIDATE_KEYS = (
    "state_dict",
    "model_state_dict",
    "model",
    "net",
    "network",
    "model_state",
    "weights",
    "module",
)


def format_size(size_bytes: int) -> str:
    """Convert bytes to a readable size."""
    size_mb = size_bytes / (1024 ** 2)

    if size_mb < 1024:
        return f"{size_mb:.2f} MB"

    return f"{size_mb / 1024:.2f} GB"


def is_state_dict(obj: Any) -> bool:
    """
    Determine whether an object resembles a PyTorch state_dict.

    A state_dict is normally a mapping from parameter names to tensors.
    """
    if not isinstance(obj, Mapping) or not obj:
        return False

    tensor_count = sum(
        isinstance(value, torch.Tensor)
        for value in obj.values()
    )

    return tensor_count > 0 and tensor_count == len(obj)


def print_tensor_info(
    name: str,
    tensor: torch.Tensor,
) -> None:
    """Print one tensor's name, shape and dtype."""
    print(
        f"  {name:<90} "
        f"shape={str(tuple(tensor.shape)):<24} "
        f"dtype={tensor.dtype}"
    )


def print_state_dict(
    state_dict: Mapping[str, torch.Tensor],
    *,
    title: str,
    max_keys: int,
) -> None:
    """Print a summary of a detected state_dict."""
    keys = list(state_dict.keys())

    total_parameters = sum(
        tensor.numel()
        for tensor in state_dict.values()
        if isinstance(tensor, torch.Tensor)
    )

    print(f"\n{'=' * 100}")
    print(title)
    print(f"{'=' * 100}")
    print(f"Tensor count: {len(keys)}")
    print(f"Total parameter elements: {total_parameters:,}")
    print("\nParameter keys:")

    for key in keys[:max_keys]:
        value = state_dict[key]

        if isinstance(value, torch.Tensor):
            print_tensor_info(key, value)
        else:
            print(f"  {key:<90} type={type(value).__name__}")

    remaining = len(keys) - max_keys

    if remaining > 0:
        print(f"\n... {remaining} additional keys were omitted.")


def print_mapping_summary(
    mapping: Mapping[str, Any],
    *,
    title: str,
    max_keys: int,
) -> None:
    """Print the top-level structure of a checkpoint mapping."""
    keys = list(mapping.keys())

    print(f"\n{'=' * 100}")
    print(title)
    print(f"{'=' * 100}")
    print(f"Key count: {len(keys)}")
    print("\nTop-level keys:")

    for key in keys[:max_keys]:
        value = mapping[key]

        if isinstance(value, torch.Tensor):
            print(
                f"  {key:<50} "
                f"Tensor shape={tuple(value.shape)}, "
                f"dtype={value.dtype}"
            )
        elif isinstance(value, Mapping):
            print(
                f"  {key:<50} "
                f"{type(value).__name__}, "
                f"nested keys={len(value)}"
            )
        elif isinstance(value, (list, tuple)):
            print(
                f"  {key:<50} "
                f"{type(value).__name__}, "
                f"length={len(value)}"
            )
        else:
            print(
                f"  {key:<50} "
                f"type={type(value).__name__}"
            )

    remaining = len(keys) - max_keys

    if remaining > 0:
        print(f"\n... {remaining} additional top-level keys were omitted.")


def inspect_loaded_pytorch_object(
    checkpoint: Any,
    *,
    max_keys: int,
) -> None:
    """Inspect an object returned by torch.load()."""
    print(f"\nRoot object type: {type(checkpoint).__name__}")

    # Case 1: checkpoint is an entire nn.Module object.
    if isinstance(checkpoint, torch.nn.Module):
        print(
            "This checkpoint contains a complete torch.nn.Module object."
        )
        print(f"Model class: {checkpoint.__class__.__name__}")
        print(f"Model module: {checkpoint.__class__.__module__}")

        print_state_dict(
            checkpoint.state_dict(),
            title="State dict extracted from complete model object",
            max_keys=max_keys,
        )
        return

    # Case 2: checkpoint itself is a state_dict.
    if is_state_dict(checkpoint):
        print_state_dict(
            checkpoint,
            title="Checkpoint itself is a state_dict",
            max_keys=max_keys,
        )
        return

    # Case 3: normal training checkpoint dictionary.
    if isinstance(checkpoint, Mapping):
        print_mapping_summary(
            checkpoint,
            title="Checkpoint structure",
            max_keys=max_keys,
        )

        found_state_dict = False

        for candidate_key in STATE_DICT_CANDIDATE_KEYS:
            candidate_value = checkpoint.get(candidate_key)

            if is_state_dict(candidate_value):
                print_state_dict(
                    candidate_value,
                    title=(
                        "Detected state_dict under checkpoint key: "
                        f"'{candidate_key}'"
                    ),
                    max_keys=max_keys,
                )
                found_state_dict = True

        if not found_state_dict:
            print(
                "\nNo obvious state_dict was detected under the common "
                "checkpoint keys."
            )
            print(
                "Check the top-level structure above and identify which "
                "field contains the model parameters."
            )

        return

    print(
        "\nThe loaded object is neither a mapping nor a torch.nn.Module."
    )
    print(
        "It may use a custom checkpoint format or require the original "
        "project classes."
    )


def load_pytorch_checkpoint(
    path: Path,
    *,
    unsafe_full_load: bool,
) -> Any:
    """Load a PyTorch checkpoint safely when possible."""
    if unsafe_full_load:
        print(
            "\nWarning: loading with weights_only=False. "
            "Only do this for a checkpoint that you trust."
        )

        try:
            return torch.load(
                path,
                map_location="cpu",
                weights_only=False,
            )
        except TypeError:
            # Compatibility with older PyTorch releases.
            return torch.load(
                path,
                map_location="cpu",
            )

    try:
        return torch.load(
            path,
            map_location="cpu",
            weights_only=True,
        )
    except TypeError:
        # Older PyTorch versions may not support weights_only.
        print(
            "\nCurrent PyTorch does not support the weights_only argument. "
            "Falling back to the legacy torch.load behavior."
        )
        return torch.load(
            path,
            map_location="cpu",
        )
    except Exception as exc:
        raise RuntimeError(
            "The PyTorch checkpoint could not be loaded with "
            "weights_only=True.\n"
            "Possible reasons:\n"
            "1. The checkpoint contains a complete model object.\n"
            "2. The checkpoint contains argparse.Namespace or custom classes.\n"
            "3. The file is not a valid PyTorch checkpoint.\n\n"
            "If this is your own trusted checkpoint, rerun with:\n"
            "  --unsafe-full-load\n\n"
            f"Original error: {type(exc).__name__}: {exc}"
        ) from exc


def inspect_pytorch_checkpoint(
    path: Path,
    *,
    max_keys: int,
    unsafe_full_load: bool,
) -> None:
    """Inspect .pth, .pt, .ckpt or .bin files."""
    checkpoint = load_pytorch_checkpoint(
        path,
        unsafe_full_load=unsafe_full_load,
    )

    inspect_loaded_pytorch_object(
        checkpoint,
        max_keys=max_keys,
    )


def inspect_safetensors_checkpoint(
    path: Path,
    *,
    max_keys: int,
) -> None:
    """
    Inspect a Safetensors checkpoint without loading every tensor at once.
    """
    try:
        from safetensors import safe_open
    except ImportError as exc:
        raise RuntimeError(
            "The safetensors package is not installed.\n"
            "Install it with:\n"
            "  python -m pip install safetensors"
        ) from exc

    with safe_open(
        str(path),
        framework="pt",
        device="cpu",
    ) as checkpoint:
        keys = list(checkpoint.keys())
        metadata = checkpoint.metadata()

        print(f"\n{'=' * 100}")
        print("Safetensors checkpoint")
        print(f"{'=' * 100}")
        print(f"Tensor count: {len(keys)}")
        print(f"Metadata: {metadata}")
        print("\nParameter keys:")

        total_parameters = 0

        for index, key in enumerate(keys):
            tensor_slice = checkpoint.get_slice(key)
            shape = tuple(tensor_slice.get_shape())

            parameter_count = 1
            for dimension in shape:
                parameter_count *= dimension

            total_parameters += parameter_count

            if index < max_keys:
                print(
                    f"  {key:<90} "
                    f"shape={shape}"
                )

        print(f"\nTotal parameter elements: {total_parameters:,}")

        remaining = len(keys) - max_keys

        if remaining > 0:
            print(f"... {remaining} additional keys were omitted.")


def main() -> None:
    parser = argparse.ArgumentParser(
        description=(
            "Inspect PyTorch and Safetensors model checkpoints."
        )
    )

    parser.add_argument(
        "checkpoint",
        type=Path,
        help=(
            "Path to a .pth, .pt, .ckpt, .bin or "
            ".safetensors checkpoint."
        ),
    )

    parser.add_argument(
        "--max-keys",
        type=int,
        default=50,
        help="Maximum number of parameter keys to print.",
    )

    parser.add_argument(
        "--unsafe-full-load",
        action="store_true",
        help=(
            "Load a trusted PyTorch checkpoint using "
            "weights_only=False. Do not use for untrusted files."
        ),
    )

    args = parser.parse_args()

    path = args.checkpoint.expanduser().resolve()

    if not path.is_file():
        raise FileNotFoundError(
            f"Checkpoint does not exist: {path}"
        )

    if args.max_keys <= 0:
        raise ValueError("--max-keys must be greater than 0.")

    print(f"Checkpoint: {path}")
    print(f"File suffix: {path.suffix.lower()}")
    print(f"File size: {format_size(path.stat().st_size)}")
    print(f"PyTorch version: {torch.__version__}")

    suffix = path.suffix.lower()

    if suffix in SAFETENSORS_SUFFIXES:
        inspect_safetensors_checkpoint(
            path,
            max_keys=args.max_keys,
        )
        return

    if suffix in PYTORCH_SUFFIXES:
        inspect_pytorch_checkpoint(
            path,
            max_keys=args.max_keys,
            unsafe_full_load=args.unsafe_full_load,
        )
        return

    raise ValueError(
        f"Unsupported checkpoint format: {suffix}\n"
        "Supported formats: "
        ".pth, .pt, .ckpt, .bin and .safetensors"
    )


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(
            f"\nInspection failed:\n"
            f"{type(error).__name__}: {error}",
            file=sys.stderr,
        )
        sys.exit(1)