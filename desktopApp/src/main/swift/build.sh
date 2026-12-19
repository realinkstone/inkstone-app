#!/bin/sh
# Builds InkAV.swift into one dylib for Apple silicon and Intel. Usage: build.sh <source> <output dylib> <scratch dir>
set -e
src="$1"; out="$2"; tmp="$3"
mkdir -p "$(dirname "$out")" "$tmp"
for arch in arm64 x86_64; do
  swiftc -O -swift-version 5 -emit-library -target "$arch-apple-macos13" -o "$tmp/libinkav-$arch.dylib" "$src" \
    -framework AVFoundation -framework AVKit -framework AppKit -framework CoreVideo -framework QuartzCore 2>"$tmp/swiftc-$arch.log" || { cat "$tmp/swiftc-$arch.log"; exit 1; }
done
lipo -create -output "$out" "$tmp/libinkav-arm64.dylib" "$tmp/libinkav-x86_64.dylib"
