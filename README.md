<p align="center">
  <img src="docs/images/banner.jpg" alt="MOMMY 배너" width="100%">
</p>

<h1 align="center">MOMMY</h1>

<p align="center">
  <b>"마미~ 다녀올게!"</b><br>
  사라진 아들을 찾아 피자가게 지하 낭떠러지를 함께 기어오르는 <b>2인 협동 공포 등반 게임</b>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21">
  <img src="https://img.shields.io/badge/Swing-GUI-5382A1?style=flat-square&logo=java&logoColor=white" alt="Swing">
  <img src="https://img.shields.io/badge/TCP_Socket-writeUTF%20%2F%20readUTF-2E7D32?style=flat-square" alt="TCP 소켓">
  <img src="https://img.shields.io/badge/JavaFX-21-1A73E8?style=flat-square" alt="JavaFX 21">
  <img src="https://img.shields.io/badge/dyn4j-5.0.2-8E24AA?style=flat-square" alt="dyn4j">
  <img src="https://img.shields.io/badge/Gradle-02303A?style=flat-square&logo=gradle&logoColor=white" alt="Gradle">
  <img src="https://img.shields.io/badge/AWS_EC2-서울-FF9900?style=flat-square&logo=amazonwebservices&logoColor=white" alt="AWS EC2 서울">
</p>

<p align="center">
  <a href="https://github.com/UHI-team/MOMMY-play"><img src="https://img.shields.io/badge/%E2%96%B6%20%EA%B2%8C%EC%9E%84%20%EB%82%B4%EB%A0%A4%EB%B0%9B%EA%B8%B0-%EB%A7%A5%20%C2%B7%20%EC%9C%88%EB%8F%84%EC%9A%B0%20%ED%95%9C%20%EC%A4%84%20%EC%84%A4%EC%B9%98-B71C1C?style=for-the-badge" alt="게임 내려받기"></a>
</p>

| 항목 | 내용 |
|---|---|
| 과목 | 한성대학교 네트워크프로그래밍 7반 (2026학년도 2학기) 팀프로젝트 |
| 팀 | 15조 UHI (허윤, 이성수) |
| 장르 | 2인 협동 공포 등반 + 최대 8명 경쟁 모드 |
| 수행 기간 | 10주차 ~ 14주차 (제안서 → 최종 판 1.5.1) |
| 형태 | PC 게임 (맥·윈도우), 서버 1개에 클라이언트 여러 명이 TCP 소켓으로 접속 |
| 팀 서버 | AWS EC2 서울 리전 (설치판은 자동으로 여기에 접속) |

## ■ 프로젝트 소개

피자가게 파티에 간 아들 준이가 돌아오지 않습니다. 엄마와 아빠는 아들을 찾으러 가게에 들어갔다가, 준이 옷을 입은 인형에게 밀려 지하 낭떠러지로 떨어집니다.
두 사람은 **각자 자기 PC에서 같은 서버, 같은 방에 접속**해 한 명은 엄마, 한 명은 아빠가 되어 항아리에 들어간 채 망치 하나로 함께 기어오릅니다.

- **협동 등반**: 위 사람이 망치를 내밀면 아래 사람이 잡고 매달려 끌려 올라갑니다. 한 사람이 버튼을 누르고 있어야 다른 사람이 문을 지나갑니다.
- **박사의 인형**: 너무 오래 못 올라가면 인형이 쫓아옵니다. 붙잡히면 둘이 같이 스페이스를 연타해야 풀려납니다.
- **3D 탈출**: 정상에서 항아리를 깨고 나면 1인칭 3D로 바뀌어, 쫓아오는 인형과 해피 박사를 피해 열쇠 두 개를 찾아 가게를 빠져나갑니다.

<p align="center">
  <img src="docs/images/play_two_pc.gif" alt="PC 두 대 실제 플레이" width="100%"><br>
  <b>PC 두 대로 서울 팀 서버에서 한 판</b><br>
  <sub>왼쪽 허윤 PC(엄마), 오른쪽 이성수 PC(아빠). 같은 순간 두 화면에서 아빠가 망치를 내밀고 엄마가 잡아 끌려 올라감</sub>
</p>

