# MOMMY 통신 프로토콜

담당: 팀장. 코드는 `mommy.common.Protocol`, `mommy.common.Message`.
서버와 클라이언트 모두 이 클래스의 메서드로 메시지를 만들고 읽어서 형식이 어긋나지 않게 했다.

## 1. 기본 규칙

| 항목 | 내용 |
|---|---|
| 연결 | TCP 소켓 하나 (`ServerSocket` / `Socket`), 기본 포트 30000 |
| 메시지 | 한 줄 텍스트 `명령\|값1\|값2\|...` |
| 전송 | `DataOutputStream.writeUTF()` / `DataInputStream.readUTF()` |
| 숫자 | 정수는 그대로, 실수는 소수 셋째 자리 (`Locale.ROOT`라 소수점은 항상 `.`) |
| 참·거짓 | `1` / `0` |
| 좌표 | 미터(m), 맵 왼쪽 아래가 원점, y는 위쪽이 + |
| 각도 | 라디안, 0 = 오른쪽(+x), 반시계 방향이 + |

정한 이유
- **writeUTF / readUTF**: 10주차 실험(`BoundaryTest`)에서 TCP는 메시지 경계를 지켜 주지 않는다는 걸 확인했다. `write()`로 5개를 보내면 한 덩어리로 붙거나 19바이트·76바이트로 쪼개져 왔다. `writeUTF`는 앞에 길이 2바이트를 붙여서 한 메시지씩 정확히 읽힌다. 수업 채팅 예제도 같은 방식이다.
- **구분자 `|`**: 10주차 초안은 공백으로 나눴는데, 채팅 내용과 방 이름에 공백이 들어가서 `|`로 바꿨다. 사용자가 입력한 글의 `|`와 줄바꿈은 보내기 전에 `/`와 공백으로 바꾼다(`Protocol.clean`).
- **보낸 사람 번호는 서버가 붙인다**: 클라이언트는 `STATE|x|y|...`처럼 자기 번호 없이 보내고, 서버가 상대에게 보낼 때 `STATE|playerId|x|y|...`로 앞에 붙인다. 클라이언트가 남의 번호로 위장할 수 없다.
- **STATE는 보낸 사람을 빼고 전달**: 10주차 실습에서 수업 코드의 `WriteAll()`이 보낸 사람에게도 다시 보내는 걸 봤다. 위치는 돌려받을 필요가 없으니 상대에게만 보낸다.

## 2. 메시지 표

C→S: 클라이언트가 서버로, S→C: 서버가 클라이언트로.

### 로비

| 명령 | 방향 | 형식 | 예 | 서버/클라이언트 처리 |
|---|---|---|---|---|
| LOGIN | C→S | `LOGIN\|닉네임` | `LOGIN\|허윤` | 서버: 닉네임 확인(1~12자, 중복 불가) 후 번호 배정 |
| LOGIN_OK | S→C | `LOGIN_OK\|playerId\|닉네임` | `LOGIN_OK\|1\|허윤` | 내 번호 저장, 로비 화면. 서버는 곧 ROOM_LIST 를 보냄 |
| LOGIN_FAIL | S→C | `LOGIN_FAIL\|이유` | `LOGIN_FAIL\|이미 쓰는 닉네임` | 접속 화면으로 |
| ROOM_LIST | C→S | `ROOM_LIST` | `ROOM_LIST` | 서버: 방 목록 보내기 |
| ROOM_LIST | S→C | `ROOM_LIST\|방개수\|{방번호\|방이름\|인원\|진행중}…` | `ROOM_LIST\|2\|1\|허윤의 방\|1\|0\|2\|테스트\|2\|1` | 로비 목록 갱신. 서버는 방이 바뀔 때마다 로비에 있는 사람 모두에게 보냄 |
| ROOM_CREATE | C→S | `ROOM_CREATE\|방이름` | `ROOM_CREATE\|허윤의 방` | 서버: 방 만들고 만든 사람 입장 → ROOM_STATE |
| ROOM_JOIN | C→S | `ROOM_JOIN\|방번호` | `ROOM_JOIN\|1` | 서버: 인원·진행 여부 확인 → ROOM_STATE 또는 ERROR |
| ROOM_STATE | S→C | `ROOM_STATE\|방번호\|방이름\|인원\|{playerId\|닉네임\|역할\|준비}…` | `ROOM_STATE\|1\|허윤의 방\|2\|1\|허윤\|MOM\|1\|2\|이성수\|NONE\|0` | 대기실 갱신. 상대가 고른 역할 버튼 비활성화 |
| ROLE | C→S | `ROLE\|MOM` / `ROLE\|DAD` | `ROLE\|DAD` | 서버: 상대가 이미 골랐으면 ERROR ROLE_TAKEN, 아니면 ROOM_STATE. 준비 상태면 준비가 풀림 |
| READY | C→S | `READY\|1` / `READY\|0` | `READY\|1` | 서버: 역할이 없으면 ERROR ROLE_REQUIRED. 두 명 모두 준비 → START |
| START | S→C | `START\|방번호` | `START\|1` | 클라이언트: 게임 준비(물리 월드 생성). 곧 SCENE_PLAY 가 옴 |
| LEAVE | C→S | `LEAVE` | `LEAVE` | 서버: 방에서 뺌. 게임 중이었으면 게임 끝 |
| LEAVE | S→C | `LEAVE\|playerId\|닉네임` | `LEAVE\|2\|이성수` | 상대가 나갔거나 끊김. 게임 중이면 대기실로. 뒤이어 ROOM_STATE |

