#!/bin/bash
# MOMMY 설치 (맥). 터미널에 아래 한 줄을 붙여 넣는다. 같은 줄을 다시 치면 최신판으로 바뀐다.
#   curl -fsSL https://raw.githubusercontent.com/UHI-team/MOMMY-play/main/install.sh | bash
set -euo pipefail
REPO=UHI-team/MOMMY-play
ARCH=$(uname -m)                      # arm64 (M1·M2·M3·M4) / x86_64 (Intel)
URL="https://github.com/$REPO/releases/latest/download/MOMMY-mac-$ARCH.zip"
DEST=/Applications
[ -w "$DEST" ] || { DEST="$HOME/Applications"; mkdir -p "$DEST"; }
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

echo "MOMMY 를 받는 중이에요 (약 160 MB)…"
if ! curl -fL --progress-bar "$URL" -o "$TMP/MOMMY.zip"; then
  echo "이 맥($ARCH)용 MOMMY 를 받지 못했어요. 만든 사람에게 알려 주세요." >&2
  exit 1
fi
pkill -f "MOMMY.app/Contents/MacOS/MOMMY" 2>/dev/null || true   # 켜져 있으면 끄고 바꾼다
rm -rf "$DEST/MOMMY.app"
ditto -x -k "$TMP/MOMMY.zip" "$DEST"
echo ""
echo "설치 끝! 응용 프로그램(또는 런치패드)의 MOMMY 를 누르면 켜져요."
echo "지금 바로 켤게요."
open "$DEST/MOMMY.app"