## ■ 스토리

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/images/v_PROLOGUE_3.jpg" alt="프롤로그"><br><b>프롤로그</b><br><sub>"마미~ 다녀올게!"</sub></td>
    <td align="center" width="33%"><img src="docs/images/v_PIZZERIA_8.jpg" alt="피자가게"><br><b>피자가게</b><br><sub>불 꺼진 가게에 들어선 엄마와 아빠</sub></td>
    <td align="center" width="33%"><img src="docs/images/v_FALL_6.jpg" alt="추락"><br><b>추락</b><br><sub>준이 옷을 입은 인형이 두 사람을 밀어 떨어뜨림</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/scene_door.jpg" alt="닫힌 문"><br><b>닫힌 문</b><br><sub>정상 뒤 가게 문이 쾅 닫히고 인형들이 달려듦</sub></td>
    <td align="center"><img src="docs/images/esc_02_hall_bright.jpg" alt="3D 탈출"><br><b>3D 탈출</b><br><sub>1인칭으로 갇힌 피자가게를 빠져나감</sub></td>
    <td align="center"><img src="docs/images/v_ENDING_11.jpg" alt="엔딩"><br><b>엔딩</b><br><sub>새벽, 빠져나온 건 둘뿐</sub></td>
  </tr>
</table>

컷신은 서버가 `SCENE_PLAY`를 보내면 두 화면에서 동시에 재생되고, 둘 다 `SCENE_DONE`을 보내야 다음 장면으로 넘어갑니다.

## ■ 게임 화면

### 접속 · 로비 · 대기실
<table>
  <tr>
    <td align="center" width="33%"><img src="docs/images/connect.jpg" alt="접속"><br><b>접속</b><br><sub>닉네임만 넣으면 팀 서버로 바로 접속</sub></td>
    <td align="center" width="33%"><img src="docs/images/lobby.jpg" alt="로비"><br><b>로비</b><br><sub>방 목록, 방 만들기, 비밀번호</sub></td>
    <td align="center" width="33%"><img src="docs/images/room_chat.jpg" alt="대기실"><br><b>대기실</b><br><sub>엄마 / 아빠 고르기, 채팅, 준비, 시작 지점</sub></td>
  </tr>
</table>

### 협동 등반
<table>
  <tr>
    <td align="center" width="50%"><img src="docs/images/climb_help.gif" alt="망치로 끌어올리기"><br><b>망치로 끌어올리기</b><br><sub>위 사람이 [E]로 망치를 내밀고, 아래 사람이 [F]로 잡아 매달림</sub></td>
    <td align="center" width="50%"><img src="docs/images/help_hold.jpg" alt="매달리기"><br><b>매달린 채 끌려 올라감</b><br><sub>잡을 수 있는지, 놓쳤는지는 서버가 판정</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/climb_cp2.jpg" alt="등반"><br><b>실시간 위치</b><br><sub>상대 캐릭터가 같은 맵 위에 실시간으로 보임 (초당 30번)</sub></td>
    <td align="center"><img src="docs/images/devices_open.jpg" alt="협동 장치"><br><b>협동 장치</b><br><sub>한 사람이 버튼을 누르고 있어야 문이 열림</sub></td>
  </tr>
</table>

### 박사의 인형
<table>
  <tr>
    <td align="center" width="50%"><img src="docs/images/mash.gif" alt="스페이스 연타"><br><b>붙잡히면 둘이 같이 연타</b><br><sub>두 사람의 스페이스 횟수를 서버가 합쳐서 판정</sub></td>
    <td align="center" width="50%"><img src="docs/images/doll_three.jpg" alt="인형 추격"><br><b>쫓아오는 인형</b><br><sub>멈춰 떨다가 덤벼듦. 피하거나 붙잡히거나</sub></td>
  </tr>
</table>

<p align="center">
  <img src="docs/images/characters.jpg" alt="해피 박사와 인형 4종" width="100%"><br>
  <sub>해피 박사와 박사가 만든 인형 4종 (나올 때마다 무작위)</sub>
</p>

### 정상과 3D 탈출
<table>
  <tr>
    <td align="center" width="50%"><img src="docs/images/escape_3d.gif" alt="3D 탈출"><br><b>1인칭 3D 탈출</b><br><sub>상대도 3D로 보이고 머리 위에 채팅 말풍선</sub></td>
    <td align="center" width="50%"><img src="docs/images/summit_cracked.jpg" alt="정상"><br><b>정상</b><br><sub>큰 쇠망치 하나를 번갈아 써서 각자 항아리를 다섯 번 내려쳐 깸</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/esc_17_dolls_chasing.jpg" alt="쫓아오는 인형"><br><b>쫓아오는 인형과 해피 박사</b><br><sub>열쇠를 집을 때마다 건물이 깨어남</sub></td>
    <td align="center"><img src="docs/images/esc_18_door_open.jpg" alt="출구 문"><br><b>출구 문</b><br><sub>1층과 지하에서 찾은 열쇠 두 개로 엶</sub></td>
  </tr>
