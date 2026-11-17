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
    /** 기본 서버 주소 */
    public static final String DEFAULT_HOST = "127.0.0.1";
    /** 기본 포트 (수업 예제와 같은 30000) */
    public static final int DEFAULT_PORT = 30000;
    /** 한 방의 최대 인원 */
    public static final int MAX_PLAYERS = 2;

    // ---------------- 글자 수 제한 ----------------
    public static final int NICKNAME_MAX = 12;
    public static final int ROOM_NAME_MAX = 20;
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
    /** 항아리 반지름 (m) */
    public static final double POT_RADIUS = 0.5;
    /** 망치 머리 반지름 (m) */
    public static final double HAMMER_HEAD_RADIUS = 0.18;
    /** 망치 최소/최대 길이: 항아리 중심 ~ 망치 머리 (m) */
    public static final double HAMMER_MIN_LEN = 0.6;
    public static final double HAMMER_MAX_LEN = 2.4;

    // ---------------- 끌어올려주기 (P2, 서버 판정) ----------------
    /** 도와주는 사람과 도움받는 사람의 최대 거리 (m) */
    public static final double HELP_RANGE = 8.0;
    /** 도와주는 사람이 최소 이만큼 위에 있어야 한다 (m) */
    public static final double HELP_MIN_HEIGHT_DIFF = 1.0;
    /** 손을 내민 뒤 이 시간 안에 수락해야 한다 (ms) */
    public static final int HELP_TIMEOUT_MS = 10_000;
    /** 끌어올린 사람을 도와준 사람 위치에서 이만큼 위에 놓는다 (m) */
    public static final double HELP_LIFT_OFFSET_Y = 1.3;

    // ---------------- 인형 위협 (P2, 서버 판정) ----------------
    /** 이 시간(초) 동안 둘 다 높이를 못 올리면 인형 등장 */
    public static final int THREAT_IDLE_SECONDS = 45;
    /** "올라갔다"고 보는 최소 높이 증가 (m) */
    public static final double THREAT_PROGRESS_M = 1.0;
    /** 인형이 화면에 머무는 시간 (ms) */
    public static final int THREAT_DURATION_MS = 4000;
    /** 인형이 한 번 나온 뒤 다시 나올 수 있을 때까지 쉬는 시간 (초) */
    public static final int THREAT_COOLDOWN_SECONDS = 20;
}
