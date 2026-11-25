# 게임플레이 (항아리 등반 본체)

담당: 게임플레이팀(조작) · 패키지 `mommy.client.game` · 발표 담당: **허윤 (항아리 조작)**

## 0. 출처 (꼭 밝힘)

| 항목 | 내용 |
|---|---|
| 원본 | griffpatch, Scratch 프로젝트 **"Getting Over It v1.4"** — <https://scratch.mit.edu/projects/389464290> |
| 라이선스 | **CC BY-SA 2.0** (Scratch 공유 프로젝트 기본 라이선스. 출처 표시 + 같은 조건으로 공유) |
| 옮긴 범위 | Player 스프라이트 블록 중 **조작·중력·충돌·카메라** 계산 (마우스 → 망치, 하위 스텝 이동, 박힌 망치로 몸 밀기, momentum, 중력, 착지·미끄럼, 끼었을 때 빼내기, Get Scroll 카메라). 블록의 순서와 숫자를 그대로 Java 로 옮겼다 |
| 직접 만든 것 | 그림(캐릭터·배경·컷신), 맵, 사운드, 네트워크(서버·프로토콜·동기화), 게임 루프·스레드 구조, 충돌 검사 방식(그림 픽셀 대신 dyn4j 다각형), 60 Hz 보간, 손맛 조정 창, 테스트 |
| 쓰지 않은 것 | 원작 맵 그림 163장, 원작 소리 파일, 나레이터 대사, 클라우드 기록, 타이머 |
| 허락 | 교수님: 네트워크 외 부분은 가져와도 된다고 함 (출처를 밝히는 조건) |

원본 블록 코드를 하나씩 옮긴 Java 메서드에는 `// 원본: define hammer tick` 처럼 어느 블록인지 주석을 달았고,
옮긴 코드가 들어 있는 모든 클래스 맨 위 주석에 출처 한 줄을 적었다.

## 1. 클래스

| 클래스 | 역할 |
|---|---|
| `ScratchClimber` | **원본 블록을 옮긴 곳.** 몸·망치 상태(원본 변수 이름 그대로), 한 프레임 `frame()` = 원본 "All Broadcast Ticks" |
| `TerrainCollider` | 원본 `touching (Level)` 대신: 지형 다각형을 dyn4j 로 볼록 분해 → 격자 → dyn4j SAT 로 몸 상자·망치 머리 겹침 검사 |
| `CameraFollower` | 원본 `Get Scroll` 카메라 + 맵 경계 자르기 → `CameraView` |
| `PotClimbGame` | `ClimbGame` 구현. 60 Hz 루프 스레드, 원본 프레임은 초당 30번, 그 사이 보간, 마우스 → 무대 좌표, 체크포인트·정상 고정, 순간이동, 소리 훅 |
| `GameMaps` | 게임이 쓸 맵을 정하는 **단 한 곳** (`current()`) |
| `PizzeriaMap` | 임시 맵 (11주차에 옛 크기로 설계, 새 맵이 오기 전까지) |
| `ClimbSounds` | 소리 사건 이름 (원본에서 소리가 나던 자리) |
| `Tuning` / `TuningPanel` / `TuningWindow` | F8 손맛 조정 창 (기본값 = 원본 숫자) |
| `DebugRenderer` / `GameSandbox` | 개발용 그리기(몸 충돌 상자·망치·망치 목표) / 서버·UI 없이 조작만 해 보는 창 |

지운 것: 11주차 dyn4j 힘 방식 `ClimbWorld` 와 그 테스트(`GripTest`, `DirectControlTest`, `HammerControlTest`, `FullClimbTest`, `RouteClimbTest`, `ClimbBot`).

## 2. 원본 블록 ↔ Java 메서드

