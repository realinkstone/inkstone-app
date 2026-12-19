#!/usr/bin/env python3
"""Rebuilds the Core ML copy of the Real-ESRGAN anime x2 model from the TFLite file the Android app ships.

The graph is small and fixed: a 3x3 convolution and PReLU stack at 256x256, a last convolution to 48 channels that depth-to-space
turns into a 4x picture, a nearest-neighbour 4x copy of the input added to it, and a 2x2 average pool that brings it to 2x. This script
reads the weights out of the TFLite flatbuffer and rebuilds the same graph with the Core ML MIL builder, then checks the result against
the LiteRT interpreter on a few tiles.

Setup (Python 3.12):  python3.12 -m venv venv && venv/bin/pip install numpy coremltools tflite ai-edge-litert
Run:                  venv/bin/python scripts/make-upscale-model.py
"""
import os
import sys

import numpy as np
import tflite
import coremltools as ct
from coremltools.converters.mil import Builder as mb
from coremltools.converters.mil.mil import types

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCE = os.path.join(ROOT, "androidApp/src/main/assets/models/realesr_animevideov3_x2_256.tflite")
TARGET = os.path.join(ROOT, "apple/Shared/Models/RealESRGANAnimeX2.mlpackage")
TILE = 256


def read_graph(path):
    model = tflite.Model.GetRootAsModel(open(path, "rb").read(), 0)
    graph = model.Subgraphs(0)

    def tensor(index):
        t = graph.Tensors(index)
        data = model.Buffers(t.Buffer()).DataAsNumpy()
        shape = [t.Shape(i) for i in range(t.ShapeLength())]
        return np.frombuffer(data.tobytes(), dtype=np.float32).reshape(shape)

    convs, prelus = [], []
    for i in range(graph.OperatorsLength()):
        op = graph.Operators(i)
        code = model.OperatorCodes(op.OpcodeIndex())
        builtin = max(code.BuiltinCode(), code.DeprecatedBuiltinCode())
        if builtin == tflite.BuiltinOperator.CONV_2D:
            convs.append((tensor(op.Inputs(1)), tensor(op.Inputs(2))))
        elif builtin == tflite.BuiltinOperator.PRELU:
            prelus.append(tensor(op.Inputs(1)).reshape(-1))
    return convs, prelus


def build(convs, prelus):
    @mb.program(input_specs=[mb.TensorSpec(shape=(1, TILE, TILE, 3), dtype=types.fp32)])
    def program(input):
        # The tiling hands over NHWC floats, as the TFLite model takes them; the graph itself runs in NCHW.
        nchw = mb.transpose(x=input, perm=[0, 3, 1, 2])
        y = nchw
        for (weight, bias), alpha in zip(convs[:-1], prelus):
            # TFLite keeps filters as OHWI; Core ML wants OIHW.
            y = mb.conv(x=y, weight=weight.transpose(0, 3, 1, 2).copy(), bias=bias, strides=[1, 1], pad_type="same", dilations=[1, 1])
            y = mb.prelu(x=y, alpha=alpha)
        weight, bias = convs[-1]
        # The last convolution's 48 channels are the TFLite depth-to-space order (dh, dw, c); pixel_shuffle wants (c, dh, dw).
        order = [(dh * 4 + dw) * 3 + c for c in range(3) for dh in range(4) for dw in range(4)]
        weight = weight.transpose(0, 3, 1, 2)[order].copy()
        bias = bias[order].copy()
        y = mb.conv(x=y, weight=weight, bias=bias, strides=[1, 1], pad_type="same", dilations=[1, 1])
        y = mb.pixel_shuffle(x=y, upscale_factor=4)
        base = mb.upsample_nearest_neighbor(x=nchw, scale_factor_height=4.0, scale_factor_width=4.0)
        y = mb.add(x=y, y=base)
        y = mb.avg_pool(x=y, kernel_sizes=[2, 2], strides=[2, 2], pad_type="valid")
        return mb.transpose(x=y, perm=[0, 2, 3, 1], name="output")

    return program


def main():
    convs, prelus = read_graph(SOURCE)
    assert len(convs) == 18 and len(prelus) == 17, (len(convs), len(prelus))
    program = build(convs, prelus)
    model = ct.convert(
        program,
        convert_to="mlprogram",
        minimum_deployment_target=ct.target.iOS17,
        compute_precision=ct.precision.FLOAT16,
        inputs=[ct.TensorType(name="input", shape=(1, TILE, TILE, 3), dtype=np.float32)],
        outputs=[ct.TensorType(name="output", dtype=np.float32)],
    )
    model.short_description = "Real-ESRGAN realesr-animevideov3, 2x, fixed 256x256 tiles. BSD 3-Clause, see the NOTICE next to the TFLite model."
    model.author = "Xintao Wang et al. (Real-ESRGAN)"
    os.makedirs(os.path.dirname(TARGET), exist_ok=True)
    model.save(TARGET)
    print("saved", TARGET)
    check(model)


def check(model):
    from ai_edge_litert.interpreter import Interpreter

    interpreter = Interpreter(model_path=SOURCE)
    interpreter.allocate_tensors()
    inp = interpreter.get_input_details()[0]["index"]
    out = interpreter.get_output_details()[0]["index"]
    rng = np.random.default_rng(7)
    worst = 0.0
    for case in range(3):
        if case == 0:
            tile = rng.random((1, TILE, TILE, 3), dtype=np.float32)
        elif case == 1:
            gradient = np.linspace(0, 1, TILE, dtype=np.float32)
            tile = np.stack([np.tile(gradient, (TILE, 1)), np.tile(gradient[:, None], (1, TILE)), np.full((TILE, TILE), 0.4, np.float32)], axis=-1)[None]
        else:
            tile = np.full((1, TILE, TILE, 3), 0.5, np.float32)
        interpreter.set_tensor(inp, tile)
        interpreter.invoke()
        reference = interpreter.get_tensor(out)
        predicted = model.predict({"input": tile})["output"]
        diff = np.abs(predicted - reference)
        print(f"case {case}: max {diff.max():.4f} mean {diff.mean():.5f}")
        worst = max(worst, float(diff.mean()))
    if worst > 0.01:
        sys.exit("the Core ML model does not match the TFLite model")


if __name__ == "__main__":
    main()
