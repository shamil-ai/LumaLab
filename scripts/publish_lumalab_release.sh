#!/usr/bin/env bash
set -euo pipefail

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_DIR"

GRADLE_VERSION_NAME="$(sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)".*/\1/p' "$REPO_DIR/app/build.gradle.kts" | head -n1)"
GRADLE_VERSION_CODE="$(sed -nE 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+).*/\1/p' "$REPO_DIR/app/build.gradle.kts" | head -n1)"
GRADLE_VERSION_NAME="${GRADLE_VERSION_NAME:-1.0.4}"
GRADLE_VERSION_CODE="${GRADLE_VERSION_CODE:-4}"
TAG="${LUMALAB_TAG:-v${GRADLE_VERSION_NAME}}"
REPO="shamil-ai/LumaLab"
APK_NAME="LumaLab-${TAG}.apk"
BUILT_APK="$REPO_DIR/app/build/outputs/apk/debug/app-debug.apk"
HISTORY_DIR="$HOME/lumalab_release_history"
STAGE_DIR="$REPO_DIR/.release_tmp"
mkdir -p "$STAGE_DIR" "$HISTORY_DIR"
export TMPDIR="$STAGE_DIR"
NOTES_FILE="$STAGE_DIR/release_notes_${TAG}.md"

echo "=== [1/9] Verifying Critical Invariants ==="
grep -q "bubblePos" app/src/main/java/org/lumalab/app/ui/components/BottomGlassDock.kt
grep -q "LiquidGlassTabBar" app/src/main/java/org/lumalab/app/ui/components/BottomGlassDock.kt
grep -q "pl_shapes\|pl_controls_draw\|pl_controls_gallery" app/src/main/java/org/lumalab/app/ui/components/BottomGlassDock.kt
grep -q "Upward 3x3 Batch Actions Grid" app/src/main/java/org/lumalab/app/ui/components/LayerDrawer.kt
test -f app/src/main/java/org/lumalab/app/engine/DeltaApkPatcher.kt
grep -q "6238986403" app/src/main/java/org/lumalab/app/ui/components/UpdateDialog.kt
echo "Invariants OK."

echo "=== [2/9] Building Debug APK ==="
if [ "${LUMALAB_SKIP_BUILD:-0}" = "1" ] && [ -s "$BUILT_APK" ]; then
    echo "LUMALAB_SKIP_BUILD=1: Using existing up-to-date APK at $BUILT_APK"
else
    gradle assembleDebug --console=plain
fi
if [ ! -s "$BUILT_APK" ]; then
    echo "ERROR: Built APK not found at $BUILT_APK" >&2
    exit 1
fi

echo "=== [3/9] Computing APK Metadata & SHA-256 ==="
IST_TIME="$(TZ='Asia/Kolkata' date '+%d %b %Y, %I:%M %p IST')"
NEW_BYTES="$(stat -c%s "$BUILT_APK")"
NEW_MB="$(awk -v b="$NEW_BYTES" 'BEGIN { printf "%.1f", b / 1048576 }')"
NEW_SHA="$(sha256sum "$BUILT_APK" | awk '{print $1}')"
NEW_SHORT8="${NEW_SHA:0:8}"
NEW_SHORT12="${NEW_SHA:0:12}"
echo "New APK: ${NEW_MB} MB (${NEW_BYTES} bytes) | SHA-256: ${NEW_SHA}"

echo "=== [4/9] Generating Byte-Exact Smart Delta Patches ==="
mkdir -p "$STAGE_DIR" "$HISTORY_DIR"
MANIFEST_PATH="$STAGE_DIR/delta_manifest.json"
PATCH_REPORT=""

REUSE_READY=0
if [ "${LUMALAB_REUSE_DELTA:-0}" = "1" ] && [ -s "$MANIFEST_PATH" ]; then
    REUSE_READY="$(python3 - "$MANIFEST_PATH" "$NEW_SHA" "$STAGE_DIR" <<'PYEOF'
import json, os, sys
mpath, new_sha, sdir = sys.argv[1:]
try:
    m = json.load(open(mpath, "r", encoding="utf-8"))
    if m.get("target_sha256") != new_sha:
        print(0); sys.exit(0)
    patches = m.get("patches", [])
    if not patches:
        print(0); sys.exit(0)
    for p in patches:
        if not os.path.isfile(os.path.join(sdir, p["patch_name"])):
            print(0); sys.exit(0)
    print(1)
