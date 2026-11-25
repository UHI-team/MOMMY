# 클라이언트 네트워크 (`mommy.client.net`)

담당: 클라이언트 네트워크팀 · 발표 담당: **허윤 (클라이언트·동기화)**

서버에 접속해 메시지를 주고받고, 상대 캐릭터의 위치를 부드럽게 보간하는 부분이다.
컨트롤러는 `NetworkClient` 인터페이스만 알고, 이 패키지는 그 구현을 맡는다.
메시지 형식은 모두 `mommy.common.Protocol` 메서드로 만들고 읽는다(문자열을 직접 조립하지 않는다).

## 1. 클래스

| 클래스 | 역할 |
|---|---|
| `ServerConnection` | `NetworkClient` 구현. 소켓 접속(시간 제한 5초, `TCP_NODELAY`), 수신 스레드·송신 스레드·STATE 타이머, 메시지 해석 → 리스너 호출(EDT), 끊김 처리 |
| `OpponentInterpolator` | 상대 STATE 를 (받은 시각, 상태)로 1초 정도 보관하고, "지금 − 100ms" 시점을 앞뒤 샘플로 보간해 돌려준다 |
| `NetStats` | 디버그용 통계. STATE 송신 중 5초마다 "보낸/받은 STATE 초당 개수, 밀려서 버린 수, 평균 수신 간격"을 로그로 |

`ServerConnection` 안의 `Session` 은 접속 한 번(connect ~ 끊김)에 쓰는 소켓·스트림·송신 큐·스레드를 묶어 둔 것이다.
다시 접속하면 새 `Session` 을 만들기 때문에, 옛 연결의 스레드가 늦게 끝나도 새 연결에 끼어들지 못한다.

## 2. 스레드 구조

```
 [EDT] 버튼 → 컨트롤러 → login(), sendChat() …  ─┐
 [게임 루프] 체크포인트 도착 → reachCheckpoint()  ─┼─ offer (바로 돌아옴) ─▶  송신 큐
 [STATE 타이머] 초당 30번 source.get() → STATE   ─┘   (대기 중인 STATE 는 최신 1개만)
                                                                              │ take
                                                                              ▼
                                                              [송신 스레드] writeUTF + flush
                                                                              │
                                                                              ▼
                                                  ════ TCP 소켓 하나 (TCP_NODELAY) ════ 서버
                                                                              │
                                                                              ▼
                                                    [수신 스레드] readUTF 반복 → Message.parse
                                                           │                          │
                                                     STATE ▼                    그 밖 ▼ 값 해석
                                              보간 버퍼 (synchronized)    SwingUtilities.invokeLater
                                                           │                          │
                                                           ▼                          ▼
                                              [EDT] 화면 그리기             [EDT] NetEventListener
                                                sampleOpponent(now)             (컨트롤러)
```

| 스레드 | 이름 | 하는 일 | 멈추는 때 |
|---|---|---|---|
| 수신 | `net-receive` | `readUTF()` 반복. STATE 는 보간 버퍼로, 나머지는 해석해서 `invokeLater` | 소켓이 닫히면 예외로 끝 |
| 송신 | `net-send` | 송신 큐에서 `take()` → `writeUTF` + `flush` | `disconnect()` 의 종료 표시, 인터럽트, 송신 오류 |
| STATE 타이머 | `net-state-timer` | 초당 30번 `source.get()` → STATE 를 큐에 | `stopStateStream()`, 끊김 |
| EDT | (Swing) | 리스너(컨트롤러) 실행, 화면 그리기 | — |

모두 데몬 스레드라 창을 닫으면 같이 끝난다.

**왜 수신·송신을 나누나?** `readUTF()` 는 서버가 보낼 때까지 멈춰 있고, `writeUTF()` 도 네트워크가 밀리면 멈출 수 있다.
한 스레드로 둘 다 하면 받기를 기다리는 동안 내 위치를 못 보낸다. 또 EDT·게임 루프가 `writeUTF` 를 직접 부르면
네트워크가 느릴 때 화면과 물리까지 멈춘다. 그래서 부르는 쪽은 큐에 넣고 바로 돌아가고, 쓰기는 송신 스레드 혼자 한다.

