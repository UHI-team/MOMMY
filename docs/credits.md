# 출처와 라이선스

게임에 쓴 남의 코드·도구·생성물과 그 출처를 모아 둔다. 새 파일을 넣을 때마다 여기에 한 줄씩 더한다.

담당: 팀장 (발표 때 이 표를 그대로 보여 준다)

## 코드·라이브러리

| 무엇 | 어디에 | 출처 | 라이선스 |
|---|---|---|---|
| 조작·중력·충돌·카메라 블록 | `client/game/ScratchClimber` 등 (Java 로 옮김) | griffpatch, Scratch "Getting Over It v1.4" — <https://scratch.mit.edu/projects/389464290> | CC BY-SA 2.0 (자세한 대응표: `docs/gameplay.md`) |
| dyn4j 5.0.2 | 지형 볼록 분해·충돌 검사 (`TerrainCollider`) | <https://dyn4j.org> | BSD 3-Clause |
| OpenJFX 21 | 컷신 mp4 재생 (`FxSlideView`) | <https://openjfx.io> | GPL v2 + Classpath Exception |

네트워크(서버·클라이언트 소켓, 프로토콜, 방·게임 진행)는 모두 팀이 직접 짰다.

## 그림

- 게임 안의 캐릭터·인형·맵·장치 그림은 모두 Java2D 코드로 직접 그렸다(`client/ui/*Art`, `*Painter`).
- 인형·박사·아들 디자인은 Grok Imagine(xAI)으로 만든 캐릭터 시트를 참고했다(2026-11-26, 프롬프트: `docs/grok-prompts.md`).
- FNAF·Getting Over It 원작 그림·캐릭터·맵은 쓰지 않았다.

## 영상

- 컷신 영상은 Grok Imagine(xAI) 동영상으로 만들었다(2026-11-26, 팀원 허윤 계정). 컷별 Grok 주소: `팀프로젝트/제작/영상_컷목록.md`.
- 컷을 장면마다 이어 붙이고 자막(대사·내레이션)을 입혀 `video/<장면>.mp4` 9개로 만들었다(H.264 1280×720 30fps + AAC, 장면마다 -20 LUFS).
  편집 방법과 도구: `팀프로젝트/제작/영상/README.md`, `편집도구/`.
- 영상 속 효과음(비, 바람, 심장 소리, 비명 등)은 Grok 이 영상과 함께 만든 것이다.
- 2판(2026-11-26 저녁): 자막을 대사 위주로 고치고(박사 정체), 컷신 밑에 오르골 테마(`lobby` 곡)·드론(`climb1` 곡)을 깔고, FALL 점프스케어를 1.5초로 줄이고, PUSHED 를 9.5초로 줄였다. 편집만 했고 그림은 1판과 같다.
- 3판(2026-11-27): 대사를 실제 목소리(엄마·아빠·아이·앵커·경찰)로 넣고 자막도 같이 입혔다. PROLOGUE 를 새로 만들고(아들 배웅 → 경찰 전화 → TV 속보(가상 방송) → 빗속을 달림), STORY_2 사진과 PUSHED 를 다시 만들고, ENDING 에서 가게 창문 속 박사 컷을 뺐다.
  - 영상: Grok Imagine(xAI) + Higgsfield(Seedance 2.0 Mini, 말하는 9컷의 입 맞춤), 2026-11-27, 허윤 계정.
  - 목소리: Higgsfield TTS(ElevenLabs v4, Seed Audio), 2026-11-27, 허윤 계정. 컷별 작업 기록: `팀프로젝트/제작/컷신3판/작업/생성기록.md`.
  - 2판은 `팀프로젝트/제작/영상/이전판2/`, 1판은 `이전판/` 에 있다.