| 원본 블록 (Player 스프라이트) | Java (`ScratchClimber` 등) | 하는 일 |
|---|---|---|
| Game Loop 앞부분 (초기화) | `newGame()` | 망치를 몸 기준점에 두고 시작, `HAMMER AIR = 100`, `cox = 0`, `coy = 20`, MIN/MAX LEN 26/102 |
| Game Loop: `FRAME += 1`, All Broadcast Ticks | `frame(mouseX, mouseY)` | 한 프레임 = centre → Fix Collisions → Tick Player |
| when I receive **centre** | `centre()` | (원본: 충돌 검사용으로 레벨을 플레이어 근처로 옮김. 우리는 월드 좌표로 검사해서 할 일 없음) |
| when I receive **Fix Collisions** | `fixCollisions()` | fix player → fix hammer |
| define **fix player** / **fix hammer** | `fixPlayer()` / `fixHammer()` | 끼었으면 `fix` 표 순서로 1 px, 그다음 2 px 씩 옮겨 보기 |
| when I receive **Tick Player** | `tickPlayer()` | tick + 카메라 |
| define **tick** | `tick()` | 중력 → 마우스로 망치 목표 → 변화량·속도·길이 제한 → 하위 스텝 수 → move hammer |
| define **Extent** | `extent()` | 망치 길이 26 ~ 102 px |
| define **Gravity** | `gravity()` | `PLAYER SY += -1.3` (일반 구역만) |
| define **move hammer** | `moveHammer()` | 망치가 박혀 있으면 몸을 움직이고, 아니면 망치 먼저 |
| define **hammer wall?** | `hammerWall()` | 움직일 방향으로 망치를 1 px 밀어 보고 지형에 닿는지 |
| define **move player next** | `movePlayerNext()` | (박힌 망치) 몸을 반대로 움직이고 momentum |
| define **momentum** | `momentum()` | 몸 속도에 0.77 (망치가 아래면 1.0) 섞기 |
| define **move hammer first** | `moveHammerFirst()` | 하위 스텝 수만큼 hammer tick |
| define **hammer tick** | `hammerTick()` | 하위 스텝 하나: 망치 → 몸, ±1 px 비켜 보기, 착지, 미끄럼 |
| define **Hammer Impact** | `hammerImpact()` | 빠르게 떨어지다 모서리에 걸리면 옆으로 튕기기 |
| define **last contact** | `lastContact()`, `onFall()` | 닿은 높이 기억, 650 px 넘게 떨어졌으면 "Fall" |
| `touch = touching (player?, hammer?)` | `touchingPlayer()`, `touchingHammer()` → `TerrainCollider` | 지형과 겹치나 (반올림한 위치에서) |
| define **distance** | `dist()` | √(dx² + dy²) |
| define **t = Get Scroll** | `CameraFollower.getScroll()` | 카메라 이동량 (divide 1500, cap 40) |
| `sound_play ...` | `sound()` → `drainEvents()` → `PotClimbGame.setSoundHook` | 소리 대신 사건 이름 (9절) |

## 3. 한 프레임 처리 순서

```
 PotClimbGame 루프 (초당 60번)
  틱 0 ──▶ ScratchClimber.frame()  ← 원본 프레임 1   내놓는 값: 프레임 0~1 가운데
  틱 1 ──▶ (계산 없음)                              내놓는 값: 프레임 1
  틱 2 ──▶ ScratchClimber.frame()  ← 원본 프레임 2   내놓는 값: 프레임 1~2 가운데   ...

 frame(mouseX, mouseY)                        = 원본 All Broadcast Ticks
  ├ centre()
  ├ fixCollisions():  fixPlayer() → fixHammer()
  └ tickPlayer()
      ├ tick()
      │   ① gravity():            SY -= 1.3,  X 를 맵 안으로,  SY 는 -64 까지
      │   ② 망치 목표:           t = 0.4 × (마우스 − (망치 − 쥔 점))        ← 남은 거리의 40%
      │   ③ 변화량 제한:         |t − 지난 t| ≤ 40   (effort = 이 변화량)
      │      속도 제한:          |t| ≤ 50
      │      extent():           |망치 + t − 기준점| 을 26 ~ 102 로
      │   ④ 하위 스텝 수 n = ceil(max(|t|, |몸 속도 + t|))  (1 px 안팎씩 나눠 움직임)
      │   └ moveHammer(t/n, n)
      │       ├ 지난 프레임에 망치가 3 px 도 안 움직였으면 hammerWall(): 1 px 밀어 보기
      │       ├ 지형에 박혀 있다 ─▶ movePlayerNext(): 몸을 −0.5 × t/n 씩 n 번 (+몸 속도)
      │       │                      x, y 따로 막히면 그 방향 속도 0 → momentum()
      │       └ 아니면 ──────────▶ moveHammerFirst(): hammerTick() × n
      │                               망치 한 스텝 → 막히면 x−1, x+1 로 비켜 보기
      │                                 다 막히면 제자리 (빠르게 떨어지던 중이면 hammerImpact())
      │                               몸 한 스텝  → 막히면 x−1, x+1 로 비켜 보기(비탈 미끄럼)
      │                                 다 막히면 y 되돌리고 착지(clunk) 또는 옆으로 미끄러지기
      │   ⑤ last h dist = 이번 프레임 망치가 실제로 움직인 거리
      └ 카메라: _camera += GetScroll(쥔 점 − _camera, 1500, 40)
```

