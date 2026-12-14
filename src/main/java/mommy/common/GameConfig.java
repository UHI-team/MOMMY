package mommy.common;

/**
 * 서버와 클라이언트가 같이 쓰는 숫자 상수.
 * 값을 바꾸려면 팀장에게 말한다(양쪽이 같은 값을 써야 하므로).
 *
 * 담당: 팀장(공통 코드)
 */
public final class GameConfig {

    private GameConfig() {
    }

    // ---------------- 접속 ----------------
    /** 내 PC 서버 주소 (로컬 시험·local-demo 스크립트) */
    public static final String DEFAULT_HOST = "127.0.0.1";
    /** 팀 서버 주소: AWS EC2(서울) 고정 IP. 클라이언트를 옵션 없이 켜면 이 주소가 접속 화면에 들어 있다 (docs/server-hosting.md) */
    public static final String PUBLIC_HOST = "54.116.78.201";
    /** 기본 포트 (수업 예제와 같은 30000) */
    public static final int DEFAULT_PORT = 30000;
    /** 한 방의 최대 인원 (스토리 모드) */
    public static final int MAX_PLAYERS = 2;

    // ---------------- 경쟁 모드 (RACE) ----------------
    // 제한 시간(5·10·15분) 동안 5분마다 맵이 바뀌는 스테이지를 오른다. 스테이지가 끝나는 순간의 "지금 높이"가 점수,
    // 마지막에 총점이 가장 높은 사람이 우승. 하는 중에도 들어오고 나갈 수 있다(docs/protocol.md 9장)
    /** 경쟁 방 최대 인원 (방장이 2 ~ 이 값 중에 고름) */
    public static final int RACE_MAX_PLAYERS = 8;
    /** 경쟁 방 최소 인원 설정값 */
    public static final int RACE_MIN_PLAYERS = 2;
    /** 방장이 고를 수 있는 제한 시간 (분). 스테이지 하나가 RACE_STAGE_MS 라 5분 = 1개, 10분 = 2개, 15분 = 3개 */
    public static final int[] RACE_MINUTES = {5, 10, 15};
    public static final int RACE_DEFAULT_MINUTES = 10;
    /** 스테이지 하나 길이 (ms). 서버 --race-stage-seconds 로 바꿀 수 있다(시연·시험용) */
    public static final long RACE_STAGE_MS = 5 * 60_000;
    /** 방장이 시작한 뒤 3·2·1 세는 시간 (ms) */
    public static final long RACE_COUNTDOWN_MS = 4_000;
    /** 스테이지 사이 쉬는 시간: 스테이지 결과를 보여 주고 다음 맵으로 (ms) */
    public static final long RACE_BREAK_MS = 8_000;
    /** 마지막 우승 화면 시간, 끝나면 대기(연습)로 돌아간다 (ms) */
    public static final long RACE_RESULT_MS = 25_000;
    /** 점수: 출발 바닥에서 1 m 오를 때마다 이만큼 */
    public static final int RACE_POINTS_PER_M = 10;
    /** 제한 시간마다 남기는 최고 총점 수 (닉네임마다 가장 좋은 점수 하나) */
    public static final int RACE_RECORDS_KEEP = 10;
    /** 이 클라이언트·서버가 쓰는 프로토콜 판 (LOGIN 세 번째 값). 2 = 경쟁 모드를 안다 */
    public static final int PROTOCOL_VERSION = 2;

    // ---------------- 글자 수 제한 ----------------
    public static final int NICKNAME_MAX = 12;
    public static final int ROOM_NAME_MAX = 20;
    /** 방 비밀번호 최대 글자 수 (빈 문자열 = 비밀번호 없음) */
    public static final int ROOM_PASSWORD_MAX = 12;
    public static final int CHAT_MAX = 80;

    // ---------------- 주기 ----------------
    /** 게임 루프(물리) 주기: 초당 60번 */
    public static final int GAME_HZ = 60;
    /** 내 STATE 송신 주기: 초당 30번 (제안서: 20~30회) */
    public static final int STATE_SEND_HZ = 30;
    /** 상대 캐릭터를 그릴 때 이만큼 과거 시점을 보간해서 그린다 (끊김 방지) */
    public static final int INTERPOLATION_DELAY_MS = 100;

