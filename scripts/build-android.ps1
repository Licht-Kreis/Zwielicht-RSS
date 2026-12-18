$ErrorActionPreference = 'Stop'
Push-Location "$PSScriptRoot\.."
try {
  $ndk = $env:ANDROID_NDK_HOME
  if (!$ndk) { $ndk = $env:ANDROID_NDK_ROOT }
  if (!$ndk) { throw 'Set ANDROID_NDK_HOME to your installed Android NDK directory.' }
  $clang = Join-Path $ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android26-clang.cmd'
  if (!(Test-Path $clang)) { throw "Missing linker $clang" }
  $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $clang
  $env:RUSTFLAGS = '-C link-arg=-Wl,-z,max-page-size=16384'
  rustup target add aarch64-linux-android
  if ($LASTEXITCODE) { throw 'Could not add Rust target' }
  cargo build --locked --release --target aarch64-linux-android
  if ($LASTEXITCODE) { throw 'Rust build failed' }
  $dest='app\src\main\jniLibs\arm64-v8a'
  New-Item -ItemType Directory -Force $dest | Out-Null
  Copy-Item 'target\aarch64-linux-android\release\libzwielicht.so' $dest -Force
  .\gradlew.bat :app:assembleDebug
  if ($LASTEXITCODE) { throw 'Android build failed' }
} finally { Pop-Location }
