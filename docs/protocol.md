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
| LOGIN | C→S | `LOGIN\|닉네임\|판번호` | `LOGIN\|허윤\|2` | 서버: 닉네임 확인(1~12자, 중복 불가) 후 번호 배정. 판번호(프로토콜 버전)는 1.5.0부터 `2`, 없으면 1로 본다. 1 인 판은 경쟁 방에 못 들어간다(9장) |
| LOGIN_OK | S→C | `LOGIN_OK\|playerId\|닉네임` | `LOGIN_OK\|1\|허윤` | 내 번호 저장, 로비 화면. 서버는 곧 ROOM_LIST 를 보냄 |
| LOGIN_FAIL | S→C | `LOGIN_FAIL\|이유` | `LOGIN_FAIL\|이미 쓰는 닉네임` | 접속 화면으로 |
| ROOM_LIST | C→S | `ROOM_LIST` | `ROOM_LIST` | 서버: 방 목록 보내기 |
| ROOM_LIST | S→C | `ROOM_LIST\|방개수\|{방번호\|방이름\|인원\|진행중\|비밀번호있음}…` | `ROOM_LIST\|2\|1\|허윤의 방\|1\|0\|1\|2\|테스트\|2\|1\|0` | 로비 목록 갱신. 1.5.0부터 방 목록 뒤에 방마다 `{종류\|제한시간(분)\|최대인원}`(`STORY\|0\|2`, `RACE\|10\|8`)이 더 붙는다. 예전 판은 앞쪽만 읽으므로 그대로 동작. 서버는 방이 바뀔 때마다(비밀번호를 걸거나 풀 때 포함) 로비에 있는 사람 모두에게 보냄. 비밀번호 글자는 보내지 않고 걸렸는지(1/0)만 보냄 → 자물쇠 표시 |
| ROOM_CREATE | C→S | `ROOM_CREATE\|방이름\|비밀번호` | `ROOM_CREATE\|허윤의 방\|1234` | 서버: 방 만들고 만든 사람 입장 → ROOM_STATE. 비밀번호가 비면(`ROOM_CREATE\|허윤의 방\|`) 누구나 들어올 수 있는 방. 최대 12자. 경쟁 방은 `ROOM_CREATE\|방이름\|비밀번호\|RACE\|제한시간(분)\|최대인원`(9장) |
| ROOM_JOIN | C→S | `ROOM_JOIN\|방번호\|비밀번호` | `ROOM_JOIN\|1\|1234` | 서버: 없음 → 진행 중 → 꽉 참 → 비밀번호 순서로 확인 → ROOM_STATE 또는 ERROR. 비밀번호 없는 방이면 비워 둠 |
| ROOM_STATE | S→C | `ROOM_STATE\|방번호\|방이름\|비밀번호\|인원\|{playerId\|닉네임\|역할\|준비}…\|시작지점` | `ROOM_STATE\|1\|허윤의 방\|1234\|2\|1\|허윤\|MOM\|1\|2\|이성수\|NONE\|0\|BEGIN` | 대기실 갱신. 상대가 고른 역할 버튼 비활성화. 플레이어는 들어온 순서이고 맨 앞이 방장. 방 안 사람에게만 가므로 비밀번호를 그대로 보냄(빈 값 = 없음). 맨 끝 시작지점이 없으면 BEGIN 으로 봄 |
| ROOM_PASSWORD | C→S | `ROOM_PASSWORD\|비밀번호` | `ROOM_PASSWORD\|5678` / `ROOM_PASSWORD\|` | 서버: 대기실에서 방장만. 걸기·바꾸기, 빈 값이면 풀기 → 방에 ROOM_STATE, 걸림/풀림이 바뀌면 로비에 ROOM_LIST. 방장이 아니면 ERROR NOT_ROOM_OWNER, 게임 중이면 ERROR ROOM_PLAYING |
| ROOM_START_AT | C→S | `ROOM_START_AT\|시작지점` | `ROOM_START_AT\|ESCAPE` | 서버: 대기실에서 방장만. `BEGIN`(처음부터) / `LAST_CLIMB`(마지막 등반 구간부터) / `ESCAPE`(3D 탈출부터) → 방에 ROOM_STATE. 방장이 아니면 ERROR NOT_ROOM_OWNER, 게임 중이면 ERROR ROOM_PLAYING, 모르는 값이면 ERROR BAD_REQUEST. 끝나고 대기실로 돌아와도 값은 남음 |
| ROLE | C→S | `ROLE\|MOM` / `ROLE\|DAD` | `ROLE\|DAD` | 서버: 상대가 이미 골랐으면 ERROR ROLE_TAKEN, 아니면 ROOM_STATE. 준비 상태면 준비가 풀림 |
| READY | C→S | `READY\|1` / `READY\|0` | `READY\|1` | 서버: 역할이 없으면 ERROR ROLE_REQUIRED. 두 명 모두 준비 → START |
| START | S→C | `START\|방번호` | `START\|1` | 클라이언트: 게임 준비(물리 월드 생성). 다음은 시작 지점에 따라: BEGIN → SCENE_PLAY\|PROLOGUE, LAST_CLIMB → RESPAWN\|3 → CLIMB_START (컷신·스토리 없이), ESCAPE → ESCAPE_START (바로 3D 탈출) |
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
| CLEAR | S→C | `CLEAR\|걸린시간ms` | `CLEAR\|612000` | (대개편) **3D 탈출을 마친 때** 한 번. 첫 CLIMB_START 부터 탈출까지 걸린 시간(정상 단계·DOOR 컷신 포함). 곧 SCENE_PLAY ENDING. 7장 참고 |
| GAME_OVER | S→C | `GAME_OVER` | `GAME_OVER` | 엔딩까지 끝(대개편: 에필로그 없음). 대기실로. 뒤이어 ROOM_STATE (준비 풀림) |

### 협동·공포·채팅 (P2)

