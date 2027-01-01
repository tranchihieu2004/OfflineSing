"""Separates audio on the computer with sherpa-onnx.

Two uses: the reference that the Kotlin separation code is tested against, and
vocal-free files to listen to.

    python separate_reference.py reference
    python separate_reference.py listen SONG [SONG ...] --out DIR

Needs numpy and sherpa-onnx, and ffmpeg on the path.
"""

import argparse
import pathlib
import subprocess

import numpy as np
import sherpa_onnx

RATE = 44100
MODELS = pathlib.Path(__file__).resolve().parent.parent / "separation" / "models"
REFERENCE_SECONDS = 15


def decode(path):
    """Any audio file as (2, n) float32 at 44.1 kHz."""
    command = ["ffmpeg", "-v", "error", "-i", str(path), "-ac", "2", "-ar", str(RATE)]
    raw = subprocess.run(command + ["-f", "f32le", "-"], check=True, capture_output=True).stdout
    return np.frombuffer(raw, dtype="<f4").reshape(-1, 2).T.copy()


def separator(name):
    if name == "spleeter":
        model = sherpa_onnx.OfflineSourceSeparationModelConfig(
            spleeter=sherpa_onnx.OfflineSourceSeparationSpleeterModelConfig(
                vocals=str(MODELS / "spleeter_vocals.onnx"),
                accompaniment=str(MODELS / "spleeter_accompaniment.onnx"),
            ),
            num_threads=4,
        )
    else:
        model = sherpa_onnx.OfflineSourceSeparationModelConfig(
            uvr=sherpa_onnx.OfflineSourceSeparationUvrModelConfig(
                model=str(MODELS / f"{name}.onnx"),
            ),
            num_threads=4,
        )
    return sherpa_onnx.OfflineSourceSeparation(sherpa_onnx.OfflineSourceSeparationConfig(model=model))


def vocals(name, samples):
    """The vocals of (2, n) samples, as (2, n)."""
    # Spleeter pads the start with one frame of zeros (spleeter/model/__init__.py) and
    # sherpa-onnx does not, which makes the first and last samples blow up. Pad here.
    pad = 4096 if name == "spleeter" else 0
    padded = np.ascontiguousarray(np.pad(samples, ((0, 0), (pad, pad))), dtype="<f4")
    output = separator(name).process(sample_rate=RATE, samples=padded)
    return np.array(output.stems[0].data, dtype="<f4")[:, pad : pad + samples.shape[1]]


def reference():
    clip = decode(MODELS / "clip.wav")[:, : REFERENCE_SECONDS * RATE]
    # Planar: the whole left channel, then the whole right one.
    clip.astype("<f4").tofile(MODELS / "reference_input.f32")
    for name in ("spleeter", "mdx_9482", "mdx_voc_ft"):
        result = vocals(name, clip)
        result.tofile(MODELS / f"reference_{name}.f32")
        print(name, result.shape, "rms", float(np.sqrt(np.mean(result**2))))


def listen(songs, out):
    out.mkdir(parents=True, exist_ok=True)
    for song in songs:
        mix = decode(song)
        for name in ("spleeter", "mdx_9482", "mdx_voc_ft"):
            result = vocals(name, mix)
            length = min(mix.shape[1], result.shape[1])
            rest = np.clip(mix[:, :length] - result[:, :length], -1.0, 1.0)
            target = out / f"{pathlib.Path(song).stem} [{name}].flac"
            command = ["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "2"]
            subprocess.run(command + ["-i", "-", str(target)], input=rest.T.astype("<f4").tobytes(), check=True)
            print(target)


def main():
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("reference")
    listening = commands.add_parser("listen")
    listening.add_argument("songs", nargs="+", type=pathlib.Path)
    listening.add_argument("--out", required=True, type=pathlib.Path)
    arguments = parser.parse_args()
    if arguments.command == "reference":
        reference()
    else:
        listen(arguments.songs, arguments.out)


if __name__ == "__main__":
    main()
