from app.configs.model_registry import get_model_config, list_model_configs


def main() -> None:
    print("Registered models:")

    for config in list_model_configs():
        print(f"- {config.model_id}:   {config.display_name}")

    print("\nXLSR config:")
    xlsr_config = get_model_config("xlsr-mamba")
    print(xlsr_config)

    print("\nWavLM config:")
    wavlm_config = get_model_config("wavlm-nes2net")
    print(wavlm_config)

    print("\nInvalid model test:")

    try:
        get_model_config("unknown-model")
    except ValueError as error:
        print(error)


if __name__ == "__main__":
    main()