"""Fixes the batch size of an ONNX model at one, which the graphics processor needs."""
import sys

import onnx
from onnxsim import simplify

source, target = sys.argv[1], sys.argv[2]
model = onnx.load(source)
for value in list(model.graph.input) + list(model.graph.output):
    value.type.tensor_type.shape.dim[0].dim_value = 1
del model.graph.value_info[:]
simplified, ok = simplify(model)
if not ok:
    sys.exit("the simplified model does not give what the original gives")
onnx.save(simplified, target)