    // ---------------- 맵과 체크포인트 ----------------
    /** 중간 체크포인트 개수. 번호는 1, 2, 3 */
    public static final int STORY_CHECKPOINTS = 3;
    /** 정상 도착을 나타내는 체크포인트 번호. CHECKPOINT|4 = 정상 */
    public static final int SUMMIT_INDEX = STORY_CHECKPOINTS + 1;
    /** 체크포인트에 둘 다 도착하면 스토리 컷신을 재생할지 (P2) */
    public static final boolean CHECKPOINT_STORY_ENABLED = true;

    // ---------------- 캐릭터 크기 (그리기·물리 공통) ----------------
    // 12주차부터 조작·중력은 griffpatch 의 Scratch "Getting Over It v1.4"
    // (https://scratch.mit.edu/projects/389464290) 블록 코드를 옮겨 왔다(docs/gameplay.md 참고).
    // 원본은 화면 픽셀(px) 단위라서 "원본 1 px = 1/40 m" 로 바꿔 쓴다. 크기 비율은 원본과 같다.

    /** 원본 Scratch 1 px 이 몇 분의 1 m 인지 (원본 px ÷ 40 = m) */
    public static final double SCRATCH_PX_PER_M = 40;

    /**
     * 몸 충돌 상자 (PlayerState 의 x, y 를 기준으로 한 상대 위치, m).
     * 원본 "player hitbox" 16.75 x 49.6 px 직사각형: 기준점에서 왼쪽 10.43, 오른쪽 6.32, 위 12.56, 아래 37.06 px.
     * 기준점은 상자 위쪽에 있고(사람 가슴쯤), 아래로 항아리가 이어진다.
     */
    public static final double BODY_LEFT = -10.43 / SCRATCH_PX_PER_M;
    public static final double BODY_RIGHT = 6.32 / SCRATCH_PX_PER_M;
    public static final double BODY_TOP = 12.56 / SCRATCH_PX_PER_M;
    public static final double BODY_BOTTOM = -37.06 / SCRATCH_PX_PER_M;

    /** 망치를 쥔 점(어깨) = 기준점에서 위로 20 px. 마우스 → 망치 계산과 카메라 중심이 이 점 기준 */
    public static final double HAMMER_PIVOT_DY = 20 / SCRATCH_PX_PER_M;

    /** 망치 머리 반 너비 (m). 원본 "hammer hitbox" 8 x 8 px 둥근 사각형 */
    public static final double HAMMER_HEAD_RADIUS = 4 / SCRATCH_PX_PER_M;

    /**
     * 망치 최소/최대 길이: 몸 기준점 ~ 망치 머리 (m). 원본은 MIN LEN 26 px, MAX LEN 102 px.
     * 12주차에 "망치가 너무 길다"는 의견으로 최대 길이를 원본의 약 75% 인 77 px(1.93 m)로 줄였다.
     */
    public static final double HAMMER_MIN_LEN = 26 / SCRATCH_PX_PER_M;
    public static final double HAMMER_MAX_LEN = 77 / SCRATCH_PX_PER_M;

    /** 항아리를 그릴 때 쓰는 반지름 (m). 몸 상자 아래쪽을 채우는 크기 (그리기용, 충돌은 BODY_* 상자) */
    public static final double POT_RADIUS = (BODY_RIGHT - BODY_LEFT) / 2 + 0.06;

    // ---------------- 끌어올려주기 (P2, 서버 판정) ----------------
    // 아래 네 값은 예전 순간이동 끌어올리기용이다. 12주차 후반부터 안 씀 (서버는 아래 "망치 내밀어 끌어올리기" 값을 씀)
    /** 도와주는 사람과 도움받는 사람의 최대 거리 (m). 12주차 후반부터 안 씀 */
    public static final double HELP_RANGE = 8.0;
    /** 도와주는 사람이 최소 이만큼 위에 있어야 한다 (m). 12주차 후반부터 안 씀 */
    public static final double HELP_MIN_HEIGHT_DIFF = 1.0;
    /** 손을 내민 뒤 이 시간 안에 수락해야 한다 (ms). 12주차 후반부터 안 씀 (대신 HELP_OFFER_MS) */
    public static final int HELP_TIMEOUT_MS = 10_000;
    /** 끌어올린 사람을 도와준 사람 위치에서 이만큼 위에 놓는다 (m). 12주차 후반부터 안 씀 (순간이동 없음) */
    public static final double HELP_LIFT_OFFSET_Y = 1.3;