</table>

### 경쟁 모드 (최대 8명)
<table>
  <tr>
    <td align="center" width="50%"><img src="docs/images/race.gif" alt="경쟁 모드"><br><b>제한 시간 동안 높이 경쟁</b><br><sub>오른쪽 위 점수판이 실시간으로 바뀜</sub></td>
    <td align="center" width="50%"><img src="docs/images/race_victory.jpg" alt="시상대"><br><b>시상대</b><br><sub>스테이지 점수를 더한 총점으로 순위</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/race_countdown.jpg" alt="카운트다운"><br><b>방장이 [G] → 3 · 2 · 1</b></td>
    <td align="center"><img src="docs/images/race_hazard_tower.jpg" alt="장애물"><br><b>스테이지마다 맵과 장애물이 바뀜</b><br><sub>장애물 위치는 같은 시계 + 같은 식으로 각자 계산</sub></td>
  </tr>
</table>

<p align="center">
  <img src="docs/images/race_phases.png" alt="경쟁 모드 단계" width="100%"><br>
  <sub>경쟁 방의 단계: 대기 → 카운트다운 → 스테이지 → 쉬는 시간 → … → 시상대 (시계는 서버 하나)</sub>
</p>

## ■ 실제 플레이 (PC 두 대 · AWS 서울 서버)

2026-12-18, 허윤 PC와 이성수 PC가 각자 서울 팀 서버에 접속해 처음부터 엔딩까지 한 판을 했습니다. 두 화면 녹화를 서버 기록(`journalctl -u mommy-server`) 시각으로 맞춰 같은 순간을 나란히 놓았습니다.

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/images/real_room_two_pc.jpg" alt="같은 방"><br><b>같은 방, 같은 채팅</b></td>
    <td align="center" width="50%"><img src="docs/images/real_help_two_pc.jpg" alt="끌어올리기"><br><b>같은 순간의 끌어올리기</b></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/real_escape_two_pc.jpg" alt="3D 탈출"><br><b>3D 탈출: 서로의 화면에 상대가 보임</b></td>
    <td align="center"><img src="docs/images/real_race.jpg" alt="경쟁 모드"><br><b>경쟁 모드 한 판과 시상대</b></td>
  </tr>
</table>

## ■ 네트워크 구조

<p align="center">
  <img src="docs/images/architecture.png" alt="MOMMY 시스템 구조" width="100%">
</p>

- **서버 하나, 클라이언트 여러 명**: `AcceptServer` 스레드가 `accept()`로 접속을 받을 때마다 그 사람 전용 `UserService` 스레드를 만듭니다. 방마다 게임 단계와 판정을 관리하고, 방 타이머가 0.1초마다 시간을 확인합니다.
- **한 줄 문자열 프로토콜**: `명령|값|값…` 형식을 `writeUTF` / `readUTF`로 한 줄씩 주고받습니다. 쓰는 메시지는 70여 개이고, 방향·형식·보내는 때·받은 뒤 처리는 [docs/protocol.md](docs/protocol.md)에 정리했습니다.
- **위치 동기화**: 내 위치를 `STATE`로 초당 30번 보내고(못 보낸 것은 최신 1개만 남김), 받는 쪽은 100 ms 전 시점을 앞뒤 샘플 사이에서 보간해 부드럽게 그립니다. 3D 탈출은 `FSTATE`로 같은 방식을 씁니다.
- **판정은 서버 한 곳에서**: 끌어올리기, 인형, 연타, 장치, 정상, 열쇠, 점수처럼 두 화면이 같아야 하는 것은 서버가 마지막으로 받은 값으로 정해 모두에게 같은 순서로 보냅니다.
- **송수신 스레드 분리**: 클라이언트는 받는 스레드와 보내는 스레드를 따로 두고, 화면은 `invokeLater`로 Swing 화면 스레드에서만 바꿉니다. 서버는 `writeUTF`를 `synchronized`로 감싸 두 스레드의 메시지가 섞이지 않게 했습니다.