**왜 EDT 로 넘기나?** Swing 은 스레드 안전하지 않아서 화면은 EDT 에서만 바꿔야 한다. 컨트롤러도 "이벤트는 모두 EDT 에서 온다"는
약속 덕분에 자기 상태를 락 없이 다룬다. 값 해석은 수신 스레드에서 끝내고, 리스너 호출만 EDT 로 넘긴다.

### 송신 큐와 "STATE 는 최신 것 1개만"

- 모든 송신 메서드는 `Protocol.*` 로 한 줄을 만들어 큐에 `offer` 하고 바로 돌아온다. 연결 전이면 로그만 찍고 무시.
- STATE 타이머는 새 STATE 를 넣기 전에 큐에 아직 못 보낸 STATE 가 있으면 빼 버린다(`putLatestState`).
  네트워크가 밀려도 큐에서 기다리는 STATE 는 늘 1개 이하이고, 나갈 때는 항상 최신 위치가 나간다. 다른 메시지는 순서대로 남는다.
- `scheduleAtFixedRate` 로 33.3ms 간격을 지킨다(`sleep` 반복과 달리 오차가 쌓이지 않는다).

### 12주차 송신: SWITCH · MASH · FALL_OUT

| 메서드 | 보내는 줄 | 부르는 곳 | 큐에서 |
|---|---|---|---|
| `sendSwitch(id, pressed)` | `SWITCH\|gate2\|1` / `SWITCH\|gate2\|0` | 게임 루프 (망치·몸이 버튼·발판을 누름/뗌) | 순서대로. 장치id 가 비면 안 보냄 |
| `sendMash()` | `MASH` | EDT (스페이스 한 번) | 순서대로, 누른 만큼. 못 보낸 MASH 가 70개 이상이면 더 누른 것은 버림 |
| `sendFallOut(savePoint)` | `FALL_OUT\|2` | 게임 루프 (어려운 구간에서 떨어짐) | 순서대로 |

- 셋 다 기존 송신과 똑같이 `Protocol` 로 줄을 만들어 큐에 넣고 바로 돌아온다. 어느 스레드에서 불러도 된다.
- STATE 와 달리 **최신 것으로 합치지 않는다.** 스위치를 누름→뗌, 스페이스 한 번 한 번이 모두 의미가 있기 때문이다.
  `putLatestState` 는 `STATE|` 로 시작하는 줄만 빼므로, 연타 중에 STATE 타이머가 돌아도 MASH 는 하나도 빠지지 않는다.
- **MASH 가 밀릴 때**: 사람이 초당 10번 넘게 누르는데 네트워크가 막히면 MASH 가 큐에 쌓인다. 그래도 SWITCH·SCENE_DONE 같은
  다른 메시지 자리를 남기려고, 아직 못 보낸 MASH 가 `MASH_PENDING_LIMIT`(= 초당 14번 × 5초 = 70)개 이상이면 더 누른 것은 버린다(`putMash`).
  서버가 한 판에 한 사람 몫으로 셀 수 있는 최대가 70번이라 그 이상은 보내도 소용이 없다. 평소에는 송신 스레드가 바로바로 보내서 큐에 1~2개뿐이다.
  버릴 때 로그는 처음 한 번과 20번마다만 찍는다.

### 끊김

| 상황 | 하는 일 | `onDisconnected` |
|---|---|---|
| 서버가 소켓을 닫음 (`readUTF` 가 `EOFException`) | 소켓 닫기, 송신 스레드 깨우기, STATE 타이머 정지, 보간 버퍼 비우기 | EDT 에서 **한 번** |
| 송수신 중 `IOException` | 위와 같음 (수신·송신 중 먼저 알아챈 쪽이 정리, 나머지는 건너뜀) | EDT 에서 **한 번** |
| 사용자가 `disconnect()` | 큐에 남은 메시지(예: LEAVE)를 최대 0.3초 보내고 닫음 | 부르지 않음 |
| 끊김 알림이 EDT 에서 실행되기 전에 `disconnect()` | (예: 서버가 LOGIN_FAIL 뒤 바로 끊고, 컨트롤러가 onLoginFail 에서 disconnect) | 부르지 않음 |

