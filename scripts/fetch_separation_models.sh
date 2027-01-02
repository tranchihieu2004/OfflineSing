#!/bin/sh
# Downloads the separation models and the test clip into separation/models, which git ignores,
# then converts the NPU model of Voc FT from the downloaded ONNX model (needs Python 3.12).
set -eu

release=https://github.com/k2-fsa/sherpa-onnx/releases/download/source-separation-models
root="$(cd "$(dirname "$0")/.." && pwd)"
target="$root/separation/models"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
bundle="$root/app/src/main/assets/models"
mkdir -p "$target" "$bundle"

fetch() {
    curl -fSL --retry 3 -o "$work/$1" "$release/$1"
    echo "$2  $work/$1" | sha256sum -c -
}

spleeter=sherpa-onnx-spleeter-2stems-fp16
fetch $spleeter.tar.bz2 d54561979bd2e08a51e7dbd99ac36bb47564e089eefd403636dbca93e811bba2
tar -xjf "$work/$spleeter.tar.bz2" -C "$work" \
    $spleeter/vocals.fp16.onnx $spleeter/accompaniment.fp16.onnx
mv "$work/$spleeter/vocals.fp16.onnx" "$target/spleeter_vocals.onnx"
mv "$work/$spleeter/accompaniment.fp16.onnx" "$target/spleeter_accompaniment.onnx"

fetch UVR_MDXNET_9482.onnx 9d78f8566fa8198065214ab628be1de966a500c57786695aa4b13e2b27a7727d
mv "$work/UVR_MDXNET_9482.onnx" "$target/mdx_9482.onnx"

fetch UVR-MDX-NET-Voc_FT.onnx e411182ce2c53541fefdcc99a8f46f2fe03978eb22038b9497c1d9d95a00fad4
mv "$work/UVR-MDX-NET-Voc_FT.onnx" "$target/mdx_voc_ft.onnx"

fetch qi-feng-le-zh.wav 90a083c7d59699c47497e02f807a6c311d4fa0758c88ec64073efd2ff865f2c3
mv "$work/qi-feng-le-zh.wav" "$target/clip.wav"

# The app carries its own copy of the models.
for model in "$target"/*.onnx; do
    ln -f "$model" "$bundle/"
done

# The NPU model is made from the Voc FT model above, so it is converted here.
sh "$root/scripts/convert_voc_ft_npu.sh"
