# MOMMY 서버 (`mommy.server`)

담당: 서버팀. 발표 담당: **이성수** (서버·게임 진행).

서버는 두 사람을 방에 모으고, 컷신을 맞춰 틀고, 등반 중 위치를 서로에게 전해 주고, 체크포인트·끌어올려주기를 판정한다.
12주차부터는 협동 장치(문·승강판·다리), 박사의 인형 추격과 두 사람 스페이스 연타, 떨어져서 게임오버도 서버가 정한다(5장).
메시지 형식은 `docs/protocol.md`를 따르고, 메시지는 전부 `mommy.common.Protocol`의 메서드로 만든다(문자열을 직접 조립하지 않는다).

## 1. 클래스

| 클래스 | 역할 |
|---|---|
| `ServerMain` | 실행 진입점. 옵션(`--port`, `--nogui`, `--threat-seconds`)을 읽고 로그 창을 띄운 뒤 서버 시작 |
| `GameServer` | 서버 본체. 서버 소켓, 접속한 사람 목록, 방 목록, 1초 타이머 |
| `AcceptServer` | 접속 받는 스레드. `accept()` → `UserService` 스레드 만들기 → 바로 다음 `accept()` |
| `UserService` | 클라이언트 한 명을 맡는 스레드. `readUTF()` 반복, 명령별 처리, 보내기(`send`) |
| `Room` | 방 하나. 대기실(역할·준비)과 게임 진행 상태 기계, STATE 중계, 판정, 협동 장치·인형·연타·게임오버 |
| `RoomPlayer` | 방 안에서 한 사람의 상태(역할, 준비, 체크포인트, 마지막 위치, 최고 높이, 누르고 있는 장치, 연타 속도 제한) |
| `Doll` | (12주차) 박사의 인형 하나. 번호·종류·빠르기·쫓는 사람·위치. `chase()`로 목표 쪽으로 똑바로 한 걸음 |
| `MashLimiter` | (12주차) 한 사람의 연타를 "최근 1초 안에 14번"까지만 세는 속도 제한 |
| `GameRules` | 판정 계산만 모은 곳(끌어올려주기 손~망치 머리 거리·잡기·놓침·시간, 인형 정체·쿨다운, 구간별 인형 종류·빠르기·필요 연타, 장치 id·닉네임 검사). 소켓·락을 모르는 함수라 단위 테스트가 쉽다 |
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
                      │ RoomTimer 스레드 (1개, ScheduledExecutorService, 0.1초마다)   │
                      │   모든 방의 tick(): 인형 등장·이동·붙잡기, 연타 5초,            │
                      │   게임오버 화면 3초 → RESPAWN, STATE 개수 요약 로그             │
                      └──────────────────────────────────────────────────────────────┘
