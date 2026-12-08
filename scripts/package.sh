#!/usr/bin/env bash
# 일반 사용자용 게임 패키지를 만든다 (Java 를 안에 넣어서, 받는 사람은 Java 를 깔 필요가 없다).
#   맥:     build/package/MOMMY.app        → build/package/MOMMY-mac-<arm64|x86_64>.zip
#   윈도우: build/package/MOMMY/MOMMY.exe  → build/package/MOMMY-windows-x64.zip   (Git Bash 에서 실행)
# jpackage 는 지금 운영체제용 패키지만 만들 수 있어서, 맥·윈도우 패키지는 각 운영체제에서 만든다
# (.github/workflows/package.yml 이 GitHub Actions 로 둘 다 만든다).
# 클라이언트는 옵션 없이 켜지면 팀 서버(GameConfig.PUBLIC_HOST)로 접속한다.
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION="${1:-1.0.0}"   # 앱 버전 (숫자.숫자.숫자)
LIB=build/install/mommy-client/lib
OUT=build/package
# 게임이 쓰는 자바 모듈 (jdeps 로 확인한 것 + JavaFX·한글 처리에 필요한 것)
MODULES=java.base,java.desktop,java.logging,java.xml,java.prefs,java.scripting,java.naming,java.management,jdk.unsupported,jdk.unsupported.desktop,jdk.jfr,jdk.jsobject,jdk.xml.dom,jdk.localedata,jdk.charsets,jdk.crypto.ec,jdk.zipfs

echo "[1/3] 빌드"
./gradlew -q installDist
MAIN_JAR=$(cd "$LIB" && ls MOMMY-*.jar | head -1)
rm -rf "$OUT" && mkdir -p "$OUT"
# 바탕화면처럼 iCloud 로 동기화되는 폴더는 macOS 가 파일에 표시(xattr)를 붙여 앱 서명이 막힌다
# → 동기화 안 되는 임시 폴더에서 만들고, 다 만든 압축 파일만 build/package 로 가져온다
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/lib" "$WORK/out"
cp "$LIB"/*.jar "$WORK/lib/"
command -v xattr >/dev/null && xattr -cr "$WORK/lib" || true

COMMON=(--type app-image --name MOMMY --app-version "$VERSION" --vendor UHI
        --description "MOMMY - 2인 협동 공포 등반 게임"
        --input "$WORK/lib" --main-jar "$MAIN_JAR" --main-class mommy.client.app.ClientMain
        --add-modules "$MODULES" --jlink-options "--strip-debug --no-man-pages --no-header-files --include-locales=en,ko"
        --java-options "-Dfile.encoding=UTF-8" --java-options "--enable-native-access=ALL-UNNAMED" --dest "$WORK/out")

case "$(uname -s)" in
  Darwin)
    echo "[2/3] 맥 앱 만들기"
    jpackage "${COMMON[@]}" --icon packaging/icons/mommy.icns \
      --java-options "-Dapple.awt.application.name=MOMMY"
    ZIP="$OUT/MOMMY-mac-$(uname -m).zip"
    echo "[3/3] 압축 → $ZIP"
    ditto -c -k --sequesterRsrc --keepParent "$WORK/out/MOMMY.app" "$ZIP"
    ;;
  MINGW*|MSYS*|CYGWIN*)
    echo "[2/3] 윈도우 앱 만들기"
    jpackage "${COMMON[@]}" --icon packaging/icons/mommy.ico
    ZIP="$OUT/MOMMY-windows-x64.zip"
    echo "[3/3] 압축 → $ZIP"
    powershell -NoProfile -Command "Compress-Archive -Path '$(cygpath -w "$WORK/out/MOMMY")' -DestinationPath '$(cygpath -w "$PWD/$ZIP")' -Force"
    ;;
  *)
    echo "맥 또는 윈도우(Git Bash)에서 실행하세요" >&2
    exit 1
    ;;
esac
ls -la "$ZIP"
