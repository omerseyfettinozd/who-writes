#!/usr/bin/env bash
# Kullanım: scripts/check-go.sh <paket-yolu ör. ./engine/...>
# gofmt, vet, test (-race), Linux ve Windows derleme kontrolü yapar.
set -uo pipefail
export PATH=$HOME/.local/go/bin:$HOME/go/bin:$PATH
cd "$(dirname "$0")/../core" || exit 1
P=${1:-./...}
rc=0
echo "== gofmt"; out=$(gofmt -l $(go list -f '{{.Dir}}' $P 2>/dev/null)); [ -n "$out" ] && { echo "gofmt gerekli:"; echo "$out"; rc=1; }
echo "== vet";   CGO_ENABLED=0 go vet $P || rc=1
echo "== test";  CGO_ENABLED=1 go test -race -count=1 $P || rc=1
echo "== build linux";   CGO_ENABLED=0 GOOS=linux   go build $P || rc=1
echo "== build windows"; CGO_ENABLED=0 GOOS=windows go build $P || rc=1
echo "== build android"; CGO_ENABLED=0 GOOS=android GOARCH=arm64 go build $P || rc=1
[ $rc = 0 ] && echo "SONUC: TEMIZ" || echo "SONUC: HATA"
exit $rc
