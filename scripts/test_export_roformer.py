"""Prototype exporter & accuracy/speed verifier for Mel-Band RoFormer.

Splits STFT/iSTFT and mask scatter-add out of the neural network so the exported
ONNX graph contains only pure real tensor ops (gather, linear, RMSNorm, attention,
RoPE, tanh, GLU). Compares output numerically against the original PyTorch model.
"""

from __future__ import annotations

import pathlib
import time

import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
import yaml
from audio_separator.separator.uvr_lib_v5.roformer.mel_band_roformer import MelBandRoformer

BASE = pathlib.Path.home() / ".cache" / "offlinesing-sep" / "roformer-models"
CKPT = BASE / "vocals_mel_band_roformer.ckpt"
YAML_PATH = BASE / "vocals_mel_band_roformer.yaml"
OUT_DIR = pathlib.Path.home() / ".cache" / "offlinesing-sep" / "roformer-export"


def build_rope_cos_sin(rotary_embed, seq_len: int, dtype: torch.dtype = torch.float32):
    """Precompute exact (cos, sin) matching rotary_embedding_torch.rotate_queries_or_keys."""
    t = torch.arange(seq_len, dtype=torch.float32)
    freqs = rotary_embed.forward(t)  # (seq_len, dim_head)
    # freqs repeats each frequency twice: [f0, f0, f1, f1, ...]
    return freqs.cos().to(dtype), freqs.sin().to(dtype)


def apply_rope(x: torch.Tensor, cos: torch.Tensor, sin: torch.Tensor) -> torch.Tensor:
    """Apply rotary embedding to x of shape (B, H, N, D)."""
    # rotate_half matches rotary_embedding_torch: pairs (x0, x1) -> (-x1, x0)
    x1, x2 = x[..., 0::2], x[..., 1::2]
    x_rot = torch.stack((-x2, x1), dim=-1).reshape_as(x)
    return x * cos + x_rot * sin


class ExportAttention(nn.Module):
    def __init__(self, orig_attn, seq_len: int, chunk_batch: int = 0):
        super().__init__()
        self.heads = orig_attn.heads
        self.scale = orig_attn.scale
        self.norm = orig_attn.norm
        self.to_qkv = orig_attn.to_qkv
        self.to_gates = orig_attn.to_gates
        self.to_out = orig_attn.to_out[0]  # skip Dropout in eval
        self.chunk_batch = chunk_batch
        cos, sin = build_rope_cos_sin(orig_attn.rotary_embed, seq_len)
        self.register_buffer("rope_cos", cos.unsqueeze(0).unsqueeze(0))  # (1, 1, N, D)
        self.register_buffer("rope_sin", sin.unsqueeze(0).unsqueeze(0))

    def _run_chunk(self, x: torch.Tensor) -> torch.Tensor:
        b, n, _ = x.shape
        x_norm = self.norm(x)
        qkv = self.to_qkv(x_norm)
        qkv = qkv.view(b, n, 3, self.heads, -1).permute(2, 0, 3, 1, 4)
        q, k, v = qkv[0], qkv[1], qkv[2]
        q = apply_rope(q, self.rope_cos, self.rope_sin)
        k = apply_rope(k, self.rope_cos, self.rope_sin)

        attn = torch.matmul(q, k.transpose(-1, -2)) * self.scale
        attn = torch.softmax(attn, dim=-1)
        out = torch.matmul(attn, v)

        gates = torch.sigmoid(self.to_gates(x_norm)).permute(0, 2, 1).unsqueeze(-1)
        out = out * gates
        out = out.permute(0, 2, 1, 3).reshape(b, n, -1)
        return self.to_out(out)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        if self.chunk_batch > 0 and x.shape[0] > self.chunk_batch:
            outs = [self._run_chunk(x[i : i + self.chunk_batch]) for i in range(0, x.shape[0], self.chunk_batch)]
            return torch.cat(outs, dim=0)
        return self._run_chunk(x)


class ExportFeedForward(nn.Module):
    def __init__(self, orig_ff):
        super().__init__()
        self.net = nn.Sequential(
            orig_ff.net[0],  # RMSNorm
            orig_ff.net[1],  # Linear
            orig_ff.net[2],  # SiLU
            orig_ff.net[4],  # Linear (skip Dropout[3] and Dropout[5])
        )

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.net(x)


class ExportTransformer(nn.Module):
    def __init__(self, orig_tr, seq_len: int, chunk_batch: int = 0):
        super().__init__()
        self.norm = orig_tr.norm
        self.layers = nn.ModuleList([
            nn.ModuleList([
                ExportAttention(attn, seq_len, chunk_batch=chunk_batch),
                ExportFeedForward(ff),
            ])
            for attn, ff in orig_tr.layers
        ])

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        for attn, ff in self.layers:
            x = attn(x) + x
            x = ff(x) + x
        return self.norm(x)


