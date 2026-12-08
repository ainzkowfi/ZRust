#!/usr/bin/env bash
set -euo pipefail

# Build libzrust_engine.so for arm64-v8a and armeabi-v7a using cargo-ndk
cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -o app/src/main/jniLibs \
  build --release --manifest-path rust-engine/Cargo.toml