| 명령 | 방향 | 형식 | 예 | 처리 |
|---|---|---|---|---|
| HELP_REQ | C→S | `HELP_REQ` | `HELP_REQ` | E 키 = "잡아 줄게!". 보낸 사람이 도와주는 사람(helper). 아무것도 없으면 망치 내밀기 시작(OFFER), 내가 내민 중이면 거둠, 내가 잡아 주는 중이면 놓음. 안 되면 ERROR HELP_INVALID |
| HELP_ACCEPT | C→S | `HELP_ACCEPT` | `HELP_ACCEPT` | F 키 = "잡을게!". 받은 OFFER 가 있으면 내 손과 상대 망치 머리 거리로 잡기 판정(HOLD), 매달린 중이면 놓음. 멀거나 받은 망치가 없으면 ERROR HELP_INVALID (OFFER 는 그대로) |
| HELP_STATE | S→C | `HELP_STATE\|도와주는id\|도움받는id\|상태\|이유` | `HELP_STATE\|1\|2\|OFFER\|` / `HELP_STATE\|1\|2\|HOLD\|` / `HELP_STATE\|1\|2\|NONE\|놓침` | (12주차 후반) 둘에게 같은 것을 보낸다. OFFER: helper 망치가 평소의 1.35배까지 길어짐. HOLD: 도움받는 사람 몸이 helper 망치 머리에 매달려 따라감(위치는 매달린 사람 클라이언트가 계산해 STATE 로). NONE: 끝, 이유는 아래 4장 |
| ~~HELP_REQ~~ | ~~S→C~~ | `HELP_REQ\|playerId\|닉네임` | | 12주차 후반부터 보내지 않음 (HELP_STATE OFFER 로 바뀜) |
| ~~HELP_RESULT~~ | ~~S→C~~ | `HELP_RESULT\|대상playerId\|성공\|x\|y\|이유` | | 12주차 후반부터 보내지 않음 (순간이동 없음) |
| THREAT | S→C | `THREAT\|종류\|x\|y\|지속ms` | `THREAT\|DOLL\|3.000\|12.000\|4000` | 둘 다 오래 못 올라가면 두 화면에 동시에 인형 등장 |
| CHAT | C→S | `CHAT\|내용` | `CHAT\|여기!` | 빠른 신호("여기!", "기다려!")도 채팅으로 보냄 |
| CHAT | S→C | `CHAT\|playerId\|닉네임\|내용` | `CHAT\|2\|이성수\|기다려!` | 방 안 두 사람 모두에게 (보낸 사람 포함) |

### 오류

| 명령 | 방향 | 형식 | 예 |
|---|---|---|---|
| ERROR | S→C | `ERROR\|코드\|설명` | `ERROR\|ROLE_TAKEN\|상대가 이미 고른 역할입니다` |

코드: `BAD_REQUEST`, `NOT_LOGGED_IN`, `ROOM_NOT_FOUND`, `ROOM_FULL`, `ROOM_PLAYING`, `NOT_IN_ROOM`, `ROLE_TAKEN`, `ROLE_REQUIRED`, `WRONG_PASSWORD`(비밀번호가 틀림), `NOT_ROOM_OWNER`(방장만 비밀번호를 바꿀 수 있음), `HELP_INVALID`, `HELP_EXPIRED`(12주차 후반부터 안 씀: 시간이 지나면 `HELP_STATE|…|NONE|시간 끝`)

## 3. 장면(SceneId)과 진행 순서

```
로비 ─ 두 명 READY ─▶ START
  ▶ SCENE_PLAY PROLOGUE  (프롤로그: 실종)        ─ 둘 다 SCENE_DONE ─▶
  ▶ SCENE_PLAY PIZZERIA  (피자가게: 만남)        ─ 둘 다 SCENE_DONE ─▶
  ▶ SCENE_PLAY FALL      (추락)                  ─ 둘 다 SCENE_DONE ─▶
  ▶ CLIMB_START  (등반: STATE 중계, CHECKPOINT 기록, 인형 위협 타이머)
       ├ 둘 다 체크포인트 k(1~3) 도착 ▶ SCENE_PLAY STORY_k ─ 둘 다 DONE ─▶ CLIMB_START (재개)
       └ 둘 다 정상(CHECKPOINT 4) 도착
  ▶ SUMMIT_START (정상 단계: 큰 망치 하나로 차례로 자기 항아리 깨기, STATE 계속 중계)   ← 대개편, 7장
       └ 둘 다 깸 ─(2초)─▶
  ▶ SCENE_PLAY DOOR      (닫힌 문)               ─ 둘 다 SCENE_DONE ─▶
  ▶ ESCAPE_START (3D 1인칭 탈출, 3D 팀)  ─ 둘 다 출구로 나감 ─▶
  ▶ CLEAR (걸린 시간)
  ▶ SCENE_PLAY ENDING    (엔딩: 남겨진 사람들)    ─ 둘 다 SCENE_DONE ─▶
  ▶ GAME_OVER ▶ ROOM_STATE (대기실, 준비 풀림)
```
대개편에서 `EPILOGUE` 는 없어졌다(아이 인형을 데리고 가는 이야기가 빠짐).

- 체크포인트 스토리는 둘 다 도착한 체크포인트 중 아직 안 본 가장 높은 것 하나만 재생한다(그 아래 것은 본 것으로 친다).
- 컷신 중에는 인형 위협 타이머를 멈춘다.

## 4. 판정 기준 (P2, 서버) — 숫자는 `GameConfig`

| 판정 | 조건 |
|---|---|
| 끌어올려주기 (12주차 후반) | **내밀기(E)**: 등반 중, 연타 중 아님, 상대가 정상 전(정상에 먼저 간 사람도 내밀 수 있음), 상대 있음. 높이·거리 조건 없음. 한 번에 한 사람만(상대가 내밀거나 잡아 주는 중이면 `HELP_INVALID`). **잡기(F)**: 도움받는 사람 손 = (x, y + `HAMMER_PIVOT_DY` 0.5m) 과 helper 망치 머리(최신 STATE 의 `hammerHeadX/Y`) 거리 ≤ `HELP_GRAB_RADIUS` 0.8m + `HELP_GRAB_TOLERANCE` 0.5m. **저절로 끝(NONE 이유)**: OFFER 12초 지남 `시간 끝`, HOLD 15초 지남 `오래 매달림`, HOLD 중 손~망치 머리 > 2.5m `놓침`(STATE 받을 때·0.1초 타이머), 인형에게 붙잡힘 `인형`, 떨어짐 `게임오버`, RESPAWN `다시 시작`, 컷신 시작 `컷신`, 매달린 사람이 정상 도착 `정상`, 상대 나감 `나감`. 직접 끝: helper E `거둠`(잡기 전)·`놓음`(잡힌 뒤), 도움받는 사람 F `놓음` |
| 인형 위협 | 등반 중 45초 동안 두 사람 모두 최고 높이를 1.0m 이상 못 올리면 THREAT. 위치는 더 낮은 사람 위치에서 x+1.5m, y+1.0m. 한 번 나오면 20초 쉼. 정상에 도착한 사람은 계산에서 뺌 |

