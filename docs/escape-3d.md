# 3D 탈출 (ESCAPE) — 3D 1인칭 팀 문서

정상에서 항아리를 깨고 `DOOR` 컷신(문이 쾅 닫힘)이 끝나면, 두 사람은 1인칭 3D로 낡은 "해피 피자" 건물 안에 갇힌다.
열쇠를 찾아 동쪽 복도 끝 비상구 문을 열고 둘 다 뒷골목으로 나가면 슬픈 `ENDING`.
메시지 표는 [protocol.md 8장](protocol.md#8-3d-탈출-escape--3d-1인칭-팀).

## 조작

| 키 | 하는 일 |
|---|---|
| 화면 클릭 | 마우스 잡기 → 마우스로 둘러보기 (커서 숨김, 가운데로 되돌림) |
| Esc | 마우스 풀기 (채팅 중이면 채팅 닫기) |
| W A S D / Shift | 이동 / 달리기 (걷기 3.0, 달리기 5.2 m/s) |
| E | 열쇠 줍기 · 출구 문 열기 (가까이 가면 화면 가운데 아래에 안내) |
| Enter | 채팅 (상대 화면에서 내 머리 위 말풍선) · 1 "여기!" · 2 "기다려!" |
| [ ] | 마우스 감도 낮추기·높이기 |
| F4 | 마우스 방식 바꾸기: 가운데 고정(기본) ↔ 가장자리 회전 |
| ← → ↑ ↓ | 키로 돌기 (마우스가 불편할 때) |
| M / F3 | 소리 끄기·켜기 / 초당 장수·좌표 |

## 구조

```
common/escape/   EscapeMap (1 m 격자 2층 + 비탈 계단, 소품·전등·열쇠 후보 8·출구 문·뒷골목·추격자 출발 자리)
                 EscapeRules (거리·빠르기 숫자), FpsState (x, y, z, yaw, pitch)
server/          EscapePhase (Room 을 모르는 판정: start / handle / tick / playerLeft), EscapeChase (인형·해피 박사)
client/fps/      EscapeGame   내 몸·열쇠·문·추격자 상태, E 판단 (JavaFX 모름 → 테스트 가능)
                 FpsPhysics   축별 AABB 충돌(벽 칸·소품), 계단 비탈
                 FpsInterpolator  상대 FSTATE 100ms 보간
                 EscapePanel  SwingClientUi 의 ESCAPE 카드: JFXPanel + 한글 채팅 칸 + 키·마우스
                 EscapeView   JavaFX SubScene(3D) + HUD, AnimationTimer 프레임 루프
                 WorldMeshBuilder / WorldAssets / SurfaceArt / DollModel  맵 → 메시 + 구운 빛 텍스처
                 Models3D     상대 사람·추격자·열쇠·문 모형,  MouseLook  마우스 잡기
                 EscapeTestMode  혼자 시험·캡처·확인 도구
```

- **빛**: JavaFX 3D(맥 ES2)는 물체 하나에 실시간 조명을 3개까지만 쓴다. 전등이 스무 개가 넘어서, 전등 빛은 맵 텍스처에
  미리 구워(selfIlluminationMap) 넣고 실시간 조명은 내 손전등·상대 손전등(SpotLight) + 은은한 주변광만 쓴다.
  굽기는 앱이 켜질 때 배경 스레드에서 1초 안쪽(M4 0.6~1.0초). 벽 칸으로 빛이 가려지고 문틈으로 새어 나온다.
- **그리기 호출**: 맵 전체(방·계단·소품·장식 인형 수백 개)가 층마다 메시 하나라 두 번뿐. 움직이는 것(상대·추격자·열쇠·문)만 따로.
- **충돌**: 몸 = 반 너비 0.3 m 정사각형 기둥. x 로 먼저, z 로 다음에 움직이며 겹친 벽 칸·소품 상자 면에 붙인다(벽을 따라 미끄러짐).
  계단은 디딤판으로 그리지만 몸은 비탈을 따라 부드럽게 오르내린다. 발 높이 -1.8 m 위면 1층 격자, 아래면 지하 격자.
- **마우스**: 클릭하면 커서를 숨기고 가운데에서 22% 넘게 벗어나면 **JavaFX Robot** 으로 가운데로 되돌린다.
  맥에서 패키지 앱(`open MOMMY.app`)은 AWT Robot 이 손쉬운 사용 권한 없이는 커서를 못 옮기지만(0/5) JavaFX Robot 은 된다(3/3).
  처음 세 번 실제로 옮겨졌는지 보고 JavaFX → AWT → 가장자리 회전 순으로 내려간다.

## 혼자 시험·확인

```
scripts/escape-test.sh             # 서버 없이 3D 건물로 (진짜 EscapePhase 를 안에서 돌림)
scripts/escape-test.sh DAD         # 아빠 자리에서
scripts/escape-test.sh shots       # build/escape-shots/ 에 화면 15장 + 창 크기별 초당 장수
```
개발 키: F5 열쇠 자리 바꿔 새 판 · F6 유령 상대(나를 따라옴, 둘 다 나가야 탈출) · F7 불 켜기 · F8 추격 켜기/끄기 ·
F9 열쇠 앞으로 · F10 시작 자리 · F11 출구 문 앞 · F12 화면 PNG 저장.
`./gradlew test` 를 하면 평면도 `build/escape-shots/map_F1.png`, `map_B1.png` 도 새로 그린다.

패키지에서 마우스 확인(맥): `scripts/package.sh` 로 만든 zip 을 풀고
`open -n -W MOMMY.app --args --escape-mouse-check /tmp/mouse.txt` (또는 `--escape-robot-check`).
터미널·Claude 에서 바로 실행한 JVM 은 그 앱의 권한을 물려받아 결과가 다르므로 꼭 `open` 으로 띄운다.

## 성능 (2026-11-28, Apple M4, 레티나 2배, `--escape-shots` 측정)

| 창 (실제 픽셀) | JavaFX | 창에 그려진 것 |
|---|---|---|
| 1024×692 (2048×1384) | 60 | 60 |
| 1280×732 (2560×1464) | 60 | 60 |
| 1600×932 (3200×1864) | 60 | 60 |
| 1920×1052 (3840×2104) | 57~59 | 56~59 |

jpackage 패키지(scripts/package.sh 의 jlink 모듈 목록) 안에서도 같은 숫자. M1·윈도우 노트북은 사람이 확인해야 한다
(F3 로 초당 장수가 보인다). JFXPanel 은 그린 그림을 Swing 으로 복사하므로 창이 클수록 무겁다.
