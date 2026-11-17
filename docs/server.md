# MOMMY 서버 (`mommy.server`)

담당: 서버팀. 발표 담당: **이성수** (서버·게임 진행).

서버는 두 사람을 방에 모으고, 컷신을 맞춰 틀고, 등반 중 위치를 서로에게 전해 주고, 체크포인트·끌어올려주기·인형 위협을 판정한다.
메시지 형식은 `docs/protocol.md`를 따르고, 메시지는 전부 `mommy.common.Protocol`의 메서드로 만든다(문자열을 직접 조립하지 않는다).

## 1. 클래스

| 클래스 | 역할 |
|---|---|
| `ServerMain` | 실행 진입점. 옵션(`--port`, `--nogui`, `--threat-seconds`)을 읽고 로그 창을 띄운 뒤 서버 시작 |
| `GameServer` | 서버 본체. 서버 소켓, 접속한 사람 목록, 방 목록, 1초 타이머 |
| `AcceptServer` | 접속 받는 스레드. `accept()` → `UserService` 스레드 만들기 → 바로 다음 `accept()` |
| `UserService` | 클라이언트 한 명을 맡는 스레드. `readUTF()` 반복, 명령별 처리, 보내기(`send`) |
| `Room` | 방 하나. 대기실(역할·준비)과 게임 진행 상태 기계, STATE 중계, 판정 |
| `RoomPlayer` | 방 안에서 한 사람의 상태(역할, 준비, 체크포인트, 마지막 위치, 최고 높이) |
| `GameRules` | 판정 계산만 모은 곳(끌어올려주기 거리·높이, 인형 위협 시간, 닉네임 검사). 소켓·락을 모르는 함수라 단위 테스트가 쉽다 |
| `ServerLog` | 시각을 붙여 콘솔과 로그 창에 찍는 로그 |
| `ServerWindow` | Swing 로그 창. 가운데 로그(JTextArea), 오른쪽 접속자 수와 방 목록 |

수업 예제 서버(접속 스레드 `AcceptServer` + 사람마다 `UserService`)와 같은 뼈대로 새로 짰다.

## 2. 스레드 구조

```
                      ┌──────────────────────── GameServer ────────────────────────┐
 클라이언트 A ──TCP──▶│ AcceptServer 스레드 (1개)                                    │
 클라이언트 B ──TCP──▶│   while: socket = accept()                                   │
                      │          socket.setTcpNoDelay(true)                          │
                      │          new UserService(socket).start()  ── 바로 다음 accept │
                      │                                                              │
                      │ UserService 스레드 (사람마다 1개)                             │
                      │   while: line = readUTF()  → Message.parse → 명령별 처리       │
                      │          방 명령은 Room 의 synchronized 메서드로               │
                      │                                                              │
                      │ RoomTimer 스레드 (1개, ScheduledExecutorService, 1초마다)     │
                      │   모든 방의 tick(): 인형 위협 판정, STATE 개수 요약 로그        │
                      └──────────────────────────────────────────────────────────────┘
```

- **접속 스레드는 절대 오래 막히지 않는다.** 10주차 실습 코드는 접속 스레드에서 첫 메시지(`/login`)를 기다려서, 먼저 접속한 사람이 로그인을 늦게 보내면 다른 사람이 4.6초 동안 들어오지 못했다. 지금은 로그인을 포함한 모든 읽기를 `UserService`가 한다.
- `setTcpNoDelay(true)`: Nagle 알고리즘을 꺼서 작은 STATE 메시지가 모였다 나가느라 늦어지지 않게 했다.
- `UserService`·`RoomTimer`는 데몬 스레드, `AcceptServer`는 데몬이 아니라서 콘솔 모드에서도 서버가 계속 돈다.

### 동시성 (락)

| 락 | 지키는 것 | 누가 잡나 |
|---|---|---|
| 서버 락 (`GameServer`의 `synchronized` 메서드) | 접속·로그인 목록, 방 목록, 번호 발급, 로비 방송 | 로그인, 방 만들기/찾기/지우기, ROOM_LIST 보내기 |
| 방 락 (`Room`의 `synchronized` 메서드) | 방 안의 모든 상태 | 두 사람의 UserService, 타이머 |
| 송신 락 (`UserService.sendLock`) | 한 사람의 출력 스트림 | 그 사람에게 보내는 모든 스레드 |

