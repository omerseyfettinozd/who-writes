#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP_DIR="$ROOT_DIR/app"
RESOURCES_DIR="$APP_DIR/desktopApp/resources"
DIST_DIR="$ROOT_DIR/dist"
PACKAGES_DIR="$DIST_DIR/packages"
BUILD_CORE_SCRIPT="$ROOT_DIR/scripts/build-desktop.sh"
APP_VERSION="${APP_VERSION:-$(grep -oE 'appVersion = "[^"]+"' "$(dirname "$0")/../app/desktopApp/build.gradle.kts" | grep -oE "[0-9]+\.[0-9]+\.[0-9]+")}"

SKIP_CORE=0

usage() {
    cat <<'EOF'
Kullanım: scripts/package-desktop.sh [--skip-core]

Seçenekler:
  --skip-core   Go daemon derleme adımını (scripts/build-desktop.sh) atlar;
                mevcut dist/ veya app/desktopApp/resources/ içindeki ikililerle devam eder.
  -h, --help    Bu yardım metnini gösterir.
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --skip-core)
            SKIP_CORE=1
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "HATA: Bilinmeyen argüman: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

detect_os() {
    case "$(uname -s)" in
        Linux*) echo "linux" ;;
        MINGW*|MSYS*|CYGWIN*) echo "windows" ;;
        Darwin*) echo "macos" ;;
        *) echo "unknown" ;;
    esac
}

detect_arch() {
    case "$(uname -m)" in
        x86_64|amd64) echo "x64" ;;
        aarch64|arm64) echo "arm64" ;;
        *) uname -m ;;
    esac
}

copy_daemon_binary() {
    local dst="$1"
    shift
    local src
    for src in "$@"; do
        if [[ -f "$src" ]]; then
            mkdir -p "$(dirname "$dst")"
            cp "$src" "$dst"
            if [[ "$dst" != *.exe ]]; then
                chmod +x "$dst"
            fi
            echo "  + Daemon kopyalandı: ${src#"$ROOT_DIR"/} -> ${dst#"$ROOT_DIR"/}"
            return 0
        fi
    done
    return 1
}

HOST_OS="$(detect_os)"
HOST_ARCH="$(detect_arch)"
echo "==> Who Writes masaüstü paketleme başlıyor (platform: $HOST_OS-$HOST_ARCH, sürüm: $APP_VERSION)"

# 1. Go daemon ikililerini derle
if [[ "$SKIP_CORE" -eq 0 ]]; then
    if [[ -x "$BUILD_CORE_SCRIPT" ]]; then
        echo "==> Go daemon ikilileri derleniyor (scripts/build-desktop.sh)..."
        "$BUILD_CORE_SCRIPT"
    elif [[ -f "$BUILD_CORE_SCRIPT" ]]; then
        echo "==> Go daemon ikilileri derleniyor (bash scripts/build-desktop.sh)..."
        bash "$BUILD_CORE_SCRIPT"
    else
        echo "HATA: $BUILD_CORE_SCRIPT bulunamadı (Görev G / whowritesd henüz eklenmemiş olabilir)." >&2
        echo "      Önce scripts/build-desktop.sh ekleyin veya yalnızca arayüz paketini denemek için --skip-core kullanın." >&2
        exit 1
    fi
else
    echo "==> --skip-core verildi; Go daemon derleme adımı atlanıyor."
fi

# 2. Daemon ikililerini ve statik paket kaynaklarını app/desktopApp/resources altına yerleştir
echo "==> Paket kaynakları hazırlanıyor ($RESOURCES_DIR)..."
mkdir -p \
    "$RESOURCES_DIR/linux" \
    "$RESOURCES_DIR/linux-x64" \
    "$RESOURCES_DIR/linux-arm64" \
    "$RESOURCES_DIR/windows" \
    "$RESOURCES_DIR/windows-x64"

cp "$ROOT_DIR/packaging/linux/who-writes.desktop" "$RESOURCES_DIR/linux/who-writes.desktop"
cp "$ROOT_DIR/packaging/icons/who-writes.png" "$RESOURCES_DIR/linux/who-writes.png"
cp "$ROOT_DIR/packaging/icons/who-writes.ico" "$RESOURCES_DIR/windows/who-writes.ico"