- 4판(2026-11-28, 지금 판): 정상 다음 장면 **DOOR**(문이 쾅 닫히고 어둠 속 "마미…?" 뒤 쇠스랑·식칼을 든 인형들과 해피 박사가 달려듦)를 새로 만들고, **ENDING 을 슬픈 엔딩**으로 바꿨다(엄마 오열, 아빠의 담배와 눈물 한 방울). FALL·PUSHED 는 영상 모델이 만든 소리에 섞인 영어 말소리를 지우고 한국어 목소리만 남겨 다시 뽑았다(화면은 같음). EPILOGUE 는 게임 흐름에서 빠진다. 같은 방식(Grok Imagine + 입 맞춤 컷만 Higgsfield Seedance 2.0 Mini, 목소리 Higgsfield TTS), 3판은 `영상/이전판3/`.

| 게임 파일 | 길이 | 장면 |
|---|---|---|
| `video/PROLOGUE.mp4` | 74.0초 | 아들 배웅("마미~ 다녀올게!"), 빈 의자, 경찰 전화, TV 속보(가상), 빗속을 달려 피자가게로 |
| `video/PIZZERIA.mp4` | 32.7초 | 불 꺼진 가게, "마미~"를 들은 엄마, 인형 선반과 박사 초상화, 무대 위 인형 |
| `video/FALL.mp4` | 38.1초 | 인형의 "마미~"와 점프스케어, 손끝으로 톡 밀려 추락, 바닥에서 깨어남 |
| `video/STORY_1.mp4` | 11.5초 | 크레용 그림, 아이 목소리 회상 |
| `video/STORY_2.mp4` | 7.8초 | 생일 사진 (새것 인형을 안은 아들, 뒤의 박사) |
| `video/STORY_3.mp4` | 11.5초 | 운동화 한 짝, "마미… 추워…", 아빠 "아빠가 간다." |
| `video/DOOR.mp4` | 33.9초 | 정상 다음: 뒷문으로 들어감, 문이 쾅 닫힘, 어둠 속 "마미…?"와 눈빛들, 무기를 든 인형들과 해피 박사가 덮쳐 옴 |
| `video/ENDING.mp4` | 25.8초 | 새벽, 밖으로 나온 엄마가 주저앉아 오열("우리 준이… 이제 어떡해…"), 아빠는 말없이 담배, 눈물 한 방울로 확대 |
| `video/PUSHED.mp4` | 9.7초 | 인형 연타 실패, 인형들이 항아리를 흔들어 맨 아래로 떨어뜨림 |

## 배경음악