except Exception:
    print(0)
PYEOF
)"
fi

if [ "$REUSE_READY" = "1" ]; then
    echo "Reusing verified delta_manifest.json and .lpatch files for SHA ${NEW_SHORT8}..."
    PATCH_REPORT="$(python3 - "$MANIFEST_PATH" "$NEW_MB" <<'PYEOF'
import json, sys
m = json.load(open(sys.argv[1], "r", encoding="utf-8"))
new_mb = sys.argv[2]
for p in m.get("patches", []):
    pmb = p["patch_size"] / 1048576.0
    print(f"- {p['patch_name']}: {pmb:.2f} MB (saves {p['saved_percent']}% vs {new_mb} MB full APK, PASS byte-exact)")
PYEOF
)"
else
    find "$STAGE_DIR" -mindepth 1 -maxdepth 1 -exec rm -rf {} +

    PATCH_JSON_LIST="$STAGE_DIR/patches_meta.jsonl"
    : > "$PATCH_JSON_LIST"
    PATCH_FILES=()

    # Up to last 6 previous APKs newest-first so users on ANY recent version get a tiny .lpatch
    GENERATED_COUNT=0
    while IFS= read -r OLD_APK; do
        [ -f "$OLD_APK" ] || continue
        OLD_SHA="$(sha256sum "$OLD_APK" | awk '{print $1}')"
        if [ "$OLD_SHA" = "$NEW_SHA" ]; then
            continue
        fi
        OLD_SHORT8="${OLD_SHA:0:8}"
        OLD_BYTES="$(stat -c%s "$OLD_APK")"
        OLD_MB="$(awk -v b="$OLD_BYTES" 'BEGIN { printf "%.1f", b / 1048576 }')"
        PATCH_NAME="LumaLab-delta-${OLD_SHORT8}-to-${NEW_SHORT8}.lpatch"
        PATCH_PATH="$STAGE_DIR/$PATCH_NAME"
        echo "Generating patch from ${OLD_SHORT8}.apk (${OLD_MB} MB) -> ${NEW_SHORT8}..."
        SUMMARY_JSON="$(python3 "$REPO_DIR/scripts/make_delta_patch.py" "$OLD_APK" "$BUILT_APK" "$PATCH_PATH")"
        echo "$SUMMARY_JSON"
        PATCH_SIZE="$(python3 -c "import json,sys; d=json.loads(sys.argv[1]); print(d['patch_size'])" "$SUMMARY_JSON")"
        PATCH_SHA="$(python3 -c "import json,sys; d=json.loads(sys.argv[1]); print(d['patch_sha256'])" "$SUMMARY_JSON")"
        SAVED_PCT="$(python3 -c "import json,sys; d=json.loads(sys.argv[1]); print(d['saved_percent'])" "$SUMMARY_JSON")"
        PATCH_MB="$(awk -v b="$PATCH_SIZE" 'BEGIN { printf "%.2f", b / 1048576 }')"

        python3 - "$PATCH_JSON_LIST" "$OLD_SHA" "$OLD_SHORT8" "$PATCH_NAME" "$PATCH_SIZE" "$PATCH_SHA" "$SAVED_PCT" "$REPO" "$TAG" <<'PYEOF'
import json, sys
out_path, old_sha, old_short, pname, psize, psha, saved, repo, tag = sys.argv[1:]
entry = {
    "from_sha256": old_sha,
    "from_short": old_short,
    "patch_name": pname,
    "patch_size": int(psize),
    "patch_sha256": psha,
    "saved_percent": float(saved),
    "download_url": f"https://github.com/{repo}/releases/download/{tag}/{pname}",
}
with open(out_path, "a", encoding="utf-8") as f:
    f.write(json.dumps(entry) + "\n")