### 조작이 되는 원리 (발표용 요약)

- **마우스 = 망치 쥔 점에서 본 망치 위치.** 매 프레임 남은 거리의 40% 씩 간다(0.4). 변화량 40·속도 50 제한 때문에 홱 휘둘러도 한 프레임 이동에 한계가 있다.
- **망치가 허공에 있으면** 망치만 움직인다(몸은 중력으로만 움직임).
- **망치가 지형에 박혀 있으면**(지난 프레임에 거의 안 움직였고, 움직이려는 쪽으로 1 px 밀면 지형에 닿으면) 망치 대신 **몸이 반대로** 움직인다. 땅을 짚고 마우스를 내리면 몸이 올라가고, 턱에 걸고 당기면 몸이 끌려간다.
- **momentum**: 그렇게 움직인 거리 × 0.55 를 다음 프레임 속도로 섞어 남긴다(0.77, 망치가 몸 바로 아래면 1.0). 그래서 **빨리 밀면 튕겨 날아간다.**
- **하위 스텝**: 한 프레임 이동을 1 px 안팎으로 잘게 나눠 매번 지형을 검사한다. 최대 낙하(64 px/프레임)에도 얇은 판을 뚫지 않는다.
- **±1 px 비켜 보기**: 몸이 막히면 1 px 왼쪽·오른쪽으로 비켜 보고 빠지면 그쪽으로 0.7 씩 미끄러진다 → 가파른 비탈에서 미끄러지고 완만한 곳에서는 선다.
- **fix**: 그래도 끼면 다음 프레임 처음에 정해진 순서(`fix` 표)로 1~2 px 씩 옮겨 빼낸다.

## 4. 단위와 주기 변환

| | 원본 (내부) | 우리 (밖으로) | 변환 |
|---|---|---|---|
| 길이 | px (무대 480 x 360) | m | **m = px ÷ 40** (`GameConfig.SCRATCH_PX_PER_M`) |
| 시간 | 1 프레임 = 1/30 초 | 게임 루프 1/60 초 | 원본 프레임은 **두 루프 틱에 한 번**(초당 30번, 원본과 같은 속도) |
| 화면 값 | 프레임마다 뚝뚝 | 60 Hz | 두 원본 프레임 사이를 **직선 보간**해서 60 Hz 로 내놓음 (1/60 초 늦게 보임) |
| 속도 | px/프레임 | m/s | m/s = px/프레임 × 30 ÷ 40 |
| 마우스 | 무대 가운데 기준 ±240, ±180 | 패널 화면 px | 원본 1 px = 패널 높이/360 화면 px. `(화면 − 패널 가운데) ÷ 배율`, y 뒤집기, 무대 범위로 자르기 |
| 카메라 | `_camera x, y` (px) | `CameraView` | 가운데 = `_camera ÷ 40`, **pixelsPerMeter = 패널 높이 ÷ 9** (무대 세로 360 px = 9 m), 맵 밖을 비추지 않게 자름 |

