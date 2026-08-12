from __future__ import annotations

import argparse
from app.services.model_manager import ModelManager


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Test the DeepGuard ModelManager.")
    parser.add_argument("--model-id", type=str, required=True)
    parser.add_argument("--audio-path", type=str, required=True)
    parser.add_argument("--device", type=str, default="cuda:0")
    return parser.parse_args()


def print_models(manager: ModelManager) -> None:
    print("\nRegistered models")
    print("-----------------")

    for model_info in manager.list_models():
        print(
            f"{model_info['model_id']} | "
            f"loaded={model_info['loaded']} | "
            f"devices={model_info['loaded_devices']}"
        )


def main() -> None:
    args = parse_args()

    manager = ModelManager(default_device=args.device)

    # Before inference, no model should be loaded.
    print_models(manager)

    print("\nFirst inference")
    print("---------------")

    first_result = manager.predict(model_id=args.model_id, audio_path=args.audio_path)
    print(first_result)

    # The model should now be cached.
    print_models(manager)

    print("\nSecond inference")
    print("----------------")

    second_result = manager.predict(model_id=args.model_id, audio_path=args.audio_path)

    print(second_result)

    first_detector = manager.get_detector(args.model_id)
    second_detector = manager.get_detector(args.model_id)

    print("\nDetector reused:", first_detector is second_detector)

    removed = manager.unload(args.model_id)

    print("\nModel unloaded:", removed)
    print_models(manager)


if __name__ == "__main__":
    main()