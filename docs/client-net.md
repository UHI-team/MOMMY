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
| └ `statsReportPerSecond` | 통계 한 줄 계산 |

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

## 7. 알려진 한계

- 보간 기준이 **받은 시각**이라, 네트워크가 잠깐 막혔다가 STATE 가 한꺼번에 몰려오면 그 구간은 거의 순간이동처럼 보인다.
  보낸 시각을 STATE 에 넣으면 더 정확해지지만 프로토콜 변경이 필요하다(팀장 결정 사항).
- 1초 넘게 끊긴 경우, 100ms 앞질러 멈춰 있던 위치에서 마지막으로 받은 위치로 (속도 × 0.1초만큼) 살짝 되돌아간다.
- 접속 시간 제한(5초)은 연결 단계에만 걸린다. 접속 뒤 서버가 응답 없이 멈추면(소켓은 열린 채) 알아채지 못한다(하트비트 없음).