전용 오류 코드가 없는 경우: 게임 중 ROLE·READY → `ROOM_PLAYING`, 방 안에서 ROOM_CREATE·ROOM_JOIN → `BAD_REQUEST`, 방 밖의 LEAVE·STATE → 조용히 무시.
체크포인트 스토리 컷신 중에 도착한 CHECKPOINT 도 기록하고 CLIMB_START 직후 다시 판정하므로, CLIMB_START 바로 뒤에 SUMMIT_START 가 올 수 있다.

## 5. 한 판 예시 (서버 로그 모양)

```
C1→S  LOGIN|허윤                    S→C1  LOGIN_OK|1|허윤
C1→S  ROOM_CREATE|허윤의 방|         S→C1  ROOM_STATE|1|허윤의 방||1|1|허윤|NONE|0
C2→S  LOGIN|이성수                   S→C2  LOGIN_OK|2|이성수
C2→S  ROOM_JOIN|1|                  S→C*  ROOM_STATE|1|허윤의 방||2|1|허윤|NONE|0|2|이성수|NONE|0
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
S→C*  SUMMIT_START|22.000|92.000
C1→S  HAMMER_PICK                   S→C*  HAMMER_STATE|1|22.000|92.000
C1→S  POT_HIT  (×5, 0.3초 넘게 간격) S→C*  POT_STATE|1|1|0 … POT_STATE|1|5|1
C1→S  HAMMER_DROP|22.500|92.000     S→C*  HAMMER_STATE|0|22.500|92.000
C2→S  HAMMER_PICK  …  POT_HIT ×5    S→C*  HAMMER_STATE|2|…  …  POT_STATE|2|5|1
(2초 뒤) S→C*  SCENE_PLAY|DOOR  …  S→C*  ESCAPE_START|…   (3D 탈출, 3D 팀 메시지)
S→C*  CLEAR|612000
S→C*  SCENE_PLAY|ENDING  …  GAME_OVER
```

## 6. 12주차 추가: 협동 장치·박사의 인형·게임오버

사용자 결정(2026-11-26): 원작처럼 "뚝 떨어지는" 긴장, 박사가 만든 인형의 추격, 실제 협동 장치를 넣는다. 2인 전용.

| 명령 | 방향 | 형식 | 예 | 처리 |
|---|---|---|---|---|
| SWITCH | C→S | `SWITCH\|장치id\|1/0` | `SWITCH\|gate2\|1` | 내 망치(버튼)·몸(발판)이 그 장치를 누르기 시작/그만. 서버가 사람별로 기억 |
| DEVICE | S→C | `DEVICE\|장치id\|1/0` | `DEVICE\|gate2\|1` | 두 사람 중 하나라도 누르고 있으면 1. 바뀔 때마다 둘에게. 등반 시작·재시작 때 전부 다시 보냄 |
| DOLL | S→C | `DOLL\|인형id\|종류\|x\|y\|쫓는playerId\|상태` | `DOLL\|3\|RABBIT\|12.500\|20.100\|2\|WINDUP` | 인형 나타남·위치 (초당 10번). 종류는 나올 때마다 RABBIT/PORCELAIN/SLICE/ROLYPOLY 중 무작위(바로 앞과 같은 것은 피함). 상태 = CHASE 쫓는 중 / WINDUP 멈춰 떪(곧 덤벼듦) / LUNGE 덤벼드는 중 (덧붙임 값, 없으면 CHASE) |
| DOLL_GONE | S→C | `DOLL_GONE\|인형id\|이유[\|DODGED]` | `DOLL_GONE\|3\|ESCAPED\|DODGED` | PUSHED 밀어냄, ESCAPED 도망침(14 m 넘게 멀어짐), RESET 다시 시작. 덤벼든 인형을 몸으로 피하면 `ESCAPED\|DODGED`(예전 클라이언트는 ESCAPED 로 봄) |
| MASH_START | S→C | `MASH_START\|인형id\|잡힌playerId\|필요\|제한ms` | `MASH_START\|3\|2\|60\|5000` | 인형이 닿음 → 두 화면에 점프스케어(`CATCH_SCARE_MS` 1.6초, 이 동안 MASH 는 세지 않음) → 게이지. 제한 시간은 점프스케어 뒤부터. 필요 = 붙잡은 인형의 구간별 30 · 45 · 60 · 70 (대개편, `GameConfig.MASH_REQUIRED_BY_SECTION`). 제한 5.5초 |
| MASH | C→S | `MASH` | `MASH` | 스페이스 한 번. 서버는 사람마다 초당 14번까지만 센다 |
| MASH_PROGRESS | S→C | `MASH_PROGRESS\|지금\|필요` | `MASH_PROGRESS\|17\|60` | 두 사람 합 |
| MASH_RESULT | S→C | `MASH_RESULT\|1/0` | `MASH_RESULT\|0` | 성공: DOLL_GONE PUSHED. 실패: `SCENE_PLAY\|PUSHED` → 둘 다 다 보면 `RESPAWN\|체크포인트`(두 사람이 모두 도착한 마지막 체크포인트, 떨어졌을 때와 같음) → `CLIMB_START` |
| FALL_OUT | C→S | `FALL_OUT\|세이브포인트` | `FALL_OUT\|2` | 어려운 구간에서 떨어져 세이브 포인트 아래로 감(클라이언트가 자기 물리로 판정) |
| FALL_GAMEOVER | S→C | `FALL_GAMEOVER\|떨어진playerId\|되돌아갈체크포인트` | `FALL_GAMEOVER\|1\|2` | 게임오버 화면 3초 → `RESPAWN` → `CLIMB_START` |
| RESPAWN | S→C | `RESPAWN\|체크포인트` | `RESPAWN\|0` | 둘 다 그 세이브 포인트 위로(0 = 맨 처음). 도착 기록·장치·인형 초기화 |