`TCP_NODELAY`: Nagle 알고리즘은 앞 패킷의 ACK 를 못 받았을 때 작은 패킷을 모아 보낸다. 10주차 실험(33ms 간격 300번 왕복)에서는
localhost 라 켜고 끈 차이가 거의 없었다(평균 0.2~0.3ms). 같은 PC 안에서는 ACK 가 바로 오기 때문이다. PC 두 대(와이파이)에서는
ACK 가 늦어 STATE 가 모여서 갈 수 있으므로, 50바이트 남짓을 초당 30번 보내는 STATE 를 바로 보내도록 끈다.

## 3. 받은 메시지 → 리스너

| 메시지 | 리스너 | 해석 |
|---|---|---|
| `LOGIN_OK` / `LOGIN_FAIL` | `onLoginOk` / `onLoginFail` | |
| `ROOM_LIST` / `ROOM_STATE` | `onRoomList` / `onRoomState` | `Protocol.parseRoomList` / `parseRoomState` |
| `START` | `onGameStart` | |
| `SCENE_PLAY` / `SCENE_PROGRESS` | `onScenePlay` / `onSceneProgress` | `SceneId.parse` (모르는 장면이면 건너뜀) |
| `CLIMB_START`, `CHECKPOINT`, `CLEAR`, `GAME_OVER` | 같은 이름의 메서드 | |
| `HELP_REQ`, `HELP_RESULT`, `THREAT`, `CHAT`, `LEAVE`, `ERROR` | `onHelpRequest`, `onHelpResult`, `onThreat`, `onChat`, `onPlayerLeft`, `onError` | |
| `STATE` | **리스너로 안 감** → 보간 버퍼 | `Protocol.parseRelayedState` |

숫자가 아닌 값, 모자란 값, 모르는 명령, 빈 줄 같은 이상한 메시지는 로그 한 줄만 찍고 건너뛴다. 수신 스레드는 계속 돈다.

### 12주차 새 메시지 처리 (협동 장치·박사의 인형·연타·게임오버)

모두 수신 스레드에서 값을 꺼내 검사한 뒤 `invokeLater` 로 **EDT 에서** 리스너를 부른다. 검사에 걸리면 `[net] 이상한 메시지 건너뜀: …` 한 줄만 남긴다.

| 메시지 (예) | 리스너 | 값 검사 (어기면 건너뜀) | 컨트롤러가 하는 일 |
|---|---|---|---|
| `DEVICE\|gate2\|1` | `onDeviceState("gate2", true)` | 장치id 가 비어 있지 않음, 켜짐은 `1`/`0` 만 | 문·승강판·다리 충돌 모양 바꾸기 |
| `DOLL\|3\|RABBIT\|12.500\|20.100\|2` | `onDoll(3, "RABBIT", 12.5, 20.1, 2)` | 종류는 `GameConfig.DOLL_KINDS`(RABBIT/PORCELAIN/SLICE/ROLYPOLY) 중 하나, 좌표는 NaN·무한대가 아닌 실수 | 인형 그리기 (받은 위치를 향해 부드럽게) |
| `DOLL_GONE\|3\|PUSHED` | `onDollGone(3, "PUSHED")` | 이유는 `PUSHED`/`ESCAPED`/`RESET` 중 하나 | 인형 지우기 |
| `MASH_START\|3\|2\|44\|5000` | `onMashStart(3, 2, 44, 5000)` | 필요 횟수·제한 ms 는 1 이상 | 연타 게이지 표시, 스페이스 → `sendMash()` 허용 |
| `MASH_PROGRESS\|17\|44` | `onMashProgress(17, 44)` | 지금 횟수 0 이상, 필요 1 이상 (지금 > 필요는 허용) | 게이지 갱신 |
| `MASH_RESULT\|1` | `onMashResult(true)` | `1`/`0` 만 | 게이지 끝. 실패면 곧 `SCENE_PLAY\|PUSHED` |
| `FALL_GAMEOVER\|1\|2` | `onFallGameOver(1, 2)` | 체크포인트 0~3 | 등반 멈춤, STATE 송신 정지, 게임오버 화면 |
| `RESPAWN\|0` | `onRespawn(0)` | 체크포인트 0~3 (0 = 맨 처음, 정상 4 로 되돌아갈 일은 없음) | 둘 다 그 세이브 포인트 위로 |

