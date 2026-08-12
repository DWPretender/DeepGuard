import torch
from app.utils.binary_output import convert_binary_output

def main() -> None:
    single_output = torch.tensor([[1.3983]])
    single_result = convert_binary_output(single_output, output_type="single_logit", single_positive_label="real")

    print("Single-logit result:")
    print(single_result)

    two_output = torch.tensor([[-1.1373, 1.3185]])
    two_result = convert_binary_output(two_output, output_type="two_logits", two_logit_class_order=("fake", "real"))

    print("\nTwo-logit result:")
    print(two_result)


if __name__ == "__main__":
    main()