새 장면: `SCENE_PLAY|PUSHED` (인형이 항아리를 밀어 떨어뜨림). 끝나면 두 사람이 모두 도착한 마지막 체크포인트에서 다시 오른다.

규칙

- **떨어지기**: 맵이 보통은 구간 세이브 포인트 턱으로 받쳐 주도록 생겼다. 맵의 "어려운 구간(HardZone)"에서 마지막으로 디딘 뒤 그 구간 세이브 포인트 y − 1.5 m 아래로 떨어지면 FALL_OUT → **게임오버, 둘 다 "둘 다 도착한 가장 높은 세이브 포인트"에서 다시**. 세이브 포인트 위에서 장난치다 떨어지는 건 그냥 떨어진 것.
- **박사의 인형** (대개편: 올라갈수록 더 자주·더 많이, 메시지는 그대로 — 인형마다 id 가 다르다): 둘 다 정체 시간 동안 1 m 도 못 올라가면
  인형 무리가 나타나 지형을 뚫고 다가온다(빠르기 1.0 + 0.5 × 구간 m/s = 1.0 / 1.5 / 2.0 / 2.5). 0.9 m 안에 들면 붙잡힘 → MASH.
  무리의 구간 = 정상 전인 사람 중 더 높이 간 사람의 구간(도착한 체크포인트 수 0~3).

  | 구간 | 정체 시간 (기본 45초 × 배율) | 쉬는 시간 | 한 번에 나오는 인형 | 필요 연타 (두 사람 합, 5초) |
  |---|---|---|---|---|
  | 0 | 45초 | 20초 | 1 (더 낮은 사람 8 m 아래) | 30 |
  | 1 | 36초 | 16초 | 2 (두 사람을 하나씩 따로) | 45 |
  | 2 | 29초 | 13초 | 2 (두 사람을 하나씩 따로) | 60 |
  | 3 | 23초 | 10초 | 3 (낮은 사람에게 둘: 아래 8 m · 위쪽 비스듬히 + 높은 사람에게 하나) | 75 |

  - 같은 사람을 쫓는 두 번째 인형은 그 사람보다 **위로 6 m, 옆으로 5 m**(맵 가운데 쪽)에서 나타난다 — 위로 도망쳐도 마주친다. 한 사람만 남았으면(상대가 정상) 그 사람에게 모두.
  - 한 마리가 붙잡으면 연타 동안 **다른 인형은 제자리에서 기다린다**(위치 DOLL 은 계속 보냄). 연타 성공 → 잡힌 사람을 쫓던 인형만 `DOLL_GONE|id|PUSHED`, 다른 사람을 쫓던 인형은 다시 쫓는다. 연타 실패 → 모든 인형 `DOLL_GONE|id|RESET` → PUSHED.
  - 14 m 넘게 멀어진 인형은 그 인형만 `ESCAPED`. 모든 인형이 사라진 때부터 쉬는 시간을 잰다. 스토리 컷신·게임오버·나가기는 모든 인형을 치운다.
- **피하기**: 인형이 2.6 m 앞까지 오면 멈춰 0.45초 떨며(머리 위 "!") 그 순간 쫓는 사람 자리를 노리고, 그 자리를 지나 1.5 m 더 초당 9 m 로 덤벼든다. 덤벼든 길이 몸에서 0.9 m 안을 지나면 붙잡힘(연타), 아니면 빗나가 물러간다(`DOLL_GONE|id|ESCAPED|DODGED`, 연타 없음). 떨 때 위로 뛰거나 옆으로 1 m 남짓 비키면 피해진다.
- **연타**: 5.5초 안에 두 사람 합으로 필요 횟수를 채워야 한다. 구간이 높을수록 많이 필요하다(30 → 70). 마지막 구간 70번은 사람 손 한 명(초당 6~8번)으로는 못 채워서 **둘이 같이 쳐야** 한다. 실패하면 떨어졌을 때처럼 **둘 다 도착한 마지막 체크포인트로**(이야기 컷신은 다시 보여 주지 않음).
- **협동 장치**: 문(GATE)은 버튼을 망치로 누르고 있는 동안 열린다. 승강판(LIFT)·다리(BRIDGE)는 발판에 올라서 있는 동안 내려오거나 펼쳐진다. 한 사람이 눌러 줘야 다른 사람이 지나가는 자리를 구간마다 둔다.
- **끌어올려주기**(12주차 후반, 사용자 의견: 순간이동 대신 망치로 잡아 끌어올리기): 위 사람이 E 로 망치를 평소보다 길게(1.35배) 내밀면 둘에게 `HELP_STATE|위|아래|OFFER|`. 아래 사람이 손을 그 망치 머리에 대고 F 를 누르면 서버가 거리를 보고 `HOLD` → 아래 사람은 망치 머리에 매달려 따라가고, 위 사람이 마우스로 망치를 들어 자기 쪽으로 끌어온다. 놓기·시간 끝·벌어짐·인형·게임오버·컷신·정상이면 `NONE|이유`. `HELP_RESULT`(순간이동)와 S→C `HELP_REQ` 는 더 보내지 않는다. 메시지 순서(방 락 안에서 보내서 두 사람이 같은 순서로 받음): `NONE|인형` → `MASH_START`, `DOLL_GONE`(있으면) → `NONE|게임오버` → `FALL_GAMEOVER`, `NONE|컷신` → `SCENE_PLAY`, `CHECKPOINT|id|4` → `NONE|정상`, 상대의 `STATE` 중계 → `NONE|놓침`. 잡기에 실패한 F 는 누른 사람에게만 `ERROR|HELP_INVALID|망치 머리에 손이 닿지 않습니다 (1.9 m)`.

## 7. 대개편: 새 흐름과 정상의 큰 망치 (흐름 팀, 2026-11-28)

사용자 요청: 정상에 큰 망치가 하나 있어 F 로 집어 자기 항아리를 깨고, 한 명이 쓰고 내려놔야 다른 사람이 쓸 수 있다.
둘 다 깨면 DOOR 컷신(문이 쾅 닫히고 인형들·해피 박사가 달려듦) → 3D 1인칭 탈출(3D 팀) → 새 슬픈 ENDING. EPILOGUE 는 없앴다.