COPIED_DAEMONS=0
if copy_daemon_binary "$RESOURCES_DIR/linux-x64/whowritesd" \
    "$DIST_DIR/linux-amd64/whowritesd" \
    "$DIST_DIR/linux-x64/whowritesd" \
    "$DIST_DIR/whowritesd-linux-amd64"; then
    COPIED_DAEMONS=$((COPIED_DAEMONS + 1))
fi
if copy_daemon_binary "$RESOURCES_DIR/linux-arm64/whowritesd" \
    "$DIST_DIR/linux-arm64/whowritesd" \
    "$DIST_DIR/whowritesd-linux-arm64"; then
    COPIED_DAEMONS=$((COPIED_DAEMONS + 1))
fi
if copy_daemon_binary "$RESOURCES_DIR/windows-x64/whowritesd.exe" \
    "$DIST_DIR/windows-amd64/whowritesd.exe" \
    "$DIST_DIR/windows-x64/whowritesd.exe" \
    "$DIST_DIR/whowritesd-windows-amd64.exe"; then
    COPIED_DAEMONS=$((COPIED_DAEMONS + 1))
fi

CURRENT_DAEMON_PATH="$RESOURCES_DIR/$HOST_OS-$HOST_ARCH/whowritesd"
if [[ "$HOST_OS" == "windows" ]]; then
    CURRENT_DAEMON_PATH="${CURRENT_DAEMON_PATH}.exe"
fi
if [[ ! -f "$CURRENT_DAEMON_PATH" ]]; then
    echo "UYARI: Bu platform için gömülü daemon ikilisi yok (${CURRENT_DAEMON_PATH#"$ROOT_DIR"/})." >&2
fi

# 3. Gradle masaüstü paketleme
mkdir -p "$PACKAGES_DIR"
BINARIES_DIR="$APP_DIR/desktopApp/build/compose/binaries/main"
DISTRIBUTABLE_DIR="$BINARIES_DIR/app/WhoWrites"

cd "$APP_DIR"

if [[ "$HOST_OS" == "linux" ]]; then
    HAS_DEB=0
    HAS_RPM=0
    HAS_APPIMAGETOOL=0
    if command -v dpkg-deb >/dev/null 2>&1 && command -v fakeroot >/dev/null 2>&1; then
        HAS_DEB=1
    fi
    if command -v rpmbuild >/dev/null 2>&1; then
        HAS_RPM=1
    fi
    if command -v appimagetool >/dev/null 2>&1; then
        HAS_APPIMAGETOOL=1
    fi

    if [[ "$HAS_DEB" -eq 1 && "$HAS_RPM" -eq 1 ]]; then
        echo "==> Tüm Linux paket formatları destekleniyor; packageDistributionForCurrentOS çalıştırılıyor..."
        ./gradlew :desktopApp:packageDistributionForCurrentOS :desktopApp:createDistributable --console=plain
    else
        GRADLE_TASKS=(":desktopApp:createDistributable" ":desktopApp:packageAppImage")
        if [[ "$HAS_DEB" -eq 1 ]]; then
            GRADLE_TASKS+=(":desktopApp:packageDeb")
        else
            echo "BİLGİ: .deb paketi atlanıyor (dpkg-deb veya fakeroot kurulu değil)."
        fi
        if [[ "$HAS_RPM" -eq 1 ]]; then
            GRADLE_TASKS+=(":desktopApp:packageRpm")
        else
            echo "BİLGİ: .rpm paketi atlanıyor (rpmbuild kurulu değil)."
        fi
        echo "==> Gradle görevleri çalıştırılıyor: ${GRADLE_TASKS[*]}"
        ./gradlew "${GRADLE_TASKS[@]}" --console=plain
    fi

    # Üretilen .deb ve .rpm paketlerini dist/packages altına kopyala
    for fmt_dir in deb rpm; do
        if [[ -d "$BINARIES_DIR/$fmt_dir" ]]; then
            find "$BINARIES_DIR/$fmt_dir" -maxdepth 1 -type f \( -name '*.deb' -o -name '*.rpm' \) -exec cp -f {} "$PACKAGES_DIR/" \;
        fi
    done

    # appimagetool mevcutsa tek dosyalık .AppImage üret
    if [[ "$HAS_APPIMAGETOOL" -eq 1 ]]; then
        echo "==> AppImage üretiliyor (appimagetool)..."
        APPDIR_TMP="$DIST_DIR/WhoWrites.AppDir"
        rm -rf "$APPDIR_TMP"
        mkdir -p "$APPDIR_TMP/usr/lib/WhoWrites"
        cp -a "$DISTRIBUTABLE_DIR/." "$APPDIR_TMP/usr/lib/WhoWrites/"
        cp "$ROOT_DIR/packaging/linux/who-writes.desktop" "$APPDIR_TMP/who-writes.desktop"
        cp "$ROOT_DIR/packaging/icons/who-writes.png" "$APPDIR_TMP/who-writes.png"
        ln -sf who-writes.png "$APPDIR_TMP/.DirIcon"
        cat > "$APPDIR_TMP/AppRun" <<'APPRUN'
