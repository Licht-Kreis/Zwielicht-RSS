#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
rustup target add aarch64-linux-android
cargo build --locked --release --target aarch64-linux-android
mkdir -p app/src/main/jniLibs/arm64-v8a
cp target/aarch64-linux-android/release/libzwielicht.so app/src/main/jniLibs/arm64-v8a/
./gradlew :app:assembleDebug