    // ---------------- 망치 내밀어 끌어올리기 (12주차 후반, 사용자 의견: 순간이동 대신) ----------------
    // E: 위 사람이 망치를 평소보다 길게 내민다(OFFER). 아래 사람 손이 그 망치 머리에 닿으면 F 로 잡는다(HOLD).
    // 잡혀 있는 동안 아래 사람 몸은 위 사람 망치 머리에 매달려 따라가고, 위 사람이 마우스로 망치를 들어 자기 쪽으로 끌어온다.
    // 놓기: 아래 사람 F 다시 / 위 사람 E 다시 / 너무 벌어짐 / 시간 끝 / 인형·게임오버·컷신. (서버가 HELP_STATE 로 둘에게 알림)
    /** 망치를 내민 동안 망치 최대 길이 배율 (77 px → 약 104 px, 2.6 m) */
    public static final double HELP_REACH_SCALE = 1.35;
    /** 아래 사람 손(망치 쥔 점)과 위 사람 망치 머리 사이가 이만큼 안이면 잡을 수 있다 (m). 통신 지연을 생각해 넉넉히 */
    public static final double HELP_GRAB_RADIUS = 0.8;
    /** 서버 판정 여유 (m): 두 사람 STATE 가 조금 늦게 와도 잡히게 */
    public static final double HELP_GRAB_TOLERANCE = 0.5;
    /** 매달린 사람 손이 망치 머리에서 이만큼 넘게 벌어지면 놓친다 (m, 서버가 STATE 로 판정) */
    public static final double HELP_HOLD_BREAK_M = 2.5;
    /** 망치를 내민 채 아무도 안 잡으면 이 시간 뒤 거둔다 (ms) */
    public static final int HELP_OFFER_MS = 12_000;
    /** 매달린 채 이 시간이 지나면 저절로 놓는다 (ms) */
    public static final int HELP_HOLD_MAX_MS = 15_000;

    // ---------------- 인형 위협 (P2, 서버 판정) ----------------
    /** 이 시간(초) 동안 둘 다 높이를 못 올리면 인형 등장 */
    public static final int THREAT_IDLE_SECONDS = 45;
    /** "올라갔다"고 보는 최소 높이 증가 (m) */
    public static final double THREAT_PROGRESS_M = 1.0;
    /** 인형이 화면에 머무는 시간 (ms) */
    public static final int THREAT_DURATION_MS = 4000;
    /** 인형이 한 번 나온 뒤 다시 나올 수 있을 때까지 쉬는 시간 (초) */
    public static final int THREAT_COOLDOWN_SECONDS = 20;

    // ---------------- 12주차: 박사의 인형 추격 (서버가 움직임) ----------------
    // 둘 다 THREAT_IDLE_SECONDS 동안 못 올라가면, 박사가 만든 인형이 더 낮은 사람 아래에서 나타나 쫓아 올라온다.
    // 인형은 지형을 뚫고(유령처럼) 똑바로 다가온다. 닿으면 두 사람이 스페이스 연타로 밀어내야 한다.
    /** 인형 종류 (DOLL 메시지 값). 나올 때마다 넷 중 하나를 고른다(바로 앞과 같은 것은 피함) */
    public static final String[] DOLL_KINDS = {"RABBIT", "PORCELAIN", "SLICE", "ROLYPOLY"};
    /** 쫓는 사람보다 이만큼 아래에서 나타난다 (m) */
    public static final double DOLL_SPAWN_BELOW_M = 8.0;
    /**
     * 다가오는 빠르기 (m/s) = 기본 + 구간마다 더함 (구간 = 쫓는 사람이 도착한 체크포인트 수, 0~3).
     * 12주차 사용자 의견("올라갈수록 쫓는 속도도 빠르게")으로 1.0 / 1.5 / 2.0 / 2.5 m/s 로 키웠다.
     */
    public static final double DOLL_SPEED_BASE = 1.0, DOLL_SPEED_PER_SECTION = 0.5;
    /** 몸 기준점과 이만큼 가까워지면 붙잡힘 (m) */
    public static final double DOLL_CATCH_RADIUS = 0.9;
    /** 쫓는 사람이 인형보다 이만큼 멀어지면(도망) 인형이 사라진다 (m) */
    public static final double DOLL_GIVE_UP_M = 14.0;
    /** 인형 위치를 보내는 횟수 (초당) */
    public static final int DOLL_UPDATE_HZ = 10;

