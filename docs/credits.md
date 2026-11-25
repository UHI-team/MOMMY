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
- 영상 속 효과음(비, 바람, 심장 소리, 비명 등)은 Grok 이 영상과 함께 만든 것이다. "마미~" 아이 목소리는 아직 없고 자막만 있다.

| 게임 파일 | 길이 | 장면 |
|---|---|---|
| `video/PROLOGUE.mp4` | 20.6초 | 밤 9시, 돌아오지 않는 아들, 경찰 전화, 피자가게로 |
| `video/PIZZERIA.mp4` | 30.1초 | 불 꺼진 가게, 인형 선반과 박사 초상화, 무대 위 인형 |
| `video/FALL.mp4` | 36.7초 | 인형 점프스케어, 낭떠러지로 밀림, 바닥에서 깨어남 |
| `video/STORY_1.mp4` | 11.0초 | 크레용 그림 |
| `video/STORY_2.mp4` | 11.0초 | 생일 사진 (뒤의 박사) |
| `video/STORY_3.mp4` | 11.0초 | 운동화 한 짝, "마미… 추워…" |
| `video/ENDING.mp4` | 30.1초 | 해돋이, 인형이 두 사람을 알아봄, 셋이 집으로, 가게 창문 속 박사 |
| `video/EPILOGUE.mp4` | 11.5초 | 그날 밤 방 구석의 인형 |
| `video/PUSHED.mp4` | 16.0초 | 인형 연타 실패, 인형들이 다시 맨 아래로 밀어 떨어뜨림 |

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

## 효과음

`gameover.wav` 말고 지금 효과음(망치·항아리·심장 박동·"마미~" 등)은 모두 코드로 합성한다(`client/ui/SoundSynth`).
