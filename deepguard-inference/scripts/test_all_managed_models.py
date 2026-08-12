from __future__ import annotations
import warnings
warnings.filterwarnings("ignore")
import argparse
import traceback

from app.configs.model_registry import list_model_configs
from app.services.model_manager import ModelManager


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--audio-path", type=str, required=True)
    parser.add_argument("--device", type=str, default="cuda:0")
    return parser.parse_args()


def main() -> None:
    args = parse_args()

    manager = ModelManager(default_device=args.device)

    successful_models: list[str] = []
    failed_models: list[str] = []

    for config in list_model_configs():
        model_id = config.model_id

        print("\n" + "=" * 70)
        print(f"Testing model: {model_id}")
        print("=" * 70)

        try:
            result = manager.predict(model_id=model_id, audio_path=args.audio_path)
            print(f"Label: {result.label}")
            print(f"Real probability: {result.real_probability:.4f}")
            print(f"Fake probability: {result.fake_probability:.4f}")
            print(f"Inference time: {result.inference_time_ms:.2f} ms")
            successful_models.append(model_id)
        except Exception:
            failed_models.append(model_id)
            traceback.print_exc()
        finally:
            manager.unload(model_id, device=args.device)

    print("\n" + "=" * 70)
    print("Summary")
    print("=" * 70)
    print("Successful:", successful_models)
    print("Failed:", failed_models)


if __name__ == "__main__":
    main()