    // ---------------- 인형 피하기: 덤벼들기 (서버 판정) ----------------
    // 쫓던 인형이 DOLL_LUNGE_RANGE_M 안까지 오면 그 자리에 멈춰 부들부들 떨며(DOLL_WINDUP_MS) 그 순간 쫓는 사람이 있던 자리를 노린다.
    // 그다음 그 자리를 지나 DOLL_LUNGE_OVERSHOOT_M 더 가는 데까지 DOLL_LUNGE_SPEED 로 곧게 덤벼든다.
    // 덤벼드는 길(0.1초마다 움직인 선분)이 몸 기준점에서 DOLL_CATCH_RADIUS 안을 지나면 붙잡힘(연타),
    // 끝까지 못 잡으면 빗나감 → 인형은 물러간다(DOLL_GONE, 연타 없음). 위로 뛰거나 옆으로 1 m 남짓 비키면 피해진다.
    /** 이만큼(m) 가까워지면 멈춰서 덤벼들 준비를 한다 */
    public static final double DOLL_LUNGE_RANGE_M = 2.6;
    /** 덤벼들기 전에 멈춰 떠는 시간 (ms). 이 동안 몸을 움직여 피한다 */
    public static final int DOLL_WINDUP_MS = 450;
    /** 덤벼드는 빠르기 (m/s) */
    public static final double DOLL_LUNGE_SPEED = 9.0;
    /** 노린 자리를 지나 더 덤벼드는 거리 (m). 그 자리에서 똑바로 조금 물러난 것만으로는 못 피한다 */
    public static final double DOLL_LUNGE_OVERSHOOT_M = 1.5;

    // ---------------- 12주차: 스페이스 연타로 밀어내기 ----------------
    // 필요한 연타 수는 아래 "난이도 (맵·난이도 팀)" 구역의 MASH_REQUIRED_BY_SECTION (대개편 전에는 24 + 10 × 구간)
    /** 연타 제한 시간 (ms). 붙잡힌 뒤 CATCH_SCARE_MS 가 지나야 시작한다 */
    public static final int MASH_DURATION_MS = 5500;
    /**
     * 붙잡힌 순간의 점프스케어 시간 (ms): 화면이 잠깐 어두워졌다가 인형 얼굴이 덮치고 비명이 터진다.
     * 이 동안 누른 스페이스는 세지 않고, 연타 제한 시간은 이게 끝난 뒤부터 잰다 (서버·클라이언트 공통)
     */
    public static final int CATCH_SCARE_MS = 1600;
    /** 한 사람이 1초에 셀 수 있는 최대 연타 (매크로 방지, 서버가 넘는 건 버림) */
    public static final int MASH_MAX_PER_SECOND = 14;

    // ===== 난이도 (맵·난이도 팀) =====
    // 대개편(사용자 의견: "인형이 너무 쉽다, 스페이스 횟수를 계속 늘리고 올라갈수록 더 많이 와야 한다").
    // 배열 칸 번호 = 구간 (도착한 체크포인트 수 0~3). 서버 GameRules 가 읽는다(클라이언트 미리보기도 같은 표를 씀).

    /**
     * 구간별 연타 필요 횟수 (두 사람 합, MASH_DURATION_MS = 5.5초 안에).
     * 사람 한 명이 스페이스를 초당 6~8번 치므로 둘이 5.5초에 66~88번이 거의 한계다. 마지막 구간 70번은 둘 다 꾸준히 쳐야 된다.
     * 서버가 받는 한계(MASH_MAX_PER_SECOND 14 × 2명 × 5.5초 = 154번)보다는 한참 작다.
     * 인형이 덤벼들 때 몸을 크게 움직여 피하면(DOLL_LUNGE_*) 연타 없이 물러간다.
     */
    public static final int[] MASH_REQUIRED_BY_SECTION = {30, 45, 60, 70};
    /**
     * 구간별 한 번에 나오는 인형 수. 1 = 더 낮은 사람만, 2 = 두 사람을 하나씩(한 명만 남았으면 둘 다 그 사람),
     * 3 = 낮은 사람에게 둘(아래에서 하나, 위에서 하나) + 높은 사람에게 하나.
     */
    public static final int[] DOLL_COUNT_BY_SECTION = {1, 2, 2, 3};
    /** 구간별 정체 시간 배율: 정체 시간 = 서버 정체 시간(기본 THREAT_IDLE_SECONDS 45초) × 배율 → 45 · 36 · 29 · 23초 */
    public static final double[] THREAT_IDLE_SCALE_BY_SECTION = {1.0, 0.8, 0.65, 0.5};
    /** 구간별 쉬는 시간 (초): 인형이 모두 사라진 뒤 다음 인형이 나올 수 있을 때까지 (대개편 전에는 모두 THREAT_COOLDOWN_SECONDS 20초) */
    public static final int[] THREAT_COOLDOWN_BY_SECTION = {20, 16, 13, 10};
    /** 같은 사람을 쫓는 두 번째 인형은 위쪽 비스듬히(가로 ±이만큼, 위로 DOLL_SPAWN_ABOVE_M) 나타난다 (m). 위로 도망쳐도 마주친다 */
    public static final double DOLL_SPAWN_SIDE_M = 5.0;
    /** 같은 사람을 쫓는 두 번째 인형이 나타나는 높이 (쫓는 사람보다 위로, m) */
    public static final double DOLL_SPAWN_ABOVE_M = 6.0;
    /** 인형이 나타나는 가로 범위 (m, 맵 안쪽 벽 x 2 ~ 38 안). 서버는 맵을 모르므로 숫자로 둔다 */
    public static final double DOLL_SPAWN_X_MIN = 3.0, DOLL_SPAWN_X_MAX = 37.0;

