package mommy.common.escape;

/**
 * 3D 탈출(ESCAPE) 단계의 숫자. 서버 판정과 클라이언트 조작·화면이 같은 값을 쓴다.
 * (GameConfig 는 다른 팀과 같이 쓰는 파일이라, 3D 팀 값은 여기에 따로 모았다)
 *
 * 담당: 이성수(서버 판정 값) / 허윤(조작·화면 값)
 */
public final class EscapeRules {

    private EscapeRules() {
    }

    // ---------------- 통신 ----------------
    /** 내 FSTATE 송신 주기 (초당). 명세: 20~30 */
    public static final int FSTATE_HZ = 30;
    /** 상대 FSTATE 를 이만큼 과거 시점으로 보간해 그린다 (ms). 등반의 INTERPOLATION_DELAY_MS 와 같은 생각 */
    public static final int INTERPOLATION_DELAY_MS = 100;

    // ---------------- 몸 (클라이언트 충돌) ----------------
    /** 몸 반지름 (m). 충돌은 이 반 너비의 정사각형(축별 AABB)으로 본다 */
    public static final double BODY_RADIUS = 0.3;
    /** 몸 높이 (m). 머리가 천장·문틀에 닿는지 볼 때 */
    public static final double BODY_HEIGHT = 1.75;
    /** 눈 높이 (m, 발바닥에서) */
    public static final double EYE_HEIGHT = 1.6;
    /** 걷기·달리기(Shift) 빠르기 (m/s) */
    public static final double WALK_SPEED = 3.0, RUN_SPEED = 5.2;
    /** 위아래 시선 제한 (도) */
    public static final double PITCH_LIMIT = 85;
    /** 시작 자리에서 엄마는 왼쪽(-x), 아빠는 오른쪽(+x)으로 이만큼 비켜 선다 (m) */
    public static final double START_SIDE_OFFSET = 0.7;
    /**
     * 점프 높이 (m, 발바닥이 올라가는 높이). 발을 이만큼 + 문턱(STEP_OVER 0.12) 까지 들 수 있어서
     * 약 0.67 m 보다 낮은 상자·변기·공 놀이터 턱에는 올라선다. 탁자(0.75)·선반·칸막이·상자 더미는 못 넘는다.
     */
    public static final double JUMP_HEIGHT = 0.55;
    /** 떨어지는 가속도 (m/s²). 지구(9.8)보다 세게 해서 붕 뜨는 느낌 없이 짧게 (점프 한 번 약 0.5초) */
    public static final double GRAVITY = 16.0;

    // ---------------- 팔 휘두르기 (좌클릭) ----------------
    /** 주먹이 닿는 거리 (m, 눈에서) */
    public static final double SWING_REACH = 1.5;
    /** 연달아 휘두를 수 있는 간격 (ms) */
    public static final int SWING_COOLDOWN_MS = 300;
    /**
     * 좌클릭부터 주먹이 닿기까지 (ms). 팔 몸짓의 정점·휘두르는 소리(swing*.wav)의 봉우리(80~140 ms)에 맞춰
     * 타격음·화면 흔들림·부스러기를 이만큼 늦게 낸다
     */
    public static final int SWING_HIT_DELAY_MS = 100;
    /** 서버가 FSWING 을 중계하는 최소 간격 (ms). 이보다 자주 오면 버린다 (도배 막기) */
    public static final int SWING_RELAY_MIN_MS = 150;
    /** FSWING 분류: 아무것도 안 맞음 (휘두르는 소리만) */
    public static final String SWING_NONE = "none";
    /** FSWING 분류 (타격음 이름 punch_분류) */
    public static final java.util.List<String> SWING_KINDS = java.util.List.of(SWING_NONE, "wood", "metal", "box", "wall", "soft", "plastic");

    // ---------------- 소리 거리 (상대 발소리·타격음) ----------------
    /** 상대 소리가 이보다 멀면 안 들린다 (m) */
    public static final double HEAR_RANGE_M = 18.0;

    // ---------------- 열쇠 ----------------
    /** 출구 문 자물쇠 수 = 찾아야 하는 열쇠 수. 하나는 1층, 하나는 지하에 놓인다 */
    public static final int KEY_COUNT = 2;
    /** KEY_STATE 의 "든 사람" 값: 출구 문 자물쇠에 꽂힘 (0 = 제자리, 양수 = 든 사람 playerId) */
    public static final int KEY_IN_DOOR = -1;
    /**
     * 놓여 있는 열쇠가 저절로 다른 자리(같은 층)로 옮겨지는 간격 (ms). 아무도 KEY_SHUFFLE_CLEAR_M 안에 없을 때만 옮긴다
     * (눈앞에서 사라지지 않게). 잡혀서 열쇠가 돌아갈 때도 새 자리로 간다
     */
    public static final long KEY_SHUFFLE_MS = 75_000;
    /** 옮기는 간격에 더하는 흔들림 (0 ~ 이 값 ms) */
    public static final long KEY_SHUFFLE_JITTER_MS = 30_000;
    public static final double KEY_SHUFFLE_CLEAR_M = 12.0;

    // ---------------- 숨 (달리기 체력, 클라이언트) ----------------
    /** 쉬지 않고 달릴 수 있는 시간 (초). 다 쓰면 숨이 차서 STAMINA_RECOVER 까지 못 달린다 */
    public static final double STAMINA_SECONDS = 6.5;
    /** 숨이 찬 뒤 다시 달릴 수 있는 체력 (0~1) */
    public static final double STAMINA_RECOVER = 0.4;
    /** 체력이 차오르는 빠르기 (초당, 걷기·서 있기) */
    public static final double STAMINA_REGEN_WALK = 0.16, STAMINA_REGEN_IDLE = 0.28;

