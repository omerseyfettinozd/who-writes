#!/usr/bin/env bash
# Builds the Android AAR (app/androidApp/libs/wwcore.aar) from core/mobile via gomobile bind.
set -euo pipefail

export PATH="$HOME/.local/go/bin:$HOME/go/bin:$PATH"

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
CORE_DIR="$ROOT_DIR/core"
OUT_DIR="$ROOT_DIR/app/androidApp/libs"
OUT_AAR="$OUT_DIR/wwcore.aar"

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}"

if [ ! -d "$ANDROID_HOME" ]; then
    echo "error: ANDROID_HOME directory not found: $ANDROID_HOME" >&2
    exit 1
fi
if [ ! -d "$ANDROID_NDK_HOME" ]; then
    echo "error: ANDROID_NDK_HOME directory not found: $ANDROID_NDK_HOME" >&2
    exit 1
fi

if ! command -v gomobile >/dev/null 2>&1 || ! command -v gobind >/dev/null 2>&1; then
    echo "== Installing gomobile & gobind"
    go install golang.org/x/mobile/cmd/gomobile@latest
    go install golang.org/x/mobile/cmd/gobind@latest
    echo "== Running gomobile init"
    gomobile init
fi

cd "$CORE_DIR"

if ! go list golang.org/x/mobile/bind >/dev/null 2>&1; then
    echo "== Adding golang.org/x/mobile/bind to core/go.mod"
    go get golang.org/x/mobile/bind
    go get ./mobile
fi

mkdir -p "$OUT_DIR"

echo "== Binding ./mobile -> $OUT_AAR"
gomobile bind \
    -target=android/arm64,android/arm,android/amd64 \
    -androidapi 26 \
    -javapkg io.whowrites.core \
    -ldflags="-s -w" \
    -trimpath \
    -o "$OUT_AAR" \
    ./mobile

ls -lh "$OUT_AAR"
