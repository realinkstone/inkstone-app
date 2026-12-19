#!/bin/sh
# Fetches the sherpa-onnx Android library (neural text to speech) into androidApp/libs. Not committed: about 37 MB.
set -e
V=1.13.4
D="$(cd "$(dirname "$0")/.." && pwd)/androidApp/libs"
mkdir -p "$D"
if [ ! -f "$D/sherpa-onnx.aar" ]; then
  curl -L -o "$D/sherpa-onnx.aar" "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$V/sherpa-onnx-static-link-onnxruntime-$V.aar"
fi