- **DOLL 은 초당 10번 오지만 STATE 처럼 버퍼에 넣지 않고 리스너로 보낸다.** STATE(초당 30번)보다 드물고, 인형은 서버가 움직이는
  하나뿐이라 EDT 부담이 작다. UI 가 받은 위치를 목표로 부드럽게 따라가며 그린다. 테스트에서 30개를 몰아 보내도 하나도 안 빠지고 순서대로 왔다.
- `Message.boolArg` 는 `2`·`yes` 도 조용히 거짓으로 읽기 때문에, 장치·연타 결과는 `1`/`0` 이 아니면 건너뛰도록 따로 검사한다.
- `Double.parseDouble` 은 `NaN`·`Infinity` 도 받아 주므로 인형 좌표는 유한한 값인지 따로 검사한다(그대로 그리면 화면이 깨진다).
- 끊김 처리는 그대로다. 연타 중에 서버가 끊겨도 `onDisconnected` 는 EDT 에서 한 번만 오고, 끊긴 뒤 `sendMash`·`sendSwitch`·`sendFallOut` 은 로그만 찍고 무시한다.

## 4. 상대 보간 (`OpponentInterpolator`)

상대 STATE 는 약 33ms 마다 오고 화면은 약 16ms 마다 그린다. 받은 값을 그대로 그리면 뚝뚝 끊긴다.
그래서 **100ms 전 시점**(`GameConfig.INTERPOLATION_DELAY_MS`)을 앞뒤 두 샘플 사이에서 보간해 그린다.
시각은 상대가 보낸 시각이 아니라 **우리가 받은 시각(`System.nanoTime`)** 이다(프로토콜에 보낸 시각이 없어서).

```
 받은 시각   1000ms        1040ms        1080ms
 샘플         A(x=2.0)      B(x=2.4)      C(x=2.8)
              │──────●──────│
                     ▲
                지금 1120ms → 그릴 시점 1020ms → A~B 의 50% → x = 2.2
```

| 경우 | 예 (지연 100ms) | 결과 |
|---|---|---|
| 두 샘플 사이 | A(1000ms, x=2.0), B(1040ms, x=2.4), 지금 1120ms | x = 2.2 (`PlayerState.lerp`) |
| 각도가 ±π 를 넘음 | 몸통각 3.0 → −3.0 | 0 을 지나 6rad 도는 대신 π 를 지나 0.28rad 만 돈다 (`lerpAngle`) |
| 순간이동 | A y=10.0, B y=13.5 (3m 이상) | 미끄러지듯 그리지 않고 바로 B |
| 최신 샘플보다 미래 | 최신 B(1040ms, x=1, vx=10m/s), 지금 1190ms → 그릴 시점 50ms 미래 | x = 1 + 10 × 0.05 = 1.5 |
| 100ms 넘게 미래 | 지금 1340ms → 200ms 미래 | 100ms 까지만: x = 2.0, 그 뒤로 멈춤 |
| 1초 넘게 안 옴 | 지금 2100ms | 예측을 그만두고 마지막으로 받은 값 x = 1.0 |
| 아직 받은 게 없음 | | `null` |
| 첫 샘플을 받은 지 100ms 안 됨 | | 첫 샘플 그대로 |

버퍼는 최근 1초(약 30개)만 남기고 앞에서부터 버린다. `add`(수신 스레드)와 `sample`(EDT)이 동시에 불리므로 모든 메서드가 `synchronized` 다.
시간을 인자로 받기 때문에 테스트에서 시간을 직접 넣어 결과를 정확히 확인한다.

