#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# cargo-ndk resolves Cargo.toml and .cargo/config.toml relative to the working directory.
cd "$SCRIPT_DIR/rust-engine"
cargo ndk \
  --platform 24 \
  -t arm64-v8a \
  -t armeabi-v7a \
  -o ../app/src/main/jniLibs \
  build --release