class ExportRoformerCore(nn.Module):
    """Pure real-valued core of MelBandRoformer.

    Input:  stft_repr of shape (1, 2050, T, 2)  [freq*stereo, time, re/im]
    Output: raw_masks of shape (1, 3958, T, 2)  [band_freq_index, time, re/im]
    """

    def __init__(self, orig: MelBandRoformer, time_frames: int, time_chunk_batch: int = 10):
        super().__init__()
        self.num_bands = 60
        self.register_buffer("freq_indices", orig.freq_indices.clone().long())
        self.dim_inputs = orig.band_split.dim_inputs
        self.band_split = orig.band_split
        self.layers = nn.ModuleList([
            nn.ModuleList([
                ExportTransformer(t_tr, time_frames, chunk_batch=time_chunk_batch),
                ExportTransformer(f_tr, self.num_bands, chunk_batch=0),
            ])
            for t_tr, f_tr in orig.layers
        ])
        self.mask_estimator = orig.mask_estimators[0]

    def forward(self, stft_repr: torch.Tensor) -> torch.Tensor:
        # stft_repr: (1, 2050, T, 2)
        x = torch.index_select(stft_repr, dim=1, index=self.freq_indices)  # (1, 3958, T, 2)
        b, f, t, c = x.shape
        x = x.permute(0, 2, 1, 3).reshape(b, t, f * c)  # (1, T, 3958*2)
        x = self.band_split(x)  # (1, T, 60, D)

        for t_tr, f_tr in self.layers:
            # Time attention across T for each of the 60 bands.
            x = x.permute(0, 2, 1, 3).reshape(b * self.num_bands, t, -1)
            x = t_tr(x)
            x = x.view(b, self.num_bands, t, -1).permute(0, 2, 1, 3)

            # Freq attention across 60 bands for each of the T frames.
            x = x.reshape(b * t, self.num_bands, -1)
            x = f_tr(x)
            x = x.view(b, t, self.num_bands, -1)

        masks = self.mask_estimator(x)  # (1, T, 3958*2)
        masks = masks.view(b, t, f, c).permute(0, 2, 1, 3)  # (1, 3958, T, 2)
        return masks


def snr_db(ref: np.ndarray, test: np.ndarray) -> float:
    noise = ref.astype(np.float64) - test.astype(np.float64)
    p_sig = float(np.sum(ref.astype(np.float64) ** 2))
    p_noise = float(np.sum(noise ** 2)) + 1e-18
    return 10.0 * np.log10(p_sig / p_noise)


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    cfg = yaml.load(YAML_PATH.read_text(), Loader=yaml.FullLoader)
    m_cfg = cfg["model"].copy()
    m_cfg["flash_attn"] = False

    print("Loading checkpoint...")
    orig = MelBandRoformer(**m_cfg)
    sd = torch.load(CKPT, map_location="cpu", weights_only=True)
    orig.load_state_dict(sd)
    orig.eval()

    # Check chunk_size=352800 (8.0s, T=801) accuracy first with random audio.
    chunk = cfg["audio"]["chunk_size"]
    torch.manual_seed(0)
    wav = torch.randn(1, 2, chunk) * 0.2

    with torch.no_grad():
        win = orig.stft_window_fn()
        stft_c = torch.stft(wav.reshape(2, -1), **orig.stft_kwargs, window=win, return_complex=True)
        stft_r = torch.view_as_real(stft_c)  # (2, 1025, 801, 2)
        stft_merged = stft_r.permute(1, 0, 2, 3).reshape(1, -1, stft_r.shape[2], 2)
        t_frames = stft_merged.shape[2]
        print(f"Chunk={chunk} ({chunk/44100:.1f}s), stft_merged={tuple(stft_merged.shape)}")

        t0 = time.perf_counter()
        ref_wav = orig(wav)  # (1, 1, 2, chunk) or (1, 2, chunk)
        t_orig = time.perf_counter() - t0
        print(f"PyTorch full forward: {t_orig:.2f}s, out shape={tuple(ref_wav.shape)}")

        core = ExportRoformerCore(orig, time_frames=t_frames, time_chunk_batch=10)
        core.eval()
        t0 = time.perf_counter()
        masks = core(stft_merged)
        t_core = time.perf_counter() - t0
        print(f"ExportCore forward:   {t_core:.2f}s, masks shape={tuple(masks.shape)}")

        # Reconstruct audio from masks using exact scatter-add + average + istft.
        masks_c = torch.view_as_complex(masks.contiguous()).unsqueeze(1)  # (1, 1, 3958, T)
        stft_base = torch.view_as_complex(stft_merged.contiguous()).unsqueeze(1)  # (1, 1, 2050, T)
        scatter_idx = orig.freq_indices.view(1, 1, -1, 1).expand(1, 1, -1, t_frames)
        summed = torch.zeros_like(stft_base).scatter_add_(2, scatter_idx, masks_c)
        denom = orig.num_bands_per_freq.repeat_interleave(2).view(1, 1, -1, 1).clamp(min=1e-8)
        masked = (stft_base * (summed / denom)).reshape(1025, 2, t_frames).permute(1, 0, 2)
        test_wav = torch.istft(masked, **orig.stft_kwargs, window=win, return_complex=False, length=chunk)

        ref_np = ref_wav.squeeze().numpy()
        test_np = test_wav.numpy()
        print(f"Waveform SNR (ExportCore vs PyTorch): {snr_db(ref_np, test_np):.2f} dB, max_diff={float(np.max(np.abs(ref_np - test_np))):.2e}")

        # Save metadata for Kotlin side.
        np.savez(
            OUT_DIR / "mel_band_roformer_meta.npz",
            freq_indices=orig.freq_indices.numpy().astype(np.int32),
            num_bands_per_freq=orig.num_bands_per_freq.numpy().astype(np.float32),
            stft_n_fft=np.int32(cfg["model"]["stft_n_fft"]),
            stft_hop=np.int32(cfg["model"]["stft_hop_length"]),
            chunk_size=np.int32(chunk),
            time_frames=np.int32(t_frames),
        )
        print("Saved meta npz")


if __name__ == "__main__":
    main()