    // ---------------- 서버 판정 ----------------
    /** 열쇠를 주울 수 있는 수평 거리 (m). 서버가 마지막 FSTATE 로 잰다 (통신 지연을 생각해 화면 안내보다 조금 넉넉히) */
    public static final double KEY_PICK_RADIUS = 1.8;
    /** 클라이언트가 "E: 열쇠 줍기" 안내를 띄우는 거리 (m) */
    public static final double KEY_PROMPT_RADIUS = 1.5;
    /** 같은 층으로 보는 높이 차 (m). 열쇠·문과 발바닥 높이 차가 이보다 크면 줍기·열기 안 됨 */
    public static final double SAME_FLOOR_DY = 2.0;
    /** 출구 문을 열 수 있는 수평 거리 (m, 문 가운데에서) */
    public static final double DOOR_OPEN_RADIUS = 2.2;
    /** 클라이언트가 "E: 문 열기" 안내를 띄우는 거리 (m) */
    public static final double DOOR_PROMPT_RADIUS = 1.9;
    /** 받은 FSTATE 좌표가 맵 밖으로 이만큼 넘으면 이상한 값으로 보고 버린다 (m) */
    public static final double POSITION_SLACK = 5.0;

    // ---------------- 추격: 인형·해피 박사 (서버가 움직임) ----------------
    // 열쇠 전(조용함): 인형 셋이 어둠 속을 느리게 돌아다니다 가까이 오면 쫓는다.
    // 열쇠를 집은 뒤(광란): FRENZY_DELAY_MS 연출 뒤 인형이 늘고 빨라지며, 해피 박사가 나타나 열쇠 든 사람을 끝까지 쫓는다.
    /** FDOLL 위치를 보내는 횟수 (초당) */
    public static final int FDOLL_HZ = 10;
    /** FDOLL 종류 값 "사라짐" (광란이 끝나 박사·추가 인형을 치울 때) */
    public static final String FDOLL_GONE = "GONE";
    /** 인형·박사가 이만큼 가까우면 잡힘 (m, 수평 거리, 높이 차 CATCH_HEIGHT 안) */
    public static final double CATCH_RADIUS = 0.9;
    /**
     * 잡힘 판정의 높이 차 (m). 층 사이(3.6 m)보다 작고, 소품 위(최대 1.2 m)에서 점프한 높이(+0.55 m)보다 크다
     * → 점프하거나 상자 위에 올라가도 잡히고, 위·아래층끼리는 안 잡힌다.
     */
    public static final double CATCH_HEIGHT = 2.5;
    /** 조용할 때 인형: 돌아다니는 빠르기, 쫓는 빠르기 (m/s), 알아채는 거리 (m) */
    public static final double DOLL_WANDER_SPEED = 1.0, DOLL_CHASE_SPEED = 2.5, DOLL_SIGHT_M = 8.5;
    /** 열쇠 하나를 집은 뒤(깨어남) 인형: 돌아다니는·쫓는 빠르기 (m/s), 알아채는 거리 (m) */
    public static final double AWAKE_WANDER_SPEED = 1.4, AWAKE_CHASE_SPEED = 2.8, AWAKE_SIGHT_M = 11.0;
    /** 열쇠 둘을 다 집은 뒤(광란) 인형: 돌아다니는·쫓는 빠르기 (m/s), 알아채는 거리 (m). 걷는 사람(3.0)보다 조금 빠르게 */
    public static final double FRENZY_WANDER_SPEED = 2.0, FRENZY_CHASE_SPEED = 3.05, FRENZY_SIGHT_M = 16.0;
    /** 해피 박사 빠르기 (m/s): 걷는 사람보다 빠르고 달리는 사람(5.2)보다 느리다. 멈칫했다 튀어나가기를 되풀이 */
    public static final double DOCTOR_SPEED = 4.4;
    /**
     * 협동: 열쇠를 안 든 사람이 박사 DOCTOR_LURE_M 안에서 눈에 띄면(벽에 안 가림, 열쇠 든 사람보다 가까움)
     * 박사가 DOCTOR_LURE_MS 동안 그 사람을 쫓는다 → 한 사람이 꾀어내는 동안 열쇠 든 사람이 빠져나간다.
     */
    public static final double DOCTOR_LURE_M = 6.0;
    public static final int DOCTOR_LURE_MS = 3500;
    /** 해피 박사가 나타나는 곳: 열쇠 든 사람에게서 길로 이만큼 떨어진 곳을 고른다 (칸) */
    public static final int DOCTOR_SPAWN_MIN_CELLS = 10, DOCTOR_SPAWN_MAX_CELLS = 20;
    /** 인형이 쫓다가 이 시간 동안 못 보면 포기 (ms) */
    public static final int LOSE_SIGHT_MS = 6000;
    /** 잡힌 뒤 점프스케어를 보여 주는 시간 (ms). 이 동안과 그 뒤 잠깐은 아무도 다시 잡히지 않는다 */
    public static final int CAUGHT_SCARE_MS = 2200;
    /** 잡힌 뒤 다시 움직이기까지 더 쉬는 시간 (ms) */
    public static final int AFTER_CAUGHT_REST_MS = 3000;
    /** ESCAPE_START 뒤 이 시간 동안은 인형이 움직이지 않는다 (ms, 둘러볼 시간) */
    public static final int CHASE_GRACE_MS = 8_000;
    /** 열쇠를 집은 뒤 광란이 시작되기까지 (ms): 불빛 깜빡임·"마미…?"·흔들림 연출 시간 */
    public static final int FRENZY_DELAY_MS = 2500;
}