`PlayerState` (네트워크·UI 로 나가는 값):

| 필드 | 값 |
|---|---|
| `x, y` | 몸 기준점 `PLAYER X, Y` ÷ 40 (기준점은 몸 상자 위쪽, 상자는 위 0.31 m · 아래 0.93 m) |
| `bodyAngle` | 항상 0 (원본은 몸이 회전하지 않음) |
| `hammerAngle`, `hammerLen` | 기준점에서 본 망치 머리 방향·거리 (망치 쥔 점은 기준점 위 0.5 m = `HAMMER_PIVOT_DY`) |
| `vx, vy` | `PLAYER SX, SY` × 30 ÷ 40 (m/s) |

## 5. 충돌 검사 (원본 `touching (Level)` 대신)

원본은 Scratch 가 그림 픽셀끼리 겹치는지 본다. 우리는 그림 대신 **모양**으로 본다. 제안서대로 물리 라이브러리 **dyn4j** 를 쓴다.

```
 MapData.terrain (m, 오목할 수 있는 단순 다각형)
   │ ×40 → px, 겹친 점·일직선 점 정리, 반시계로
   ▼
 볼록하면 그대로 / 오목하면 dyn4j 볼록 분해 (EarClipping → 안 되면 Bayazit → SweepLine)
   ▼
 볼록 조각들 → 64 px 격자 칸에 등록 (피자가게 맵: 61 조각)
   ▼
 검사: 몸 상자(16.75 x 49.62 px) / 망치 머리(8 x 8 px, 모서리 2 px 깎은 팔각형)를
       반올림한 위치에 놓고 → 걸친 칸의 조각만 → AABB 로 거르고 → dyn4j SAT(분리축 정리)
       겹친 깊이 > 0.000001 px 이면 "닿음" (모서리끼리 딱 붙은 건 안 닿음)
```

- **반올림한 위치에서 검사**: 원본도 반올림 위치가 같으면 이전 결과를 다시 쓰고(`sensePX`, `sameHX`), Scratch 픽셀 판정은 정수 격자에서 이뤄진다. 그래서 같은 방식으로 맞췄다. 덕분에 바닥에 선 몸이 1 px 씩 떨지 않는다(`landsOnTheFloorAndStaysStill` 테스트).
- 마지막 검사 위치·결과를 기억해 같은 자리 검사를 건너뛴다.
- 속도: 피자가게 맵에서 원본 프레임 하나 평균 **약 0.01 ms** (`framesAreFastOnTheRealMap`).

## 6. 원본과 다르게 한 점과 이유

| 원본 | 우리 | 이유 |
|---|---|---|
| 그림 픽셀 겹침 | dyn4j 볼록 분해 + SAT (반올림 위치) | 그림을 우리 것으로 바꾸므로 충돌 모양을 그림과 떼어 냄. 제안서의 물리 라이브러리 사용 |
| 망치 머리 8x8 둥근 사각형 그림 | 모서리 2 px 깎은 팔각형 | 다각형으로 근사 |
| PLAYER X 를 −1000 ~ 5480 으로 자름 | 맵 너비 0 ~ 너비로 자름 | 원작 맵 크기 숫자라서 |
| 우주(Y > 16000)·행성(Y ≥ 11990) 중력 | 뺌 | 우리 맵에 그런 구역이 없음 |
| PLAYER Y < −180 이면 게임 끝 | 시작 위치로 돌려보냄 | 우리 게임은 협동이라 끝내지 않음 |
| 카메라 `CAMERA = round(_camera)`, `CAMERA Y ≥ 0` | 반올림 안 함, 맵 네 변 밖을 비추지 않게 자름 | 60 Hz 로 부드럽게, 맵 밖이 안 보이게 |
| 30 프레임/초 그대로 그림 | 30 Hz 계산 + 60 Hz 보간 | 우리 게임 루프·화면은 60 Hz |
| 소리 재생, 나레이터, 타이머, 클라우드, 개발자 비행 키(W) | 뺌. 소리 자리는 사건 이름으로 남김 | 소리·연출은 다른 팀이 직접 만듦 |
| 그림에만 쓰는 변수 `touch x/y`, `last mouse x/y`, `DEBUG` | 뺌 | 아무도 읽지 않음 |
| 순간이동 없음 | `teleport()` 추가 (속도 0, 떨어짐 기록 새로) | 끌어올려주기(HELP_RESULT)·디버그 키 |
| 정상 도착 개념 없음 | 정상 체크포인트에 닿으면 그 단 위에 세우고 멈춤 | 우리 게임 규칙 |

