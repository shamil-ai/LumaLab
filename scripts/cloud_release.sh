#!/usr/bin/env bash
set -euo pipefail

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_DIR"

GRADLE_FILE="$REPO_DIR/app/build.gradle.kts"
BUMP=0
WATCH=0
COMMIT_MSG=""

while [ "$#" -gt 0 ]; do
    case "$1" in
        --bump)
            BUMP=1
            ;;
        --watch)
            WATCH=1
            ;;
        -m|--message)
            shift
            COMMIT_MSG="${1:-}"
            ;;
        -h|--help)
            cat <<'EOF'
Usage: scripts/cloud_release.sh [--bump] [--watch] [-m "commit message"]

Options:
  --bump          Auto-bump versionCode (+1) and versionName patch (+1) in app/build.gradle.kts
  --watch         Follow the GitHub Actions run in the terminal after pushing
  -m, --message   Custom commit message if there are uncommitted changes
EOF
            exit 0
            ;;
        *)
            echo "Unknown option: $1" >&2
            exit 1
            ;;
    esac
    shift
done

if [ "$BUMP" = "1" ]; then
    python3 - "$GRADLE_FILE" <<'PYEOF'
import re, sys
path = sys.argv[1]
text = open(path, "r", encoding="utf-8").read()

vc_match = re.search(r'(\bversionCode\s*=\s*)(\d+)', text)
vn_match = re.search(r'(\bversionName\s*=\s*")(\d+)\.(\d+)\.(\d+)(")', text)
if not vc_match or not vn_match:
    raise SystemExit("Could not locate versionCode/versionName in app/build.gradle.kts")

new_vc = int(vc_match.group(2)) + 1
major, minor, patch = int(vn_match.group(2)), int(vn_match.group(3)), int(vn_match.group(4)) + 1
new_vn = f"{major}.{minor}.{patch}"

text = re.sub(r'(\bversionCode\s*=\s*)\d+', rf'\g<1>{new_vc}', text, count=1)
text = re.sub(r'(\bversionName\s*=\s*")\d+\.\d+\.\d+(")', rf'\g<1>{new_vn}\g<2>', text, count=1)
open(path, "w", encoding="utf-8").write(text)
print(f"Bumped app/build.gradle.kts -> versionCode={new_vc}, versionName={new_vn}")
PYEOF
fi

VERSION_NAME="$(sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)".*/\1/p' "$GRADLE_FILE" | head -n1)"
VERSION_CODE="$(sed -nE 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+).*/\1/p' "$GRADLE_FILE" | head -n1)"
if [ -z "$VERSION_NAME" ]; then
    echo "ERROR: Could not read versionName from $GRADLE_FILE" >&2
    exit 1
fi
TAG="v${VERSION_NAME}"

if [ -n "$(git status --porcelain)" ]; then
    git add -A
    MSG="${COMMIT_MSG:-Release ${TAG} (versionCode ${VERSION_CODE})}"
    git commit -m "$MSG"
fi

if git rev-parse -q --verify "refs/tags/${TAG}" >/dev/null; then
    echo "ERROR: Tag ${TAG} already exists locally. Pass --bump to advance versionName." >&2
    exit 1
fi

git tag -a "$TAG" -m "Release ${TAG}"
git push origin main --tags

REPO_SLUG="$(gh repo view --json nameWithOwner --jq '.nameWithOwner' 2>/dev/null || echo 'shamil-ai/LumaLab')"
echo ""
echo "=== Cloud Release Triggered: ${TAG} ==="
echo "Actions URL: https://github.com/${REPO_SLUG}/actions"
sleep 3
gh run list --limit 3 || true

if [ "$WATCH" = "1" ]; then
    RUN_ID="$(gh run list --limit 1 --json databaseId --jq '.[0].databaseId' 2>/dev/null || true)"
    if [ -n "$RUN_ID" ]; then
        gh run watch "$RUN_ID"
    fi
fi