#!/usr/bin/env bash
HERE="$(dirname "$(readlink -f "$0")")"
exec "$HERE/usr/lib/WhoWrites/bin/WhoWrites" "$@"
APPRUN
        chmod +x "$APPDIR_TMP/AppRun"
        APPIMAGE_OUT="$PACKAGES_DIR/WhoWrites-${APP_VERSION}-linux-${HOST_ARCH}.AppImage"
        appimagetool "$APPDIR_TMP" "$APPIMAGE_OUT"
        rm -rf "$APPDIR_TMP"
    else
        echo "BİLGİ: Tek dosyalık .AppImage atlanıyor (appimagetool kurulu değil; jpackage app-image üretildi)."
    fi

    # Taşınabilir Linux arşivi (tar.gz + zip)
    TAR_OUT="$PACKAGES_DIR/WhoWrites-${APP_VERSION}-linux-${HOST_ARCH}.tar.gz"
    tar -C "$BINARIES_DIR/app" -czf "$TAR_OUT" WhoWrites
    echo "  + Taşınabilir tar.gz: ${TAR_OUT#"$ROOT_DIR"/}"

    if command -v zip >/dev/null 2>&1; then
        ZIP_OUT="$PACKAGES_DIR/WhoWrites-${APP_VERSION}-linux-${HOST_ARCH}.zip"
        rm -f "$ZIP_OUT"
        (cd "$BINARIES_DIR/app" && zip -qr "$ZIP_OUT" WhoWrites)
        echo "  + Taşınabilir zip:    ${ZIP_OUT#"$ROOT_DIR"/}"
    fi

    echo ""
    echo "NOT (Windows paketleri):"
    echo "  Windows kurulum paketleri (.msi / .exe) yalnızca Windows üzerinde (jpackage + WiX) üretilebilir."
    echo "  Windows'ta taşınabilir zip için: cd app && ./gradlew :desktopApp:createDistributable"
    echo "  Çıktı dizini: app/desktopApp/build/compose/binaries/main/app/WhoWrites"

elif [[ "$HOST_OS" == "windows" ]]; then
    echo "==> Windows dağıtım paketleri üretiliyor (packageDistributionForCurrentOS + createDistributable)..."
    ./gradlew :desktopApp:packageDistributionForCurrentOS :desktopApp:createDistributable --console=plain

    for fmt_dir in msi exe; do
        if [[ -d "$BINARIES_DIR/$fmt_dir" ]]; then
            find "$BINARIES_DIR/$fmt_dir" -maxdepth 1 -type f \( -name '*.msi' -o -name '*.exe' \) -exec cp -f {} "$PACKAGES_DIR/" \;
        fi
    done

    ZIP_OUT="$PACKAGES_DIR/WhoWrites-${APP_VERSION}-windows-${HOST_ARCH}.zip"
    rm -f "$ZIP_OUT"
    if command -v zip >/dev/null 2>&1; then
        (cd "$BINARIES_DIR/app" && zip -qr "$ZIP_OUT" WhoWrites)
        echo "  + Taşınabilir zip: ${ZIP_OUT#"$ROOT_DIR"/}"
    else
        echo "  + Taşınabilir dizin: ${DISTRIBUTABLE_DIR#"$ROOT_DIR"/}"
    fi
else
    echo "HATA: Desteklenmeyen işletim sistemi: $HOST_OS ($(uname -s))" >&2
    exit 1
fi

echo ""
echo "==> Paketleme tamamlandı. Çıktılar ($PACKAGES_DIR):"
ls -lh "$PACKAGES_DIR"
