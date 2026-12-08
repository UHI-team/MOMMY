#!/usr/bin/env bash
# AWS EC2(Ubuntu) 서버에 MOMMY 게임 서버를 올리고 켠다. 다시 실행하면 새 판으로 바꿔 끼운다.
#   사용법: scripts/deploy-aws.sh <서버 고정 IP> <키 파일(.pem)>
#   예)     scripts/deploy-aws.sh 3.38.12.34 ~/Downloads/mommy-seoul-key.pem
# 하는 일: 빌드 → 서버용 jar(영상·소리·그림 뺀 것) 만들기 → 서버로 복사 → (처음이면) Java 21 설치
#          → systemd 서비스(scripts/server/mommy-server.service)로 등록·재시작 → 포트 30000 열렸는지 확인
set -euo pipefail

IP="${1:?사용법: scripts/deploy-aws.sh <서버 고정 IP> <키 파일(.pem)>}"
KEY="${2:?사용법: scripts/deploy-aws.sh <서버 고정 IP> <키 파일(.pem)>}"
[ -f "$KEY" ] || { echo "키 파일이 없습니다: $KEY" >&2; exit 1; }
cd "$(dirname "$0")/.."

echo "[1/4] 빌드"
./gradlew -q installDist
LIB=build/install/mommy-client/lib
OUT=build/server-upload
rm -rf "$OUT" && mkdir -p "$OUT"
cp "$LIB"/MOMMY-*.jar "$OUT/mommy.jar"
cp "$LIB"/dyn4j-*.jar "$OUT/dyn4j.jar"
# 서버는 화면·소리를 안 쓰므로 큰 파일을 빼서 올리는 시간을 줄인다
zip -q -d "$OUT/mommy.jar" 'mommy/client/ui/video/*' 'mommy/client/ui/sound/*' 'mommy/client/ui/bg/*' 'mommy/client/ui/scare/*' >/dev/null || true
cp scripts/server/mommy-server.service "$OUT/"
echo "      서버용 jar $(du -h "$OUT/mommy.jar" | cut -f1)"

chmod 400 "$KEY"
OPTS=(-i "$KEY" -o StrictHostKeyChecking=accept-new -o ConnectTimeout=15)

echo "[2/4] 서버로 복사 ($IP)"
scp -q "${OPTS[@]}" "$OUT/mommy.jar" "$OUT/dyn4j.jar" "$OUT/mommy-server.service" "ubuntu@$IP:/tmp/"

echo "[3/4] 설치·재시작"
ssh "${OPTS[@]}" "ubuntu@$IP" 'set -e
  if ! java -version 2>&1 | grep -Eq "version \"(2[1-9]|[3-9][0-9])"; then
    echo "      Java 21 이상 설치 (처음 한 번)"
    sudo apt-get update -qq
    # Ubuntu 24.04 는 21, 26.04 는 21 이 없으면 25 를 깐다 (21 로 만든 jar 는 25 에서도 돈다)
    for p in openjdk-21-jre-headless openjdk-25-jre-headless default-jre-headless; do
      if apt-cache show "$p" >/dev/null 2>&1; then
        sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq "$p" >/dev/null && break
      fi
    done
  fi
  java -version 2>&1 | head -1
  sudo mkdir -p /opt/mommy
  sudo mv /tmp/mommy.jar /tmp/dyn4j.jar /opt/mommy/
  sudo chown -R ubuntu:ubuntu /opt/mommy
  sudo mv /tmp/mommy-server.service /etc/systemd/system/mommy-server.service
  sudo systemctl daemon-reload
  sudo systemctl enable mommy-server >/dev/null 2>&1
  sudo systemctl restart mommy-server
  sleep 3
  sudo journalctl -u mommy-server -n 5 --no-pager -o cat'

echo "[4/4] 접속 확인"
if nc -z -w 5 "$IP" 30000; then
  echo "      완료: 게임 접속 화면에 서버 IP $IP, 포트 30000"
else
  echo "      포트 30000 에 붙지 않습니다. AWS 보안 그룹에 TCP 30000(0.0.0.0/0) 규칙이 있는지 확인하세요." >&2
  exit 1
fi
