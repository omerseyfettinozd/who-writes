#!/usr/bin/env bash
# Masaüstü whowritesd ikililerini dist/ altına derler (CGO_ENABLED=0).
set -euo pipefail

export PATH="$HOME/.local/go/bin:$HOME/go/bin:$PATH"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DIST="$ROOT/dist"
VERSION="$(git -C "$ROOT" describe --tags --always --dirty 2>/dev/null || echo dev)"
BASE_LDFLAGS="-s -w -X main.version=${VERSION}"

mkdir -p "$DIST/linux-amd64" "$DIST/linux-arm64" "$DIST/windows-amd64"

cd "$ROOT/core"

echo "== build linux-amd64 (${VERSION})"
CGO_ENABLED=0 GOOS=linux GOARCH=amd64 \
  go build -trimpath -ldflags "$BASE_LDFLAGS" \
  -o "$DIST/linux-amd64/whowritesd" ./cmd/whowritesd

echo "== build linux-arm64 (${VERSION})"
CGO_ENABLED=0 GOOS=linux GOARCH=arm64 \
  go build -trimpath -ldflags "$BASE_LDFLAGS" \
  -o "$DIST/linux-arm64/whowritesd" ./cmd/whowritesd

echo "== build windows-amd64 (${VERSION})"
CGO_ENABLED=0 GOOS=windows GOARCH=amd64 \
  go build -trimpath -ldflags "$BASE_LDFLAGS -H windowsgui" \
  -o "$DIST/windows-amd64/whowritesd.exe" ./cmd/whowritesd

ls -lh \
  "$DIST/linux-amd64/whowritesd" \
  "$DIST/linux-arm64/whowritesd" \
  "$DIST/windows-amd64/whowritesd.exe"