| 명령 | 방향 | 형식 | 예 | 처리 |
|---|---|---|---|---|
| SUMMIT_START | S→C | `SUMMIT_START\|망치x\|망치y` | `SUMMIT_START\|22.000\|92.000` | 둘 다 정상(CHECKPOINT 4) → 정상 단계. 큰 망치가 놓인 자리(m, `GameConfig.SUMMIT_HAMMER_X/Y`). 클라이언트: 이때부터 큰 망치를 주울 수 있다(정상 평지 위 움직임은 정상에 닿은 때부터 계속 됨). STATE 는 계속 보내고 서버도 계속 중계한다 |
| HAMMER_PICK | C→S | `HAMMER_PICK` | `HAMMER_PICK` | F. 서버: 아무도 안 들었고, 내 항아리가 안 깨졌고, 항아리 바닥(마지막 STATE 의 x, y + `BODY_BOTTOM`)이 망치에서 1.2 m + 여유 0.4 m 안이면 줍는다. 안 되면 나에게만 `ERROR\|HAMMER_INVALID\|이유` (상대가 망치를 쓰는 중 / 망치가 너무 멉니다 (2.0 m) / 이미 항아리를 깼습니다 / 아직 위치 정보가 없습니다) |
| HAMMER_DROP | C→S | `HAMMER_DROP\|x\|y` | `HAMMER_DROP\|22.500\|92.000` | F 다시(든 사람만). 클라이언트가 내 항아리 바닥에서 망치 머리 쪽 0.5 m(정상 평지 x 9.6~37.4 안)를 보낸다. 서버: 숫자가 아니거나 든 사람 항아리 바닥에서 3 m 넘게 멀면 항아리 바닥 자리로 고친다. 안 든 사람이 보내면 무시 |
| HAMMER_STATE | S→C | `HAMMER_STATE\|들고있는playerId(0=바닥)\|x\|y` | `HAMMER_STATE\|1\|22.000\|92.000` / `HAMMER_STATE\|0\|22.500\|92.000` | 줍거나 내려놓을 때마다 둘에게. x, y 는 바닥에 놓인(놓였던) 자리. 든 사람 화면은 등반 망치 대신 큰 쇠망치를 그리고 무겁게 움직인다 |
| POT_HIT | C→S | `POT_HIT` | `POT_HIT` | 큰 망치를 든 사람이 망치 머리를 내 항아리 둘레로 **세게** 내려쳤을 때(클라이언트 `PotSmash`: 한 프레임 0.2 m 넘게 내려오며 항아리 구역에 들어옴). 서버: 든 사람인지, 안 깨졌는지, 지난 POT_HIT 에서 `POT_HIT_INTERVAL_MS` 0.3초 지났는지 본다. 아니면 조용히 버림 |
| POT_STATE | S→C | `POT_STATE\|playerId\|맞은횟수\|깨짐(1/0)` | `POT_STATE\|1\|3\|0` / `POT_STATE\|1\|5\|1` | 맞을 때마다 둘에게. `POT_HITS_TO_BREAK` 5번이면 깨짐. 깨진 사람은 그 자리에 서서 항아리 밖으로 나온 모습(두 다리, 흩어진 조각). 깬 뒤에도 망치는 손에 있으니 F 로 내려놔야 상대가 줍는다 |
| SCENE_PLAY | S→C | `SCENE_PLAY\|DOOR` | | 둘 다 깨고 `SUMMIT_DOOR_DELAY_MS` 2초 뒤(깨진 모습을 잠깐 보여 줌). 둘 다 SCENE_DONE 이면 3D 탈출 |

**3D 탈출 단계(ESCAPE)** 의 메시지(`ESCAPE_START`·`FSTATE`·`KEY_PICK`·`KEY_STATE`·`DOOR_OPEN`·`EXIT_STATE`·…)는 3D 팀이 이 문서에 적는다.
흐름 팀은 서버 연결만 만들어 두었다: `UserService` 가 `FSTATE`·`KEY_PICK`·`DOOR_OPEN`(3D 팀이 2차에 `FSWING` 추가) 을 방으로 넘기고, 방은 ESCAPE 단계일 때만 `EscapePhase.handle` 로 보낸다
(그 밖의 단계에서는 조용히 버림). 0.1초 타이머마다 `EscapePhase.tick`, 나가면 `playerLeft`. 지금 레포의 `EscapePhase` 는 **임시 버전**
(`ESCAPE_START|0|0|0` 을 보내고, `FSTATE` 는 상대에게 그대로 넘기고, `DOOR_OPEN` 이면 바로 탈출)이고, 합칠 때 3D 팀 것으로 바뀐다.

**CLEAR(걸린 시간)을 보내는 때 — 흐름 팀 결정**: 3D 탈출을 마친 때 **한 번**, `CLEAR|첫 CLIMB_START 부터 탈출까지 ms` → 바로 `SCENE_PLAY|ENDING`.
정상 도착 때는 CLEAR 를 보내지 않는다(대신 SUMMIT_START). 게임이 이제 "등반 + 정상 + 탈출" 한 판이라 끝난 시점의 시간 하나로 충분하고,
클라이언트는 그때 3D 화면에 있으므로 "탈출! 걸린 시간 mm:ss" 토스트로 보여 준다(등반 화면에 있으면 예전 CLEAR 화면).

규칙 정리

- 정상 단계에서 F = 큰 망치 줍기·내려놓기(등반 중 F = 상대 망치 잡기는 그대로), E(망치 내밀기)는 쓰지 않는다. 화면 안내:
  `[F] 큰 망치 줍기` / `망치로 항아리를 세게 내려쳐!  n / 5` / `[F] 내려놓기 (상대도 써야 해요)` / `상대가 망치를 쓰는 중` / `문이 열린다…`
- 정상 단계에서는 인형·연타·떨어져서 게임오버·끌어올리기·체크포인트가 없다. 클라이언트는 정상 평지 아래로 1.5 m 넘게 떨어지면 정상 자리로 되돌린다.
- 정상 단계·탈출 단계 중에 한 명이 나가거나 끊기면 다른 단계처럼 게임이 끝나고 대기실로(`LEAVE` → `ROOM_STATE`). 다음 판은 망치·항아리가 처음 상태.
- 메시지 순서(방 락 안에서 보냄): `CHECKPOINT|id|4` → (인형이 있었으면 `DOLL_GONE|id|ESCAPED`, 끌어올리기 중이었으면 `HELP_STATE|…|NONE|정상`) → `SUMMIT_START`.
  마지막 `POT_STATE|id|5|1` → (2초) → `SCENE_PLAY|DOOR`. 탈출 → `CLEAR` → `SCENE_PLAY|ENDING`.