- 락은 **서버 → 방 → 송신** 순서로만 잡는다. 방 락 안에서 서버 메서드를 부르는 곳이 없고, 두 방의 락을 동시에 잡는 곳도 없다. 순서가 하나뿐이라 데드락이 생기지 않는다.
- 방 메시지는 방 락을 쥔 채 보낸다. 그래서 두 사람이 받는 메시지 순서가 항상 같다(예: `CLEAR` 바로 다음 `SCENE_PLAY|ENDING`).
- 보내기는 사람마다 `synchronized`. 내 스레드, 상대 스레드(STATE 중계), 타이머(THREAT)가 동시에 나에게 `writeUTF` 해도 바이트가 섞이지 않는다. `UserService`가 `Thread`를 상속하므로 Thread 객체 대신 따로 만든 `sendLock`으로 잠근다.
- 보내다 실패하면 소켓만 닫는다. 정리(방에서 빼기)는 그 사람의 `UserService`가 `readUTF` 예외를 받고 스스로 한다. 보내는 쪽이 방 락을 쥐고 있을 수 있기 때문이다.
- 로비 방 목록(ROOM_LIST)은 서버 락 안에서 만들고 보낸다. 두 스레드가 동시에 방송해도 옛 목록이 새 목록 뒤에 도착하지 않는다. LOGIN_OK와 첫 ROOM_LIST도 서버 락 안에서 보내서 순서가 뒤집히지 않는다.

## 3. 메시지 처리 흐름

`UserService.handleLine()`이 한 줄을 받아 `Message.parse()` → `dispatch()`로 명령별 메서드를 부른다.
처리 중 `IllegalArgumentException`(값이 모자람, 숫자가 아님)이 나면 `ERROR|BAD_REQUEST|이유`, 그 밖의 예외도 잡아서 스레드는 계속 다음 메시지를 받는다.

| 받은 명령 | 처리 | 보내는 것 |
|---|---|---|
| (로그인 전 LOGIN 외 전부) | 거절 | `ERROR\|NOT_LOGGED_IN` |
| `LOGIN\|닉네임` | 1~12자, 중복 검사 후 번호 발급 | `LOGIN_OK` 다음 `ROOM_LIST` / `LOGIN_FAIL\|이유` |
| `ROOM_LIST` | | 요청한 사람에게 `ROOM_LIST` |
| `ROOM_CREATE\|이름` | 방을 만들고 만든 사람 입장(이름이 비면 "닉네임의 방") | 방에 `ROOM_STATE`, 로비에 `ROOM_LIST` |
| `ROOM_JOIN\|번호` | 없음 → 진행 중 → 꽉 참 순서로 확인 | 방에 `ROOM_STATE`, 로비에 `ROOM_LIST` / `ERROR\|ROOM_NOT_FOUND·ROOM_PLAYING·ROOM_FULL` |
| `ROLE\|MOM·DAD·NONE` | 상대가 고른 역할이면 거절. 바뀌면 준비가 풀림 | `ROOM_STATE` / `ERROR\|ROLE_TAKEN` |
| `READY\|1·0` | 역할 없으면 거절. 둘 다 준비·역할 다름 → 게임 시작 | `ROOM_STATE`, `START`, `SCENE_PLAY\|PROLOGUE` / `ERROR\|ROLE_REQUIRED` |
| `SCENE_DONE\|장면` | 지금 장면이 아니거나 중복이면 무시 | `SCENE_PROGRESS\|장면\|n\|2`, 둘 다면 다음 단계 |
| `STATE\|x\|y\|…` | 등반 중에만. 마지막 상태·최고 높이 기록 | 상대에게만 `STATE\|보낸사람id\|…` |
| `CHECKPOINT\|번호` | 사람마다 최고 번호만 기록 | 둘에게 `CHECKPOINT\|id\|번호`, 조건 맞으면 스토리·CLEAR |
| `HELP_REQ` | 위 사람의 손 내밀기 판정 | 아래 사람에게 `HELP_REQ\|id\|닉네임` / `ERROR\|HELP_INVALID` |
| `HELP_ACCEPT` | 10초 안인지, 최신 위치로 다시 판정 | 둘에게 `HELP_RESULT` / `ERROR\|HELP_EXPIRED·HELP_INVALID` |
| `CHAT\|내용` | 80자로 자름 | 방 안 두 사람에게 `CHAT\|id\|닉네임\|내용` |
| `LEAVE` / 연결 끊김 | 방에서 뺌. 게임 중이면 게임 끝 | 남은 사람에게 `LEAVE\|id\|닉네임`, `ROOM_STATE`, 로비에 `ROOM_LIST` |
| 모르는 명령, 빈 줄 | | `ERROR\|BAD_REQUEST` |

