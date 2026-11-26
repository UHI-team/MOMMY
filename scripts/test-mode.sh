#!/usr/bin/env bash
# 테스트 모드: 서버·로비·컷신 없이 바로 진짜 맵에서 혼자 오르며 맵을 확인한다 (불 환하게, F7 로 켜고 끔)
#
#   scripts/test-mode.sh          엄마 자리에서
#   scripts/test-mode.sh DAD      아빠 자리에서
#
# 조작: 마우스 = 망치 · F7 불 켜기/끄기 · F9 다음 체크포인트 · F10 시작 위치 · T 협동 장치 전부 켜기/끄기 · M 소리
set -e
cd "$(dirname "$0")/.."
./gradlew -q installDist
exec build/install/mommy-client/bin/mommy-client --test --role "${1:-MOM}"