```

- **접속 스레드는 절대 오래 막히지 않는다.** 10주차 실습 코드는 접속 스레드에서 첫 메시지(`/login`)를 기다려서, 먼저 접속한 사람이 로그인을 늦게 보내면 다른 사람이 4.6초 동안 들어오지 못했다. 지금은 로그인을 포함한 모든 읽기를 `UserService`가 한다.
- `setTcpNoDelay(true)`: Nagle 알고리즘을 꺼서 작은 STATE 메시지가 모였다 나가느라 늦어지지 않게 했다.
- `UserService`·`RoomTimer`는 데몬 스레드, `AcceptServer`는 데몬이 아니라서 콘솔 모드에서도 서버가 계속 돈다.
- 타이머 주기는 12주차에 1초 → **0.1초**(`1000 / GameConfig.DOLL_UPDATE_HZ`)로 줄였다. 인형 위치(DOLL)를 초당 10번 보내야 하기 때문이다. STATE 요약 로그는 그대로 5초마다.

### 동시성 (락)

| 락 | 지키는 것 | 누가 잡나 |
|---|---|---|
| 서버 락 (`GameServer`의 `synchronized` 메서드) | 접속·로그인 목록, 방 목록, 번호 발급, 로비 방송 | 로그인, 방 만들기/찾기/지우기, ROOM_LIST 보내기 |
| 방 락 (`Room`의 `synchronized` 메서드) | 방 안의 모든 상태(인형·연타·장치 포함) | 두 사람의 UserService, 타이머 |
| 송신 락 (`UserService.sendLock`) | 한 사람의 출력 스트림 | 그 사람에게 보내는 모든 스레드 |

- 락은 **서버 → 방 → 송신** 순서로만 잡는다. 방 락 안에서 서버 메서드를 부르는 곳이 없고, 두 방의 락을 동시에 잡는 곳도 없다. 순서가 하나뿐이라 데드락이 생기지 않는다.
- 방 메시지는 방 락을 쥔 채 보낸다. 그래서 두 사람이 받는 메시지 순서가 항상 같다(예: `CLEAR` 바로 다음 `SCENE_PLAY|ENDING`, `CHECKPOINT|id|4` 바로 다음 `SUMMIT_START`).
- 보내기는 사람마다 `synchronized`. 내 스레드, 상대 스레드(STATE 중계), 타이머(DOLL·RESPAWN)가 동시에 나에게 `writeUTF` 해도 바이트가 섞이지 않는다. `UserService`가 `Thread`를 상속하므로 Thread 객체 대신 따로 만든 `sendLock`으로 잠근다.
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
| `ROOM_CREATE\|이름\|비밀번호` | 방을 만들고 만든 사람 입장(이름이 비면 "닉네임의 방", 비밀번호가 비면 누구나) | 방에 `ROOM_STATE`, 로비에 `ROOM_LIST` |
| `ROOM_JOIN\|번호\|비밀번호` | 없음 → 진행 중 → 꽉 참 → 비밀번호 순서로 확인 | 방에 `ROOM_STATE`, 로비에 `ROOM_LIST` / `ERROR\|ROOM_NOT_FOUND·ROOM_PLAYING·ROOM_FULL·WRONG_PASSWORD` |
| `ROOM_PASSWORD\|비밀번호` | 대기실에서 방장(맨 먼저 들어와 있는 사람)만. 빈 값이면 풀기. 방장이 나가면 남은 사람이 방장 | 방에 `ROOM_STATE`, 걸림/풀림이 바뀌면 로비에 `ROOM_LIST` / `ERROR\|NOT_ROOM_OWNER·ROOM_PLAYING` |
| `ROLE\|MOM·DAD·NONE` | 상대가 고른 역할이면 거절. 바뀌면 준비가 풀림 | `ROOM_STATE` / `ERROR\|ROLE_TAKEN` |
| `READY\|1·0` | 역할 없으면 거절. 둘 다 준비·역할 다름 → 게임 시작 | `ROOM_STATE`, `START`, `SCENE_PLAY\|PROLOGUE` / `ERROR\|ROLE_REQUIRED` |
| `SCENE_DONE\|장면` | 지금 장면이 아니거나 중복이면 무시 | `SCENE_PROGRESS\|장면\|n\|2`, 둘 다면 다음 단계 |
| `STATE\|x\|y\|…` | 등반 중·정상 단계에서만. 마지막 상태·최고 높이 기록 | 상대에게만 `STATE\|보낸사람id\|…` |
| `CHECKPOINT\|번호` | 사람마다 최고 번호만 기록 | 둘에게 `CHECKPOINT\|id\|번호`, 조건 맞으면 스토리·정상 단계(`SUMMIT_START`) |
| `HELP_REQ` | (E) 보낸 사람 = helper. 없으면 망치 내밀기 조건 판정, 내가 내민 중이면 거둠, 잡아 주는 중이면 놓음 | 둘에게 `HELP_STATE\|helper\|target\|OFFER\|` / `…\|NONE\|거둠·놓음` / `ERROR\|HELP_INVALID` |
| `HELP_ACCEPT` | (F) 받은 OFFER 면 내 손~상대 망치 머리 거리 판정, 매달린 중이면 놓음 | 둘에게 `HELP_STATE\|…\|HOLD\|` / `…\|NONE\|놓음` / 나에게만 `ERROR\|HELP_INVALID` |
| `CHAT\|내용` | 80자로 자름 | 방 안 두 사람에게 `CHAT\|id\|닉네임\|내용` |
| `SWITCH\|장치id\|1·0` | (12주차) 사람별로 누르는 장치 기억, "둘 중 하나라도 누르면 켜짐" 계산. 빈 id·33자 이상은 거절 | 바뀌었을 때만 둘에게 `DEVICE\|id\|1·0` / `ERROR\|BAD_REQUEST` |
| `MASH` | (12주차) 연타 중에만, 사람마다 초당 14번까지 셈 | 셀 때마다 둘에게 `MASH_PROGRESS\|지금\|필요`, 다 채우면 `MASH_RESULT\|1`, `DOLL_GONE\|id\|PUSHED` |
| `FALL_OUT\|세이브포인트` | (12주차) 등반 중(연타 중 포함)에만. 인형·연타 취소 | `DOLL_GONE\|id\|RESET`(있으면), 둘에게 `FALL_GAMEOVER\|id\|cp`, 3초 뒤 `RESPAWN\|cp`, `CLIMB_START`, `DEVICE…` |
| `HAMMER_PICK` | (대개편) 정상 단계에서만 → `SummitPhase`. 아무도 안 들었고 내 항아리가 멀쩡하고 항아리 바닥이 망치에서 1.2(+0.4) m 안 | 둘에게 `HAMMER_STATE\|나\|x\|y` / 나에게만 `ERROR\|HAMMER_INVALID\|이유` |
| `HAMMER_DROP\|x\|y` | (대개편) 든 사람만. 이상하거나 3 m 넘게 먼 자리는 든 사람 항아리 바닥으로 | 둘에게 `HAMMER_STATE\|0\|x\|y` |
| `POT_HIT` | (대개편) 든 사람만, 안 깨진 항아리만, 0.3초 간격 (아니면 조용히 버림) | 둘에게 `POT_STATE\|id\|맞은횟수\|깨짐`, 둘 다 깨지면 2초 뒤 `SCENE_PLAY\|DOOR` |
| `FSTATE`·`KEY_PICK`·`DOOR_OPEN` | (대개편, 3D 팀 메시지) 탈출 단계에서만 → `EscapePhase.handle` | 3D 팀 문서 참고 (임시 버전: `FSTATE` 상대에게 넘김, `DOOR_OPEN` → `CLEAR`, `SCENE_PLAY\|ENDING`) |
| `LEAVE` / 연결 끊김 | 방에서 뺌. 게임 중이면 게임 끝 | 남은 사람에게 `LEAVE\|id\|닉네임`, `ROOM_STATE`, 로비에 `ROOM_LIST` |
| 모르는 명령, 빈 줄 | | `ERROR\|BAD_REQUEST` |

방에 없는데 방 명령(ROLE, READY, SCENE_DONE, CHECKPOINT, HELP_*, CHAT)을 보내면 `ERROR|NOT_IN_ROOM`. 게임 중 ROLE·READY는 `ERROR|ROOM_PLAYING`.
방 밖의 STATE·LEAVE·SWITCH·MASH·FALL_OUT·HAMMER_*·POT_HIT·FSTATE·KEY_PICK·DOOR_OPEN은 조용히 무시한다(게임 루프가 보내는 메시지라 방을 나간 직후 늦게 도착할 수 있어서, 오류 창이 뜨지 않게).
로그: STATE는 5초마다 개수만, MASH는 한 줄씩 찍지 않고 연타가 끝날 때 "(24/24, 허윤 12번, 이성수 12번)"처럼 요약한다. 초당 10번 나가는 DOLL 위치와 MASH_PROGRESS도 로그에 찍지 않는다(인형 등장·사라짐, 연타 시작·결과는 찍음).

### 진행 상태 기계 (`Room.Phase`)

```
 WAITING (대기실)
   │ 두 명, 역할 서로 다름, 둘 다 READY
   ▼
 START ─▶ CUTSCENE: PROLOGUE ─둘 다 DONE─▶ PIZZERIA ─둘 다 DONE─▶ FALL ─둘 다 DONE─▶ CLIMB_START
   ▼
 CLIMBING (등반: STATE 중계, CHECKPOINT, 협동 장치, 박사의 인형·연타, 끌어올려주기)
   │
   ├─ 둘 다 체크포인트 k ─▶ CUTSCENE: STORY_k ─둘 다 DONE─▶ CLIMB_START ─▶ CLIMBING
   │
   ├─ (12주차) 연타 실패 ─▶ CUTSCENE: PUSHED ─둘 다 DONE─▶ RESPAWN|체크포인트 ─▶ CLIMB_START ─▶ CLIMBING
   │
   ├─ (12주차) FALL_OUT ─▶ GAMEOVER (FALL_GAMEOVER, 3초) ─타이머─▶ RESPAWN|cp ─▶ CLIMB_START ─▶ CLIMBING
   │
   └─ 둘 다 정상(CHECKPOINT 4) ─▶ SUMMIT_START
   ▼
 SUMMIT (대개편, SummitPhase: 큰 망치 하나로 차례로 항아리 깨기, STATE 계속 중계)
   │  HAMMER_PICK → HAMMER_STATE, POT_HIT → POT_STATE, HAMMER_DROP → HAMMER_STATE|0
   └─ 둘 다 깸 ─(2초, 타이머)─▶ CUTSCENE: DOOR ─둘 다 DONE─▶ ESCAPE_START
   ▼
 ESCAPE (대개편, EscapePhase: 3D 1인칭 탈출 — 3D 팀. 지금은 임시 버전)
   └─ 탈출 ─▶ CLEAR|걸린ms ─▶ CUTSCENE: ENDING ─둘 다 DONE─▶ GAME_OVER
        ─▶ WAITING (ROOM_STATE: 준비 풀림·역할 유지, 로비에 ROOM_LIST)        (EPILOGUE 는 없앰)

 CLIMB_START 바로 뒤에는 늘 알고 있는 장치마다 DEVICE|id|1/0 을 보낸다.
 어느 단계든 한 명이 LEAVE·끊김 ─▶ WAITING (남은 사람에게 [DOLL_GONE|id|RESET], LEAVE, ROOM_STATE)