    // ---------------- 12주차: 떨어져서 게임오버 ----------------
    /** 어려운 구간(MapData.HardZone)에서 떨어져 그 구간 세이브 포인트 y 보다 이만큼 더 아래로 가면 게임오버 (m) */
    public static final double FALL_OUT_MARGIN_M = 1.5;
    /** 게임오버 화면을 보여 주는 시간 (ms). 그 뒤 서버가 RESPAWN 을 보낸다 */
    public static final int GAMEOVER_SCREEN_MS = 3000;

    // =====================================================================
    // 대개편: 흐름·정상 망치 팀 (정상의 큰 망치로 자기 항아리 깨기, 서버 판정)
    // 둘 다 정상 → SUMMIT_START. 큰 망치는 하나뿐이라 한 명이 F 로 줍고(HAMMER_PICK) 써서 깨고 F 로 내려놔야(HAMMER_DROP)
    // 상대가 주울 수 있다. 든 사람이 망치로 항아리를 세게 내려치면 POT_HIT, POT_HITS_TO_BREAK 번이면 깨짐.
    // 둘 다 깨지고 SUMMIT_DOOR_DELAY_MS 뒤 SCENE_PLAY|DOOR.
    // =====================================================================
    /** 큰 망치가 처음 놓인 자리 (m): 정상 평지(BasementCliffMap 정상 윗면 y 92, x 9~38) 위, 화분과 가게 간판 사이 */
    public static final double SUMMIT_HAMMER_X = 22.0, SUMMIT_HAMMER_Y = 92.0;
    /** 정상 평지에서 망치를 내려놓을 수 있는 x 범위 (m). 평지 끝(x 9)·오른쪽 벽(x 38)에서 조금 안쪽 */
    public static final double SUMMIT_FLOOR_X0 = 9.6, SUMMIT_FLOOR_X1 = 37.4;
    /** 항아리 바닥 가운데(몸 기준점 + BODY_BOTTOM)와 망치 자리가 이만큼 안이면 주울 수 있다 (m, 화면 안내 기준) */
    public static final double SUMMIT_PICK_RADIUS = 1.2;
    /** 서버 판정 여유 (m): STATE 가 조금 늦게 와도 줍게 */
    public static final double SUMMIT_PICK_TOLERANCE = 0.4;
    /** 내려놓은 자리가 든 사람 항아리 바닥에서 이보다 멀면 서버가 항아리 바닥 자리로 고친다 (m) */
    public static final double SUMMIT_DROP_MAX_M = 3.0;
    /** 항아리가 깨지는 데 필요한 큰 망치 타격 수 */
    public static final int POT_HITS_TO_BREAK = 5;
    /** 한 사람의 POT_HIT 사이 최소 간격 (ms). 이보다 빨리 온 것은 서버가 버린다 */
    public static final int POT_HIT_INTERVAL_MS = 300;
    /** 둘 다 깨진 뒤 DOOR 컷신까지 기다리는 시간 (ms): 깨진 조각과 항아리 밖으로 나온 모습을 잠깐 보여 준다 */
    public static final int SUMMIT_DOOR_DELAY_MS = 2000;
}
