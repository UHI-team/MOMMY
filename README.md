# MOMMY

피자가게에서 사라진 아들을 찾으러 간 엄마와 아빠가, 인형에게 밀려 떨어진 낭떠러지를 항아리에 들어간 채 망치로 함께 기어오르는 **2인 협동 공포 게임**입니다. 두 사람이 각자의 PC에서 서버에 접속해 같은 맵을 오릅니다.

- 과목: 네트워크프로그래밍 7반 (한성대학교 컴퓨터공학부)
- 팀: 15조 UHI — 허윤(2291049, 클라이언트·동기화), 이성수(2271459, 서버·게임 진행)
- 기술: Java 21, Swing, TCP 소켓(`ServerSocket`/`Socket`, 스레드, `writeUTF`/`readUTF`), dyn4j(물리), OpenJFX(컷신)

## 1. 준비물

| 항목 | 버전 | 비고 |
|---|---|---|
| JDK | 21 | `java -version` 으로 확인. JavaFX는 따로 설치하지 않아도 된다(Gradle이 받음) |
| Gradle | 설치 불필요 | 들어 있는 `gradlew`(wrapper, Gradle 9.7.1)를 쓴다 |
| Eclipse | 2024-06 이후 권장 | Buildship(Gradle 플러그인) 기본 포함 |

처음 빌드할 때 인터넷에서 dyn4j, JavaFX(맥/윈도우에 맞는 것)를 자동으로 받는다.

## 2. 터미널에서 실행

맥·리눅스는 `./gradlew`, 윈도우는 `gradlew.bat` 를 쓴다. 아래는 맥 기준.

```bash
./gradlew build                 # 컴파일 + 테스트
./gradlew runServer             # 서버 (포트 30000, 로그 창이 뜬다)
./gradlew runClient             # 클라이언트 (터미널을 하나 더 열어 한 번 더 실행하면 2명)
```

클라이언트는 옵션 없이 켜면 **팀 서버(AWS 서울, `54.116.78.201`)**로 접속한다. 접속 화면에는 닉네임과 [접속]만 있다. 다른 서버(내 PC 서버 등)로 시험할 때는 `--host 127.0.0.1` 처럼 주소를 주면 접속 화면에 서버 IP·포트 칸이 나온다.

옵션은 `--args` 로 준다.

```bash
./gradlew runServer --args="--port 30000 --nogui"
./gradlew runClient --args="--host 192.168.0.49 --port 30000 --nick 허윤"
```

### 한 PC에서 한 번에 띄우기 (서버 1 + 클라이언트 2)

```bash
scripts/local-demo.sh           # 창 2개가 화면 왼쪽·오른쪽에 뜬다. 직접 조작
scripts/local-demo.sh auto      # 자동 진행: 접속 → 방 → 역할 → 컷신 → 정상 → 엔딩
```

윈도우는 `scripts\local-demo.bat`, `scripts\local-demo.bat auto`.

`./gradlew installDist` 를 하면 `build/install/mommy-client/bin/` 에 `mommy-server`, `mommy-client` 실행 스크립트(윈도우는 `.bat`)가 생겨서 Gradle 없이 여러 개를 띄울 수 있다.

### PC 두 대로 하기

1. 서버를 켤 PC에서 `./gradlew runServer` 를 실행하고 IP를 확인한다 (맥: `ipconfig getifaddr en0`, 윈도우: `ipconfig`).
2. 각 PC에서 클라이언트를 `--host <그 주소>` 로 켠다 (예: `./gradlew runClient --args="--host 192.168.0.49"`). 접속 화면에 서버 IP 칸이 나오니 거기서 고쳐도 된다.
3. 접속이 안 되면 서버 PC 방화벽에서 Java(포트 30000) 수신을 허용한다. 윈도우는 처음 실행할 때 뜨는 방화벽 창에서 "허용"을 누른다.

서버를 AWS(무료 요금제)에 띄우는 순서와 올리기 스크립트(`scripts/deploy-aws.sh`)는 [`docs/server-hosting.md`](docs/server-hosting.md)에 있다.
일반 사용자용 설치 파일(Java 포함)을 만들어 공개 다운로드 레포(UHI-team/MOMMY-play)에 올리는 순서는 [`docs/release.md`](docs/release.md)에 있다.

## 3. Eclipse에서 실행

1. `File > Import… > Gradle > Existing Gradle Project` → 이 `MOMMY` 폴더 선택 → Finish.
2. 실행 방법 둘 중 하나
   - **Gradle Tasks 창** → `MOMMY > mommy` → `runServer`, `runClient` 더블클릭 (클라이언트 2개는 `runClient` 를 두 번)
   - **Run As > Java Application**: `src/main/java/mommy/server/ServerMain.java`, `src/main/java/mommy/client/app/ClientMain.java`
     (프로그램 인자는 `Run Configurations… > Arguments` 에 `--nick 허윤` 처럼)