원본의 이상한 부분(예: `hammer tick` 끝의 `lpsx / d2 < -0.7` 은 아마 `lpsy` 의 오타)도 **그대로** 두었다. 고치면 원본과 손맛이 달라진다.

## 7. 맵·체크포인트·정상·디버그 키

- **맵 바꾸는 곳**: `GameMaps.current()` 한 줄. 지금은 `PizzeriaMap.create()`, 맵팀의 새 맵이 오면 `mommy.client.game.map.BasementCliffMap.create()` 로 바꾼다.
- `PizzeriaMap` 은 11주차 옛 크기로 설계한 임시 맵이다(계단 1.0~1.5 m). 캐릭터가 원본 크기(몸 1.24 m, 망치 0.65~2.55 m)로 바뀌어서 시작·체크포인트 높이만 새 몸 상자에 맞췄다.
  (시작 y = 바닥 + 0.9265 + 1 px, 체크포인트 y = 단 윗면 + 0.8765)
- **체크포인트**: 몸 기준점 y ≥ 체크포인트 y 면 도착. 판정은 원본 프레임마다(1/30 초). 여러 개를 한 번에 넘으면 번호 순서대로 하나씩 `onCheckpointReached(i)`.
- **정상**: 지금 x 에서 정상 높이 근처에 설 수 있으면(1 m 안에서 몸이 빠지고 2 m 안에 바닥이 있으면) 그 자리, 아니면 체크포인트 자리에 바닥 바로 위로 내려놓고 멈춘다. 이후 마우스·순간이동·F9/F10 무시(`isAtSummit()` = true).

| 키 | 동작 |
|---|---|
| F8 | 손맛 조정 창 |
| F9 | 다음 체크포인트 위 `(x, y + 0.5)` 로 순간이동 |
| F10 | 시작 위치로 순간이동 (도착 기록은 그대로) |
| R / Esc | (`GameSandbox` 만) 처음부터 / 끝내기 |

## 8. 손맛 조정 값 (F8)

기본값은 모두 원본 숫자다. [원본 그대로] 를 누르면 전부 원래대로 돌아간다. [저장] = 실행 폴더의 `tuning.properties`(다음 실행 때 자동으로 불러옴, 예전 버전 키는 무시).
슬라이더를 움직이면 다음 원본 프레임(1/30 초 뒤)부터 적용된다. 값은 그 PC 의 내 캐릭터에만 적용된다.

