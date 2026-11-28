# 3D 탈출 (ESCAPE) — 3D 1인칭 팀 문서

정상에서 항아리를 깨고 `DOOR` 컷신(문이 쾅 닫힘)이 끝나면, 두 사람은 1인칭 3D로 낡은 "해피 피자" 건물 안에 갇힌다.
열쇠를 찾아 동쪽 직원 휴게실의 비상구 문을 열고 둘 다 뒷골목으로 나가면 슬픈 `ENDING`.

건물 (72×48 m, 평면도는 `./gradlew test` 뒤 `build/escape-shots/map_F1.png`·`map_B1.png`)
- 1층: 정문 로비(시작, 오락기·경품 진열장) → 큰 식당 홀(탁자·깃발 장식) → 무대(커튼·마스코트, 무대 뒤 문) / 북쪽 긴 복도에
  파티룸 둘·놀이방·막다른 복도(끝에 인형 진열장)·상자 미로 창고·박사 방·화장실 / 동쪽 주방 → 직원 휴게실(출구), 계단참 옆 좁은 직원 통로.
  출구로 가는 길은 둘(홀 → 주방 → 휴게실, 북쪽 복도 → 직원 통로 → 휴게실).
- 지하: 고리 모양 복도, 선반 미로 인형 창고, 박사의 작업실, 냉동 창고, 보일러실, 전기실, 서쪽 막다른 굴과 골방.
- 열쇠 후보 13곳(1층 7·지하 6). 장식 인형 약 250개(둥근 메시, 층마다 한 덩어리).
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
                 DecorDolls   장식 인형 수백 개를 둥근 메시 몇 덩어리로 (전등 밝기는 인형마다 4단계로 구움)
                 Models3D     열쇠·출구 문·상대 손전등,  MouseLook  마우스 잡기
client/fps/model/ Characters  사람·인형·박사 고르기: 3D 모델 > 스프라이트 > 둥근 대체 모형 (RigCharacter)
                 ModelLoader  GLB(glTF 2.0)·OBJ+MTL 읽기 (외부 라이브러리 없이), MeshKit 회전체·캡슐·도넛 메시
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

## 캐릭터 모델

- **지금 쓰는 것: 영상팀 AI 3D 모델 7종** (엄마 1.60·아빠 1.75·토끼 1.90·도자기 아기 1.00·슬라이스 1.50·오뚝이 1.10·박사 1.85 m, 각 약 1만 삼각형).
  엄마·아빠는 상대 플레이어 모습, 인형·박사는 추격자. 서 있기 1장 + 달리기 한 바퀴 12장(정지 메시)을 바꿔 끼운다
  (원래 속도: 사람 5.2 m/s·박사 4.3·인형 2.9 m/s 로 움직일 때 25장/초, 느리면 그만큼 느리게). 오뚝이는 서 있기 하나를 코드로 통통 튀기며 기우뚱.
- **무기는 3D 팀이 둥근 메시로 만들어 오른손에 붙인다**: 토끼 쇠스랑, 도자기 아기·슬라이스 식칼, 박사 큰 재단 가위(벌렸다 닫음), 엄마·아빠 손전등.
  오른손 자리는 서 있기 모습에서 찾은 손 점의 UV 로 프레임마다 같은 자리를 찾아 미리 저장했다(모든 프레임이 같은 UV).
- **용량**: 영상팀 원본(캐릭터당 17~20 MB, 프레임마다 텍스처)을 `model.mbin`(모양만, 위치 16비트, 같은 UV·면은 한 번) + `texture.jpg`(1024) 로 줄였다.
  일곱 종 + 박사 점프스케어가 jar 안에서 6.8 MB. 다시 만들기(새 모델이 오면):
  `./gradlew compileTestJava` 뒤 `java -cp build/classes/java/main:build/classes/java/test mommy.client.fps.model.ModelPacker <제작/3D모델> src/main/resources/mommy/client/fps/model`
- 고르는 순서 (`model/Characters`): `fps/model/<이름>/model.mbin` → `idle.glb`·`run_NN.glb`(또는 `.obj`, `model.properties`) → 스프라이트 `fps/sprite/<종류>_0..2.png`
  → 코드로 만든 둥근 대체 모형(`RigCharacter`). GLB 로더는 노드 변환·텍스처까지 읽고 뼈대·애니메이션 트랙은 안 읽는다(프레임별로 구운 파일을 쓴다).
- 박사 점프스케어: `ui/scare/DOCTOR.jpg` + `ui/sound/scare_DOCTOR.wav` (영상팀, 다른 인형과 같은 형식).

## 혼자 시험·확인

```
scripts/escape-test.sh             # 서버 없이 3D 건물로 (진짜 EscapePhase 를 안에서 돌림)
scripts/escape-test.sh DAD         # 아빠 자리에서
scripts/escape-test.sh shots       # build/escape-shots/ 에 화면 25장 + 창 크기별 초당 장수
```
개발 키: F5 열쇠 자리 바꿔 새 판 · F6 유령 상대(나를 따라옴, 둘 다 나가야 탈출) · F7 불 켜기 · F8 추격 켜기/끄기 ·
F9 열쇠 앞으로 · F10 시작 자리 · F11 출구 문 앞 · F12 화면 PNG 저장.
`./gradlew test` 를 하면 평면도 `build/escape-shots/map_F1.png`, `map_B1.png` 도 새로 그린다.

패키지에서 마우스 확인(맥): `scripts/package.sh` 로 만든 zip 을 풀고
`open -n -W MOMMY.app --args --escape-mouse-check /tmp/mouse.txt` (또는 `--escape-robot-check`).
터미널·개발 도구에서 바로 실행한 JVM 은 그 앱의 권한을 물려받아 결과가 다르므로 꼭 `open` 으로 띄운다.

## 성능 (2026-11-28, Apple M4, 레티나 2배, `--escape-shots` 측정)

| 창 (실제 픽셀) | JavaFX | 창에 그려진 것 |
|---|---|---|
| 1024×692 (2048×1384) | 60 | 60 |
| 1280×732 (2560×1464) | 60 | 60 |
| 1600×932 (3200×1864) | 60 | 60 |
| 1920×1052 (3840×2104) | 57~59 | 56~59 |

jpackage 패키지(scripts/package.sh 의 jlink 모듈 목록) 안에서도 같은 숫자. M1·윈도우 노트북은 사람이 확인해야 한다
(F3 로 초당 장수가 보인다). JFXPanel 은 그린 그림을 Swing 으로 복사하므로 창이 클수록 무겁다.