3. 실행할 때 콘솔에 `Unsupported JavaFX configuration: classes were loaded from 'unnamed module'` 경고가 한 줄 나오는데 무시해도 된다(JavaFX를 클래스패스로 불러서 나오는 경고, 동작은 정상).
4. `build.gradle` 을 바꾼 뒤에는 프로젝트 우클릭 → `Gradle > Refresh Gradle Project`.

## 4. 게임 흐름

```
접속(닉네임·IP·포트) → 로비(방 만들기/입장) → 대기실(엄마/아빠 고르기, 준비)
 → 프롤로그 → 피자가게 → 추락 (컷신, 두 화면 동시 재생, 둘 다 봐야 다음으로)
 → 등반 (항아리 조작, 상대가 실시간으로 보임, 체크포인트 3개)
 → 둘 다 정상 → 정상의 큰 쇠망치로 차례로 항아리 깨기 → 닫힌 문(컷신) → 3D 1인칭 탈출 → 슬픈 엔딩 → 대기실
```

## 5. 조작

| 입력 | 하는 일 |
|---|---|
| 마우스 이동 | 망치 머리가 마우스 쪽으로 간다(마우스를 움직인 만큼 바로 움직임). 바위를 짚고 밀거나, 턱에 걸고 당겨 항아리를 끌어올린다. 빨리 휘두르면 튕겨 오른다 |
| E | 위에 있을 때 아래 사람에게 손 내밀기 (8m 안, 1m 이상 위) |
| F | 상대가 내민 손 잡기 → 서버가 판정해서 끌어올려 줌 |
| 1 / 2 | 빠른 신호 "여기!" / "기다려!" |
| Enter | 채팅 입력 |
| M | 소리 끄기/켜기 |
| F8 | 손맛 조정 창 (마우스 직결·망치 무게·빠르기·붙잡기·중력 등 슬라이더와 [예전 느낌] [기본] [단단하게] 빠른 설정, 바로 적용, [저장]하면 다음에도 유지) |
| F9 / F10 | (시연·디버그) 다음 체크포인트로 순간이동 / 시작 위치로 |
| 컷신 [건너뛰기] | 내 쪽만 넘김. 상대도 다 봐야 다음 장면으로 간다 |

항아리 조작만 따로 연습하려면 `./gradlew runSandbox` (서버·로비 없이 바로 등반, 손맛 조정 창이 옆에 같이 뜸, R 처음부터, Esc 끝).
화면만 미리 보려면 `./gradlew runUiPreview` (서버 없이 가짜 데이터로 모든 화면과 컷신, 위협 연출).

## 6. 실행 옵션

| 대상 | 옵션 | 뜻 |
|---|---|---|
| 서버 | `--port 30000` | 포트 |
| 서버 | `--nogui` | 로그 창 없이 콘솔만 |
| 서버 | `--threat-seconds 45` | 정체 몇 초 뒤 인형이 나올지 (시연 때 줄이기) |
| 클라이언트 | `--host 127.0.0.1` `--port 30000` `--nick 허윤` | 접속 화면 기본값 |
| 클라이언트 | `--pos left` / `--pos right` | 창을 화면 왼쪽/오른쪽 절반에 |
| 클라이언트 | `--auto create` / `--auto join` | 자동 진행(테스트용): 방 만들기 / 있는 방 들어가기 |
| 클라이언트 | `--room 이름` `--role MOM` | 자동 진행 때 방 이름·역할 |
| 클라이언트 | `--auto-climb` | 자동 진행 때 체크포인트로 순간이동하며 정상까지 |
| 클라이언트 | `--scene-ms 2500` | 자동 진행 때 컷신을 몇 ms 보고 넘길지 |
| 클라이언트 | `--snap 폴더` | 자동 진행 때 단계마다 화면을 PNG로 저장 |
| 클라이언트 | `--snap-every 2000` | 자동 진행 때 등반 중 2초마다 화면 저장 |
| 클라이언트 | `--chat 여기!` | 자동 진행 때 등반이 시작되면 채팅 한 번 |

예) 인형 위협을 바로 보고 싶으면 서버를 `--threat-seconds 5` 로 켜고 가만히 있는다.

## 7. 폴더 구조

```
MOMMY/
├─ build.gradle, settings.gradle, gradlew, gradlew.bat
├─ scripts/                 한 PC에서 서버+클라이언트 2개 띄우기
├─ docs/                    설계 문서 (아래 표)
└─ src/main/java/mommy/
   ├─ common/               프로토콜·공용 모델·상수 (서버·클라이언트 공용)
   ├─ server/               서버
   └─ client/
      ├─ api/               모듈 사이 인터페이스
      ├─ app/               실행 진입점·컨트롤러
      ├─ net/               서버 통신 (송수신 스레드, 보간)
      ├─ game/              항아리 물리·조작·맵·카메라
      └─ ui/                화면·컷신·사운드
```