| 묶음 | 슬라이더 (`Tuning.Param`) | 원본 블록 | 원본 값 | 뜻 |
|---|---|---|---|---|
| 망치 | 망치 따라가기 `FOLLOW` | tick | 0.4 | 남은 거리의 몇 %를 한 프레임에 가나 |
| 망치 | 휘두름 변화량 제한 `MAX_CHANGE` | tick | 40 px | 한 프레임에 움직임이 바뀔 수 있는 양 |
| 망치 | 망치 속도 제한 `MAX_SPEED` | tick | 50 px/프레임 | 한 프레임 최대 이동 |
| 망치 | 몸 밀어내기 배율 `PUSH_BACK` | move hammer | 0.5 | 박힌 망치일 때 몸이 반대로 움직이는 배율 |
| 몸 튕기기 | 밀어낸 속도 남기기 `MOMENTUM` | move player next | 0.55 | 움직인 거리 → 다음 속도 |
| 몸 튕기기 | 속도 섞기 `MOMENTUM_BLEND` | momentum | 0.77 | 새 속도를 받아들이는 비율 |
| 몸 튕기기 | 망치가 아래일 때 섞기 `MOMENTUM_BLEND_DOWN` | momentum | 1.0 | 장대 짚기 때 |
| 몸 튕기기 | 모서리 튕김 `IMPACT` | Hammer Impact | 0.3 | 모서리에 걸렸을 때 옆으로 튕기는 세기 |
| 중력·미끄럼 | 중력 `GRAVITY` | Gravity | 1.3 px/프레임² | 매 프레임 아래로 빨라지는 양 |
| 중력·미끄럼 | 최대 낙하 속도 `MAX_FALL` | tick | 64 px/프레임 | 낙하 속도 한계 (= 48 m/s) |
| 중력·미끄럼 | 비탈 미끄럼 `SLIDE` | hammer tick | 0.7 | ±1 px 비켜 빠질 때 붙는 옆 속도 |

고정값(슬라이더 없음): 망치 길이 26~102 px, 망치 쥔 점 (0, 20), 카메라 1500/40, `fix` 표, 착지 0.7·0.2, 미끄럼 0.3+0.7t·0.5, 떨어짐 650 px.

## 9. 소리 사건 (`PotClimbGame.setSoundHook`)

원본에서 `sound_play` 하던 자리에서 원본 조건 그대로 `(이름, 세기 0~1)` 로 부른다. 게임 루프 스레드에서 락 밖에서 부르고, 훅의 예외는 무시한다.
한 원본 프레임에 같은 이름은 한 번만(가장 센 값). 원본 소리 파일은 쓰지 않는다. 재생은 팀장이 통합 때 UI `SoundManager` 에 연결한다. 이름 상수: `ClimbSounds`.

| 이름 | 원본 소리 | 원본 블록 · 조건 | 세기 |
|---|---|---|---|
| `hit` | hit_fabricb_1~5 | hammer tick: 망치가 지형에 막힘, effort > 2, 5 프레임 간격 (`last touch`) | effort/20 |
| `hardhit` | hardhit_fabricb_1~4 | hammer tick: 망치가 지형에 막힘, effort > 10, 5 프레임 간격 | effort/40 |
| `clunk` | newclunk1~5 | hammer tick: 몸이 거의 수직(속도 방향 y < −0.7)으로 빠르게(SY < −4) 착지 | −SY/30 |
| `scrape` | newscrape1~5 | hammer tick: 몸이 막혔는데 착지는 아님, 속도 > 6 px/프레임 (비비며 미끄러짐) | 속도/30 |
| `impact` | scrape_plastic_1~4 | Hammer Impact: SY < −16 으로 떨어지다 망치가 모서리에 걸려 튕김, 5 프레임 간격 | −hvy/8 |
| `whoosh` | whu1~6 | hammer wall?: 박힌 망치로 세게 밂(effort > 17, 직전 < 18), 망치가 멀리 뻗음(\|HX−PX\| > 40) | effort/40 |
| `jump` | jump1~5 | hammer wall?: 위와 같은데 망치가 가까움 | effort/40 |
| `fall` | (broadcast Fall → 나레이터) | last contact: 마지막으로 닿은 높이보다 650 px(16.25 m) 넘게 아래에서 닿음 | 떨어진 거리/1300 |
| `splash` | Small_Splash_Audio | move hammer: 몸 기준점이 −43 px(맵 바닥 아래 1.08 m) 선을 처음 넘음 | 1 |

(`effort` = 이번 프레임 마우스 휘두름 변화량 px, `hvy` = 몸 속도 y + 망치 이동 y)

## 10. 게임 루프와 스레드