## 5. 테스트

```
./gradlew build                                   # 전체 (컴파일 + 모든 테스트)
./gradlew test --tests 'mommy.client.net.*'       # 이 패키지만
```

화면 없이(headless) 돈다. 전체가 5초 안쪽.

| 테스트 | 확인하는 것 |
|---|---|
| `OpponentInterpolatorTest` | 빈 버퍼 null, 가운데 값, 첫 샘플 전, 각도 짧은 쪽, 순간이동, 미래 100ms 제한과 멈춤, 1초 넘으면 마지막 값, 1초 보관, 시간 역순 무시 |
| `ServerConnectionTest` | 테스트 안에 포트 0 가짜 서버(`ServerSocket`)를 열어 실제 소켓으로 확인 |
| ├ `connectThenLoginReachesServer` | connect → login 등이 서버에 그대로 도착 |
| ├ `serverMessagesArriveOnEdtAndBadLinesAreSkipped` | S→C 메시지 17종이 순서대로, **모두 EDT 에서** 리스너로. 사이에 넣은 이상한 줄 5개는 건너뛰고 연결 유지 |
| ├ `stateStreamSendsAbout30PerSecondAndStops` | 1초에 STATE 25~35개, 정지하면 더 안 옴 |
| ├ `stateStreamSkipsNullAndSwapsSource` | source 가 null 이면 안 보냄, 다시 부르면 source 만 바뀌고 타이머는 하나 |
| ├ `pendingStateIsAtMostOneAndAlwaysLatest` | 송신이 막힌 상황 흉내: 큐에 STATE 는 최신 1개만, 다른 메시지는 순서대로 |
| ├ `receivedStateGoesToInterpolatorNotListener` | 받은 STATE 는 리스너로 안 가고 `sampleOpponent` 로 나옴 |
| ├ `serverCloseCallsOnDisconnectedOnceOnEdt` | 서버가 끊으면 `onDisconnected` 가 EDT 에서 딱 한 번, 스레드 정리, 같은 객체로 다시 접속 가능 |
| ├ `userDisconnectDoesNotCallOnDisconnectedAndFlushesQueue` | `disconnect()` 면 알림 없음, 직전에 넣은 LEAVE 는 서버에 도착, 스레드 정리 |
| ├ `loginFailThenServerCloseStaysQuietWhenListenerDisconnects` | LOGIN_FAIL 뒤 서버가 바로 끊어도 "연결 끊김"이 "로그인 실패" 화면을 덮지 않음 |
| ├ `connectFailsFastWhenNobodyListens` | 아무도 없는 포트·범위 밖 포트면 바로 `IOException`(컨트롤러가 잡을 수 있게), 연결 전 송신·STATE 시작은 무시 |
| ├ `statsReportPerSecond` | 통계 한 줄 계산 |
| ├ `week12SendsGoOutAsExactLinesFromAnyThread` | 게임 루프 스레드의 SWITCH, EDT 의 MASH, FALL_OUT 이 `SWITCH\|gate2\|1`, `MASH`, `FALL_OUT\|2` 처럼 정확한 줄로 도착. 빈 장치id 는 안 보냄 |
| ├ `mashBurstOf40AllGoOutInOrderWhileStateStreams` | STATE 가 초당 30번 나가는 중에 MASH 40번(가운데 FALL_OUT 끼움)이 하나도 안 빠지고 순서대로 도착, 40번 부르는 데 EDT 를 거의 안 붙잡음 |
| ├ `pendingMashIsNeverMergedAndIsCappedWhenQueueBacksUp` | 송신이 막힌 상황 흉내: STATE 를 줄여도 MASH 는 그대로, 못 보낸 MASH 70개에서 멈추고 다른 메시지 자리는 남음 |
| ├ `week12MessagesArriveOnEdtWithValuesAndBadOnesAreSkipped` | 새 수신 8종이 올바른 값으로 **모두 EDT 에서**. 사이에 넣은 이상한 줄 15개(1/0 아님, NaN, 모르는 종류·이유, 범위 밖 체크포인트 등)는 건너뛰고 연결 유지 |
| ├ `everyDollUpdateReachesListenerInOrderOnEdt` | DOLL 30개를 몰아 보내도 네 종류 모두 하나도 안 빠지고 순서대로 EDT 에서 |
| └ `serverCloseDuringMashStillCallsOnDisconnectedOnce` | 연타 중 서버가 끊어도 `onDisconnected` 한 번, 끊긴 뒤 새 송신 3종은 무시, 스레드 정리 |

