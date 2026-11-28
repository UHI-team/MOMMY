#!/usr/bin/env bash
# 3D 탈출 혼자 시험: 서버·로비·컷신 없이 바로 3D 건물로 (진짜 서버 판정 EscapePhase 를 이 프로그램 안에서 돌린다)
#
#   scripts/escape-test.sh            엄마 자리에서
#   scripts/escape-test.sh DAD        아빠 자리에서
#   scripts/escape-test.sh shots      정해 둔 자리 31곳 화면을 build/escape-shots/*.png 로 저장하고 끝냄
#
# 조작: 화면 클릭 = 마우스로 둘러보기(Esc 풀기) · WASD 이동 · Shift 달리기 · Space 점프 · 좌클릭 휘두르기 · Tab 큰 지도
#       E 줍기/열기 · Enter 채팅 · [ ] 감도 · F3 fps
# 개발 키: F5 열쇠 자리 바꿔 새 판 · F6 유령 상대 · F7 불 켜기 · F8 추격 켜기/끄기 · F9 열쇠 앞으로 · F10 시작 자리 · F11 출구 문 앞 · F12 화면 저장
set -e
cd "$(dirname "$0")/.."
./gradlew -q installDist
if [ "${1:-}" = "shots" ]; then
  exec build/install/mommy-client/bin/mommy-client --escape-shots build/escape-shots
fi
exec build/install/mommy-client/bin/mommy-client --escape-test --role "${1:-MOM}"
