"""Export Mel-Band RoFormer pure-real core to ONNX (and verify on real singing audio).

Also saves metadata (freq_indices, num_bands_per_freq, stft params) for Android Kotlin.
"""

from __future__ import annotations

import argparse
import pathlib
import time

import numpy as np
import soundfile as sf
import torch
import yaml
from audio_separator.separator.uvr_lib_v5.roformer.mel_band_roformer import MelBandRoformer

import test_export_roformer as ter

ROOT = pathlib.Path(__file__).resolve().parent.parent
BASE = pathlib.Path.home() / ".cache" / "offlinesing-sep" / "roformer-models"
CKPT = BASE / "vocals_mel_band_roformer.ckpt"
YAML_PATH = BASE / "vocals_mel_band_roformer.yaml"
OUT_DIR = pathlib.Path.home() / ".cache" / "offlinesing-sep" / "roformer-export"
SONG = ROOT / "testdata" / "private" / "03 Xuan Nay Con Ve Me O Dau.wav"


def snr_db(ref: np.ndarray, test: np.ndarray) -> float:
    noise = ref.astype(np.float64) - test.astype(np.float64)
    p_sig = float(np.sum(ref.astype(np.float64) ** 2))
    p_noise = float(np.sum(noise ** 2)) + 1e-18
    return 10.0 * np.log10(p_sig / p_noise)


def write_meta_bin(path: pathlib.Path, freq_indices: np.ndarray, num_bands_per_freq: np.ndarray, n_fft: int, hop: int, chunk: int, t_frames: int):
    """Write compact little-endian binary metadata readable from Kotlin."""
    # Format: int32 magic(0x524F4631), n_fft, hop, chunk, t_frames, n_freq_indices, n_freqs
    # followed by int32[n_freq_indices] and float32[n_freqs].
    import struct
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


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--chunk", type=int, default=352800, help="Chunk size in samples (default 352800 = 8.0s)")
    parser.add_argument("--tag", type=str, default="8s")
    parser.add_argument("--time-chunk-batch", type=int, default=10)
    args = parser.parse_args()

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    cfg = yaml.load(YAML_PATH.read_text(), Loader=yaml.FullLoader)
    m_cfg = cfg["model"].copy()
    m_cfg["flash_attn"] = False

    print("Loading checkpoint...")
    orig = MelBandRoformer(**m_cfg)
    sd = torch.load(CKPT, map_location="cpu", weights_only=True)
    orig.load_state_dict(sd)
    orig.eval()

    # Load real singing audio from 03 Xuan Nay Con Ve Me O Dau.wav at 100s.
    wav_np, sr = sf.read(str(SONG), start=100 * 44100, stop=100 * 44100 + args.chunk, dtype="float32", always_2d=True)
    assert sr == 44100 and wav_np.shape[0] == args.chunk
    wav = torch.from_numpy(wav_np.T.copy()).unsqueeze(0)  # (1, 2, chunk)

    with torch.no_grad():
        win = orig.stft_window_fn()
        stft_c = torch.stft(wav.reshape(2, -1), **orig.stft_kwargs, window=win, return_complex=True)
        stft_r = torch.view_as_real(stft_c)  # (2, 1025, T, 2)
        stft_merged = stft_r.permute(1, 0, 2, 3).reshape(1, -1, stft_r.shape[2], 2).contiguous()
        t_frames = stft_merged.shape[2]
        print(f"Chunk={args.chunk} ({args.chunk/44100:.2f}s), stft_merged={tuple(stft_merged.shape)}")

        ref_wav = orig(wav).squeeze().numpy()

        core = ter.ExportRoformerCore(orig, time_frames=t_frames, time_chunk_batch=args.time_chunk_batch)
        core.eval()
        masks_pt = core(stft_merged)

        # Verify real-audio waveform SNR of ExportCore vs original PyTorch model.
        def reconstruct(masks_t: torch.Tensor) -> np.ndarray:
            masks_c = torch.view_as_complex(masks_t.contiguous()).unsqueeze(1)
            stft_base = torch.view_as_complex(stft_merged.contiguous()).unsqueeze(1)
            scatter_idx = orig.freq_indices.view(1, 1, -1, 1).expand(1, 1, -1, t_frames)
            summed = torch.zeros_like(stft_base).scatter_add_(2, scatter_idx, masks_c)
            denom = orig.num_bands_per_freq.repeat_interleave(2).view(1, 1, -1, 1).clamp(min=1e-8)
            masked = (stft_base * (summed / denom)).reshape(1025, 2, t_frames).permute(1, 0, 2)
            return torch.istft(masked, **orig.stft_kwargs, window=win, return_complex=False, length=args.chunk).numpy()

        pt_wav = reconstruct(masks_pt)
        print(f"Real-audio SNR (ExportCore vs PyTorch): {snr_db(ref_wav, pt_wav):.2f} dB, max_diff={float(np.max(np.abs(ref_wav - pt_wav))):.2e}")

        # Export ONNX (FP32, legacy tracer, static shapes for LiteRT/GPU compatibility).
        onnx_path = OUT_DIR / f"mel_band_roformer_{args.tag}.onnx"
        print(f"Exporting ONNX to {onnx_path} ...")
        t0 = time.perf_counter()
        torch.onnx.export(
            core,
            (stft_merged,),
            str(onnx_path),
            input_names=["stft_in"],
            output_names=["masks_out"],
            opset_version=17,
            do_constant_folding=True,
            dynamo=False,
        )
        print(f"Exported ONNX in {time.perf_counter() - t0:.1f}s, size={onnx_path.stat().st_size/1e6:.1f} MB")

        # Save metadata binary.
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
        print(f"Saved meta: {meta_path} ({meta_path.stat().st_size} bytes)")

        # Save test input/ref for quick Kotlin/ONNX/LiteRT verification.
        stft_merged.numpy().astype("<f4").tofile(OUT_DIR / f"test_stft_{args.tag}.f32")
        masks_pt.numpy().astype("<f4").tofile(OUT_DIR / f"test_masks_{args.tag}.f32")
        ref_wav.astype("<f4").tofile(OUT_DIR / f"test_ref_wav_{args.tag}.f32")
        print("Saved test tensors.")


if __name__ == "__main__":
    main()