```

- 컷신: SCENE_DONE을 받을 때마다 `SCENE_PROGRESS|장면|다본인원|2`를 둘에게 보낸다(둘 다 보면 `2|2` 다음에 바로 다음 단계).
- CLEAR의 걸린 시간은 **첫 CLIMB_START부터 탈출까지** 잰다(스토리 컷신·정상 단계·DOOR 컷신 시간 포함). 대개편부터 CLEAR 는 정상이 아니라 탈출을 마친 때 보낸다.
- (대개편) 정상 단계·탈출 단계는 따로 뺀 클래스(`SummitPhase`, `EscapePhase`)가 판정하고 `Room` 에는 연결만 있다(`startSummit`·`summitMessage`·`allPotsBroken`·`startEscape`·`escapeMessage`·`escaped`). 둘 다 방 락 안에서만 불린다.
- 스토리 컷신 중에 늦게 도착한 CHECKPOINT도 기록한다(클라이언트는 처음 도착할 때 한 번만 보내므로 버리면 게임이 막힐 수 있다). 판정은 등반을 재개(CLIMB_START)하자마자 다시 한다.

## 4. 판정 규칙 (숫자는 `GameConfig`)

### 체크포인트 스토리 (`Room.checkClimbProgress`)
- 두 사람의 체크포인트 중 낮은 쪽 = "둘 다 도착한 곳".
- 그게 정상(4)이면 정상 단계(SUMMIT_START). (대개편 전에는 CLEAR)
- 아니면 `min(낮은 쪽, 3)`이 이미 본 스토리보다 높을 때 그 스토리 하나만 튼다. 예: A가 2, B가 곧바로 2 → STORY_2만 재생하고 STORY_1은 본 것으로 친다.
- `GameConfig.CHECKPOINT_STORY_ENABLED`가 false면 스토리 없이 정상만 본다.
- (12주차) 연타 중에는 도착을 기록·알리기만 하고 스토리·정상 판정은 **연타가 성공으로 끝난 뒤** 한다(실패하면 어차피 체크포인트로 돌아간다).
- (12주차) 게임오버 화면·PUSHED 컷신 중에 늦게 온 CHECKPOINT는 버린다. 곧 RESPAWN이 도착 기록을 덮어쓰기 때문이다.
- (12주차) RESPAWN 뒤 다시 도착해도 **이미 본 스토리는 다시 틀지 않는다**(`lastStoryPlayed`는 그대로).

### 정상의 큰 망치 (대개편, `SummitPhase`)
- 망치 첫 자리 = `GameConfig.SUMMIT_HAMMER_X/Y` (22, 92). 서버는 맵을 모르므로 이 값과 맵의 정상 평지(y 92)가 맞아야 한다(맵 테스트가 확인).
- 줍기: 아무도 안 들었고(`holder == 0`), 내 항아리가 안 깨졌고, 마지막 STATE 의 항아리 바닥(x, y + `BODY_BOTTOM`)과 망치 거리 ≤ `SUMMIT_PICK_RADIUS` 1.2 + `SUMMIT_PICK_TOLERANCE` 0.4 m. 위치를 모르면 거절.
- 내려놓기: 든 사람만. 보낸 자리가 숫자가 아니거나 항아리 바닥에서 `SUMMIT_DROP_MAX_M` 3 m 넘게 멀면 항아리 바닥 자리.
- 내려치기: 든 사람만, 안 깨진 항아리만, 사람마다 지난 POT_HIT 에서 `POT_HIT_INTERVAL_MS` 0.3초. `POT_HITS_TO_BREAK` 5번이면 깨짐. 깬 뒤에도 망치는 손에 남는다(내려놔야 상대가 줍는다). 깬 사람은 다시 못 줍는다.
- 둘 다 깨진 시각부터 `SUMMIT_DOOR_DELAY_MS` 2초 뒤 타이머가 `onAllBroken` 을 한 번 부르고 방은 DOOR 컷신을 튼다.
- "세게 내려쳤는지"는 클라이언트(`PotSmash`)가 정한다. 서버는 든 사람·간격·횟수만 본다(조작 판정은 클라이언트, 규칙 판정은 서버라는 지금까지의 나눔 그대로).

### 끌어올려주기 (`Room.helpRequest/helpAccept/endHelp/tickHelp`, `GameRules.handToHeadDistance/canGrab/holdBroken`)
12주차 후반에 순간이동(`HELP_RESULT`)을 없애고 "망치 내밀어 잡기"로 바꿨다. 서버는 상태만 정하고 위치는 옮기지 않는다.
한 번에 한 건(`Room.help`: helper, target, OFFER/HOLD, 시작 시각)만 있고, 바뀔 때마다 둘에게 `HELP_STATE|helper|target|OFFER·HOLD·NONE|이유`.

1. `HELP_REQ`(E, 보낸 사람 = helper)
   - 내가 OFFER 중 → `NONE|거둠`, 내가 helper 로 HOLD 중 → `NONE|놓음`.
   - 상대가 OFFER/HOLD 중 → `ERROR|HELP_INVALID|상대가 망치를 내밀고 있습니다` (둘이 동시에 내밀기 없음).
   - 아니면 조건: 등반 중, 연타 중 아님, 상대가 정상 전(정상에 먼저 간 사람도 내밀 수 있음), 상대 있음. **높이·거리는 보지 않는다**(망치를 내미는 건 언제든). 맞으면 `OFFER`, 아니면 `ERROR|HELP_INVALID|이유`.
2. `HELP_ACCEPT`(F, target 만)
   - OFFER 중 → target 손 (x, y + `HAMMER_PIVOT_DY`) 과 helper 망치 머리(최신 STATE 의 `hammerHeadX/Y`) 거리 ≤ 0.8 + 0.5 = 1.3m 면 `HOLD`. 멀면 target 에게만 `ERROR|HELP_INVALID|망치 머리에 손이 닿지 않습니다 (2.0 m)`, OFFER 는 그대로. 위치를 아직 모르면 `아직 위치 정보가 없습니다`.
   - HOLD 중 → `NONE|놓음`. 받은 OFFER 가 없으면 `ERROR|HELP_INVALID|잡을 망치가 없습니다`.
3. 저절로 끝(`NONE|이유`): 타이머 tick(0.1초)에서 OFFER 12초 `시간 끝`, HOLD 15초 `오래 매달림`(잡은 때부터 다시 잼), HOLD 중 손~망치 머리 > 2.5m `놓침`(STATE 를 받을 때마다와 tick 에서). 그 밖에 인형이 붙잡음 `인형`(MASH_START 앞), FALL_OUT `게임오버`(FALL_GAMEOVER 앞), RESPAWN `다시 시작`, 컷신 시작 `컷신`(SCENE_PLAY 앞), 누가 정상 도착 `정상`(CHECKPOINT 뒤), 게임 중 나감 `나감`(남은 사람에게, LEAVE 앞).
4. HOLD 중 target 의 STATE 는 그냥 중계한다(매달린 위치는 target 클라이언트가 계산). 인형 정체 판정 등 다른 규칙은 그대로.
- 경계값(딱 1.3m, 딱 2.5m)이 실수 오차로 떨어지지 않게 1e-6 여유를 둔다. 예전 숫자(`HELP_RANGE`, `HELP_MIN_HEIGHT_DIFF`, `HELP_TIMEOUT_MS`, `HELP_LIFT_OFFSET_Y`)와 `HELP_EXPIRED`는 서버에서 안 쓴다.

### 박사의 인형 등장 (`Room.checkIdle`·`spawnDoll`, `GameRules.dollDue`)
- 12주차에 예전 "인형 위협(THREAT, 4초 동안 보이기만 함)"을 **쫓아오는 인형**으로 바꿨다. THREAT는 더 보내지 않는다. 자세한 규칙은 5장.
- 정체 시간 판정은 그대로: 타이머가 확인하고, **등반 중에만**(컷신·게임오버 화면·대기실에서는 멈춤), 정상에 안 간 사람만 보고, 한 명이라도 최고 높이를 기준보다 1.0m 이상 올렸으면 정체 시간을 다시 잰다.
- 정체 시간(기본 45초, `--threat-seconds`로 변경)이 지나고, **지난 인형이 모두 사라진 뒤** 쉬는 시간도 지났으면 인형이 나온다.
  대개편: 정체 시간·쉬는 시간은 구간별로 짧아진다(45·36·29·23초, 20·16·13·10초 — `GameRules.dollIdleMs/dollCooldownMs`, 5-2).
- CLIMB_START(처음, 스토리 뒤 재개, RESPAWN 뒤) 때 정체 시간을 다시 잰다. 위치를 아직 하나도 모르면 판정하지 않는다.

### STATE
- 등반 중에만 받는다(연타 중 포함). 컷신·게임오버 화면 직후 늦게 도착한 STATE는 버린다.
- 마지막 상태와 최고 높이(y)를 기록하고, 상대에게만 `Protocol.relayState(보낸사람id, state)`로 보낸다(보낸 사람에게 돌려주지 않음).
- NaN·무한대 값은 `ERROR|BAD_REQUEST`.
- 로그에는 매번 찍지 않고 5초마다 `최근 5초 STATE 300개 중계 | 허윤 y=12.3 (최고 15.0, 체크포인트 2) | …`처럼 요약한다.

## 5. 12주차 규칙: 협동 장치·박사의 인형·연타·떨어져서 게임오버

규칙의 정본은 `docs/protocol.md` 6절, 숫자는 `GameConfig`. 메시지는 모두 `Protocol.device()`, `doll()`, `dollGone()`, `mashStart()`, `mashProgress()`, `mashResult()`, `fallGameOver()`, `respawn()`으로 만든다.

### 5-1. 협동 장치 (`Room.switchDevice`)

- 서버는 **맵을 모른다.** 장치 id(예: `gate2`)는 클라이언트 맵에 있는 이름을 그대로 받는다.
- 사람마다 "지금 누르고 있는 장치" 집합(`RoomPlayer.pressing`)을 둔다. `SWITCH|id|1`이면 넣고 `SWITCH|id|0`이면 뺀다.
- 장치는 **둘 중 하나라도 누르고 있으면 켜짐**. 켜짐 여부가 바뀔 때만 `DEVICE|id|1/0`을 둘에게 보낸다.
- 알게 된 장치는 `Room.devices`(처음 알게 된 순서)에 기억해 두고, **CLIMB_START 바로 뒤**(처음, 스토리 뒤 재개, RESPAWN 뒤)에 전부 다시 보낸다.
- 등반 중과 컷신 중에 받는다(컷신이 시작되기 직전에 뗀 것이 늦게 와도 반영해야 장치가 켜진 채로 남지 않는다). 대기실·게임오버 화면 중에는 무시한다.
- RESPAWN 하면 두 사람의 스위치를 모두 뗀 것으로 친다. 누가 나가면 게임이 끝나므로 장치 기억도 모두 지운다.
- 빈 id, 33자 이상 id는 `ERROR|BAD_REQUEST`.

| 순서 | 엄마 | 아빠 | `gate1` | 서버가 보내는 것 |
|---|---|---|---|---|
| 1 | 누름 | – | 켜짐 | `DEVICE\|gate1\|1` |
| 2 | 누름 | 누름 | 켜짐 | (없음: 바뀌지 않음) |
| 3 | 뗌 | 누름 | 켜짐 | (없음) |
| 4 | 뗌 | 뗌 | 꺼짐 | `DEVICE\|gate1\|0` |
| 5 | (RESPAWN) | | 꺼짐 | `RESPAWN`, `CLIMB_START`, `DEVICE\|gate1\|0` |

### 5-2. 박사의 인형 (`Room.spawnDolls`·`moveDolls`, `Doll`) — 대개편: 한 번에 여러 마리

- **나오는 때**: 등반 중, 두 사람 모두 정체 시간 동안 최고 높이를 1m 이상 못 올림(4장), 지난 인형이 모두 사라진 뒤 쉬는 시간 지남, 지금 나와 있는 인형이 없음. 컷신·게임오버 화면·연타 중에는 새로 안 나온다.
- **무리의 구간** = 정상에 안 간 사람 중 더 높이 간 사람의 구간. 정체 시간 = 서버 정체 시간 × (1.0 · 0.8 · 0.65 · 0.5), 쉬는 시간 20 · 16 · 13 · 10초, 마리 수 1 · 2 · 2 · 3 (`GameRules.dollIdleMs/dollCooldownMs/dollCount`).
- **누구를 쫓나** (`GameRules.dollTargets`): 쫓을 사람(정상 전, 위치를 앎)을 낮은 순서로 세워 1마리 = 낮은 사람, 2마리 = 한 명씩 따로, 3마리 = 낮은 사람에게 둘·높은 사람에게 하나. 한 명뿐이면 모두 그 사람.
- **나타나는 자리** (`GameRules.dollSpawnAt`): 그 사람의 첫 인형은 **8m 아래**, 두 번째는 **위로 6m·옆으로 5m**(맵 가운데 쪽, x 3~37 안), 세 번째는 그 반대쪽 위.
- **인형마다의 구간** = 쫓는 사람이 도착한 체크포인트 수(0~3). 인형마다 종류(무작위)·빠르기·필요 연타 수가 정해진다(`GameRules.section/dollSpeed/mashRequired`).

| 구간 | 빠르기 (m/s) | 필요 연타 (두 사람 합, 대개편) |
|---|---|---|
| 0 (처음 ~ 체크포인트 1) | 1.0 | 30 |
| 1 | 1.5 | 45 |
| 2 | 2.0 | 60 |
| 3 | 2.5 | 70 |

- **움직임**: 타이머(0.1초)마다 쫓는 사람의 **최신 STATE 위치**로 `빠르기 × 지난 시간`만큼 똑바로 간다. 지형을 모르니 벽을 뚫고 온다(유령처럼). 목표를 지나치지는 않는다(`Doll.chase`). 위치는 매번 `DOLL|id|종류|x|y|목표`로 둘에게(초당 10번). 서버가 위치를 정해서 보내니 두 화면의 인형이 같다.
- 남은 거리 **≤ 2.6m → 멈춰 떪**(WINDUP, `DOLL_WINDUP_MS` 0.45초): 그 순간 쫓는 사람 자리를 노린다. 떨기가 끝나면 **덤벼듦**(LUNGE): 노린 자리를 지나 1.5m 더 초당 9m 로 곧게 간다. 0.1초마다 지나간 선분이 몸 기준점에서 **0.9m 안이면 붙잡힘**(5-3 연타, 그 tick 은 거기서 멈춤), 끝까지 못 잡으면 **빗나감** → `DOLL_GONE|id|ESCAPED|DODGED`로 그 인형만 물러간다(연타 없음). 떠는 동안 몸이 닿아도 붙잡힘. 쫓는 중에 0.9m 안이 되면(위에서 떨어져 부딪침) 바로 붙잡힘. **> 14m → 그 인형만 도망 성공** `DOLL_GONE|id|ESCAPED`. 모두 사라지면 그때부터 쉬는 시간. `DOLL` 끝에 상태(CHASE/WINDUP/LUNGE)를 붙여 보낸다.
- 연타 중에는 붙잡은 인형(`Room.catcher`)은 잡힌 사람에게 붙고, **다른 인형은 제자리에서 기다린다**(위치는 계속 보냄). 성공하면 잡힌 사람을 쫓던 인형만 `PUSHED`, 남은 인형은 멈춰 있던 시간만큼 뛰지 않고 이어서 쫓는다.
- 쫓기는 중에 스토리·엔딩 컷신이 시작되면 모든 인형 `DOLL_GONE|id|ESCAPED` 다음에 `SCENE_PLAY`. 쫓기던 사람이 정상에 닿으면 그 사람을 쫓던 인형만 `ESCAPED`(정상 도착자는 쫓지 않음).

인형 무리의 상태 변화: `인형 없음 → 쫓는 중(1~3마리) → (연타 중) → (남은 인형이 다시 쫓음) → 인형 없음`.

| 지금 | 조건 | 다음 | 서버가 보내는 것 |
|---|---|---|---|
| 인형 없음 | 정체 45초 + 쿨다운 20초 + 등반 중 | 쫓는 중 | `DOLL\|id\|종류\|x\|y−8\|목표` |
| 쫓는 중 | 0.1초마다 | 쫓는 중 | `DOLL\|id\|…` (새 위치) |
| 쫓는 중 | 남은 거리 ≤ 2.6m | 멈춰 떪 → 0.45초 뒤 덤벼듦 | `DOLL\|…\|WINDUP`, `DOLL\|…\|LUNGE` |
| 덤벼드는 중 | 지나간 길이 몸에서 0.9m 안 | 연타 중 | `DOLL`, `MASH_START\|id\|목표\|필요\|5500` |
| 덤벼드는 중 | 끝까지 못 잡음 (피함) | 그 인형 없음 | `DOLL_GONE\|id\|ESCAPED\|DODGED` |
| 쫓는 중 | 남은 거리 > 14m, 컷신 시작, 목표가 정상 | 인형 없음 (쿨다운) | `DOLL_GONE\|id\|ESCAPED` |
| 연타 중 | 0.1초마다 | 연타 중 | `DOLL\|id\|…` (붙잡은 사람 위치) |
| 연타 중 | 두 사람 합이 필요 횟수 | 인형 없음 (쿨다운) | `MASH_RESULT\|1`, `DOLL_GONE\|id\|PUSHED` |
| 연타 중 | 5.5초 지남 | 인형 없음 → PUSHED 컷신 | `MASH_RESULT\|0`, `DOLL_GONE\|id\|RESET`, `SCENE_PLAY\|PUSHED` |
| 쫓는 중·연타 중 | FALL_OUT, 나가기·끊김 | 인형 없음 | `DOLL_GONE\|id\|RESET` |

### 5-3. 스페이스 연타 (`Room.mash`, `MashLimiter`)

1. 붙잡히면 `MASH_START|인형id|잡힌사람|필요|5500`을 둘에게. 연타 시작 시각을 기억한다.
2. `MASH`는 **연타 중에만** 센다. 사람마다 `MashLimiter`가 "최근 1초 안에 14번"까지만 세고 넘는 것은 버린다(매크로·키 반복 방지). 셀 때마다 두 사람 합을 `MASH_PROGRESS|지금|필요`로 둘에게 보낸다(많아야 초당 2×14 = 28번이라 묶지 않음).
3. 5.5초 안에 필요 횟수를 채우면 바로 `MASH_RESULT|1`, `DOLL_GONE|id|PUSHED`, 쿨다운 시작. 연타 중에 미뤄 둔 스토리·CLEAR 판정을 이때 한다.
4. 5.5초가 지나면(타이머) `MASH_RESULT|0`, `DOLL_GONE|id|RESET`, `SCENE_PLAY|PUSHED` → 둘 다 `SCENE_DONE|PUSHED` → `RESPAWN|cp` → `CLIMB_START`(+ DEVICE 전부). cp 는 떨어졌을 때와 같이 **두 사람이 모두 도착한 마지막 체크포인트**(처음엔 0). 본 스토리는 다시 안 틀고, 클리어 시간은 계속 센다.
- 연타 중에도 STATE 중계는 계속된다(인형이 붙잡은 사람을 따라다님). 끌어올려주기는 `HELP_INVALID`.
- 결과가 난 뒤 늦게 온 MASH, 연타가 아닐 때 온 MASH는 조용히 버린다. 로그에는 결과 때 `(24/24, 허윤 12번, 이성수 12번)`처럼 사람별 횟수와 버린 수를 남긴다.

### 5-4. 떨어져서 게임오버 (`Room.fallOut`)

1. `FALL_OUT|세이브포인트`는 **등반 중(연타 중 포함)**에만 받는다. 떨어졌는지는 클라이언트가 자기 물리로 판정한다(서버는 세이브포인트 번호를 로그에만 쓴다).
2. 인형이 나와 있으면 `DOLL_GONE|id|RESET`(연타 중이었어도 `MASH_RESULT`는 보내지 않는다).
3. `cp` = 두 사람이 **모두** 도착한 가장 높은 체크포인트 = 두 사람 도착 번호 중 작은 값(3까지).
4. `FALL_GAMEOVER|떨어진사람|cp`를 둘에게 보내고 `GAMEOVER` 단계로. 3초(`GAMEOVER_SCREEN_MS`) 뒤 타이머가 `RESPAWN|cp` → `CLIMB_START`(+ DEVICE 전부).
- 게임오버 화면 중에 온 FALL_OUT·MASH·SWITCH·CHECKPOINT·STATE는 무시, 끌어올려주기는 `HELP_INVALID`, 인형 타이머는 멈춘다.
- 컷신 중에 온 FALL_OUT, 정상에 도착한 사람이 보낸 FALL_OUT도 무시한다(정상 도착자는 정상에 고정).

| 엄마 도착 | 아빠 도착 | 떨어진 사람 | 보내는 것 |
|---|---|---|---|
| 2 | 1 | 엄마 | `FALL_GAMEOVER\|엄마id\|1` → 3초 → `RESPAWN\|1` |
| 3 | 3 | 아빠 | `… \|3` → `RESPAWN\|3` |
| 1 | 0 | 엄마 | `… \|0` → `RESPAWN\|0` (맨 처음) |
| 4 (정상) | 2 | 아빠 | `… \|2` → `RESPAWN\|2` (정상에 있던 엄마도 2로) |

### 5-5. RESPAWN 공통 처리 (`Room.respawn`)

| 바꾸는 것 | 그대로 두는 것 |
|---|---|
| 두 사람의 도착 체크포인트 = cp (그보다 높은 곳에 다시 오면 다시 기록·알림) | 이미 본 스토리(`lastStoryPlayed`) → 다시 안 튼다 |
| 마지막 위치·최고 높이·정체 기준 높이 지움 → 새 STATE가 와야 인형·끌어올리기(잡기) 판정 | 클리어 시간(첫 CLIMB_START부터 계속) |
| 두 사람의 스위치 모두 뗌 → 장치 모두 꺼짐 (CLIMB_START 뒤 전부 다시 보냄) | 역할·방 |
| 인형·연타 지움, 끌어올리기는 `NONE\|다시 시작`(보통은 게임오버·컷신 때 이미 끝남), 정체 시간은 CLIMB_START부터 다시 | |

### 5-6. 판정 표 (지금 단계 × 받은 것)

| 받은 것 \ 단계 | 등반 중 (인형 없음) | 등반 중 (인형이 쫓는 중) | 등반 중 (연타 중) | 컷신 | 게임오버 화면 | 대기실 |
|---|---|---|---|---|---|---|
| `STATE` | 중계·기록 | 중계·기록 (인형이 새 위치로) | 중계·기록 (인형이 붙어 다님) | 버림 | 버림 | 버림 |
| `CHECKPOINT` | 기록·알림, 스토리·CLEAR | 같음 (컷신 시작·목표 정상 → `ESCAPED`) | 기록·알림, 판정은 연타 성공 뒤 | 기록·알림 (PUSHED 중엔 버림) | 버림 | 버림 |
| `SWITCH` | 장치 계산 | 장치 계산 | 장치 계산 | 장치 계산 | 무시 | 무시 |
| `MASH` | 무시 | 무시 | 셈 (사람마다 초당 14) | 무시 | 무시 | 무시 |
| `FALL_OUT` | 게임오버 | `DOLL_GONE\|RESET` + 게임오버 | 같음 | 무시 | 무시 | 무시 |
| `HELP_REQ/ACCEPT` | 판정 | 판정 | `HELP_INVALID` (붙잡히면 `NONE\|인형`) | `HELP_INVALID` | `HELP_INVALID` | `HELP_INVALID` |
| 타이머 tick | 끌어올리기 시간·벌어짐, 정체 시간 → 인형 등장 | 한 걸음 → 붙잡힘·도망 | 5초 → 실패 | 멈춤 | 3초 → RESPAWN | 멈춤 |
| `LEAVE`·끊김 | 대기실로 | 남은 사람에게 `DOLL_GONE\|RESET` 뒤 대기실로 | 같음 | 대기실로 | 대기실로 (RESPAWN 없음) | 방에서 뺌 |

### 5-7. protocol.md 6절에 없어서 서버가 정한 것 (팀장 확인용)

- 쫓기는 중에 스토리·엔딩 컷신이 시작되거나 쫓기던 사람이 정상에 닿으면 인형은 `DOLL_GONE|id|ESCAPED`로 물러간다(쿨다운 시작).
- 연타 중에는 스토리·CLEAR 판정을 연타가 성공으로 끝날 때까지 미루고, 끌어올려주기는 `HELP_INVALID`.
- 나가기·끊김 때 인형이 있으면 남은 사람에게 `DOLL_GONE|id|RESET`을 먼저 보낸다(화면의 인형·게이지 정리용).
- SWITCH는 컷신 중에도 받는다. SWITCH·MASH·FALL_OUT은 방 밖에서 오면 조용히 무시(오류 없음). 장치 id는 1~32자.
- 게임오버 화면·PUSHED 컷신 중의 CHECKPOINT, 컷신 중·정상 도착자의 FALL_OUT은 무시.
- RESPAWN 때 서버가 기억하던 위치도 지운다(새 STATE로 다시 앎).
- `THREAT`는 더 보내지 않는다(`Protocol.threat`, `GameConfig.THREAT_DURATION_MS`는 서버에서 안 씀).

## 6. 실행

```bash
./gradlew runServer                                   # 로그 창 + 포트 30000
./gradlew runServer --args="--nogui"                  # 콘솔만
./gradlew runServer --args="--port 30001 --threat-seconds 10"   # 시연용: 인형이 10초 만에 나옴
```

| 옵션 | 기본 | 설명 |
|---|---|---|
| `--port N` | 30000 | 포트 (0이면 빈 포트를 골라 로그에 찍음) |
| `--nogui` | 꺼짐 | 로그 창 없이 콘솔만. 화면이 없는 환경이면 저절로 콘솔 모드 |
| `--threat-seconds N` | 45 | 박사의 인형 정체 시간(초), 1 이상 |
| `--records 파일` | `~/mommy-records.txt` | 경쟁 모드 최고 총점 파일. `-` 이면 파일 없이 메모리에만 |
| `--race-stage-seconds N` | 300 | 경쟁 스테이지 길이(초). 시연·시험할 때 짧게 |

- 시작하면 로그에 "다른 PC 에서는 이 주소로 접속: 192.168.x.x"가 찍힌다. 같은 와이파이의 다른 PC 클라이언트는 이 주소로 접속한다.
- 콘솔 모드에서는 `status`(접속자·방 목록), `quit`(서버 끄기)를 입력할 수 있다. Ctrl+C로 꺼도 접속한 사람의 소켓을 닫고 끝낸다.
- `./gradlew installDist` 후 `build/install/mommy-client/bin/mommy-server`로 Gradle 없이 실행할 수도 있다.

## 7. 테스트

```bash
./gradlew test        # 또는 ./gradlew build
```

실제 소켓으로 포트 0 서버를 띄우고, 가짜 클라이언트(`TestClient`)가 `writeUTF`/`readUTF`로 주고받는다.
`waitFor(명령)`은 그 명령이 올 때까지(최대 3초) 기다리고, `sync()`는 서버가 모르는 명령을 보내 그 답(ERROR)이 올 때까지 받은 것을 돌려준다. 서버는 한 사람의 메시지를 순서대로 처리하므로 "아무것도 안 왔다"를 sleep 없이 확인할 수 있다.

| 테스트 | 확인하는 것 |
|---|---|
| `LobbyTest` | 로그인·닉네임 중복·길이, 끊기면 닉네임 풀림, 로그인 전 명령 거절, 잘못된 메시지에도 연결 유지, 방 만들기/입장/꽉 참/없음, 빈 방 삭제, 역할 충돌·준비 규칙, 준비 → START → PROLOGUE, 진행 중 방 입장 거절, 채팅 |
| `GameFlowTest` | 컷신 동기화(한 명 → PROGRESS만, 중복·다른 장면 무시, 둘 → 다음), STATE가 상대에게만 id 붙어 감·컷신 중엔 버림, 체크포인트 스토리(가장 높은 것 하나만), 컷신 중 늦은 체크포인트(→ 바로 SUMMIT_START), (대개편) 정상 → 큰 망치로 둘 다 깸 → 실제 타이머로 DOOR → ESCAPE_START(임시) → DOOR_OPEN → CLEAR → ENDING → GAME_OVER → ROOM_STATE → 재시작, 게임 중 나가기·끊김 |
| `SummitTest` | (대개편) 서버 타이머를 끄고: 한 명만 듦·내려놔야 상대가 주움, 위치 모름·멂(2 m) 거절·1.5 m 줍기, 먼·이상한 내려놓기 → 발밑, 든 사람만 깸·0.3초 간격, 깬 사람 다시 못 줍기, 한 명만 깨면 DOOR 없음·둘 다 깨면 2초 뒤 DOOR 한 번, 정상 단계 STATE 중계·등반 중 정상 메시지 무시, 임시 EscapePhase 로 FSTATE 중계·KEY_PICK 무시·DOOR_OPEN → CLEAR → ENDING → GAME_OVER, 정상 단계 중 나감 → 대기실·다음 판 처음부터, 탈출 중 끊김 |
| `HelpTest` | (12주차 후반) 서버 타이머를 끄고: E → OFFER, 먼 F → 나에게만 ERROR(거리 표시)·OFFER 유지, 1.2m F → HOLD, 매달린 중 STATE 중계, F 다시 → `NONE\|놓음`, E 다시 → `거둠`·`놓음`, 둘이 동시에 내밀기·helper 의 F 거절, 컷신 중 거절·위치 몰라도 내밀기·높이 거리 조건 없음·정상 도착 뒤 거절, 12초 `시간 끝`, 잡은 뒤 15초 `오래 매달림`, 2.5m 넘게 벌어짐 `놓침`, 인형이 붙잡음 `인형`(DOLL → NONE → MASH_START), 떨어짐 `게임오버`, 스토리 `컷신`, 정상 `정상`, 나감 `나감` |
| `DeviceTest` | (12주차) SWITCH → DEVICE: 둘 중 하나·둘 다·떼기, 장치마다 따로, 컷신 중 뗀 것 반영, CLIMB_START 뒤 전부 다시 보내기, RESPAWN 뒤 모두 꺼짐, 게임오버 중 무시, 빈·긴 id 거절, 방 밖·대기실 무시 |
| `DollTest` | (12주차) 서버 타이머를 끄고 `Room.tick(미래 시각)`을 직접 불러: 45초 뒤 더 낮은 사람 8m 아래에 등장, 1m 상승 리셋·작은 움직임 무시, 정상 도착자 제외, 구간별 종류·빠르기·필요 연타(SLICE·1.4m/s·44), 지형 무시 직선 이동(대각선 0.54/0.72), 0.9m 안 → MASH_START, 연타 중 붙어 다님, 14m → ESCAPED 뒤 쿨다운 20초, 스토리 시작 → ESCAPED·컷신 중 정지·재개 시 리셋, 목표 정상 → ESCAPED |
| `MashTest` | (12주차) 두 사람 합으로 성공 → MASH_RESULT\|1·DOLL_GONE\|PUSHED, 사람마다 초당 14번 제한(30번 보내면 14번만), 실패 → PUSHED → RESPAWN\|둘 다 도착한 체크포인트 → CLIMB_START·도착 기록 0·본 스토리 안 틈·위치 다시 받기, 연타 중 스토리 미룸, 연타 중 끌어올리기 거절, RESPAWN 뒤 위치 모를 때 잡기 거절, 연타 밖 MASH 무시, 연타 중 나가기 → DOLL_GONE\|RESET·LEAVE·다시 시작 |
| `FallOutTest` | (12주차) FALL_OUT → FALL_GAMEOVER\|id\|min(도착) → 3초 → RESPAWN\|cp → CLIMB_START, 본 스토리 안 틈·안 본 스토리는 틈, 게임오버 중 FALL_OUT·MASH·SWITCH·CHECKPOINT·STATE 무시, 연타 중 떨어짐 → DOLL_GONE\|RESET(결과 없음), 클리어 시간 계속(대개편: 정상·DOOR·탈출을 거쳐 CLEAR 까지), 컷신 중·정상 도착자 FALL_OUT 무시, 게임오버 중 끊김 |
| `DollRealTimerTest` | 정체 시간 1초 서버에서 실제 타이머(0.1초)로 DOLL이 두 사람에게 오고 위로 다가오는지 |
| `DollMoveTest` | `Doll.chase` 직선 이동·지나치지 않음, `MashLimiter` 1초 창(15번째 버림, 1초 지나면 다시 셈) |
| `GameRulesTest` | 판정 계산(손~망치 머리 거리, 잡기 1.3m·놓침 2.5m 경계값, OFFER 12초·HOLD 15초, 정체·쿨다운, 구간별 인형 종류·빠르기·필요 연타, 장치 id) |

시간을 기다려야 하는 판정(45초, 5초, 3초, 20초, DOOR 2초)은 `Room.tick(미래 시각)`으로 sleep 없이 확인한다.
(대개편) 항아리 깨기의 0.3초 간격만은 서버가 실제 시각으로 보므로 `SummitSteps.smash` 가 사이에 0.33초씩 잔다(한 번 깨는 데 약 1.3초).

## 8. 발표 때 설명할 핵심 포인트

1. **접속 스레드 + 사람마다 스레드.** `AcceptServer`는 `accept()` 후 `UserService` 스레드만 만들고 바로 돌아간다. 10주차에 접속 스레드에서 로그인을 기다리다 다른 사람이 4.6초 못 들어온 문제를 이 구조로 고쳤다.
2. **컷신 동기화는 "둘 다 SCENE_DONE".** 서버가 장면마다 누가 다 봤는지 세고 `SCENE_PROGRESS`로 알려 주며, 둘 다 봐야 다음 장면이나 등반으로 넘어간다. 늦게 온 것·중복은 무시한다. 전체 흐름은 `Room`의 상태 기계(WAITING → CUTSCENE → CLIMBING) 하나로 설명된다.
3. **STATE 중계는 상대에게만, 번호는 서버가.** 클라이언트는 자기 번호 없이 보내고 서버가 `STATE|보낸사람id|…`로 붙여 상대에게만 보낸다. 위장을 막고 보낸 사람에게 되돌려 보내는 낭비(수업 `WriteAll`)를 없앴다. 초당 60개라 로그는 5초마다 요약.
4. **판정은 서버가 한다.** 끌어올려주기는 잡을 때(F) 서버가 가진 최신 위치로 "아래 사람 손이 위 사람 망치 머리에 닿았나"를 보고, 매달린 동안에도 STATE 마다 벌어졌는지 본다. 결과는 `HELP_STATE` 하나로 두 사람에게 같은 순서로 알린다. 박사의 인형도 서버 타이머가 두 사람의 최고 높이를 보고 내보내고, **위치도 서버가 움직여서**(0.1초마다 DOLL) 두 화면의 인형이 같은 곳에 있다.
5. **동시성.** 방마다 `synchronized`, 사람마다 송신 `synchronized`, 락 순서는 서버 → 방 → 송신 하나뿐이라 데드락이 없다. 방 락 안에서 보내서 두 사람이 받는 메시지 순서가 같다(예: `MASH_RESULT|0` → `DOLL_GONE|RESET` → `SCENE_PLAY|PUSHED`가 끼어들기 없이).
6. **(12주차) 협동은 서버가 합친다.** 장치는 "둘 중 하나라도 누르면 켜짐", 연타는 "두 사람 합". 사람별 기록(`pressing`, `MashLimiter`)을 서버가 가지고 합친 결과만 보낸다. 연타는 매크로를 막으려고 사람마다 초당 14번까지만 센다.
7. **(12주차) 되돌아가기는 한 곳에서.** 연타 실패와 떨어짐은 둘 다 "두 사람이 모두 도착한 가장 높은 체크포인트"로 가고, 모두 `respawn(cp)` 하나로 처리한다. 도착 기록·위치·장치·인형을 지우고, 본 스토리와 클리어 시간은 남긴다.

## 9. 알려진 한계

- 송신은 블로킹 `writeUTF`라서, 받지 않고 멈춘 클라이언트가 있으면 그 사람에게 보내는 스레드가(방 락을 쥔 채) 기다릴 수 있다. 2인 게임·같은 와이파이 시연에서는 문제가 되지 않을 정도라 송신 큐는 두지 않았다.
- 케이블이 뽑히는 식으로 FIN 없이 끊기면 `readUTF`가 바로 끝나지 않는다(TCP keep-alive만 켜 둠). 프로토콜에 PING이 없어서 따로 시간 제한을 두지 않았다.
- 끌어올려주기 잡기·놓침 판정은 두 사람이 보낸 마지막 STATE 기준이라, 통신이 늦으면 화면과 조금 어긋날 수 있다(그래서 잡기에 0.5m 여유, 놓침은 2.5m로 넉넉히).
- (12주차) 스토리 컷신이 시작되는 순간 떨어져서 FALL_OUT이 컷신 중에 도착하면 무시된다. 클라이언트는 FALL_OUT을 한 번만 보내므로 그 사람은 컷신 뒤 그냥 떨어진 채로 이어 간다(게임오버는 되지 않음).
- (12주차) 연타 5초와 초당 14번 제한은 서버가 **받은 시각** 기준이다. 네트워크가 많이 늦으면 마지막 몇 번이 시간 밖으로 밀릴 수 있다.
- (12주차) 인형은 지형을 모르고 벽을 뚫고 온다(의도한 것: 서버가 맵을 몰라도 되게).
- (대개편) "세게 내려쳤는지"는 클라이언트가 판정한다. 조작한 클라이언트는 POT_HIT 를 마음대로 보낼 수 있지만, 서버가 든 사람·0.3초 간격·5번을 지켜서 깨는 데 최소 1.2초는 걸린다.

## 10. 경쟁 모드 (RACE, 1.5.0)

- `RaceRoom`: 경쟁 방 하나. 최대 2~8명, 진행 중에도 입장. 사람마다 `Racer`(자리 번호·모습·마지막 STATE·이번 판 스테이지 점수 목록)를 둔다.
  자리 번호는 비어 있는 가장 작은 번호(나간 사람 자리를 다시 씀). 방 번호는 스토리 방과 같은 `nextRoomId`를 나눠 쓴다. 방장 = 맨 먼저 들어온 사람(나가면 다음 사람).
- 진행: WAIT → (방장 RACE_GO) COUNTDOWN → PLAY → BREAK → … → RESULT → WAIT. 0.1초 타이머(`tick`)가 단계 끝 시각을 보고 넘긴다. 스테이지 수 = 제한 시간 ÷ 5, 맵 순서는 판마다 섞음.
  스테이지가 끝나면 각자 마지막 STATE 높이로 점수(`RaceMap.points`), 판이 끝나면 총점을 기록에 넣는다. 로비 목록의 "게임 중"은 WAIT 가 아닐 때.
- `RaceRecords`: 제한 시간마다 닉네임별 최고 총점 하나씩, 높은 순 10개. 순위에 들면 파일에 다시 쓴다(`분|닉네임|총점` 줄). 서버를 다시 켜면 읽어 들인다(예전 판의 `맵|닉네임|ms` 줄은 건너뜀).
- `GameServer`: 스토리 방(`rooms`)과 경쟁 방(`races`)을 따로 들고, 로비 목록은 둘을 번호 순으로 합쳐 보낸다. 경쟁 방에 있는 사람에게는 로비 목록을 보내지 않는다. `--race-stage-seconds N` 이면 새 경쟁 방의 스테이지를 N초로(시연용).
- `UserService`: LOGIN 의 판번호(프로토콜 버전)를 기억해, 1 인 예전 판이 경쟁 방에 들어오려 하면 "새 판으로 업데이트" 오류를 보낸다. STATE·CHAT·LEAVE·RACE_GO 는 경쟁 방에 있으면 그쪽으로 보낸다.
- 망치로 밀기·장애물은 서버가 관여하지 않는다(각자 받은 STATE 와 스테이지 시간으로 판단). 메시지 형식은 `docs/protocol.md` 9장.
- 테스트: `RaceTest`(로비 표시, 중간 입장·서로 보기, 꽉 참·비밀번호·예전 판 거절, 방장만 시작, 한 판 전체 — 지금 높이 점수·쉬는 시간 입장·새 맵 0점·우승·기록·대기실, 방장 넘기기, 서버 재시작 뒤 기록 유지, 스토리 방과 같이 돌기, 시간·점수 글자).
