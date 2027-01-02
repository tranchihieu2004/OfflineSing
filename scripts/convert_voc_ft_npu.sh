#!/bin/sh
# Converts the Voc FT model for the NPU (MediaTek NeuroPilot through LiteRT) into
# separation/models/mdx_voc_ft_npu.tflite, and copies it into the app's assets.
# Run fetch_separation_models.sh first. Needs Python 3.12; the converter goes into its own venv.
set -eu

root="$(cd "$(dirname "$0")/.." && pwd)"
source_model="$root/separation/models/mdx_voc_ft.onnx"
tools="${CONVERTER_HOME:-$HOME/.cache/offlinesing-convert}"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
[ -f "$source_model" ] || { echo "missing $source_model: run scripts/fetch_separation_models.sh" >&2; exit 1; }

if [ ! -x "$tools/bin/onnx2tf" ]; then
    python3.12 -m venv "$tools"
    "$tools/bin/pip" install -q onnx2tf==2.6.9 onnx==1.20.1 onnxsim==0.6.5 onnxruntime==1.26.0 numpy==2.2.6
fi
export PATH="$tools/bin:$PATH" ORT_DISABLE_TELEMETRY=1

python -I "$root/scripts/rewrite_matmul.py" "$source_model" "$work/voc_rw.onnx"
python -I "$root/scripts/pin_model_input.py" "$work/voc_rw.onnx" "$work/voc_rw_pin.onnx"
(cd "$work" && onnx2tf -i voc_rw_pin.onnx -o out >convert.log 2>&1) || { tail -20 "$work/convert.log" >&2; exit 1; }
target="$root/separation/models/mdx_voc_ft_npu.tflite"
mv "$work/out/voc_rw_pin_float32.tflite" "$target"
# The app carries its own copy of the models.
ln -f "$target" "$root/app/src/main/assets/models/"
echo "wrote separation/models/mdx_voc_ft_npu.tflite"