```
 EDT(UI)                     게임 루프 스레드 "game-loop" (초당 60번)            그리는 쪽(EDT)
 ───────                     ─────────────────────────────────────────          ─────────────
 setMouseScreenPosition ──▶ volatile 마우스 ─┐
 setViewportSize        ──▶ volatile 화면크기 ┤
 teleport / keyPressed  ──▶ 요청 저장 ───────┤  ① 맡겨 둔 요청 처리(순간이동, F9/F10)
                            (멈춰 있으면 바로) │  ② 짝수 틱: 마우스 → 무대 좌표 → frame(), 소리 모으기,
                                              │            체크포인트·정상, 맵 밖이면 시작 위치로
                                              │  ③ 두 프레임 사이 보간 → 불변 PlayerState·CameraView 를
                                              └─    volatile 필드에 새로 넣기 ───────────────▶ getLocalState()
                                                 ④ (락 밖) onCheckpointReached, 소리 훅, repaint 훅  getCamera()
```

- 고정 간격 1/60 초. 10 틱 넘게 밀리면 몰아서 따라잡지 않고 지금부터 다시 센다.
- 생명 주기: `setup(role)` → `resume()` → `pause()`(컷신) → `resume()` → `shutdown()`(여러 번 안전). `setup` 을 다시 부르면 이전 루프를 먼저 정리한다.
- `ScratchClimber` 는 락(`lock`)을 잡은 채로만 만진다. EDT 의 `teleport`·`keyPressed` 는 루프가 돌면 요청만 저장, 멈춰 있으면 바로 반영.
- 읽는 쪽은 매 틱 새로 만든 불변 객체를 volatile 로 읽기만 하므로 아무 스레드에서 불러도 안전하다.

## 11. 테스트 방법

`./gradlew build` (또는 `./gradlew test`). 화면 없이 돈다. 계산은 `ScratchClimber.frame()`(원본 프레임 하나)이나
`PotClimbGame.stepOnce()`(60 Hz 루프 틱 하나)·`stepFrames(n)` 으로 직접 돌려 **결정적**이다. 마우스는 `setStageMouse()`(무대 좌표) 또는 `setMouseScreenPosition()`(화면 좌표)로 스크립트한다.
조작 확인용 작은 지형은 `TestTerrain`(px 로 적는 바닥·1 m 턱·체크포인트 탑)에 있다.

| 테스트 | 확인하는 것 |
|---|---|
| `ScratchClimberTest` | 허공에서 망치가 프레임마다 남은 거리의 40% 씩 감 · 변화량 40 / 속도 50 / 길이 26~102 · 바닥에 박힌 망치 + 마우스 60 아래 → 몸 53.5 px 위 · 벽에 박힌 망치 + 마우스 40 오른쪽 → 몸 39.5 px 왼쪽 · 같은 거리를 빨리 밀면 110.7 px, 천천히 밀면 66.4 px 튀어 오름(momentum) · 중력 1.3 씩, 최대 64 · 착지 후 떨지 않음 · 몸이 벽·4 px 판을 안 뚫음 · 망치가 지형을 안 뚫음 · 끼면 fix 로 빠져나옴 · 60° 비탈은 미끄러지고(252 px) 20° 는 섬(0 px) · **스크립트 마우스로 1 m 턱 오르기** · 소리 사건 · 속도 |
| `PotClimbGameTest` | 시작 자리에 섬 · **30 Hz 계산 / 60 Hz 보간** · 화면 → 무대 마우스 변환 · 체크포인트 순간이동·순서대로 콜백 · 정상 고정(그 자리 / 허공이면 체크포인트 자리) · F9/F10 · 맵 밖 → 시작 위치 · 카메라(9 m, 경계, 40 px/프레임 따라감) · 소리 훅(예외 무시) · **화면 마우스로 1 m 턱 오르기(전체 경로)** · 샌드박스 그림 |
| `TerrainColliderTest` | 오목 다각형 볼록 분해 결과가 원래 모양과 같은지(Area 로 검사한 정답과 비교) · 몸 상자 비대칭 오프셋 · 맞닿음은 안 닿음 · 곡선 모양 펴기 · 공통 상수 = 원본 숫자 |
| `CameraFollowerTest` | Get Scroll 값(3 px 이하 0, 최대 40, sin 곡선) · 지나치지 않고 따라감 · 9 m 화면, 맵 경계 |
| `TuningTest` | 기본값 = 원본 숫자 · 다음 프레임부터 적용 · 슬라이더 범위 · [원본 그대로] · 저장·불러오기(옛 키 무시) · 패널 그림 |
| `PizzeriaMapTest` | 체크포인트 순서 · 시작·체크포인트 자리에 몸 상자가 들어감, 아래에 단 · `GameMaps.current()` 가 쓸 수 있는 맵 |
| `GameLoopLifecycleTest` | 실제 스레드: 초당 약 60틱, pause/resume/shutdown 반복, 콜백 스레드, 콜백 예외, 여러 스레드 동시 읽기 |

