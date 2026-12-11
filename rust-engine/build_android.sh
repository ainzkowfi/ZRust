#!/usr/bin/env bash
set -euo pipefail

# Build libzrust_engine.so for arm64-v8a and armeabi-v7a when cargo-ndk and Android NDK are installed
cargo ndk --platform 24 -t arm64-v8a -t armeabi-v7a -o ../app/src/main/jniLibs build --release