방에 없는데 방 명령(ROLE, READY, SCENE_DONE, CHECKPOINT, HELP_*, CHAT)을 보내면 `ERROR|NOT_IN_ROOM`. 게임 중 ROLE·READY는 `ERROR|ROOM_PLAYING`.
방 밖의 STATE와 LEAVE는 조용히 무시한다(늦게 도착한 메시지로 오류 창이 뜨지 않게).

### 진행 상태 기계 (`Room.Phase`)

```
 WAITING (대기실)
   │ 두 명, 역할 서로 다름, 둘 다 READY
   ▼
 START ─▶ CUTSCENE: PROLOGUE ─둘 다 DONE─▶ PIZZERIA ─둘 다 DONE─▶ FALL ─둘 다 DONE─┐
                                                                               ▼
                      ┌──────────────────────────── CLIMBING (등반) ◀──── CLIMB_START
                      │   STATE 중계, CHECKPOINT 기록, 인형 위협 타이머, 끌어올려주기   ▲
                      │                                                         │
                      ├─ 둘 다 체크포인트 k 이상 (아직 안 본 가장 높은 k 하나) ─▶ CUTSCENE: STORY_k ─둘 다 DONE─┘
                      │
                      └─ 둘 다 정상(CHECKPOINT 4)
                           ▼
                         CLEAR|걸린ms ─▶ CUTSCENE: ENDING ─둘 다 DONE─▶ EPILOGUE ─둘 다 DONE─▶ GAME_OVER
                                                                                        │
 WAITING ◀── ROOM_STATE (준비 풀림, 역할 유지), 로비에 ROOM_LIST ◀────────────────────────────┘

 어느 단계든 한 명이 LEAVE·끊김 ─▶ WAITING (남은 사람에게 LEAVE, ROOM_STATE)
```

- 컷신: SCENE_DONE을 받을 때마다 `SCENE_PROGRESS|장면|다본인원|2`를 둘에게 보낸다(둘 다 보면 `2|2` 다음에 바로 다음 단계).
- CLEAR의 걸린 시간은 **첫 CLIMB_START부터** 잰다(스토리 컷신 시간 포함).
- 스토리 컷신 중에 늦게 도착한 CHECKPOINT도 기록한다(클라이언트는 처음 도착할 때 한 번만 보내므로 버리면 게임이 막힐 수 있다). 판정은 등반을 재개(CLIMB_START)하자마자 다시 한다.

## 4. 판정 규칙 (숫자는 `GameConfig`)

### 체크포인트 스토리 (`Room.checkClimbProgress`)
- 두 사람의 체크포인트 중 낮은 쪽 = "둘 다 도착한 곳".
- 그게 정상(4)이면 CLEAR.
- 아니면 `min(낮은 쪽, 3)`이 이미 본 스토리보다 높을 때 그 스토리 하나만 튼다. 예: A가 2, B가 곧바로 2 → STORY_2만 재생하고 STORY_1은 본 것으로 친다.
- `GameConfig.CHECKPOINT_STORY_ENABLED`가 false면 스토리 없이 정상만 본다.

