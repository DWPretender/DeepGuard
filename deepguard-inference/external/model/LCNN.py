import torch
import torch.nn as nn
from einops import rearrange
from DG_method.asdg.model.lcnn import LCNN
from torchaudio.transforms import LFCC


class BLSTM(nn.Module):
    def __init__(self, input_size):
        super().__init__()
        self.drop = nn.Dropout2d(0.1)
        self.rnn = nn.LSTM(input_size, input_size // 2, num_layers=2, bidirectional=True, batch_first=True)

    def forward(self, x):
        x = self.drop(x)
        x = rearrange(x, "b c h w -> b h (c w)")

        output, _ = self.rnn(x)
        return output + x


class Model(nn.Module):
    def __init__(self, args, n_LFCC=80):
        super().__init__()

        n_dim = n_LFCC // 16 * 32
        self.lfcc = LFCC(
            n_lfcc=n_LFCC,
            speckwargs={"n_fft": 400, "hop_length": 160, "center": True},
        )
        self.lcnn = LCNN()
        self.lstm = BLSTM(n_dim)
        self.fc1 = nn.Linear(n_dim, 512)
        self.fc2 = nn.utils.parametrizations.weight_norm(nn.Linear(512, 2))
        self.log_softmax = nn.LogSoftmax(dim=-1)

    def extract_feature(self, x, debug=0):
        lfcc = self.lfcc(x)
        lfcc = rearrange(lfcc, "b c h w -> b c w h")

        x = self.lcnn.extract_feature(lfcc, debug=debug)  # (B, 32, W, n_LFCC//16)

        x = self.lstm(x)  # (B, W, 32 * n_LFCC//16)
        x = torch.mean(x, dim=1)  # (B, 32 * n_LFCC//16)
        feat = self.fc1(x)  # (B, 512)
        feat = feat / (1e-9 + torch.norm(feat, p=2, dim=-1, keepdim=True))

        return feat

    def forward(self, x, debug=0):
        x = x.unsqueeze(1)
        feat = self.extract_feature(x, debug=debug)
        logit = self.fc2(feat)
        logit = self.log_softmax(logit)
        return logit