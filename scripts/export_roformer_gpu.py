"""Exports Mel-Band RoFormer to a GPU-friendly ONNX model (no dynamic Shape/Gather/Fill/Select ops).

Differences vs prototype:
- Replaces F.normalize-based RMSNorm with explicit x * rsqrt(sum(x^2) + eps) * (scale * gamma).
- Moves freq_indices gather (2050 -> 3958) out to caller so input is (1, T, 7916) float32.
- Keeps time attention chunked by band groups (10 bands at a time) so peak RAM stays small.
- Fuses RMSNorm scale into gamma constant.
- Writes compact metadata binary (.meta) for Kotlin RoformerSeparator.

Also optionally prints an op summary after conversion.
"""

from __future__ import annotations

import argparse
import pathlib
import struct
import time

import numpy as np
import soundfile as sf
import torch
import torch.nn as nn
import yaml
from audio_separator.separator.uvr_lib_v5.roformer.mel_band_roformer import MelBandRoformer

ROOT = pathlib.Path(__file__).resolve().parent.parent
BASE = pathlib.Path.home() / ".cache" / "offlinesing-sep" / "roformer-models"
CKPT = BASE / "vocals_mel_band_roformer.ckpt"
YAML_PATH = BASE / "vocals_mel_band_roformer.yaml"
OUT_DIR = pathlib.Path.home() / ".cache" / "offlinesing-sep" / "roformer-export"
SONG = ROOT / "testdata" / "private" / "03 Xuan Nay Con Ve Me O Dau.wav"


def build_rope_cos_sin(rotary_embed, seq_len: int):
    t = torch.arange(seq_len, dtype=torch.float32)
    freqs = rotary_embed.forward(t)
    return freqs.cos(), freqs.sin()


def apply_rope(x: torch.Tensor, cos: torch.Tensor, sin: torch.Tensor, rot_mat: torch.Tensor) -> torch.Tensor:
    # x: (B, H, N, D), strictly 4D. rot_mat swaps pairs (x0, x1) -> (-x1, x0) via one matmul.
    x_rot = torch.matmul(x, rot_mat)
    return x * cos + x_rot * sin


def build_rope_rot_matrix(dim_head: int) -> torch.Tensor:
    # For row-vector x @ R: out[2i] = -x[2i+1], out[2i+1] = x[2i].
    mat = torch.zeros(dim_head, dim_head, dtype=torch.float32)
    for i in range(0, dim_head, 2):
        mat[i + 1, i] = -1.0
        mat[i, i + 1] = 1.0
    return mat


class CleanRMSNorm(nn.Module):
    def __init__(self, orig_norm):
        super().__init__()
        # Fold sqrt(dim) into gamma once at export time.
        self.register_buffer("weight", (orig_norm.gamma.detach().float() * float(orig_norm.scale)).contiguous())
        # Pre-scale by 1/16 so sum(x^2) never overflows FP16 (max 65504) on loud audio.
        self.in_scale = 0.0625
        self.eps = 1e-12 * (self.in_scale * self.in_scale)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        xs = x * self.in_scale
        inv = torch.rsqrt((xs * xs).sum(dim=-1, keepdim=True) + self.eps)
        return xs * inv * self.weight


class CleanAttention(nn.Module):
    def __init__(self, orig_attn, seq_len: int, batch_size: int, chunk_batch: int = 0):
        super().__init__()
        self.heads = orig_attn.heads
        self.dim_head = orig_attn.to_qkv.out_features // (3 * self.heads)
        self.scale = float(orig_attn.scale)
        self.batch_size = batch_size
        self.seq_len = seq_len
        self.chunk_batch = chunk_batch

        self.norm = CleanRMSNorm(orig_attn.norm)
        self.to_qkv = orig_attn.to_qkv
        self.to_gates = orig_attn.to_gates
        self.to_out = orig_attn.to_out[0]

        cos, sin = build_rope_cos_sin(orig_attn.rotary_embed, seq_len)
        self.register_buffer("rope_cos", cos.unsqueeze(0).unsqueeze(0).contiguous())
        self.register_buffer("rope_sin", sin.unsqueeze(0).unsqueeze(0).contiguous())
        self.register_buffer("rope_rot", build_rope_rot_matrix(self.dim_head).contiguous())

    def _run(self, x: torch.Tensor, b: int) -> torch.Tensor:
        n = self.seq_len
        h = self.heads
        d = self.dim_head
        hd = h * d
        xn = self.norm(x)
        # Split q, k, v in 3D/4D so every tensor stays strictly <= 4D (LiteRT GPU requirement).
        qkv = self.to_qkv(xn)
        q = qkv[:, :, :hd].reshape(b, n, h, d).permute(0, 2, 1, 3)
        k = qkv[:, :, hd : 2 * hd].reshape(b, n, h, d).permute(0, 2, 1, 3)
        v = qkv[:, :, 2 * hd :].reshape(b, n, h, d).permute(0, 2, 1, 3)
        q = apply_rope(q, self.rope_cos, self.rope_sin, self.rope_rot)
        k = apply_rope(k, self.rope_cos, self.rope_sin, self.rope_rot)
        attn = torch.matmul(q, k.transpose(-1, -2)) * self.scale
        attn = torch.softmax(attn, dim=-1)
        out = torch.matmul(attn, v)
        gates = torch.sigmoid(self.to_gates(xn)).permute(0, 2, 1).unsqueeze(-1)
        out = (out * gates).permute(0, 2, 1, 3).reshape(b, n, hd)
        return self.to_out(out)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        if self.chunk_batch > 0 and self.batch_size > self.chunk_batch:
            outs = []
            for start in range(0, self.batch_size, self.chunk_batch):
                sz = min(self.chunk_batch, self.batch_size - start)
                outs.append(self._run(x[start : start + sz], sz))
            return torch.cat(outs, dim=0)
        return self._run(x, self.batch_size)


