#!/usr/bin/env bash
# 한 PC에서 서버 1개 + 클라이언트 2개를 띄운다 (맥·리눅스, 시연·통합 테스트용)
#
#   scripts/local-demo.sh         사람이 직접 조작 (창 2개가 화면 왼쪽·오른쪽에 뜬다)
#   scripts/local-demo.sh auto    자동 진행: 접속 → 방 → 역할 → 컷신 → 체크포인트 순간이동 → 엔딩
#
# 포트를 바꾸려면: PORT=31000 scripts/local-demo.sh
# 클라이언트 창을 모두 닫으면 서버도 같이 꺼진다.
set -e
cd "$(dirname "$0")/.."

./gradlew -q installDist
BIN=build/install/mommy-client/bin
PORT=${PORT:-30000}

"$BIN/mommy-server" --port "$PORT" &
SERVER=$!
trap 'kill $SERVER ${C1:-} ${C2:-} 2>/dev/null || true' EXIT INT TERM
sleep 2

A1=(); A2=()
if [ "${1:-}" = "auto" ]; then
  A1=(--auto create --room 시연방 --role MOM --auto-climb --scene-ms 3000)
  A2=(--auto join   --room 시연방 --role DAD --auto-climb --scene-ms 3500)
fi

"$BIN/mommy-client" --host 127.0.0.1 --port "$PORT" --nick 엄마 --pos left  "${A1[@]}" &
C1=$!
sleep 1
"$BIN/mommy-client" --host 127.0.0.1 --port "$PORT" --nick 아빠 --pos right "${A2[@]}" &
C2=$!

wait $C1 $C2
