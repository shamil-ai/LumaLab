#!/usr/bin/env bash
set -euo pipefail

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_DIR"

APK_OUT="$REPO_DIR/app/build/outputs/apk/release/app-release.apk"
DEST_APK="/sdcard/Download/LumaLab-test.apk"

echo "=== LumaLab Fast Incremental Local Build ==="
echo "Preserving Gradle/Kotlin caches (no rm -rf)..."

START_TS="$(date +%s)"
gradle assembleRelease \
    -x lintVitalAnalyzeRelease \
    -x lintVitalRelease \
    --max-workers=1 \
    -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m" \
    -Dkotlin.compiler.execution.strategy=in-process \
    --console=plain

if [ ! -s "$APK_OUT" ]; then
    echo "ERROR: Built APK not found at $APK_OUT" >&2
    exit 1
fi

mkdir -p "$(dirname "$DEST_APK")"
cp -f "$APK_OUT" "$DEST_APK"

END_TS="$(date +%s)"
ELAPSED="$((END_TS - START_TS))"
APK_MB="$(awk -v b="$(stat -c%s "$APK_OUT")" 'BEGIN { printf "%.1f", b / 1048576 }')"
APK_SHA="$(sha256sum "$APK_OUT" | awk '{print $1}')"

echo ""
echo "=== Build Complete in ${ELAPSED}s ==="
echo "APK:    $DEST_APK (${APK_MB} MB)"
echo "SHA256: $APK_SHA"