```text
C→S  LOGIN|허윤|2                                          닉네임, 판 번호
S→C  ROOM_STATE|1|허윤의 방|1234|2|1|허윤|MOM|1|2|이성수|DAD|1|BEGIN   대기실 (역할 · 준비)
S→C  SCENE_PLAY|PROLOGUE                                    두 화면에서 같은 컷신
C→S  STATE|3.200|10.500|0.000|1.571|1.800|0.000|-0.300     내 위치 · 망치 (초당 30번)
S→C  STATE|1|3.200|10.500|…                                 보낸 사람 번호를 붙여 상대에게 중계
C→S  HELP_ACCEPT                                            [F] 내민 망치를 잡음
S→C  HELP_STATE|1|2|HOLD|                                   서버가 거리를 재고 판정해 두 사람에게
```

<p align="center">
  <img src="docs/images/help_sequence.png" alt="끌어올리기 메시지 순서" width="90%"><br>
  <sub>망치로 끌어올리기: 새 메시지 없이, 이미 오는 상대 STATE 를 따라 매달림</sub>
</p>

## ■ 주요 기능

| 구분 | 기능 |
|---|---|
| 로비 | 닉네임 접속, 방 만들기·들어가기, 방 비밀번호, 역할(엄마/아빠)·준비, 대기실 채팅, 시작 지점 고르기 |
| 동기화 | 위치 초당 30번 + 100 ms 보간 (2D·3D), 컷신 두 화면 동시 재생, 채팅 말풍선, 빠른 신호 |
| 협동 | 망치로 끌어올리기(매달리기), 버튼·발판 협동 장치, 인형에게 붙잡히면 둘이 같이 연타 |
| 진행 | 체크포인트 3개와 기억 조각, 떨어지면 게임오버와 세이브 포인트, 정상의 큰 쇠망치 |
| 3D 탈출 | JavaFX 1인칭, 1층·지하 두 층, 열쇠 두 개, 쫓아오는 인형·해피 박사, 미니맵, 스태미나 |
| 경쟁 모드 | 최대 8명, 제한 시간 동안 스테이지마다 맵·장애물이 바뀜, 실시간 점수판, 중간 입장, 역대 기록 |
| 서버 | AWS EC2 서울 리전, systemd 서비스로 꺼져도 자동 재시작, 예전 판 클라이언트는 스토리 방만 |
| 설치판 | Java 포함 설치판(맥·윈도우), 한 줄 설치 스크립트 → [MOMMY-play](https://github.com/UHI-team/MOMMY-play) |

## ■ 바로 해 보기

**게임만 해 보려면** [UHI-team/MOMMY-play](https://github.com/UHI-team/MOMMY-play)의 한 줄 설치를 쓰면 됩니다. Java를 따로 깔 필요가 없고, 켜면 팀 서버로 바로 접속합니다.

```bash
# 맥 (터미널)
curl -fsSL https://raw.githubusercontent.com/UHI-team/MOMMY-play/main/install.sh | bash
```

```powershell
# 윈도우 (PowerShell)
irm https://raw.githubusercontent.com/UHI-team/MOMMY-play/main/install.ps1 | iex
```

## ■ 소스에서 실행

| 준비물 | 버전 | 비고 |
|---|---|---|
| JDK | 21 | `java -version` 으로 확인. JavaFX는 Gradle이 받음 |
| Gradle | 설치 불필요 | 들어 있는 `gradlew`(wrapper)를 씀 |
| Eclipse | 2024-06 이후 권장 | Buildship(Gradle 플러그인) 기본 포함 |

### 이클립스

1. `File > Import… > Gradle > Existing Gradle Project` → 이 `MOMMY` 폴더 선택 → Finish.
2. `src/main/java/mommy/server/ServerMain.java` 우클릭 → `Run As > Java Application` (서버 로그 창이 뜨고 30000번 포트에서 기다림).
3. `src/main/java/mommy/client/app/ClientMain.java` 를 같은 방법으로 두 번 실행 (프로그램 인자는 `Run Configurations… > Arguments` 에 `--host 127.0.0.1 --nick 허윤` 처럼).
4. 콘솔의 `Unsupported JavaFX configuration` 경고 한 줄은 무시해도 됩니다(JavaFX를 클래스패스로 불러서 나오는 경고).

### 터미널

```bash
./gradlew build                                   # 컴파일 + 테스트
./gradlew runServer                               # 서버 (포트 30000)
./gradlew runClient --args="--host 127.0.0.1"     # 클라이언트 (한 번 더 실행하면 2명)
scripts/local-demo.sh                             # 서버 1 + 클라이언트 2 를 한 번에 (윈도우: scripts\local-demo.bat)
```

클라이언트를 옵션 없이 켜면 팀 서버(AWS 서울)로 접속합니다. PC 두 대로 할 때는 서버 PC의 IP를 `--host` 로 주고, 서버 PC 방화벽에서 Java(포트 30000) 수신을 허용합니다.

<details>
<summary><b>실행 옵션과 시험 도구</b></summary>

| 대상 | 옵션 | 뜻 |
|---|---|---|
| 서버 | `--port 30000` | 포트 |
| 서버 | `--nogui` | 로그 창 없이 콘솔만 |
| 클라이언트 | `--host 127.0.0.1` `--port 30000` `--nick 허윤` | 접속 화면 기본값 (주소를 주면 접속 화면에 IP·포트 칸이 나옴) |
| 클라이언트 | `--pos left` / `--pos right` | 창을 화면 왼쪽/오른쪽 절반에 |
| 클라이언트 | `--auto create` / `--auto join` | 자동 진행(테스트용): 방 만들기 / 있는 방 들어가기 |
| 클라이언트 | `--room 이름` `--role MOM` | 자동 진행 때 방 이름·역할 |
| 클라이언트 | `--auto-climb` | 자동 진행 때 체크포인트로 순간이동하며 정상까지 |
| 클라이언트 | `--snap 폴더` | 자동 진행 때 단계마다 화면을 PNG로 저장 |

| 도구 | 하는 일 |
|---|---|
| `scripts/local-demo.sh auto` | 서버 1 + 클라이언트 2 자동 진행: 접속 → 방 → 역할 → 컷신 → 정상 → 엔딩 |
| `scripts/test-mode.sh` | 서버 없이 진짜 맵에서 혼자 오르기 (맵 확인용) |
| `scripts/escape-test.sh` | 서버 없이 바로 3D 탈출 혼자 시험 |
| `./gradlew runSandbox` | 항아리 조작만 연습 (손맛 조정 창 같이 뜸) |
| `./gradlew runUiPreview` | 가짜 데이터로 모든 화면과 컷신 미리 보기 |
| `scripts/deploy-aws.sh` | AWS 서버에 올리기 ([docs/server-hosting.md](docs/server-hosting.md)) |

</details>

## ■ 조작

| 등반 | | 정상 · 3D 탈출 | |
|---|---|---|---|
| 마우스 | 망치로 땅을 짚고 몸을 끌어올리기 | `F` (정상) | 큰 쇠망치 줍기 / 내려놓기 |
| `E` | 망치를 길게 내밀기 / 거두기 | 마우스 (정상) | 망치를 들어 올렸다가 세게 내려치기 |
| `F` | 내민 망치 잡기 / 놓기 | `W` `A` `S` `D` | 걷기 (`Shift` 달리기, `Space` 점프) |
| `Space` | 인형에게 붙잡혔을 때 연타 | 마우스 | 둘러보기, 왼쪽 클릭 팔 휘두르기 |
| `1` / `2` | "여기!" / "기다려!" | `E` | 열쇠 줍기 · 출구 문에 꽂기 |
| `Enter` | 채팅 (머리 위 말풍선) | `Tab` | 큰 지도 보기 |
| `M` | 소리 끄기 / 켜기 | `G` (경쟁) | 방장이 경기 시작 |

## ■ 폴더 구조

```
MOMMY/
├── build.gradle, settings.gradle, gradlew   Gradle (이클립스에서 그대로 가져오기)
├── scripts/                                 한 PC 데모, 혼자 시험, AWS 올리기, 설치판 만들기
├── docs/                                    설계 문서 (아래 표), README 그림
└── src/
    ├── main/java/mommy/
    │   ├── common/        프로토콜 · 공용 모델 · 상수 (서버·클라이언트 공용)
    │   ├── server/        서버: 접속 · 사용자 스레드 · 방 · 판정 · 3D 탈출 · 경쟁 방
    │   └── client/
    │       ├── api/       모듈 사이 인터페이스
    │       ├── app/       실행 진입점 · 컨트롤러
    │       ├── net/       서버 통신 (송수신 스레드, 보간)
    │       ├── game/      항아리 조작 · 맵 · 카메라
    │       ├── fps/       3D 탈출 (JavaFX)
    │       └── ui/        화면 · 컷신 · 사운드
    ├── main/resources/    컷신 영상 · 소리 · 3D 모델
    └── test/java/mommy/   자동 테스트 480여 개
```

| 문서 | 내용 |
|---|---|
| [docs/protocol.md](docs/protocol.md) | 통신 프로토콜 (메시지 표, 진행 순서, 판정 기준) |
| [docs/architecture.md](docs/architecture.md) | 패키지 · 인터페이스 · 스레드 구조, 팀 분담 |
| [docs/server.md](docs/server.md) | 서버 |
| [docs/client-net.md](docs/client-net.md) | 클라이언트 통신 · 동기화 |
| [docs/gameplay.md](docs/gameplay.md) | 항아리 조작 · 맵 |
| [docs/escape-3d.md](docs/escape-3d.md) | 3D 탈출 |
| [docs/ui.md](docs/ui.md) | 화면 · 컷신 · 사운드 |
| [docs/server-hosting.md](docs/server-hosting.md) · [docs/release.md](docs/release.md) | AWS 서버 올리기 · 설치판 만들기 |

## ■ 기술 스택

- **언어 · 화면**: Java 21, Swing (Java2D로 직접 그린 그림), JavaFX 21 (`JFXPanel` — 컷신 영상, 3D 탈출)
- **네트워크**: `ServerSocket` / `Socket`, 사용자마다 스레드, `DataInputStream.readUTF` / `DataOutputStream.writeUTF`
- **물리**: dyn4j 5.0.2 (지형 볼록 분해 · 충돌 검사)
- **빌드 · 배포**: Gradle, jpackage 설치판, AWS EC2 서울 (systemd)
- **테스트**: JUnit 5 — 진짜 서버와 클라이언트 통신으로 로그인부터 엔딩까지 한 판 하는 통합 테스트 포함

## ■ 사용한 오픈소스와 외부 자료

| 이름 | 어디에 썼나 | 라이선스 |
|---|---|---|
| griffpatch, Scratch [Getting Over It v1.4](https://scratch.mit.edu/projects/389464290) | 항아리 · 망치 조작, 중력, 충돌, 카메라 블록을 Java로 옮김 (`ScratchClimber`, `CameraFollower`) | CC BY-SA 2.0 |
| [dyn4j](https://dyn4j.org) 5.0.2 | 지형 다각형 볼록 분해와 충돌 검사 (`TerrainCollider`) | BSD 3-Clause |
| [OpenJFX](https://openjfx.io) 21 | 컷신 영상 재생, 3D 탈출 화면 | GPL v2 + Classpath Exception |

네트워크(서버 · 클라이언트 소켓, 프로토콜, 위치 동기화, 방 · 게임 진행 · 판정), 맵, 화면, 3D 탈출은 직접 만들었습니다. Scratch에서 옮긴 것은 항아리 조작 계산뿐이고, 원작 게임의 그림 · 캐릭터 · 맵은 쓰지 않았습니다.
컷신 영상 · 목소리 · 배경음악은 생성형 AI 도구(Grok Imagine, Higgsfield, Suno)로 만들었고, 효과음 일부는 Epidemic Sound를 썼습니다. 자세한 출처는 [docs/credits.md](docs/credits.md)에 있습니다.

## ■ 팀원

<table>
  <tr>
    <td align="center" width="50%">
      <a href="https://github.com/yuniverse-io"><img src="https://github.com/yuniverse-io.png?size=120" width="100" alt="허윤"><br><b>허윤</b></a><br><sub>@yuniverse-io</sub><br><br>
      <b>클라이언트 · 동기화</b><br>
      <sub>송수신 스레드, 위치 동기화와 보간(2D · 3D), 항아리 조작,<br>게임 화면, 3D 탈출 화면(JavaFX), 경쟁 화면 · 장애물, 설치판</sub>
    </td>
    <td align="center" width="50%">
      <a href="https://github.com/leegongman"><img src="https://github.com/leegongman.png?size=120" width="100" alt="이성수"><br><b>이성수</b></a><br><sub>@leegongman</sub><br><br>
      <b>서버 · 게임 진행 · 판정</b><br>
      <sub>AcceptServer · UserService · 방 관리, 프로토콜, 컷신 · 체크포인트 진행,<br>인형 · 연타 · 끌어올리기 판정, 3D 탈출 판정, 경쟁 방, AWS 서버</sub>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="2"><sub>함께: 스토리와 연출, 맵 디자인, 영상 · 목소리 · 음악 제작, 통합 테스트, 발표 영상</sub></td>
  </tr>
</table>
