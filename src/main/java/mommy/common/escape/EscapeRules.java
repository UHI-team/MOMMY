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

    // ---------------- 2단계: 해피 박사·인형 추격 ----------------
    /** FDOLL 위치를 보내는 횟수 (초당) */
    public static final int FDOLL_HZ = 10;
    /** 인형·박사가 닿으면 잡힘 (m, 수평 거리) */
    public static final double CATCH_RADIUS = 0.9;
    /** 인형 걷기 빠르기 (m/s). 사람 걷기(3.0)보다 조금 느리다 */
    public static final double DOLL_SPEED = 2.4;
    /** 해피 박사 빠르기 (m/s). 걷는 사람보다 빠르고 달리는 사람보다 느리다 */
    public static final double DOCTOR_SPEED = 3.6;
    /** 이 거리 안에 들어오면(같은 층, 벽에 안 가림) 쫓기 시작 (m) */
    public static final double CHASE_SIGHT_M = 11.0;
    /** 잡힌 뒤 점프스케어를 보여 주는 시간 (ms). 이 동안은 아무도 다시 잡히지 않는다 */
    public static final int CAUGHT_SCARE_MS = 2200;
    /** ESCAPE_START 뒤 이 시간 동안은 인형이 움직이지 않는다 (ms, 둘러볼 시간) */
    public static final int CHASE_GRACE_MS = 20_000;
}