### 진행 (P1)

| 명령 | 방향 | 형식 | 예 | 처리 |
|---|---|---|---|---|
| SCENE_PLAY | S→C | `SCENE_PLAY\|장면` | `SCENE_PLAY\|PROLOGUE` | 두 화면에서 같은 컷신 재생 |
| SCENE_DONE | C→S | `SCENE_DONE\|장면` | `SCENE_DONE\|PROLOGUE` | 서버: 둘 다 오면 다음 단계. 건너뛰기도 이걸 보냄 |
| SCENE_PROGRESS | S→C | `SCENE_PROGRESS\|장면\|다본인원\|전체` | `SCENE_PROGRESS\|PROLOGUE\|1\|2` | "상대가 아직 보는 중 (1/2)" |
| CLIMB_START | S→C | `CLIMB_START` | `CLIMB_START` | 등반 화면으로, 게임 루프 시작/재개, STATE 송신 시작 |
| STATE | C→S | `STATE\|x\|y\|몸통각\|망치각\|망치길이\|vx\|vy` | `STATE\|3.200\|10.500\|0.000\|1.571\|1.800\|0.000\|-0.300` | 초당 30번. 서버: 상대에게 중계, 최고 높이 기록 |
| STATE | S→C | `STATE\|playerId\|x\|y\|몸통각\|망치각\|망치길이\|vx\|vy` | `STATE\|1\|3.200\|10.500\|…` | 상대 보간 버퍼에 넣음 (리스너로 알리지 않음) |
| CHECKPOINT | C→S | `CHECKPOINT\|번호` | `CHECKPOINT\|2` | 처음 도착할 때 한 번. 번호 4(`SUMMIT_INDEX`) = 정상 |
| CHECKPOINT | S→C | `CHECKPOINT\|playerId\|번호` | `CHECKPOINT\|1\|2` | "엄마가 체크포인트 2 도착" 알림 (두 사람 모두에게) |
| CLEAR | S→C | `CLEAR\|걸린시간ms` | `CLEAR\|312000` | 둘 다 정상 도착. 등반 정지. 곧 SCENE_PLAY ENDING |
| GAME_OVER | S→C | `GAME_OVER` | `GAME_OVER` | 에필로그까지 끝. 대기실로. 뒤이어 ROOM_STATE (준비 풀림) |

### 협동·공포·채팅 (P2)

| 명령 | 방향 | 형식 | 예 | 처리 |
|---|---|---|---|---|
| HELP_REQ | C→S | `HELP_REQ` | `HELP_REQ` | 위에 있는 사람이 E 키. 서버: 위치 확인 후 아래 사람에게 전달, 안 되면 ERROR HELP_INVALID |
| HELP_REQ | S→C | `HELP_REQ\|playerId\|닉네임` | `HELP_REQ\|1\|허윤` | 아래 사람 화면에 [수락] 표시 |
| HELP_ACCEPT | C→S | `HELP_ACCEPT` | `HELP_ACCEPT` | 서버: 10초 안인지, 거리·높이 조건을 최신 위치로 다시 판정 |
| HELP_RESULT | S→C | `HELP_RESULT\|대상playerId\|성공\|x\|y\|이유` | `HELP_RESULT\|2\|1\|4.100\|31.300\|` / 실패 `HELP_RESULT\|2\|0\|0.000\|0.000\|너무 멀어요` | 성공이면 대상 클라이언트가 (x, y)로 순간이동. 성공해도 손 내민 사람에게 HELP_REQ 응답은 따로 없다 |
| THREAT | S→C | `THREAT\|종류\|x\|y\|지속ms` | `THREAT\|DOLL\|3.000\|12.000\|4000` | 둘 다 오래 못 올라가면 두 화면에 동시에 인형 등장 |
| CHAT | C→S | `CHAT\|내용` | `CHAT\|여기!` | 빠른 신호("여기!", "기다려!")도 채팅으로 보냄 |
| CHAT | S→C | `CHAT\|playerId\|닉네임\|내용` | `CHAT\|2\|이성수\|기다려!` | 방 안 두 사람 모두에게 (보낸 사람 포함) |

### 오류

| 명령 | 방향 | 형식 | 예 |
|---|---|---|---|
| ERROR | S→C | `ERROR\|코드\|설명` | `ERROR\|ROLE_TAKEN\|상대가 이미 고른 역할입니다` |

