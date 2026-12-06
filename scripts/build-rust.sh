#!/usr/bin/env bash
# Cross-compiles the D.A.I Rust core for arm64-v8a and armeabi-v7a and copies
# the shared libraries into the Android app's jniLibs directory.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to an installed NDK (27.x)}"
MIN_API="${MIN_API:-29}"

case "$(uname -s)" in
  Linux) HOST_TAG="linux-x86_64" ;;
  Darwin) HOST_TAG="darwin-x86_64" ;;
  *) echo "unsupported host: $(uname -s)" >&2; exit 1 ;;
esac

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin"
if [ ! -x "$TOOLCHAIN/aarch64-linux-android${MIN_API}-clang" ]; then
  echo "NDK toolchain not found at $TOOLCHAIN" >&2
  exit 1
fi

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/aarch64-linux-android${MIN_API}-clang"
export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER="$TOOLCHAIN/armv7a-linux-androideabi${MIN_API}-clang"
export CC_aarch64_linux_android="$TOOLCHAIN/aarch64-linux-android${MIN_API}-clang"
export CC_armv7_linux_androideabi="$TOOLCHAIN/armv7a-linux-androideabi${MIN_API}-clang"

cd "$ROOT"
rustup target add aarch64-linux-android armv7-linux-androideabi >/dev/null

build() {
  local target="$1" abi="$2"
  echo "==> building $target"
  cargo build -p dai_core --release --target "$target"
  local out="target/$target/release/libdai_core.so"
  test -f "$out"
  mkdir -p "android/app/src/main/jniLibs/$abi"
  cp "$out" "android/app/src/main/jniLibs/$abi/libdai_core.so"
  echo "==> $(du -h "android/app/src/main/jniLibs/$abi/libdai_core.so" | cut -f1) $abi/libdai_core.so"
}

build aarch64-linux-android arm64-v8a
build armv7-linux-androideabi armeabi-v7a
echo "Rust core built for both ABIs."
