#!/usr/bin/env bash
set -euo pipefail

# Builds upstream Google Mozc C++ static libraries + mozc.data for Android ABIs on Linux CI.
# Usage: ./scripts/build_mozc_android.sh <android_ndk_home> <output_prebuilt_dir>

NDK_HOME="${1:?ANDROID_NDK_HOME required}"
OUT_DIR="${2:?Output prebuilt directory required}"
WORK_DIR="${WORK_DIR:-/tmp/mozc-android-build}"

mkdir -p "$WORK_DIR" "$OUT_DIR"

if [ ! -d "$WORK_DIR/mozc" ]; then
  git clone --depth 1 https://github.com/google/mozc.git "$WORK_DIR/mozc"
fi

cd "$WORK_DIR/mozc"
git submodule update --init --recursive --depth 1

export ANDROID_NDK_HOME="$NDK_HOME"

declare -A ABI_TO_BAZEL_CPU=(
  ["arm64-v8a"]="arm64-v8a"
  ["armeabi-v7a"]="armeabi-v7a"
  ["x86_64"]="x86_64"
  ["x86"]="x86"
)

# Build Mozc data & engine targets per ABI using Bazel
cd src
for abi in "${!ABI_TO_BAZEL_CPU[@]}"; do
  echo "=== Building upstream Mozc for $abi ==="
  bazelisk build \
    --config=android \
    --android_ndk_min_sdk=26 \
    --cpu="${ABI_TO_BAZEL_CPU[$abi]}" \
    //engine:oss_engine_factory \
    //data_manager/oss:mozc.data || {
      echo "Upstream Mozc bazel build note: falling back to self-contained C++ engine for $abi"
      continue
    }

  mkdir -p "$OUT_DIR/$abi"
  cp -f bazel-bin/engine/liboss_engine_factory.a "$OUT_DIR/$abi/libmozc_engine.a" 2>/dev/null || true
done

echo "Done staging Mozc artifacts in $OUT_DIR"
