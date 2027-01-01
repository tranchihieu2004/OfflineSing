#!/bin/sh
# Converts the Voc FT model for the graphics processor. Run fetch_separation_models.sh first.
# Needs Python 3.12 with venv, and installs the converter into a directory of its own.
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

python -I "$root/scripts/pin_model_input.py" "$source_model" "$work/voc_ft.onnx"
(cd "$work" && onnx2tf -i voc_ft.onnx -o out >convert.log 2>&1) || { tail -20 "$work/convert.log" >&2; exit 1; }
mv "$work/out/voc_ft_float32.tflite" "$root/separation/models/mdx_voc_ft.tflite"
# The app carries its own copy of the models.
ln -f "$root/separation/models/mdx_voc_ft.tflite" "$root/app/src/main/assets/models/"
echo "wrote separation/models/mdx_voc_ft.tflite"