### 끌어올려주기 (`Room.helpRequest/helpAccept`, `GameRules.helpPositionProblem`)
1. `HELP_REQ`(손 내미는 사람 = 위 사람): 등반 중, 상대 있음, 둘 다 정상 전, 높이 차(나 − 상대) ≥ 1.0m, 두 항아리 중심 거리 ≤ 8.0m. 맞으면 아래 사람에게 `HELP_REQ|id|닉네임`, 아니면 요청자에게 `ERROR|HELP_INVALID|이유`.
2. `HELP_ACCEPT`(아래 사람만): 받은 요청이 없으면 `HELP_INVALID`, 10초가 지났으면 `HELP_EXPIRED`.
3. 그 사이 둘 다 움직였을 수 있으니 **최신 위치로 다시 판정**. 성공이면 `HELP_RESULT|대상id|1|도운사람x|도운사람y+1.3|`, 실패면 `HELP_RESULT|대상id|0|0.000|0.000|이유`를 둘에게.
4. 요청은 한 번 수락하면 사라진다. 컷신이 시작되거나 누가 나가도 사라진다. 새 요청은 이전 요청을 덮어쓴다.
- 실수 오차(5.3 − 4.3 = 0.9999…) 때문에 경계값이 떨어지지 않게 1e-6 여유를 둔다.

### 인형 위협 (`Room.checkThreat`, `GameRules.threatDue`)
- 타이머가 1초마다 확인한다. **등반 중에만**(컷신·대기실에서는 멈춤).
- 정상에 안 간 사람만 본다. 그중 **한 명이라도 자기 최고 높이를 기준보다 1.0m 이상 올렸으면** 정체 시간을 지금부터 다시 잰다(기준 높이도 그때의 최고 높이로).
- 정체 시간(기본 45초, `--threat-seconds`로 변경)이 지나고, 지난 인형 뒤 쿨다운 20초도 지났으면 `THREAT|DOLL|x|y|4000`을 둘에게.
- 위치는 정상 안 간 사람 중 **지금 더 낮은 사람**의 위치에서 오른쪽 1.5m, 위 1.0m(`GameRules.DOLL_OFFSET_X/Y`).
- CLIMB_START(처음, 스토리 뒤 재개) 때 정체 시간을 다시 잰다. 위치를 아직 하나도 모르면 판정하지 않는다.

### STATE
- 등반 중에만 받는다. 컷신 직후 늦게 도착한 STATE는 버린다.
- 마지막 상태와 최고 높이(y)를 기록하고, 상대에게만 `Protocol.relayState(보낸사람id, state)`로 보낸다(보낸 사람에게 돌려주지 않음).
- NaN·무한대 값은 `ERROR|BAD_REQUEST`.
- 로그에는 매번 찍지 않고 5초마다 `최근 5초 STATE 300개 중계 | 허윤 y=12.3 (최고 15.0, 체크포인트 2) | …`처럼 요약한다.

## 5. 실행

```bash
./gradlew runServer                                   # 로그 창 + 포트 30000
./gradlew runServer --args="--nogui"                  # 콘솔만
./gradlew runServer --args="--port 30001 --threat-seconds 10"   # 시연용: 인형이 10초 만에 나옴
```

| 옵션 | 기본 | 설명 |
|---|---|---|
| `--port N` | 30000 | 포트 (0이면 빈 포트를 골라 로그에 찍음) |
| `--nogui` | 꺼짐 | 로그 창 없이 콘솔만. 화면이 없는 환경이면 저절로 콘솔 모드 |
| `--threat-seconds N` | 45 | 인형 위협 정체 시간(초), 1 이상 |

- 시작하면 로그에 "다른 PC 에서는 이 주소로 접속: 192.168.x.x"가 찍힌다. 같은 와이파이의 다른 PC 클라이언트는 이 주소로 접속한다.
- 콘솔 모드에서는 `status`(접속자·방 목록), `quit`(서버 끄기)를 입력할 수 있다. Ctrl+C로 꺼도 접속한 사람의 소켓을 닫고 끝낸다.
- `./gradlew installDist` 후 `build/install/mommy-client/bin/mommy-server`로 Gradle 없이 실행할 수도 있다.

## 6. 테스트

```bash
./gradlew test        # 또는 ./gradlew build
```

실제 소켓으로 포트 0 서버를 띄우고, 가짜 클라이언트(`TestClient`)가 `writeUTF`/`readUTF`로 주고받는다.
`waitFor(명령)`은 그 명령이 올 때까지(최대 3초) 기다리고, `sync()`는 서버가 모르는 명령을 보내 그 답(ERROR)이 올 때까지 받은 것을 돌려준다. 서버는 한 사람의 메시지를 순서대로 처리하므로 "아무것도 안 왔다"를 sleep 없이 확인할 수 있다.