## 8. 3D 탈출 (ESCAPE) — 3D 1인칭 팀

정상에서 둘 다 항아리를 깨면 `SCENE_PLAY|DOOR`(문이 쾅 닫힘) → 둘 다 다 보면 서버가 탈출을 시작한다. 1인칭 3D 건물(1층 + 지하)에서 열쇠를 찾아 출구 문을 열고 둘 다 뒷골목으로 나가면 `SCENE_PLAY|ENDING`.
판정은 `server/EscapePhase`(Room 을 모르는 클래스, Room 이 메시지를 넘긴다), 추격은 `server/EscapeChase`, 맵·숫자는 `common/escape/EscapeMap`·`EscapeRules`.
좌표는 m: x 동쪽, **y 위쪽(발바닥, 1층 바닥 0, 지하 바닥 -3.6)**, z 남쪽. 각도는 도: yaw 0 = 북쪽(-z)을 봄, 오른쪽으로 돌면 +(90 = 동쪽), pitch + = 위를 봄(±85).

| 명령 | 방향 | 형식 | 예 | 처리 |
|---|---|---|---|---|
| ESCAPE_START | S→C | `ESCAPE_START\|열쇠0자리\|시작x\|시작z\|열쇠1자리` | `ESCAPE_START\|3\|32.000\|43.600\|9` | 탈출 시작. **열쇠 둘**: 0번은 1층 후보 7곳, 1번은 지하 후보 6곳(`EscapeMap.keySpots`) 중 서버가 무작위. 맨 끝 값이 없으면(예전 판) 열쇠 하나. 엄마는 시작 자리 왼쪽(x−0.7), 아빠는 오른쪽(x+0.7)에 북쪽을 보고 선다 |
| FSTATE | C→S | `FSTATE\|x\|y\|z\|yaw\|pitch` | `FSTATE\|38.500\|0.000\|12.000\|90.000\|-5.000` | 내 위치·시선, 초당 30번(대기 중인 FSTATE 는 최신 1개만). NaN·맵 밖 값은 서버가 버린다 |
| FSTATE | S→C | `FSTATE\|playerId\|x\|y\|z\|yaw\|pitch` | | 상대에게만 중계. 클라이언트는 100ms 과거를 보간해서 그린다(`FpsInterpolator`) |
| KEY_PICK | C→S | `KEY_PICK\|열쇠번호` | `KEY_PICK\|1` | E. 서버가 그 사람의 마지막 FSTATE 로 그 열쇠까지 수평 1.8 m 안, 높이 차 2 m 안(같은 층)이면 줍게 한다. 번호가 없으면 닿는 것 중 가장 가까운 열쇠. 한 사람이 둘 다 들 수 있다 |
| KEY_STATE | S→C | `KEY_STATE\|들고있는playerId\|열쇠번호` | `KEY_STATE\|2\|0` | 0 = 제자리, **−1 = 출구 문 자물쇠에 꽂힘**. 둘에게. 열쇠가 하나 더 나올 때마다 화면이 깨어남 연출(불빛·정전 깜빡임·흔들림 2.5초): 하나째 "…마미?", 둘째 "마미… 화났어." |
| KEY_MOVE | S→C | `KEY_MOVE\|열쇠번호\|새자리` | `KEY_MOVE\|1\|10` | 놓여 있는 열쇠가 같은 층의 다른 후보 자리(`EscapeMap.keySpots` 번호)로 옮겨짐. 75~105초마다 근처 12 m 에 아무도 없을 때, 그리고 잡히거나 든 사람이 나가서 열쇠가 돌아갈 때(`KEY_STATE\|0\|i` 바로 앞). 예전 클라이언트는 무시 |
| DOOR_OPEN | C→S | `DOOR_OPEN` | | 열쇠 든 사람이 1층 출구 문(동쪽 직원 휴게실 벽) 가운데에서 2.2 m 안일 때만: 든 열쇠를 모두 자물쇠에 꽂는다(`KEY_STATE\|-1\|i`). 자물쇠 둘이 다 차면 `EXIT_STATE\|1`. 아니면 무시 |
| EXIT_STATE | S→C | `EXIT_STATE\|1/0` | `EXIT_STATE\|1` | 1 = 문 열림(밖으로 젖혀짐). 잡히면 0 으로 다시 잠김 |
| FDOLL | S→C | `FDOLL\|id\|종류\|x\|z\|yaw` | `FDOLL\|1\|DOCTOR\|26.500\|8.200\|90.000` | 추격자 위치, 초당 10번. 종류: DOCTOR(해피 박사) / RABBIT / PORCELAIN / SLICE / ROLYPOLY, **GONE = 치움**. y 는 보내지 않는다: 처음엔 `EscapeMap.chaserSpawns` 의 그 id 층 바닥, 그 뒤로는 직전 높이의 층 바닥(계단이면 비탈)으로 이어서 정한다 |
| ESCAPE_CAUGHT | S→C | `ESCAPE_CAUGHT\|잡힌playerId` | `ESCAPE_CAUGHT\|1` | 점프스케어(2.2초) 뒤 **둘 다 시작 자리로**. 이어서 손에 든 열쇠마다 `KEY_MOVE\|i\|새자리`, `KEY_STATE\|0\|i` (같은 층의 새 자리로). 자물쇠에 꽂은 열쇠·열린 문은 그대로 |
| FSWING | C→S | `FSWING\|분류\|x\|y\|z` | `FSWING\|box\|33.000\|-2.950\|39.500` | 좌클릭 팔 휘두르기(0.3초 간격). 분류 = `none`(헛손질)·`wood`·`metal`·`box`·`wall`·`soft`·`plastic`, x y z = 맞은 자리(헛손질이면 주먹 끝). 게임 판정 없음 |
| FSWING | S→C | `FSWING\|playerId\|분류\|x\|y\|z` | `FSWING\|1\|box\|33.000\|-2.950\|39.500` | 상대에게만 중계. 모르는 분류·NaN·마지막 FSTATE 에서 4 m 넘는 자리·같은 사람 0.15초 안 다음 것은 버린다. 받은 쪽은 그 자리 타격음(`punch_분류`, 헛손질은 `swing`)을 거리·좌우에 따라 듣고, 상대 모델이 든 것을 내려친다 |

