# 서버를 무료로 띄우고 PC 두 대로 시험하기

같은 맥에서 창 두 개로 하던 시험을 **서로 다른 PC, 서로 다른 네트워크**에서 해 보는 방법이다.
우리 서버는 TCP 포트 하나(기본 30000)만 열면 되고, 두 사람이 한 판 할 때 오가는 양은 1시간에 수십 MB 정도라 무료 서비스로 충분하다.

## 0. 무엇을 쓸까 (2026-11-27 조사)

| 방법 | 돈 | 카드 | 준비 시간 | 이럴 때 |
|---|---|---|---|---|
| **A. 같은 와이파이** | 무료 | 필요 없음 | 5분 | 한자리에 모여서 시험할 때 |
| **B. Tailscale** (추천) | 무료 (개인 요금제 6명까지) | 필요 없음 | 10~20분 | 각자 집에서, 서로 다른 네트워크로 시험할 때. 서버는 한 사람 PC에서 켠다 |
| **C. Oracle Cloud 무료 서버** | 무료 (Always Free) | **카드 인증 필요** (임시 보류 후 풀림, 업그레이드 안 하면 청구 없음) | 40분~1시간 | 24시간 켜 둔 "진짜 서버"가 필요할 때 |
| D. Google Cloud e2-micro | 무료 (미국 리전만) | 카드 필요 | 40분 | C가 안 될 때. 미국 서버라 한국에서 지연이 크다 |

맞지 않는 것
- **ngrok**: 무료여도 TCP 주소를 쓰려면 카드 인증이 필요하다.
- **playit.gg**: 최근 글들은 일반 TCP 터널이 유료(Premium)로 바뀌었다고 한다(공식 확인은 못 함).
- **Render 같은 웹사이트용 무료 호스팅**: HTTP만 받아서 우리 TCP 소켓 서버에는 맞지 않는다.

## 1. 준비물 (모든 PC)

- **JDK 21** (맥·윈도우 모두)
- 이 저장소를 받아서 빌드
  - 맥: `./gradlew installDist`
  - 윈도우: `gradlew.bat installDist`
  - JavaFX(컷신 영상)는 빌드하는 PC의 운영체제에 맞는 것을 받는다. **맥에서 만든 `build/install` 폴더를 윈도우에 복사하면 컷신 영상이 안 나온다.** 윈도우 PC에서 직접 빌드할 것.
- 실행 스크립트: `build/install/mommy-client/bin/` 의 `mommy-server`, `mommy-client` (윈도우는 `.bat`)

## A. 같은 와이파이

1. 서버 PC에서 `mommy-server --port 30000` 을 실행한다. 로그 첫 줄에 "다른 PC 에서는 이 주소로 접속: …" 이 나온다.
2. 두 PC 모두 `mommy-client` 를 켜고, 접속 화면 **서버 IP** 칸에 그 주소(192.168.x.x), 포트 30000.
3. 안 붙으면
   - 서버 PC 방화벽에서 Java 수신을 허용한다. 윈도우는 처음 실행할 때 뜨는 창에서 "허용"을 누르고, 맥은 시스템 설정 → 네트워크 → 방화벽에서 java를 허용한다.
   - 학교 와이파이는 기기끼리 통신을 막아 두는 경우가 있다. 그러면 휴대폰 핫스팟에 둘 다 붙이거나 B를 쓴다.

## B. Tailscale (각자 집에서)

Tailscale은 두 PC를 가상의 같은 네트워크(100.x.y.z 주소)로 묶어 준다. 공유기 포트포워딩도, 카드도 필요 없다.

1. 두 PC 모두 <https://tailscale.com/download> 에서 설치하고 로그인한다.
   - 내 PC 두 대면 같은 계정으로 로그인한다.
   - 팀원 PC면 관리 화면(admin console)에서 그 사람을 초대(Invite users)하거나, 서버 PC를 그 사람에게 공유(Share)한다.
2. 서버 PC에서 `mommy-server --port 30000` 을 실행한다. 로그의 접속 주소 중 **100.으로 시작하는 주소**가 Tailscale 주소다. `tailscale ip -4` 로도 볼 수 있다.
3. 다른 PC의 `mommy-client` 접속 화면 서버 IP 칸에 그 100.x.y.z 주소, 포트 30000.
4. 연결 상태 확인: `tailscale ping <서버 PC 이름>`
   - "via DERP" 라고 나오면 중계 서버를 거치는 것이라 조금 느리다.
   - 직접 연결이면 주소:포트가 나온다.
5. 윈도우 방화벽: Tailscale 네트워크가 "공용"으로 잡힐 수 있다. Java 허용 창에서 개인·공용을 모두 체크한다.

## C. Oracle Cloud 무료 서버 (24시간 켜 두기)

### 1) 가입
- <https://www.oracle.com/cloud/free/> 에서 가입한다.
- **홈 리전(Home Region)은 가입 뒤에 바꿀 수 없다.** 무료 서버는 홈 리전에서만 만들 수 있으니 **한국(서울)**을 고른다.
  - 춘천 리전에서는 Ampere A1을 만들 수 없다는 글이 있다.
