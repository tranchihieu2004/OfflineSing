"""Rewrites each rank-4 MatMul with a 2-D weight as Reshape, 2-D MatMul and Reshape.

The NPU runtime takes the 2-D form; the result is numerically the same as the original.
Usage: python rewrite_matmul.py <source.onnx> <target.onnx>
"""
import sys

import numpy as np
import onnx
from onnx import helper, numpy_helper, shape_inference


def main(source, target):
    model = onnx.load(source)
    graph = model.graph
    inferred = shape_inference.infer_shapes(model)
    shapes = {}
    for value in list(inferred.graph.value_info) + list(inferred.graph.input) + list(inferred.graph.output):
        shapes[value.name] = [
            dim.dim_value if dim.HasField("dim_value") else dim.dim_param
            for dim in value.type.tensor_type.shape.dim
        ]
    initializers = {tensor.name: tensor for tensor in graph.initializer}
    new_nodes, rewritten = [], 0
    for index, node in enumerate(graph.node):
        if node.op_type != "MatMul" or node.input[1] not in initializers:
            new_nodes.append(node)
            continue
        activation, weight_name = node.input[0], node.input[1]
        dims = shapes[activation]
        if len(dims) != 4:
            new_nodes.append(node)
            continue
        weight = numpy_helper.to_array(initializers[weight_name])
        assert weight.ndim == 2, weight.shape
        k, m = weight.shape
        assert dims[-1] == k, (dims, weight.shape)
        _, c, h, _ = dims
        tag = f"mm{index}"
        shape_in = numpy_helper.from_array(np.array([-1, k], dtype="int64"), f"{tag}_in")
        shape_out = numpy_helper.from_array(np.array([-1, c, h, m], dtype="int64"), f"{tag}_out")
        graph.initializer.extend([shape_in, shape_out])
        flat, product = f"{tag}_flat", f"{tag}_prod"
        new_nodes.append(helper.make_node("Reshape", [activation, shape_in.name], [flat], name=f"{tag}_reshape_in"))
        new_nodes.append(helper.make_node("MatMul", [flat, weight_name], [product], name=f"{tag}_matmul"))
        new_nodes.append(helper.make_node("Reshape", [product, shape_out.name], list(node.output), name=f"{tag}_reshape_out"))
        rewritten += 1
    del graph.node[:]
    graph.node.extend(new_nodes)
    del graph.value_info[:]
    onnx.checker.check_model(model)
    onnx.save(model, target)
    print(f"rewritten {rewritten} MatMul nodes")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