| 테스트 | 확인하는 것 |
|---|---|
| `LobbyTest` | 로그인·닉네임 중복·길이, 끊기면 닉네임 풀림, 로그인 전 명령 거절, 잘못된 메시지에도 연결 유지, 방 만들기/입장/꽉 참/없음, 빈 방 삭제, 역할 충돌·준비 규칙, 준비 → START → PROLOGUE, 진행 중 방 입장 거절, 채팅 |
| `GameFlowTest` | 컷신 동기화(한 명 → PROGRESS만, 중복·다른 장면 무시, 둘 → 다음), STATE가 상대에게만 id 붙어 감·컷신 중엔 버림, 체크포인트 스토리(가장 높은 것 하나만), 컷신 중 늦은 체크포인트, 정상 → CLEAR → ENDING → EPILOGUE → GAME_OVER → ROOM_STATE → 재시작, 게임 중 나가기·끊김, 끌어올려주기 성공·각종 실패·수락 직전 위치 변화 |
| `ThreatTest` | 서버 타이머를 끄고 `Room.tick(미래 시각)`을 직접 불러 45초·쿨다운·1m 상승 리셋·정상 도착자 제외·컷신 중 정지·재개 시 리셋을 즉시 확인 |
| `ThreatRealTimerTest` | 정체 시간 1초 서버에서 실제 타이머로 THREAT가 두 사람에게 오는지 |
| `GameRulesTest` | 판정 계산(높이 차·거리 경계값, 10초 만료, 정체·쿨다운) |

서버 테스트는 모두 합쳐 3초 안쪽이다(실제 타이머 테스트가 약 2초).

## 7. 발표 때 설명할 핵심 포인트

1. **접속 스레드 + 사람마다 스레드.** `AcceptServer`는 `accept()` 후 `UserService` 스레드만 만들고 바로 돌아간다. 10주차에 접속 스레드에서 로그인을 기다리다 다른 사람이 4.6초 못 들어온 문제를 이 구조로 고쳤다.
2. **컷신 동기화는 "둘 다 SCENE_DONE".** 서버가 장면마다 누가 다 봤는지 세고 `SCENE_PROGRESS`로 알려 주며, 둘 다 봐야 다음 장면이나 등반으로 넘어간다. 늦게 온 것·중복은 무시한다. 전체 흐름은 `Room`의 상태 기계(WAITING → CUTSCENE → CLIMBING) 하나로 설명된다.
3. **STATE 중계는 상대에게만, 번호는 서버가.** 클라이언트는 자기 번호 없이 보내고 서버가 `STATE|보낸사람id|…`로 붙여 상대에게만 보낸다. 위장을 막고 보낸 사람에게 되돌려 보내는 낭비(수업 `WriteAll`)를 없앴다. 초당 60개라 로그는 5초마다 요약.
4. **판정은 서버가 한다.** 끌어올려주기는 요청 때와 수락 때 두 번, 서버가 가진 최신 위치로 판정한다. 인형 위협도 서버 타이머가 두 사람의 최고 높이를 보고 정해서 두 화면에 같은 순간·같은 위치에 나온다.
5. **동시성.** 방마다 `synchronized`, 사람마다 송신 `synchronized`, 락 순서는 서버 → 방 → 송신 하나뿐이라 데드락이 없다. 방 락 안에서 보내서 두 사람이 받는 메시지 순서가 같다.

## 8. 알려진 한계

- 송신은 블로킹 `writeUTF`라서, 받지 않고 멈춘 클라이언트가 있으면 그 사람에게 보내는 스레드가(방 락을 쥔 채) 기다릴 수 있다. 2인 게임·같은 와이파이 시연에서는 문제가 되지 않을 정도라 송신 큐는 두지 않았다.
- 케이블이 뽑히는 식으로 FIN 없이 끊기면 `readUTF`가 바로 끝나지 않는다(TCP keep-alive만 켜 둠). 프로토콜에 PING이 없어서 따로 시간 제한을 두지 않았다.
- 끌어올려주기 10초 만료는 수락할 때만 확인한다(만료를 따로 알리는 메시지는 프로토콜에 없음).