코드: `BAD_REQUEST`, `NOT_LOGGED_IN`, `ROOM_NOT_FOUND`, `ROOM_FULL`, `ROOM_PLAYING`, `NOT_IN_ROOM`, `ROLE_TAKEN`, `ROLE_REQUIRED`, `HELP_INVALID`, `HELP_EXPIRED`

## 3. 장면(SceneId)과 진행 순서

```
로비 ─ 두 명 READY ─▶ START
  ▶ SCENE_PLAY PROLOGUE  (프롤로그: 실종)        ─ 둘 다 SCENE_DONE ─▶
  ▶ SCENE_PLAY PIZZERIA  (피자가게: 만남)        ─ 둘 다 SCENE_DONE ─▶
  ▶ SCENE_PLAY FALL      (추락)                  ─ 둘 다 SCENE_DONE ─▶
  ▶ CLIMB_START  (등반: STATE 중계, CHECKPOINT 기록, 인형 위협 타이머)
       ├ 둘 다 체크포인트 k(1~3) 도착 ▶ SCENE_PLAY STORY_k ─ 둘 다 DONE ─▶ CLIMB_START (재개)
       └ 둘 다 정상(CHECKPOINT 4) 도착
  ▶ CLEAR
  ▶ SCENE_PLAY ENDING    (엔딩: 아침)            ─ 둘 다 SCENE_DONE ─▶
  ▶ SCENE_PLAY EPILOGUE  (에필로그: 다시 밤)      ─ 둘 다 SCENE_DONE ─▶
  ▶ GAME_OVER ▶ ROOM_STATE (대기실, 준비 풀림)
```

- 체크포인트 스토리는 둘 다 도착한 체크포인트 중 아직 안 본 가장 높은 것 하나만 재생한다(그 아래 것은 본 것으로 친다).
- 컷신 중에는 인형 위협 타이머를 멈춘다.

## 4. 판정 기준 (P2, 서버) — 숫자는 `GameConfig`

| 판정 | 조건 |
|---|---|
| 끌어올려주기 | 도와주는 사람 y − 도움받는 사람 y ≥ 1.0m, 두 사람 거리 ≤ 8.0m, 둘 다 정상 전, 손 내민 뒤 10초 안에 수락. 성공하면 도와준 사람 위치에서 1.3m 위로 이동 |
| 인형 위협 | 등반 중 45초 동안 두 사람 모두 최고 높이를 1.0m 이상 못 올리면 THREAT. 위치는 더 낮은 사람 위치에서 x+1.5m, y+1.0m. 한 번 나오면 20초 쉼. 정상에 도착한 사람은 계산에서 뺌 |

전용 오류 코드가 없는 경우: 게임 중 ROLE·READY → `ROOM_PLAYING`, 방 안에서 ROOM_CREATE·ROOM_JOIN → `BAD_REQUEST`, 방 밖의 LEAVE·STATE → 조용히 무시.
체크포인트 스토리 컷신 중에 도착한 CHECKPOINT 도 기록하고 CLIMB_START 직후 다시 판정하므로, CLIMB_START 바로 뒤에 CLEAR 가 올 수 있다.

## 5. 한 판 예시 (서버 로그 모양)

```
C1→S  LOGIN|허윤                    S→C1  LOGIN_OK|1|허윤
C1→S  ROOM_CREATE|허윤의 방          S→C1  ROOM_STATE|1|허윤의 방|1|1|허윤|NONE|0
C2→S  LOGIN|이성수                   S→C2  LOGIN_OK|2|이성수
C2→S  ROOM_JOIN|1                   S→C*  ROOM_STATE|1|허윤의 방|2|1|허윤|NONE|0|2|이성수|NONE|0
C1→S  ROLE|MOM                      S→C*  ROOM_STATE|…|1|허윤|MOM|0|2|이성수|NONE|0
C2→S  ROLE|DAD   C1→S READY|1   C2→S READY|1
S→C*  START|1
S→C*  SCENE_PLAY|PROLOGUE
C1→S  SCENE_DONE|PROLOGUE           S→C*  SCENE_PROGRESS|PROLOGUE|1|2
C2→S  SCENE_DONE|PROLOGUE           S→C*  SCENE_PROGRESS|PROLOGUE|2|2
                                    S→C*  SCENE_PLAY|PIZZERIA
…
S→C*  CLIMB_START
C1→S  STATE|2.000|1.000|…           S→C2  STATE|1|2.000|1.000|…   (초당 30번씩 양쪽)
C1→S  CHECKPOINT|1                  S→C*  CHECKPOINT|1|1
…
C2→S  CHECKPOINT|4                  S→C*  CHECKPOINT|2|4
S→C*  CLEAR|312000
S→C*  SCENE_PLAY|ENDING  …  SCENE_PLAY|EPILOGUE  …  GAME_OVER
```