PYEOF

        PATCH_FILES+=("$PATCH_PATH")
        PATCH_REPORT+="- ${PATCH_NAME}: ${PATCH_MB} MB (saves ${SAVED_PCT}% vs ${NEW_MB} MB full APK, PASS byte-exact)\n"
        GENERATED_COUNT=$((GENERATED_COUNT + 1))
        if [ "$GENERATED_COUNT" -ge 6 ]; then
            break
        fi
    done < <(ls -1t "$HISTORY_DIR"/*.apk 2>/dev/null | head -n 8 || true)

    python3 - "$PATCH_JSON_LIST" "$MANIFEST_PATH" "$TAG" "$APK_NAME" "$NEW_SHA" "$NEW_BYTES" "$GRADLE_VERSION_CODE" <<'PYEOF'
import json, sys
jsonl_path, out_path, tag, target_asset, target_sha, target_size, vcode = sys.argv[1:]
patches = []
with open(jsonl_path, "r", encoding="utf-8") as f:
    for line in f:
        line = line.strip()
        if line:
            patches.append(json.loads(line))
manifest = {
    "schema": 1,
    "tag": tag,
    "version_code": int(vcode),
    "target_asset": target_asset,
    "target_sha256": target_sha,
    "target_size": int(target_size),
    "patches": patches,
}
with open(out_path, "w", encoding="utf-8") as f:
    json.dump(manifest, f, indent=2)
PYEOF
    echo "Generated $GENERATED_COUNT smart delta patch(es) + delta_manifest.json"
fi

echo "=== [5/9] Updating README.md & CHANGELOG Timestamp ==="
python3 - "$REPO_DIR/README.md" "$IST_TIME" "$TAG" "$NEW_MB" "$NEW_SHORT12" <<'PYEOF'
import re, sys
path, ist_time, tag, new_mb, short12 = sys.argv[1:]
with open(path, "r", encoding="utf-8") as f:
    text = f.read()
block = (
    "<!-- LUMALAB_UPDATED_START -->\n"
    f"> **Last Updated:** `{ist_time}` | **Version:** `{tag}` | **APK Size:** `{new_mb} MB` | **SHA-256:** `{short12}…`\n"
    "<!-- LUMALAB_UPDATED_END -->"
)
updated = re.sub(
    r"<!-- LUMALAB_UPDATED_START -->.*?<!-- LUMALAB_UPDATED_END -->",
    block,
    text,
    flags=re.DOTALL,
)
with open(path, "w", encoding="utf-8") as f:
    f.write(updated)
PYEOF

echo "=== [6/9] Committing & Pushing Branch + Tag to GitHub & GitLab ==="
BRANCH="$(git rev-parse --abbrev-ref HEAD)"
git add -A
git reset -- '*.apk' '*.jks' '*.keystore' '*.lpatch' '.release_tmp' '.release_tmp/*' 2>/dev/null || true
if ! git diff --cached --quiet; then
    git commit -m "Release ${TAG}: Universal All-Device Engine (Infinite-Sharp 1600% Zoom, Viewport-Tiled 3D & Zero-Lag UX)"
fi
git tag -f "$TAG"
git push origin "$BRANCH"
git push origin "refs/tags/${TAG}" --force

GITLAB_REMOTE="$(git remote -v | awk '/gitlab/ {print $1; exit}' || true)"
GITLAB_STATUS="Not configured (optional — run: git remote add gitlab <YOUR_GITLAB_URL> && git push gitlab ${BRANCH} --tags)"
if [ -n "$GITLAB_REMOTE" ]; then
    echo "Pushing to GitLab remote '$GITLAB_REMOTE'..."
    git push "$GITLAB_REMOTE" "$BRANCH"
    git push "$GITLAB_REMOTE" "refs/tags/${TAG}" --force
    GITLAB_STATUS="Pushed branch '${BRANCH}' and tag '${TAG}' to '${GITLAB_REMOTE}'"
    if command -v glab >/dev/null 2>&1; then
        echo "glab detected; attaching release assets to GitLab..."
        GLAB_ASSETS=("$BUILT_APK#$APK_NAME" "$MANIFEST_PATH#delta_manifest.json")
        shopt -s nullglob
        for pf in "$STAGE_DIR"/*.lpatch; do
            [ -f "$pf" ] && GLAB_ASSETS+=("$pf#$(basename "$pf")")
        done
        shopt -u nullglob
        glab release create "$TAG" "${GLAB_ASSETS[@]}" \
            --name "LumaLab $TAG" --notes "Released $TAG ($APK_NAME, $NEW_MB MB)" 2>/dev/null || true
    fi
else
    echo "INFO: $GITLAB_STATUS"
fi

echo "=== [7/9] Publishing to GitHub Release (${REPO} -> ${TAG}) FIRST ==="
GH_TOKEN="$(gh auth token | tr -d '\r\n ')"
if [ -z "$GH_TOKEN" ]; then
    echo "ERROR: Empty GitHub auth token from 'gh auth token'" >&2
    exit 1
fi

REL_JSON_FILE="$STAGE_DIR/release.json"
REL_HTTP="$(curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -o "$REL_JSON_FILE" -w "%{http_code}" \
    -H "Authorization: Bearer ${GH_TOKEN}" \
    -H "Accept: application/vnd.github+json" \
    "https://api.github.com/repos/${REPO}/releases/tags/${TAG}" || echo "000")"

REL_ID=""
if [ "$REL_HTTP" = "200" ]; then
    REL_ID="$(python3 -c "import json,sys; print(json.load(open(sys.argv[1], encoding='utf-8')).get('id',''))" "$REL_JSON_FILE" 2>/dev/null || true)"
fi

if [ -z "$REL_ID" ]; then
    CREATE_PAY="$STAGE_DIR/create_rel.json"
    CREATE_RESP="$STAGE_DIR/create_rel_resp.json"
    python3 - "$CREATE_PAY" "$TAG" <<'PYEOF'
import json, sys
out, tag = sys.argv[1:]
with open(out, "w", encoding="utf-8") as f:
    json.dump({"tag_name": tag, "name": f"LumaLab {tag}", "body": f"Preparing {tag}...", "draft": False, "prerelease": False}, f)
PYEOF
    CREATE_CODE="$(curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -o "$CREATE_RESP" -w "%{http_code}" \
        -X POST \
        -H "Authorization: Bearer ${GH_TOKEN}" \
        -H "Accept: application/vnd.github+json" \
        --data-binary "@${CREATE_PAY}" \
        "https://api.github.com/repos/${REPO}/releases")"
    if [ "$CREATE_CODE" != "201" ]; then
        gh release create "$TAG" --repo "$REPO" --title "LumaLab ${TAG}" --notes "Preparing ${TAG}..." --draft=false
    fi
    curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -o "$REL_JSON_FILE" \
        -H "Authorization: Bearer ${GH_TOKEN}" \
        -H "Accept: application/vnd.github+json" \
        "https://api.github.com/repos/${REPO}/releases/tags/${TAG}"
    REL_ID="$(python3 -c "import json,sys; print(json.load(open(sys.argv[1], encoding='utf-8'))['id'])" "$REL_JSON_FILE")"
fi

UPLOAD_BASE="$(python3 -c "import json,sys; print(json.load(open(sys.argv[1], encoding='utf-8'))['upload_url'].split('{')[0])" "$REL_JSON_FILE")"

# Remove stale target asset or leftover .uploading before atomic upload
mapfile -t STALE_APK_IDS < <(python3 - "$REL_JSON_FILE" "$APK_NAME" "${APK_NAME}.uploading" <<'PYEOF'
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
targets = set(sys.argv[2:])
for a in d.get("assets", []):
    if a.get("name") in targets:
        print(a["id"])
PYEOF
)
for aid in "${STALE_APK_IDS[@]}"; do
    [ -n "$aid" ] && curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -X DELETE \
        -H "Authorization: Bearer ${GH_TOKEN}" \
        "https://api.github.com/repos/${REPO}/releases/assets/${aid}" >/dev/null
done

echo "Uploading ${APK_NAME}.uploading atomically..."
UPLOAD_TMP="${APK_NAME}.uploading"
RESP_FILE="$STAGE_DIR/upload_resp.json"
HTTP_CODE="$(curl -4 --http1.1 --retry 4 --retry-delay 5 --retry-all-errors --connect-timeout 30 --max-time 3600 --speed-limit 1024 --speed-time 60 -sS -o "$RESP_FILE" -w "%{http_code}" \
    -X POST \
    -H "Authorization: Bearer ${GH_TOKEN}" \
    -H "Accept: application/vnd.github+json" \
    -H "Content-Type: application/vnd.android.package-archive" \
    -H "Expect:" \
    -T "${BUILT_APK}" \
    "${UPLOAD_BASE}?name=${UPLOAD_TMP}")"

echo "GitHub APK upload HTTP status: $HTTP_CODE"
if [ "$HTTP_CODE" != "201" ]; then
    echo "ERROR: GitHub APK upload failed (HTTP $HTTP_CODE):" >&2
    cat "$RESP_FILE" >&2
    exit 1
fi

UPLOADED_ASSET_ID="$(python3 -c "import json,sys; print(json.load(open(sys.argv[1], encoding='utf-8'))['id'])" "$RESP_FILE")"
PATCH_RESP="$STAGE_DIR/rename_resp.json"
RENAME_CODE="$(curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -o "$PATCH_RESP" -w "%{http_code}" \
    -X PATCH \
    -H "Authorization: Bearer ${GH_TOKEN}" \
    -H "Accept: application/vnd.github+json" \
    -d "{\"name\":\"${APK_NAME}\",\"label\":\"${APK_NAME}\"}" \
    "https://api.github.com/repos/${REPO}/releases/assets/${UPLOADED_ASSET_ID}")"
echo "GitHub APK finalize rename HTTP status: $RENAME_CODE"
if [ "$RENAME_CODE" != "200" ]; then
    echo "ERROR: Failed to finalize APK asset name (HTTP $RENAME_CODE)" >&2
    cat "$PATCH_RESP" >&2
    exit 1
fi

# Refresh release JSON and prune stale .lpatch files no longer referenced in delta_manifest.json
REL_AFTER_FILE="$STAGE_DIR/release_after.json"
curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -o "$REL_AFTER_FILE" \
    -H "Authorization: Bearer ${GH_TOKEN}" \
    -H "Accept: application/vnd.github+json" \
    "https://api.github.com/repos/${REPO}/releases/tags/${TAG}"

mapfile -t STALE_LPATCH_IDS < <(python3 - "$REL_AFTER_FILE" "$MANIFEST_PATH" <<'PYEOF'
import json, sys
rel = json.load(open(sys.argv[1], encoding="utf-8"))
man = json.load(open(sys.argv[2], encoding="utf-8"))
keep = {p["patch_name"] for p in man.get("patches", [])}
for a in rel.get("assets", []):
    name = a.get("name", "")
    if name.endswith(".lpatch") and name not in keep:
        print(a["id"])
PYEOF
)
for stale_id in "${STALE_LPATCH_IDS[@]}"; do
    [ -n "$stale_id" ] && curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -X DELETE \
        -H "Authorization: Bearer ${GH_TOKEN}" \
        "https://api.github.com/repos/${REPO}/releases/assets/${stale_id}" >/dev/null
done

CHECKSUMS_PATH="$STAGE_DIR/checksums.sha256"
printf "%s  %s\n" "$NEW_SHA" "$APK_NAME" > "$CHECKSUMS_PATH"

UPLOAD_LIST=("$CHECKSUMS_PATH" "$MANIFEST_PATH")
shopt -s nullglob
for pf in "$STAGE_DIR"/*.lpatch; do
    [ -f "$pf" ] && UPLOAD_LIST+=("$pf")
done
shopt -u nullglob

# Upload checksums, manifest, and .lpatch files via curl -4 --http1.1 (avoiding gh upload timeouts on Termux)
for fpath in "${UPLOAD_LIST[@]}"; do
    fname="$(basename "$fpath")"
    case "$fname" in
        *.json) ctype="application/json" ;;
        *.sha256) ctype="text/plain" ;;
        *) ctype="application/octet-stream" ;;
    esac
    mapfile -t OLD_ASSET_IDS < <(python3 - "$REL_AFTER_FILE" "$fname" <<'PYEOF'
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
target = sys.argv[2]
for a in d.get("assets", []):
    if a.get("name") == target:
        print(a["id"])
PYEOF
)
    for old_aid in "${OLD_ASSET_IDS[@]}"; do
        [ -n "$old_aid" ] && curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -X DELETE \
            -H "Authorization: Bearer ${GH_TOKEN}" \
            "https://api.github.com/repos/${REPO}/releases/assets/${old_aid}" >/dev/null
    done
    echo "Uploading ${fname} via curl -4 --http1.1..."
    ASSET_RESP="$STAGE_DIR/upload_${fname}.json"
    UP_CODE="$(curl -4 --http1.1 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 --max-time 120 --speed-limit 1024 --speed-time 45 -sS -o "$ASSET_RESP" -w "%{http_code}" \
        -X POST \
        -H "Authorization: Bearer ${GH_TOKEN}" \
        -H "Accept: application/vnd.github+json" \
        -H "Content-Type: ${ctype}" \
        -H "Expect:" \
        --data-binary "@${fpath}" \
        "${UPLOAD_BASE}?name=${fname}")"
    echo "GitHub upload HTTP status for ${fname}: ${UP_CODE}"
    if [ "$UP_CODE" != "201" ]; then
        echo "ERROR: Upload failed for ${fname} (HTTP $UP_CODE):" >&2
        cat "$ASSET_RESP" >&2
        exit 1
    fi
done

cat > "$NOTES_FILE" <<'EOF'
<!-- LANG:ML -->
### മലയാളം
- **ലോഞ്ച് ഇൻട്രോ വീഡിയോ സ്പ്ലാഷ് (`#000000`):** ആപ്പ് തുറക്കുമ്പോൾ പശ്ചാത്തല സംഗീതം നിർത്താതെ തന്നെ 3-സെക്കൻഡ് LumaLab ലോഗോ ആനിമേഷൻ ഫുൾ-സ്ക്രീനിൽ പ്ലേ ചെയ്ത് തയ്യാറായ എഡിറ്ററിലേക്ക് സ്മൂത്തായി കടക്കുന്നു.
- **ലിങ്ക്ഡ് ഷേപ്പ് ടെക്സ്റ്റ് ഫ്രെയിമുകൾ (`text frame`) & `In / Out` വാപ്പ്:** Elements ടാബിലെ `text frame` വഴി `1 → 2 → 3` ഫ്രെയിമുകളിലേക്ക് ടെക്സ്റ്റ് ഒഴുകുന്നു; Path-Text റീസൈസ് ബഗും 3D Material ഡ്രാഗ് & `N     ew` സ്പ്ലിറ്റ് ബഗും പരിഹരിച്ചു.
- **പൂർണ്ണമായി പുതുക്കിയ Eraser / BG Remove സ്റ്റുഡിയോ:** സൂം/പാൻ ചെയ്താലും തെന്നിപ്പോകാത്ത മാട്രിക്സ് ബ്രഷ് ട്രാക്കിംഗ്, `Smart Edge Lock`-ഓടുകൂടിയ `Repair`, ലോഗോകളിലെ ചാര/വെള്ള ഭാഗങ്ങൾ സംരക്ഷിക്കുന്ന **`Logo / Solid BG`** & **`Auto Subject`**, `Dark -> Light -> Red Mask` പ്രിവ്യൂ, വ്യതിരിക്തമായ 8 മോണോക്രോം ഐക്കണുകൾ, വ്യക്തമായ `Invert` / `Reset` ബട്ടണുകൾ.
- **പുതിയ 2026 Agentic `+ AI` (Gemini Hydrogen & Nano Banana 3):** `gemini-4-hydrogen`, `gemini-helium`, `gemini-3.8-flash` & **`gemini-nano-banana-3`** ഉപയോഗിച്ച് നിങ്ങൾ ആവശ്യപ്പെടുന്ന മലയാളം ഫോണ്ടുകളും നിറങ്ങളും ലേഔട്ടുകളും ക്യാൻവാസിൽ നേരിട്ട് നിർമ്മിക്കുന്നു (`Undo AI Edit` സഹിതം).
- **25%–1600% Infinite-Sharp സൂം & Low-RAM 60-120fps എഞ്ചിൻ:** എല്ലാ ഫോണുകൾക്കും അനുയോജ്യമായ `DeviceTierManager` (3GB മുതൽ 12GB+ RAM വരെ), പ്ലെയിൻ ടെക്സ്റ്റ്/വെക്റ്ററുകൾക്ക് പരിധിയില്ലാത്ത വ്യക്തത, Viewport-tiled 3D Material, `BitmapRegionDecoder` 1.75x+ സൂം ഡീറ്റെയിൽ, ഹാപ്റ്റിക് സ്നാപ്പ് ടിക്ക്.

<!-- LANG:EN -->
### English
- **Bundled Launch Intro Video Splash & Clean Graphic Studio:** Pure `#000000` muted launch intro (`logo_animation.mp4`) crossfading smoothly into the pre-warmed editor; removed unwanted `text path`/`text wrap`/`columns`/`to path` text clutter, `mockup`, and all video/MP4 editing options.
- **Linked Multi-Shape Text Flow (`text frame`), Dual `In / Out` Wrap, Path-Text & 3D Fixes:** Added `text frame` (`1 → 2 → 3` dynamic overflow flow across any shape combination) + `In / Out` object wrap; fixed `Text on Path` resize collapse and 3D Material drag/split bugs.
- **Rebuilt Eraser / Remove Engine:** Unified screen-to-bitmap inverse `Matrix` + dual crosshair reticle, `Manual` soft brush, `Repair` with **`Smart Edge Lock`**, **`AI-Auto`** (`Auto Subject` | `Logo / Solid BG` protecting grey/white logo parts + guided filter + color decontamination), 1-tap `Dark -> Light -> Red Mask` switcher, labeled `Invert` / `Reset` top actions, and 8 distinct monochrome tools.
- **Agentic `+ AI` Studio (Gemini Hydrogen / Helium + Nano Banana 3):** Replaced legacy `gemini-2.5-flash` defaults with **`gemini-4-hydrogen`**, `gemini-helium`, `gemini-3.8-flash`, and **`gemini-nano-banana-3`** image engine; supports 6-turn Gemini Function Calling across 16 direct canvas/font/color/3D/image tools, live `Test Connection & Models`, Android Keystore key protection, `Undo AI Edit`, and strict `#262626` monochrome UI.
- **Universal All-Device Engine (`25%`–`1600%` Infinite-Sharp Zoom):** `DeviceTierManager` (`LOW 32MB`/`MID 64MB`/`HIGH 112MB` RAM budgets + `onTrimMemory`), resolution-independent direct vector/subpixel text draw, frustum culling, `120ms` settled 3D viewport tiles, `1.75x+` `BitmapRegionDecoder` region streaming, toggleable haptic snap ticks, and 2-finger pinch/undo guard.

<!-- LANG:AR -->
### العربية
- **شاشة فيديو افتتاحية (`#000000`) وتبسيط الأدوات:** عرض شعار LumaLab دون إيقاف الموسيقى مع إزالة `mockup` وخيارات الفيديو MP4 والأدوات المكررة من شريط النص.
- **إطارات النصوص المترابطة (`text frame`) وإصلاح `Text on Path` و`3D Material`:** تدفق النص تلقائياً عبر الإطارات المرتبطة (`1 → 2 → 3`) وإصلاح تحجيم نص المسار وتوقف سحب النصوص ثلاثية الأبعاد.
- **إعادة بناء أداة الممحاة بالكامل:** تحويل دقيق للإحداثيات بدون انزلاق، فرشاة `Repair` مع **`Smart Edge Lock`**، وضع **`Auto Subject`** و**`Logo / Solid BG`** لحماية تفاصيل الشعارات، معاينة `Dark -> Light -> Red Mask` و8 أيقونات أحادية اللون واضحة.
- **استوديو `+ AI` الوكيل (`gemini-4-hydrogen` و`Nano Banana 3`) وتكبير 1600%:** استدعاء دوال Gemini المباشر للتحكم بالخطوط والألوان والطبقات وتوليد الصور، مع محرك `DeviceTierManager` ورسم المتجهات المباشر بدقة فائقة على جميع الأجهزة.

<!-- LANG:HI -->
### हिन्दी
- **लॉन्च इंट्रो स्प्लैश (`#000000`) व साफ़ ग्राफ़िक टूलबार:** बिना बैकग्राउंड म्यूज़िक रोके इंट्रो वीडियो, तथा `mockup`, अतिरिक्त टेक्स्ट विकल्प और सभी वीडियो/MP4 क्लटर हटाए गए।
- **लिंक्ड टेक्स्ट फ़्रेम (`text frame`), `In/Out` रैप व 3D/Path फ़िक्स:** `1 → 2 → 3` मल्टी-शेप टेक्स्ट फ़्लो, `Text on Path` रीसाइज़ फ़िक्स और 3D मटीरियल ड्रैग/स्प्लिट समाधान।
- **नया Eraser / BG Remove स्टूडियो:** सटीक मैट्रिक्स कर्सर मैपिंग, `Repair` + **`Smart Edge Lock`**, **`Auto Subject` | `Logo / Solid BG`** कटआउट, `Dark -> Light -> Red Mask` स्विचर, `Invert`/`Reset` व 8 अलग मोनोक्रोम आइकन।
- **Agentic `+ AI` (`gemini-4-hydrogen` + `Nano Banana 3`) व 1600% शार्प ज़ूम:** 16 डायरेक्ट कैनवास/फ़ॉन्ट टूल्स, `Test Connection & Models`, `Undo AI Edit`, `DeviceTierManager` और सभी डिवाइस पर 60-120fps वेक्टर-शार्प ज़ूम।

---
**Release Info:** `__APK_NAME__` · `__NEW_MB__ MB` · Updated `__IST_TIME__` · SHA-256: `__NEW_SHORT12__…`
**Need help or report an issue?** **+91 6238986403** • [Tap for WhatsApp](https://wa.me/916238986403?text=Hi%20LumaLab%20Support%2C%20) • [Telegram](https://t.me/+916238986403)
EOF
python3 - "$NOTES_FILE" "$APK_NAME" "$NEW_MB" "$IST_TIME" "$NEW_SHORT12" <<'PYEOF'
import sys
path, apk_name, new_mb, ist_time, short12 = sys.argv[1:]
with open(path, "r", encoding="utf-8") as f:
    text = f.read()
text = (
    text.replace("__APK_NAME__", apk_name)
    .replace("__NEW_MB__", new_mb)
    .replace("__IST_TIME__", ist_time)
    .replace("__NEW_SHORT12__", short12)
)
with open(path, "w", encoding="utf-8") as f:
    f.write(text)
PYEOF

REL_EDIT_PAYLOAD="$STAGE_DIR/edit_rel.json"
REL_EDIT_RESP="$STAGE_DIR/edit_rel_resp.json"
python3 - "$REL_EDIT_PAYLOAD" "$NOTES_FILE" "$TAG" <<'PYEOF'
import json, sys
out_path, notes_path, tag = sys.argv[1:]
with open(notes_path, "r", encoding="utf-8") as f:
    body = f.read()
with open(out_path, "w", encoding="utf-8") as f:
    json.dump({
        "name": f"LumaLab {tag} — Rebuilt Eraser, Agentic AI & Infinite-Sharp Zoom",
        "body": body,
        "draft": False,
        "make_latest": "true"
    }, f)
PYEOF
EDIT_CODE="$(curl -4 --retry 4 --retry-delay 3 --retry-all-errors --connect-timeout 30 -sS -o "$REL_EDIT_RESP" -w "%{http_code}" \
    -X PATCH -H "Authorization: Bearer ${GH_TOKEN}" -H "Accept: application/vnd.github+json" \
    --data-binary "@${REL_EDIT_PAYLOAD}" \
    "https://api.github.com/repos/${REPO}/releases/${REL_ID}")"
if [ "$EDIT_CODE" != "200" ]; then
    gh release edit "$TAG" --repo "$REPO" \
        --title "LumaLab ${TAG} — Rebuilt Eraser, Agentic AI & Infinite-Sharp Zoom" \
        --notes-file "$NOTES_FILE" \
        --latest --draft=false
fi

echo "=== [8/9] GitHub Upload Verified! Updating Delta History Archive (GitHub-Only Publish) ==="
# Save new APK into ~/lumalab_release_history and keep newest 6
cp -f "$BUILT_APK" "${HISTORY_DIR}/${NEW_SHORT8}.apk"
mapfile -t HIST_ALL < <(ls -1t "$HISTORY_DIR"/*.apk 2>/dev/null || true)
if [ "${#HIST_ALL[@]}" -gt 6 ]; then
    for oldf in "${HIST_ALL[@]:6}"; do
        rm -f "$oldf"
    done
fi

rm -rf "$STAGE_DIR"

echo "=== [9/9] RELEASE SUMMARY ==="
echo "Tag: $TAG"
echo "New APK: ${NEW_MB} MB (${NEW_BYTES} bytes)"
echo "New SHA-256: $NEW_SHA"
printf "%b" "$PATCH_REPORT"
echo "GitHub Release URL: https://github.com/${REPO}/releases/latest"
echo "Direct APK URL: https://github.com/${REPO}/releases/download/${TAG}/${APK_NAME}"
echo "GitLab Status: $GITLAB_STATUS"
echo "Delta History:"
ls -lh "$HISTORY_DIR"
