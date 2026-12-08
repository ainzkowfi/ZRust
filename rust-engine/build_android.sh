#!/usr/bin/env bash
set -euo pipefail

# Build libzrust_engine.so for arm64-v8a when cargo-ndk and Android NDK are installed
cargo ndk -t arm64-v8a -o ../app/src/main/jniLibs build --release