탈출 끝: 문이 열린 뒤 두 사람이 모두 출구 구역(문 밖 뒷골목, `EscapeMap.EXIT_ZONE`)에 한 번씩 들어가면 `onEscaped` → 흐름 팀이 `SCENE_PLAY|ENDING`. 한 사람이 나가면(끊김) 남은 사람만 나가도 된다. 열쇠를 든 사람이 나가면 든 열쇠는 같은 층의 새 자리로(`KEY_MOVE|i|자리`, `KEY_STATE|0|i`).

추격 (서버가 움직임, `EscapeChase`)

- **조용함(열쇠 전)**: 인형 셋(2 RABBIT 1층 무대·홀·로비, 3 PORCELAIN 지하 선반 미로, 4 SLICE 지하 작업실 쪽)이 자기 구역을 느리게(0.9 m/s) 돌아다닌다. 같은 층 7 m 안에서 벽에 안 가린 사람을 보면 2.2 m/s 로 쫓고, 4.5초 못 보면 포기. 시작 뒤 10초는 안 움직임.
- **광란(열쇠를 집고 2.5초 뒤)**: 인형 넷이 더 나오고(5·6·7·8, 사람들 눈에 안 띄는 먼 자리에서), 모두 빨라진다(쫓기 2.9 m/s, 14 m 안을 봄, 열쇠 든 사람을 더 노림). **해피 박사(1)** 가 열쇠 든 사람과 같은 층의 길로 10~20칸 떨어진 곳, 그리고 출구에서 그 사람보다 먼 쪽(등 뒤)에 나타나 보든 안 보든 끝까지 쫓는다(4.3 m/s: 걷는 사람(3.0)보다 빠르고 달리는 사람(5.2)보다 느림, 멈칫했다 튀어나가기). 인형은 자기 층만, 박사는 계단으로 층을 넘나든다.
- **협동**: 열쇠를 안 든 사람이 박사 6 m 안에서 눈에 띄면(벽에 안 가리고 열쇠 든 사람보다 가까움) 박사가 3.5초 동안 그 사람에게 꾀인다. 한 사람이 꾀어내는 동안 열쇠 든 사람이 빠져나간다.
- **균형 시험**(`EscapeBalanceTest`): 열쇠 자리 13곳마다 단순 로봇이 열쇠를 집자마자 출구로 — 달리면 75% 넘게 탈출, 걸으면 절반 넘게 잡히도록 숫자를 맞췄다.
- **건물이 깨어나는 단계** (서버 `EscapeChase.stage`): 제자리에 없는 열쇠 수만큼 2.5초 연출 뒤 한 단계씩. 0 조용함(인형 셋) → 1 깨어남(광란용 인형 절반이 더 나오고 빨라짐·멀리 봄) → 2 광란(나머지 인형 + 해피 박사). 잡히면 조용함으로 돌아가지만, 꽂아 둔 열쇠가 있으면 쉬는 시간 뒤 그만큼 다시 깨어난다.
- **잡힘**: 0.9 m 안(높이 차 2.5 m 안: 점프·소품 위에서도 잡히고 위·아래층끼리는 안 잡힘) → `ESCAPE_CAUGHT` → 조용함으로 되돌림(박사·추가 인형은 `FDOLL|id|GONE`), 5.2초 동안 아무도 안 움직이고 아무도 안 잡힌다. 뒷골목(출구 구역)에 나간 사람은 안 잡힌다.
- 배경음: 조용함 `escape_dread`(없으면 `climb1`, 그것도 없으면 드론), 광란 `escape_chase`(없으면 `chase`, 그것도 없으면 심장 소리).

한 판 예시

```
S→C*  SCENE_PLAY|DOOR  …  C1,C2→S SCENE_DONE|DOOR
S→C*  ESCAPE_START|5|32.000|43.600|9
C1→S  FSTATE|31.300|0.000|43.600|0.000|0.000     S→C2  FSTATE|1|31.300|0.000|43.600|0.000|0.000   (초당 30번씩 서로)
S→C*  FDOLL|2|RABBIT|31.500|20.800|180.000 …    (초당 10번)
C2→S  KEY_PICK|0                                 S→C*  KEY_STATE|2|0    (2.5초 뒤 인형이 더 깨어남)
C1→S  KEY_PICK|1                                 S→C*  KEY_STATE|1|1    (지하. 2.5초 뒤 박사 등장: FDOLL|1|DOCTOR|…)
C2→S  DOOR_OPEN                                  S→C*  KEY_STATE|-1|0   (자물쇠 1/2)
C1→S  FSWING|wood|31.200|1.500|36.000           S→C2  FSWING|1|wood|31.200|1.500|36.000   (좌클릭, 소리용)
C1→S  DOOR_OPEN                                  S→C*  KEY_STATE|-1|1, EXIT_STATE|1   (자물쇠 2/2 → 문 열림)
(둘 다 뒷골목)                                   S→C*  SCENE_PLAY|ENDING   ← 흐름 팀
```

## 9. 경쟁 모드 (RACE) — 1.5.0

스토리(2인 협동)와 따로, 최대 8명이 정해진 시간 동안 누가 더 높이 있는지 겨루는 방. 컷신·인형·3D 탈출은 없다.
방을 만들 때 제한 시간(5·10·15분)을 고르고, 5분마다 맵이 통째로 바뀐다(스테이지). 스테이지가 끝나는 순간의 **지금 높이**(최고 높이가 아님)가
그 스테이지 점수이고, 스테이지 점수를 더한 총점 1등이 우승이다. 협동 장치는 처음부터 모두 켜 두어 혼자서도 오를 수 있다.

흐름: 대기(WAIT, 첫 맵에서 연습) ─ 방장 RACE_GO ─▶ 3·2·1(COUNTDOWN 4초) ─▶ 스테이지(PLAY) ─▶ 쉬는 시간(BREAK 8초) ─▶ 다음 스테이지 … ─▶ 우승 화면(RESULT 25초) ─▶ 대기.
3·2·1 이 시작될 때와 맵이 바뀔 때 모두 그 맵 맨 아래에서 다시 선다. 하는 중에도 들어갈 수 있다(놓친 스테이지는 0점).