class CleanFeedForward(nn.Module):
    def __init__(self, orig_ff):
        super().__init__()
        self.norm = CleanRMSNorm(orig_ff.net[0])
        self.fc1 = orig_ff.net[1]
        self.act = orig_ff.net[2]  # GELU
        self.fc2 = orig_ff.net[4]

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.fc2(self.act(self.fc1(self.norm(x))))


class CleanTransformer(nn.Module):
    def __init__(self, orig_tr, seq_len: int, batch_size: int, chunk_batch: int = 0):
        super().__init__()
        self.norm = CleanRMSNorm(orig_tr.norm) if not isinstance(orig_tr.norm, nn.Identity) else nn.Identity()
        self.layers = nn.ModuleList([
            nn.ModuleList([
                CleanAttention(attn, seq_len, batch_size, chunk_batch=chunk_batch),
                CleanFeedForward(ff),
            ])
            for attn, ff in orig_tr.layers
        ])

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        for attn, ff in self.layers:
            x = attn(x) + x
            x = ff(x) + x
        return self.norm(x)


class CleanBandSplit(nn.Module):
    def __init__(self, orig_bs):
        super().__init__()
        self.dim_inputs = tuple(orig_bs.dim_inputs)
        self.norms = nn.ModuleList([CleanRMSNorm(m[0]) for m in orig_bs.to_features])
        self.linears = nn.ModuleList([m[1] for m in orig_bs.to_features])

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        outs = []
        pos = 0
        for dim_in, norm, linear in zip(self.dim_inputs, self.norms, self.linears):
            chunk = x[:, :, pos : pos + dim_in]
            pos += dim_in
            outs.append(linear(norm(chunk)))
        return torch.stack(outs, dim=2)  # (1, T, 60, D)


class CleanMaskEstimator(nn.Module):
    def __init__(self, orig_me):
        super().__init__()
        self.mlps = orig_me.to_freqs

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        t = x.shape[1]
        d = x.shape[3]
        outs = []
        for i, mlp in enumerate(self.mlps):
            outs.append(mlp(x[:, :, i : i + 1, :].reshape(1, t, d)))
        return torch.cat(outs, dim=-1)


class CleanRoformerCore(nn.Module):
    """Input: (1, T, 7916) gathered band STFT values; Output: (1, T, 7916) raw band masks."""

    def __init__(self, orig: MelBandRoformer, time_frames: int, time_chunk_batch: int = 10):
        super().__init__()
        self.num_bands = 60
        self.t = time_frames
        self.dim = orig.band_split.to_features[0][1].out_features
        self.band_split = CleanBandSplit(orig.band_split)
        self.layers = nn.ModuleList([
            nn.ModuleList([
                CleanTransformer(t_tr, time_frames, batch_size=self.num_bands, chunk_batch=time_chunk_batch),
                CleanTransformer(f_tr, self.num_bands, batch_size=time_frames, chunk_batch=0),
            ])
            for t_tr, f_tr in orig.layers
        ])
        self.mask_estimator = CleanMaskEstimator(orig.mask_estimators[0])

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        # x: (1, T, 7916)
        x = self.band_split(x)  # (1, T, 60, D)
        for t_tr, f_tr in self.layers:
            x = x.permute(0, 2, 1, 3).reshape(self.num_bands, self.t, self.dim)
            x = t_tr(x)
            x = x.reshape(1, self.num_bands, self.t, self.dim).permute(0, 2, 1, 3)

            x = x.reshape(self.t, self.num_bands, self.dim)
            x = f_tr(x)
            x = x.reshape(1, self.t, self.num_bands, self.dim)
        return self.mask_estimator(x)


def write_meta_bin(path: pathlib.Path, freq_indices: np.ndarray, num_bands_per_freq: np.ndarray, n_fft: int, hop: int, chunk: int, t_frames: int):
    with open(path, "wb") as f:
        f.write(struct.pack(
            "<7i",
            0x524F4631,
            int(n_fft),
            int(hop),
            int(chunk),
            int(t_frames),
            int(len(freq_indices)),
            int(len(num_bands_per_freq)),
        ))
        f.write(freq_indices.astype("<i4").tobytes())
        f.write(num_bands_per_freq.astype("<f4").tobytes())