- 카드 인증
  - 신용카드나 신용카드처럼 쓰는 체크카드만 된다. 선불·가상카드는 안 된다.
  - 소액이 임시로 잡혔다가 풀린다. 업그레이드하지 않으면 청구되지 않는다.
- 가입 승인이 바로 안 될 때도 있으니 시간 여유를 둔다.

### 2) 서버(인스턴스) 만들기
- Compute → Instances → Create.
  - 이미지: Ubuntu 24.04
  - 모양(Shape): **Always Free 표시가 있는 것**. AMD `VM.Standard.E2.1.Micro`(1 GB)면 우리 서버에 충분하다.
  - Ampere A1은 2026년 6월부터 무료 한도가 2 OCPU·12 GB로 줄었다는 보도가 있다. 자리가 없다고 나오면 Micro로 만든다.
- SSH 키를 내려받아 둔다(`ssh-key-*.key`). 다 만들어지면 **공인 IP(Public IP)**를 적어 둔다.

### 3) 포트 30000 열기 (두 군데 다)
1. 클라우드 쪽에서 연다.
   - 인스턴스 → 서브넷 → Security List → Add Ingress Rule
   - Source `0.0.0.0/0`, IP Protocol TCP, Destination Port `30000`
2. 서버 안에서도 연다. Oracle의 Ubuntu 이미지는 iptables가 22번 말고는 막고 있다.
   ```bash
   sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 30000 -j ACCEPT
   sudo netfilter-persistent save
   ```

### 4) 서버 올리고 켜기
- 서버에는 화면이 없고 JavaFX도 필요 없다. jar 두 개와 Java만 있으면 된다. 2026-11-27 맥에서 이 두 jar만으로 `--nogui` 서버가 켜지는 것을 확인했다.
- 맥에서 jar를 올린다(`MOMMY` 폴더에서).
  ```bash
  ./gradlew installDist
  chmod 400 ~/Downloads/ssh-key-*.key
  scp -i ~/Downloads/ssh-key-*.key build/install/mommy-client/lib/MOMMY-0.1.0.jar build/install/mommy-client/lib/dyn4j-5.0.2.jar ubuntu@<공인IP>:~/
  ```
- 서버에 들어가 Java를 깔고 켠다.
  ```bash
  ssh -i ~/Downloads/ssh-key-*.key ubuntu@<공인IP>
  sudo apt update && sudo apt install -y openjdk-21-jre-headless
  nohup java -Xmx256m -Djava.awt.headless=true -cp "MOMMY-0.1.0.jar:dyn4j-5.0.2.jar" mommy.server.ServerMain --port 30000 --nogui > server.log 2>&1 &
  tail -f server.log      # Ctrl+C 로 로그 보기만 멈춤 (서버는 계속 돈다)
  ```
  - SSH를 끊어도 서버는 계속 돈다.
  - 끌 때는 `pkill -f mommy.server.ServerMain`.
- 두 PC의 클라이언트 서버 IP 칸에 **공인 IP**, 포트 30000을 넣는다.

## 시험할 것 (체크리스트)

- [ ] 두 PC 모두 접속 → 로비에서 방 만들기·들어가기 → 역할(엄마·아빠) 고르기 → 준비
- [ ] 대기방 채팅, 게임 안 말풍선이 상대 화면에도 뜨는지
- [ ] 컷신이 두 화면에서 같이 시작하는지, 한쪽만 [건너뛰기] 했을 때 "상대가 아직 보는 중"이 뜨는지
- [ ] 상대 캐릭터가 끊기지 않고 부드럽게 움직이는지 (와이파이·다른 네트워크에서)
- [ ] 버튼·발판을 누르면 상대 화면에서도 문·승강판·다리가 움직이는지
- [ ] E 망치 내밀기 → 상대가 F로 잡기 → 끌어올리기
- [ ] 오래 멈춰 있으면 인형이 나타나는지("마미~" 소리), 붙잡혔을 때 점프스케어 → 둘이 스페이스 연타
- [ ] 어려운 구간에서 떨어지면 둘 다 게임오버 → 세이브 포인트에서 다시
- [ ] 한 사람이 창을 닫으면 남은 사람에게 "나갔다"가 뜨고 대기방으로 돌아가는지
- [ ] 정상까지 가서 엔딩·에필로그

서버 로그(`server.log` 나 서버 창)에 접속·방·장치·인형 기록이 남으니, 문제가 생긴 시각을 적어 두면 원인을 찾기 쉽다.

## 참고 (조사한 곳)

- Oracle 무료 한도·가입: <https://www.oracle.com/cloud/free/>, <https://docs.oracle.com/iaas/Content/FreeTier/freetier.htm>, A1 한도 축소 보도 <https://www.infoq.com/news/2026/07/oracle-cloud-free-tier-limits/>
- Tailscale 무료 요금제: <https://tailscale.com/pricing?plan=personal>, <https://tailscale.com/blog/pricing-v4>
- Google Cloud 무료 등급: <https://docs.cloud.google.com/free>
- ngrok 무료 TCP 조건: <https://ngrok.com/pricing>, <https://ngrok.com/docs/pricing-limits>
- playit.gg 무료 범위(공식 아님): <https://portwarp.com/blog/playit-gg-alternatives-2026>