게임을 실제로 돌릴 때는 콘솔에 `[net]` 로그가 찍힌다. 등반 중에는 5초마다 통계가 나온다.

```
[net] 접속: 127.0.0.1:30000
[net] STATE 보냄 30.0/s (밀려서 버림 0), 받음 29.8/s, 평균 수신 간격 33.6ms
```

## 6. 발표 때 설명할 포인트

1. **스레드를 왜 나눴나** — `readUTF`·`writeUTF` 는 둘 다 막힐 수 있는 블로킹 호출이다. 수신·송신 스레드를 나누고,
   EDT·게임 루프는 큐에 넣기만 해서 네트워크가 느려도 화면과 물리가 멈추지 않는다.
2. **EDT 로 넘기기** — 수신 스레드는 해석까지만 하고 `SwingUtilities.invokeLater` 로 리스너를 부른다. Swing 이 스레드 안전하지 않아서이고,
   덕분에 컨트롤러는 락 없이 동작한다. 이상한 메시지는 수신 스레드에서 걸러져 로그만 남는다.
3. **STATE 는 최신 것만** — 위치는 최신 값만 의미가 있으므로, 밀린 STATE 는 버리고 1개만 기다리게 했다. 큐가 쌓여 지연이 계속 커지는 일을 막는다.
   `TCP_NODELAY` 로 작은 STATE 가 모이지 않고 바로 나가게 했다(10주차 실험은 localhost 라 차이가 거의 없었고, PC 두 대에서 다시 잴 예정).
4. **보간** — 100ms 늦게 그리는 대신 두 샘플 사이를 이어서 부드럽게. 각도는 짧은 쪽, 3m 넘는 순간이동은 건너뛰기,
   늦게 오면 100ms 까지만 예측. 시간을 인자로 받아 테스트로 숫자를 검증했다.
5. **끊김 처리** — 서버 종료·오류는 정리 후 한 번만 알리고, 사용자가 끊은 경우는 알리지 않는다. 테스트에서 가짜 서버로 직접 끊어 확인했다.
6. **12주차: 버리면 안 되는 메시지와 버려도 되는 메시지** — STATE 는 최신 1개만 남기지만 MASH·SWITCH 는 한 번 한 번이 의미가 있어 순서대로 다 보낸다.
   대신 MASH 가 70개(서버가 셀 수 있는 최대) 넘게 밀리면 그 뒤는 버려 다른 메시지 자리를 지킨다. 받는 쪽은 1/0·NaN·범위 같은 값을
   수신 스레드에서 검사해서 이상하면 건너뛰고, 컨트롤러에는 믿을 수 있는 값만 EDT 로 넘긴다.

## 7. 알려진 한계

- 보간 기준이 **받은 시각**이라, 네트워크가 잠깐 막혔다가 STATE 가 한꺼번에 몰려오면 그 구간은 거의 순간이동처럼 보인다.
  보낸 시각을 STATE 에 넣으면 더 정확해지지만 프로토콜 변경이 필요하다(팀장 결정 사항).
- 1초 넘게 끊긴 경우, 100ms 앞질러 멈춰 있던 위치에서 마지막으로 받은 위치로 (속도 × 0.1초만큼) 살짝 되돌아간다.
- 접속 시간 제한(5초)은 연결 단계에만 걸린다. 접속 뒤 서버가 응답 없이 멈추면(소켓은 열린 채) 알아채지 못한다(하트비트 없음).