| 문서 | 내용 |
|---|---|
| [docs/protocol.md](docs/protocol.md) | 통신 프로토콜 (메시지 표, 진행 순서, 판정 기준) |
| [docs/architecture.md](docs/architecture.md) | 패키지·인터페이스·스레드 구조, 팀 분담 |
| [docs/server.md](docs/server.md) | 서버 |
| [docs/client-net.md](docs/client-net.md) | 클라이언트 통신·동기화 |
| [docs/gameplay.md](docs/gameplay.md) | 항아리 조작·맵 |
| [docs/ui.md](docs/ui.md) | 화면·컷신·사운드 |

## 8. 진행 상황 (2026-11-18 기준)

| 우선순위 | 기능 | 상태 |
|---|---|---|
| P1 | 서버 접속과 로비 (닉네임, 방 만들기/입장, 엄마/아빠 역할, 준비) | 됨 |
| P1 | 실시간 위치 동기화 (초당 30번 송신, 상대는 100ms 뒤를 보간해서 그림) | 됨 |
| P1 | 항아리 등반 조작 (dyn4j, 망치로 짚고 밀기·걸고 당기기) | 됨 — 사람 손으로 튜닝 필요 |
| P1 | 등반 맵 1개 (너비 24m, 높이 약 54m, 체크포인트 3개 + 정상) | 됨 |
| P1 | 컷신 동기화 재생 (둘 다 봐야 다음으로, "상대가 아직 보는 중 1/2") | 됨 — 임시 그림·자막 |
| P1 | 엔딩 (대개편: 에필로그 없앰, 슬픈 엔딩으로) | 대체 슬라이드 됨, 영상은 영상팀 |
| 대개편 | 정상의 큰 망치로 항아리 깨기 (한 명씩, 서버 판정) → 닫힌 문 컷신 | 됨 |
| P2 | 끌어올려주기 (E/F, 서버 판정) | 됨 |
| P2 | 인형 위협 (45초 정체 → 두 화면에 동시에) | 됨 |
| P2 | 체크포인트 스토리 (둘 다 도착하면 짧은 컷신) | 됨 |
| P2 | 어둠과 시야 제한 | 됨 |
| P2 | 사운드 (코드로 합성한 임시 소리, `sound/<이름>.wav` 를 넣으면 교체) | 됨 — 실제 소리 출력은 사람이 확인 필요 |
| P2 | 채팅과 빠른 신호 | 됨 |
| P3 | 피자가게 탐색, 맵 추가, 재접속, 기록 저장 | 안 함 |

### 확인한 방법

- `./gradlew build` : 테스트 119개 통과 (프로토콜 6, 서버 33, 통신 19, 게임 33, 화면 24, 통합 4)
  - `EndToEndTest` : 진짜 서버 + 진짜 클라이언트 통신 2개로 로그인부터 GAME_OVER 까지 한 판
  - `RouteClimbTest` : 마우스를 스크립트로 움직이는 봇이 순간이동 없이 바닥에서 정상까지 오름
- 서버 1개 + 클라이언트 2개를 실제 창으로 띄워 자동 진행(`--auto`)으로 접속부터 에필로그까지 진행하고, 단계마다 두 화면을 스크린샷으로 확인
- 같은 방법으로 채팅과 인형 위협(`--threat-seconds 5`)이 두 화면에 뜨는 것 확인

### 아직 사람이 해 봐야 하는 것

- 마우스로 직접 항아리를 몰아 보며 망치 힘·속도 튜닝 (`ClimbWorld` 의 상수, `docs/gameplay.md` 표)
- 소리가 실제로 나는지, 크기는 적당한지
- PC 두 대(맥·윈도우)로 접속, 윈도우 방화벽, 와이파이에서 지연 재기
- 이성수 PC의 Eclipse 에서 import 와 실행
- 진짜 컷신 영상·"마미~" 녹음을 넣을지 (`docs/ui.md` 의 교체 방법 참고)

## 9. 사용한 오픈소스

| 라이브러리 | 용도 | 라이선스 |
|---|---|---|
| [dyn4j](https://dyn4j.org) 5.0.2 | 지형 볼록 분해·충돌 검사 (`TerrainCollider`) | BSD 3-Clause |
| [OpenJFX](https://openjfx.io) 21 | 컷신 영상 재생, 3D 탈출 화면 (`JFXPanel`로 Swing 창 안에 표시) | GPL v2 + Classpath Exception |
| griffpatch, Scratch [Getting Over It v1.4](https://scratch.mit.edu/projects/389464290) | 항아리·망치 조작·중력·충돌 블록을 Java 로 옮김 (`ScratchClimber`) | CC BY-SA 2.0 |

네트워크(서버·클라이언트 소켓, 프로토콜, 위치 동기화, 방·게임 진행·판정), 맵, 화면, 3D 탈출은 직접 구현했다.
컷신 영상·목소리·배경음악은 생성형 AI 도구(Grok Imagine, Higgsfield, Suno)로 만들었고, 효과음 일부는 Epidemic Sound 를 썼다. 자세한 출처는 `docs/credits.md`.
