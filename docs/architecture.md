# MOMMY 구조와 팀 분담

담당: 팀장. 이 문서는 패키지가 어떻게 나뉘고 서로 어떻게 이어지는지 설명한다.

## 1. 전체 그림

```
            ┌──────────────────────── 클라이언트 (각자 PC, 2개) ────────────────────────┐
            │                                                                            │
 마우스·키 ─▶│  ui (연출·UI팀)  ──UserActions──▶  app.ClientController (팀장)              │
            │      ▲  ClientUi                     │   ▲ NetEventListener(EDT)   │        │
            │      └───────────────────────────────┘   │                         ▼        │
            │  game (게임플레이팀) ◀──ClimbGame──  컨트롤러  ──NetworkClient──▶ net (네트워크팀) │
            │      └─ClimbListener(체크포인트)─────▶                 송신 스레드 / 수신 스레드 │
            └───────────────────────────────────────────────────────────────┬──────────────┘
                                                                             │ TCP, writeUTF
                                                                             ▼
                                         server (서버팀): 접속 스레드 + 클라이언트마다 핸들러 스레드
                                                          방 관리, 컷신 동기화, 체크포인트, 위협, 끌어올리기
```

세 클라이언트 모듈(ui, game, net)은 서로를 모른다. 셋 다 `client.api`의 인터페이스만 알고, `app.ClientController`가 셋을 이어 준다. 그래서 네 팀이 서로 기다리지 않고 동시에 만들 수 있다.

## 2. 패키지와 담당

| 패키지 | 내용 | 담당 | 발표 담당(제안서 역할) |
|---|---|---|---|
| `mommy.common` | 프로토콜(`Protocol`, `Message`), 공용 모델(`PlayerState`, `RoomState`, `RoomSummary`, `Role`, `SceneId`), 상수(`GameConfig`) | 팀장 | 공통 |
| `mommy.client.api` | 모듈 사이 인터페이스 | 팀장 | 공통 |
| `mommy.client.app` | `ClientMain`(실행), `ClientController`(연결), `AutoPilot`(자동 테스트) | 팀장 | 허윤 |
| `mommy.server` | 서버 전체 | 서버팀 | 이성수 |
| `mommy.client.net` | 서버 접속, 송수신 스레드, 상대 보간 | 클라이언트 네트워크팀 | 허윤 |
| `mommy.client.game` | 60Hz 게임 루프, dyn4j 물리, 항아리 조작, 맵, 카메라 | 게임플레이팀 | 허윤 |
| `mommy.client.ui` | Swing 화면, 렌더링, 어둠, 컷신(JFXPanel), 사운드 | 연출·UI팀 | 함께 |

공통 코드(`common`, `client.api`)와 `build.gradle`은 팀장만 고친다. 각 팀은 자기 패키지, 자기 테스트 패키지(`src/test/java/mommy/<패키지>`), 자기 리소스 폴더(`src/main/resources/mommy/<패키지>`), 자기 문서(`docs/<팀>.md`)만 고친다.

## 3. 인터페이스 요약 (`mommy.client.api`)

| 인터페이스 | 구현 | 부르는 쪽 | 스레드 |
|---|---|---|---|
| `NetworkClient` | net.`ServerConnection` | 컨트롤러 | 아무 스레드 (송신은 큐에 넣고 바로 돌아옴) |
| `NetEventListener` | 컨트롤러 | net 수신 스레드 → `SwingUtilities.invokeLater` | EDT |
| `ClimbGame` / `ClimbView` | game.`PotClimbGame` | 컨트롤러, UI(그리기·마우스) | 아무 스레드 (불변 스냅샷) |
| `ClimbListener` | 컨트롤러 | game 루프 스레드 | 게임 루프 스레드 |
| `ClientUi` | ui.`SwingClientUi` | 컨트롤러 | EDT |
| `UserActions` | 컨트롤러 | UI 이벤트 | EDT |
| `OpponentView` | 컨트롤러(익명 클래스) | UI 그리기 | EDT |

데이터: `PlayerState`(한 캐릭터 상태), `MapData`(지형·체크포인트), `CameraView`(월드→화면 변환).

## 4. 스레드

| 스레드 | 어디 | 하는 일 |
|---|---|---|
| 서버 접속 스레드 | server | `accept()` 반복. 접속마다 핸들러 스레드를 만들고 바로 다음 `accept()`로 (10주차에 /login 대기 때문에 접속이 막힌 문제를 이렇게 피함) |
| 서버 핸들러 스레드 (클라이언트마다) | server | `readUTF()` 반복, 명령 처리 |
| 서버 타이머 | server | 인형 위협(정체 시간) 확인, 손 내밀기 시간 초과 |
| 클라이언트 수신 스레드 | net | `readUTF()` 반복. STATE는 보간 버퍼로, 나머지는 `invokeLater`로 컨트롤러에 |
| 클라이언트 송신 스레드 | net | 송신 큐에서 꺼내 `writeUTF()` |
| STATE 송신 타이머 (초당 30번) | net | 게임에서 내 상태를 꺼내 송신 큐에 |
| 게임 루프 (초당 60번) | game | 마우스 → 망치 목표, dyn4j 한 스텝, 카메라, 체크포인트 판정, repaint 요청 |
| Swing EDT | ui | 화면 그리기, 버튼 이벤트, 컨트롤러 |
| JavaFX 스레드 | ui | 컷신(JFXPanel) |

## 5. 좌표계

모든 팀이 월드 좌표(미터, 원점 왼쪽 아래, y 위쪽 +)를 쓴다. 화면으로 바꾸는 건 `CameraView` 하나뿐이다.
`PlayerState`의 `hammerAngle`은 항아리 중심에서 망치 머리 쪽 월드 각도, `hammerLen`은 그 거리다.
각 클라이언트는 **자기 캐릭터만** 물리 계산하고, 상대는 받은 `STATE`를 보간해서 그리기만 한다(두 캐릭터는 서로 부딪히지 않는다). 물리 엔진 계산은 PC마다 조금씩 달라질 수 있어서 같은 캐릭터를 두 PC가 따로 계산하면 위치가 어긋나기 때문이다(10주차 보고서 결정).

## 6. 실행 진입점

| 무엇 | 클래스 | Gradle |
|---|---|---|
| 서버 | `mommy.server.ServerMain` | `./gradlew runServer` |
| 클라이언트 | `mommy.client.app.ClientMain` | `./gradlew runClient` |