def snr_db(ref: np.ndarray, test: np.ndarray) -> float:
    noise = ref.astype(np.float64) - test.astype(np.float64)
    return 10.0 * np.log10(np.sum(ref.astype(np.float64) ** 2) / (np.sum(noise ** 2) + 1e-18))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--chunk", type=int, default=352800)
    parser.add_argument("--tag", type=str, default="8s_clean")
    parser.add_argument("--time-chunk-batch", type=int, default=10)
    args = parser.parse_args()

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    cfg = yaml.load(YAML_PATH.read_text(), Loader=yaml.FullLoader)
    m_cfg = cfg["model"].copy()
    m_cfg["flash_attn"] = False

    print("Loading checkpoint...")
    orig = MelBandRoformer(**m_cfg)
    orig.load_state_dict(torch.load(CKPT, map_location="cpu", weights_only=True))
    orig.eval()

    wav_np, sr = sf.read(str(SONG), start=100 * 44100, stop=100 * 44100 + args.chunk, dtype="float32", always_2d=True)
    assert sr == 44100
    wav = torch.from_numpy(wav_np.T.copy()).unsqueeze(0)

    with torch.no_grad():
        win = orig.stft_window_fn()
        stft_c = torch.stft(wav.reshape(2, -1), **orig.stft_kwargs, window=win, return_complex=True)
        stft_r = torch.view_as_real(stft_c)  # (2, 1025, T, 2)
        stft_merged = stft_r.permute(1, 0, 2, 3).reshape(1, -1, stft_r.shape[2], 2).contiguous()
        t_frames = stft_merged.shape[2]

        # Pre-gather input: (1, T, 3958*2).
        gathered = torch.index_select(stft_merged, 1, orig.freq_indices.long())
        x_in = gathered.permute(0, 2, 1, 3).reshape(1, t_frames, -1).contiguous()
        print(f"Input shape: {tuple(x_in.shape)}, chunk={args.chunk} ({args.chunk/44100:.2f}s)")

        ref_wav = orig(wav).squeeze().numpy()

        core = CleanRoformerCore(orig, time_frames=t_frames, time_chunk_batch=args.time_chunk_batch)
        core.eval()
        masks_flat = core(x_in)  # (1, T, 7916)
        masks_pt = masks_flat.view(1, t_frames, -1, 2).permute(0, 2, 1, 3).contiguous()

        masks_c = torch.view_as_complex(masks_pt).unsqueeze(1)
        stft_base = torch.view_as_complex(stft_merged).unsqueeze(1)
        scatter_idx = orig.freq_indices.long().view(1, 1, -1, 1).expand(1, 1, -1, t_frames)
        summed = torch.zeros_like(stft_base).scatter_add_(2, scatter_idx, masks_c)
        denom = orig.num_bands_per_freq.repeat_interleave(2).view(1, 1, -1, 1).clamp(min=1e-8)
        masked = (stft_base * (summed / denom)).reshape(1025, 2, t_frames).permute(1, 0, 2)
        test_wav = torch.istft(masked, **orig.stft_kwargs, window=win, return_complex=False, length=args.chunk).numpy()
        print(f"CleanCore vs PyTorch waveform SNR: {snr_db(ref_wav, test_wav):.2f} dB, max_diff={float(np.max(np.abs(ref_wav - test_wav))):.2e}")

        onnx_path = OUT_DIR / f"mel_band_roformer_{args.tag}.onnx"
        t0 = time.perf_counter()
        torch.onnx.export(
            core,
            (x_in,),
            str(onnx_path),
            input_names=["bands_in"],
            output_names=["masks_out"],
            opset_version=17,
            do_constant_folding=True,
            dynamo=False,
        )
        print(f"Exported ONNX in {time.perf_counter() - t0:.1f}s: {onnx_path} ({onnx_path.stat().st_size/1e6:.1f} MB)")

        meta_path = OUT_DIR / f"mel_band_roformer_{args.tag}.meta"
        write_meta_bin(
            meta_path,
            orig.freq_indices.numpy(),
            orig.num_bands_per_freq.numpy(),
            cfg["model"]["stft_n_fft"],
            cfg["model"]["stft_hop_length"],
            args.chunk,
            t_frames,
        )
        x_in.numpy().astype("<f4").tofile(OUT_DIR / f"test_bands_in_{args.tag}.f32")
        masks_flat.numpy().astype("<f4").tofile(OUT_DIR / f"test_masks_flat_{args.tag}.f32")
        ref_wav.astype("<f4").tofile(OUT_DIR / f"test_ref_wav_{args.tag}.f32")
        print(f"Saved meta & test tensors for tag={args.tag}")


if __name__ == "__main__":
    main()