Suno(<https://suno.com>) Pro 플랜, 모델 v6, 2026-11-26 생성, 팀원(허윤) 계정. 가사 없는 연주곡.
Pro 플랜으로 만든 곡은 만든 사람이 곡을 소유하고 상업적 사용도 할 수 있다는 것이 Suno 약관의 설명이다(무료 플랜은 비상업만). 제출 전에 최신 약관을 다시 확인한다.
게임에는 각 곡에서 반복 구간을 잘라 이음새를 이어 붙이고 음량을 맞춘 것(44.1 kHz 16비트 WAV)을 넣었다.

| 게임 파일 | 곡 제목 | 쓰는 곳 | 쓴 구간 |
|---|---|---|---|
| `sound/lobby.wav` | The Music Box's Secret | 접속·로비·대기실 | 0:37.3 ~ 1:21.8 반복 |
| `sound/climb1.wav` | Collapsed Stage | 등반 구간 1 (무너진 무대 밑) | 0:36.9 ~ 1:05.2 반복 |
| `sound/climb2.wav` | Dusty Storage Room | 등반 구간 2 (지하 창고) | 1:26.9 ~ 2:08.9 반복 |
| `sound/climb3.wav` | Ventilation Ducts | 등반 구간 3 (환풍구·배관) | 1:44.1 ~ 2:20.0 반복 |
| `sound/climb4.wav` | Fragile Glimmer | 등반 구간 4 (정상 직전) | 0:22.9 ~ 1:00.6 반복 |
| `sound/chase.wav` | Something Chases You | 박사의 인형 추격·스페이스 연타 | 0:49.6 ~ 1:37.4 반복 (조금 더 크게 -18 LUFS) |
| `sound/gameover.wav` | The Lullaby Ends | 떨어져서 게임오버 (한 번) | 0:14.3 ~ 0:17.3 |
| `sound/escape_dread.wav` | Escape Dread (2026-11-28) | 3D 탈출: 열쇠를 찾는 동안 | 0:18.4 ~ 1:00.6 반복 (끝 1.5초 크로스페이드, -20 LUFS, 44.1 kHz) |
| `sound/escape_chase.wav` | Escape Chase (2026-11-28) | 3D 탈출: 열쇠를 집은 뒤 해피 박사·인형 추격 | 0:53.7 ~ 1:27.6 반복 (170 BPM 24마디, -17 LUFS, 44.1 kHz) |

## 효과음

`gameover.wav`, `mommy.wav` 와 아래 파일을 빼면 효과음(심장 박동 등)은 코드로 합성한다(`client/ui/SoundSynth`). 파일이 없으면 합성 소리로 대신한다.

### "마미~" 목소리 (Higgsfield TTS, 2026-11-27, 허윤 계정)

| 파일 | 쓰는 곳 | 원본 |
|---|---|---|
| `mommy.wav` | 박사의 인형이 나타날 때 아들 목소리로 "마미~" (`doll_spawn.wav` 와 함께) | 영상팀 3판 `팀프로젝트/제작/영상/목소리/mommy_cold.wav` 의 1.3~4.75초 |

### Epidemic Sound (허윤 계정 구독, 2026-11-26 내려받아 잘라 씀)

| 파일 | 쓰는 곳 | 원본 제목 |
|---|---|---|
| `catch1~3.wav` | 인형에게 붙잡힌 순간 (인형별 비명 파일이 없을 때) | Designed, Stinger, Shocking Fat Jump Scare, Screaming / Metal Scare, Impact, Jumpscare, Horror, Variations / Jump Scare, Horror, Cinematic, Screech, Scream, Creepy (+ Doors, Metal, Garage, Aggressive, Slam) |
| `hit_metal1~3.wav` | 망치가 철판·철골·협동 장치에 닿음 | Tools, Hand, Hammer, Hit On Metal Plate |
| `hit_wood1~3.wav` | 망치가 나무에 닿음 | Tools, Hand, Hammer, Hitting, Wood 01 |
| `hit_rock1~3.wav` | 망치가 바위·콘크리트에 닿음 | Rocks, Impact, Hammer Against Rock 01 |
| `hit_box1~3.wav` | 망치가 종이 상자에 닿음 | Tools, Hand, Sledgehammer, Impact On Cardboard Box, Hard 01 |
| `btn_press.wav`, `btn_release.wav` | 버튼·발판을 누름/뗌 | Mechanical, Click, Push Button, Large |
| `gate_open.wav` | 셔터·철문 열림 | Doors, Metal, Garage Gate, Open & Close, Squeak, Rattle, Variations 03 |
| `gate_close.wav` | 셔터·철문 닫힘 | Doors, Metal, Garage, Aggressive, Slam |
| `lift_move.wav` | 화물 승강판 | Machines, Elevator, Old Service Elevator Moving 02 |
| `bridge_move.wav` | 접이식 다리 | Mechanical, Gears, Mechanical Movement, Heavy, Impact, Metallic, Steampunk 02 |
| `doll_spawn.wav` | 박사의 인형 등장 | Creatures, Ethereal, Ghost, Evil Child Laugh, Reversed, Reverb |

재질별 소리: 망치·몸이 닿은 곳의 지형 재질(MapData.terrainKinds)에 따라 `hit_재질` 을 고른다(`PotClimbGame.tagMaterials`). 세게 친 소리·튕김 소리도 같은 재질 파일을 쓴다.

### 3D 탈출 발소리·착지·팔 휘두르기 (Epidemic Sound, 허윤 계정 구독, 2026-11-29 내려받아 잘라 씀)

긴 녹음에서 한 걸음·한 번 치는 소리만 찾아 잘라(소리 크기가 확 오르는 지점 기준) 짧은 wav 로 만들었다.
발소리는 모두 같은 녹음 시리즈(구두, 가까이)라 재질이 바뀌어도 걸음 느낌이 이어진다. 카펫은 4 dB 작게 했다.

| 파일 | 쓰는 곳 | 원본 제목 |
|---|---|---|
| `step_wood1~6.wav` | 나무 바닥 걸음 (박사 방·무대·계단) | Footsteps, Human, Dress Shoes, Wood, Solid, Walk, Close |
| `step_tile1~6.wav` | 타일 바닥 걸음 (주방·화장실·홀) | Footsteps, Human, Dress Shoes, Tile, Walk, Close |
| `step_carpet1~6.wav` | 카펫 걸음 (파티룸·놀이방·로비) | Footsteps, Human, Dress Shoes, Carpet, Wood, Walk, Close |
| `step_concrete1~6.wav` | 콘크리트 걸음 (지하·창고·보일러실) | Footsteps, Human, Dress Shoes, Concrete, Walk, Close |
| `step_metal1~6.wav` | 금속 바닥 걸음 (냉동 창고) | Footsteps, Human, Dress Shoes, Metal, Resonant, Walk, Close |
| `step_gravel1~6.wav` | 자갈 걸음 (뒷골목) | Footsteps, Human, Dress Shoes, Gravel, Walk, Close |
| `land_wood1~3.wav` | 점프 착지: 나무 | Footsteps, Human, Dress Shoes, Wood, Solid, Jump, Land, Close |
| `land_tile1~3.wav` | 점프 착지: 타일 | Footsteps, Human, Dress Shoes, Tile, Jump, Land, Close |
| `land_carpet1~3.wav` | 점프 착지: 카펫 | Footsteps, Human, Dress Shoes, Carpet, Wood, Jump, Land, Close |
| `land_concrete1~3.wav` | 점프 착지: 콘크리트 | Footsteps, Human, Dress Shoes, Concrete, Jump, Land, Close |
| `land_metal1~3.wav` | 점프 착지: 금속 | Footsteps, Human, Dress Shoes, Metal, Solid, Jump, Land, Close |
| `land_gravel1~3.wav` | 점프 착지: 뒷골목 | Footsteps, Human, Dress Shoes, Cobblestone, Jump, Land, Close |
| `swing1~3.wav` | 좌클릭 팔 휘두르기 | Fight, Cloth, Arm Whoosh, Slower / Swooshes, Swish, Cloth Movement, Tracksuit, Short, Fast, Arm Swing, Kick 01 |
| `punch_wood1~3.wav` | 팔이 나무(탁자·문·선반)에 닿음 | Wood, Impact, Wood Floor, Fist Hit, Thud 01·02 / Wood, Impact, Hit, Table, Hard |
| `punch_metal1~3.wav` | 팔이 쇠(선반·냉동고·사슬)에 닿음 | Doors, Metal, Locker, Hit, Hard, Rattle, Singular Hits, Sanken |
| `punch_box1~3.wav` | 팔이 종이 상자에 닿음 | Objects, Container, Cardboard Box, Punch Or Kick / Cardboard Box, Punch Or Kick 02 / Cardboard Box, Impact 04 |
| `punch_wall1~3.wav` | 팔이 벽·타일·도자기에 닿음 | Fight, Impact, Wrestling, Impact, Brick Wall Reverb, Hand |
| `punch_soft1~3.wav` | 팔이 천·인형·공에 닿음 | Cloth, Impact, Hit Pillow, Hand |
| `punch_plastic1~3.wav` | 팔이 플라스틱 장난감에 닿음 | Plastic, Impact, Small, Hollow, Hit x1 / Plastic, Impact, Hollow, Resonate, Large 01·02 |

### 점프스케어 (Grok Imagine, 2026-11-26, 허윤 계정)

| 파일 | 내용 |
|---|---|
| `scare/{RABBIT,PORCELAIN,SLICE,ROLYPOLY}.jpg` | 인형 4종 점프스케어 영상의 마지막 프레임 (얼굴이 화면 가득) |
| `sound/scare_{종류}.wav` | 같은 영상의 소리 (앞 0.35초 무음 → 비명·금속성 스크리치) |

원본 영상(2.1초 mp4)은 `팀프로젝트/제작/점프스케어/` 에 있다. 게임에서는 그림 + 소리를 `CatchScare` 가 암전 → 덮침 → 떨림으로 움직인다.
