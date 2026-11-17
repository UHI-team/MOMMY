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
2. 각 PC에서 클라이언트를 켜고 접속 화면의 서버 IP에 그 주소를 넣는다.
3. 접속이 안 되면 서버 PC 방화벽에서 Java(포트 30000) 수신을 허용한다. 윈도우는 처음 실행할 때 뜨는 방화벽 창에서 "허용"을 누른다.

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
 → 둘 다 정상 → 엔딩(아침) → 에필로그(다시 밤) → 대기실
```

## 5. 실행 옵션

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

## 6. 폴더 구조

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

## 7. 사용한 오픈소스

| 라이브러리 | 용도 | 라이선스 |
|---|---|---|
| [dyn4j](https://dyn4j.org) 5.0.2 | 2D 물리 계산 (충돌, 중력) | BSD 3-Clause |
| [OpenJFX](https://openjfx.io) 21 | 컷신 재생 (`JFXPanel`로 Swing 창 안에 표시) | GPL v2 + Classpath Exception |

네트워크, 프로토콜, 동기화, 게임 진행, 항아리 조작, 맵, 화면, 컷신 연출은 직접 구현했다. 그림과 소리는 모두 코드로 직접 그리고 합성했다(외부 에셋 없음).