| 이름 | 방향 | 형식 | 예 | 받으면 |
|---|---|---|---|---|
| ROOM_CREATE | C→S | `ROOM_CREATE\|방이름\|비밀번호\|RACE\|제한시간(분)\|최대인원` | `ROOM_CREATE\|점심 내기\|\|RACE\|10\|8` | 서버: 경쟁 방을 만들고 바로 입장 → RACE_START. 제한 시간은 5·10·15 중 가까운 값, 인원은 2~8로 맞춘다. 만든 사람이 방장 |
| ROOM_JOIN | C→S | `ROOM_JOIN\|방번호\|비밀번호` | `ROOM_JOIN\|3\|` | 경쟁 방이면 진행 중이어도 입장 → RACE_START. 꽉 참 ROOM_FULL, 비밀번호 틀림 WRONG_PASSWORD, 판번호 1 인 예전 판은 ROOM_PLAYING("새 판으로 업데이트") |
| RACE_START | S→C | `RACE_START\|방번호\|방이름\|제한시간\|최대인원\|모습\|자리\|비밀번호` | `RACE_START\|3\|점심 내기\|10\|8\|DAD\|1\|` | 들어온 사람에게만. 곧 RACE_PHASE 가 와서 맵·단계를 알려 준다. 자리 번호(0부터)로 출발 자리를 옆으로 비키고, 짝수 자리는 엄마·홀수는 아빠 모습 |
| RACE_PHASE | S→C | `RACE_PHASE\|단계\|스테이지\|스테이지수\|맵\|남은ms\|방장번호\|다음맵` | `RACE_PHASE\|BREAK\|0\|2\|PIZZERIA\|8000\|1\|TOWER` | 단계가 바뀔 때 모두에게, 들어올 때와 방장이 바뀔 때도. 단계 = WAIT·COUNTDOWN·PLAY·BREAK·RESULT, 스테이지는 0부터, 맵 = CLIFF·PIZZERIA·TOWER, 다음맵은 쉬는 시간에만(없으면 `-`) |
| RACE_GO | C→S | `RACE_GO` | | 방장이 대기 중에 [G]: 판 시작. 방장이 아니면 `ERROR\|NOT_ROOM_OWNER` |
| RACE_PLAYERS | S→C | `RACE_PLAYERS\|n\|{번호\|닉네임\|모습\|총점\|스테이지점수(쉼표)}…` | `RACE_PLAYERS\|2\|1\|허윤\|MOM\|320\|200,120\|2\|이성수\|DAD\|50\|-1,50` | 사람이 들어오고 나갈 때, 스테이지가 끝날 때(단계 다음에), 대기실로 돌아올 때. -1 = 그 스테이지에 없었음 |
| RACE_JOINED | S→C | `RACE_JOINED\|번호\|닉네임` | `RACE_JOINED\|4\|손님` | 원래 있던 사람들에게: "손님님이 들어왔습니다" 알림 줄 |
| LEAVE | S→C | `LEAVE\|번호\|닉네임` | `LEAVE\|4\|손님` | 경쟁 방에서는 "손님님이 나갔습니다"만 띄우고 게임은 계속. 방장이 나가면 다음 사람이 방장(RACE_PHASE) |
| STATE | C→S / S→C | 스토리와 같음 | | 보낸 사람 빼고 방 안 모두에게 중계. 받는 쪽은 번호마다 따로 보간해 여러 명을 그린다. 서버는 마지막 STATE 높이로 점수를 매긴다 |
| RACE_RECORDS | S→C | `RACE_RECORDS\|제한시간\|n\|{닉네임\|총점}…` | `RACE_RECORDS\|10\|2\|이성수\|1240\|허윤\|980` | 들어올 때, 그리고 판이 끝나 새 기록이 순위에 들 때 모두에게. 제한 시간마다 높은 순 최대 10개 |
| CHAT | C→S / S→C | 스토리와 같음 | | 방 안 모두에게(보낸 사람 포함) |

점수·기록 (서버, 숫자는 `GameConfig`):
- 스테이지 점수 = `RaceMap.points(y)` = (끝나는 순간 마지막 STATE 높이 − 그 맵 바닥 높이) × 10, 0 ~ 정상 높이 사이로 자름(1 m = 10점). 새 스테이지가 시작되면 예전 맵의 STATE 는 지운다(아무것도 안 보내면 0점).
- 스테이지 길이 `RACE_STAGE_MS`(5분, 서버 `--race-stage-seconds`로 시연용 단축), 3·2·1 `RACE_COUNTDOWN_MS`(4초), 쉬는 시간 `RACE_BREAK_MS`(8초), 우승 화면 `RACE_RESULT_MS`(25초).
- 맵 순서는 판마다 세 맵을 섞는다. 남은 시간은 RACE_PHASE 를 받은 때부터 각자 센다(몇십 ms 차이).
- 기록은 제한 시간마다 닉네임별 최고 총점 하나씩, 높은 순 `RACE_RECORDS_KEEP`(10)개. 서버 파일(`--records`, 기본 `~/mommy-records.txt`, 줄마다 `분|닉네임|총점`)에 저장해 서버를 다시 켜도 남는다.

망치로 밀기·스테이지 장애물: 서버를 거치지 않는다.
- 망치: 각 클라이언트가 받은 다른 사람들 STATE 의 망치 머리가 내 항아리(몸 기준점 아래 타원)에 들어오면 반대쪽으로 내 몸을 민다. 머리가 나를 향해 빠르게 움직이고 있었으면 더 세게("쾅" 소리). 출발·다시 시작 뒤 2초는 안 밀린다.
- 장애물(`RaceHazards`): 낭떠러지는 떨어지는 벽돌(1.1초 전 바닥에 "!" 경고), 피자가게는 계단을 굴러 내려오는 나무통, 탑은 쇠공 진자. 위치는 "스테이지 남은 시간"만으로 계산하는 식이라 모든 클라이언트가 같은 장애물을 본다. 맞으면 내 쪽에서 밀리고, 밀린 결과는 내 STATE 로 다른 사람들에게 간다.