그림은 `build/gameplay/` 에 PNG 로 남는다: `climb_1m_ledge.png`(턱 오르기 궤적), `climb_1m_ledge_game.png`(같은 걸 화면 마우스로), `sandbox_view.png`, `tuning_panel.png`, `map_overview.png`.

직접 해 보기: `./gradlew runSandbox` (흰 동그라미 = 망치 목표, 주황 상자 = 몸 충돌 상자).

## 12. 발표 포인트 (허윤)

1. **출처를 밝히고 원본을 그대로 옮겼다**: 조작·중력·충돌은 griffpatch 의 Scratch "Getting Over It v1.4"(CC BY-SA 2.0). 블록 이름 ↔ Java 메서드 대응표(2절)를 보여 주고, `hammer tick` 하나를 블록과 Java 로 나란히 비교한다.
2. **조작의 핵심 세 줄**: 망치는 마우스 쪽으로 40% 씩 → 박혀 있으면 대신 몸이 반대로 → 움직인 거리의 0.55 배가 속도로 남아 튕긴다(3절).
3. **Scratch → Java 로 바꿀 때 푼 문제**: 픽셀 충돌 → dyn4j 볼록 분해 + SAT(반올림 위치로 원본과 같은 판정), px·30 Hz → m·60 Hz(두 틱에 한 번 계산 + 보간), 무대 마우스 좌표 → 패널 좌표 변환(4·5절).
4. **스레드 안전**: 계산은 게임 루프 스레드 하나만, 다른 스레드는 요청을 맡기거나 불변 스냅샷을 읽기만. 네트워크 송신(초당 30번)도 같은 스냅샷을 읽는다. 각자 자기 캐릭터만 계산하니 두 PC 결과가 어긋날 일이 없다.
5. **테스트로 증명**: 스크립트로 마우스를 움직여 1 m 턱을 실제로 오른다(`build/gameplay/climb_1m_ledge.png`). 원본 숫자(40%, 40, 50, 1.3, 64…)를 하나하나 테스트로 확인한다.

## 13. 알려진 한계 · 통합 메모

- `PizzeriaMap` 은 옛 크기용 임시 맵이라 그대로 오르기 어려울 수 있다(계단은 1.0~1.5 m 라 오를 만하지만 굴뚝 간격은 확인 안 함). 새 맵이 오면 `GameMaps.current()` 만 바꾼다.
- `PlayerState` 주석(공통 코드)은 아직 "항아리 중심, 몸통 회전"으로 적혀 있다. 지금 값은 몸 기준점, `bodyAngle = 0`. 망치가 걸린 채 빠르게 떨어지면 `hammerLen` 이 한 프레임 동안 최대 길이(2.55 m)를 넘을 수 있다(원본과 같음).
- 원본은 망치 목표 자리에 커서 그림(Cursor 스프라이트)을 그린다. UI 에서 같은 걸 그리려면 `ClimbView` 에 무대 마우스 값을 내놓는 메서드가 필요하다(지금은 샌드박스만 `currentStageMouse()` 로 그림).
- 사람 손으로 직접 해 본 손맛 확인은 아직이다(창을 띄울 수 없는 환경). 숫자는 원본 그대로라 원작과 같은 느낌이어야 한다.
