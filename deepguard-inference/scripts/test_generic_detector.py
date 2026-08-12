from __future__ import annotations
import argparse
import torch
from app.detectors.generic_detector import GenericDetector


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Test a registered DeepGuard detector.")
    parser.add_argument("--model-id", type=str, required=True, help="Registered model ID.",)
    parser.add_argument( "--audio-path", type=str, required=True, help="Path to the test audio file.")
    parser.add_argument("--device", type=str, default="cuda:0", help="Inference device, such as cuda:0 or cpu.")
    return parser.parse_args()


def main() -> None:
    args = parse_args()

    if args.device.startswith("cuda"):
        if not torch.cuda.is_available():
            raise RuntimeError("CUDA was requested but is not available.")

    detector = GenericDetector(model_id=args.model_id, device=args.device)
    result = detector.predict(args.audio_path)

    print("\nDetection result")
    print("----------------")
    print(f"Model ID: {result.model_id}")
    print(f"Prediction: {result.label}")
    print(f"Real probability: {result.real_probability:.4f}")
    print(f"Fake probability: {result.fake_probability:.4f}")
    print(f"Raw score: {result.raw_score:.4f}")
    print(f"Device: {result.device}")
    print(f"Inference time: {result.inference_time_ms:.2f} ms")


if __name__ == "__main__":
    main()