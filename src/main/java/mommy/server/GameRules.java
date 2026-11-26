package mommy.server;

import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 서버 판정 규칙 모음 (docs/protocol.md 4장·6장). 숫자는 모두 GameConfig 에서 가져온다.
 *
 * 여기 있는 메서드는 소켓도 락도 모르는 "계산만 하는" 함수라서
 * 서버를 띄우지 않고도 단위 테스트로 확인할 수 있다(GameRulesTest).
 *
 * 담당: 서버팀
 */
public final class GameRules {

    private GameRules() {
    }

    /** 실수 비교 여유. 5.3 - 4.3 = 0.9999999999999996 처럼 1.0 이 살짝 모자라게 나오는 것을 막는다. */
    private static final double EPSILON = 1e-6;

    /** 협동 장치 id 최대 길이 (클라이언트 맵의 장치 이름, 예: gate2) */
    public static final int DEVICE_ID_MAX = 32;

    // ------------------------------------------------------------------
    // 로그인
    // ------------------------------------------------------------------

    /**
     * 닉네임 검사. 1~12자.
     * @return 문제가 없으면 null, 있으면 LOGIN_FAIL 에 넣을 이유
     */
    public static String nicknameProblem(String nickname) {
        if (nickname == null || nickname.isEmpty()) {
            return "닉네임을 입력하세요";
        }
        if (nickname.length() > GameConfig.NICKNAME_MAX) {
            return "닉네임은 " + GameConfig.NICKNAME_MAX + "자까지입니다";
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 끌어올려주기
    // ------------------------------------------------------------------

    /**
     * 두 사람의 위치로 끌어올려주기가 되는지 본다.
     *   - 도와주는 사람이 HELP_MIN_HEIGHT_DIFF(1.0m) 이상 위에 있어야 하고
     *   - 두 사람(항아리 중심) 거리가 HELP_RANGE(8.0m) 이하여야 한다.
     * (등반 중인지, 정상 전인지는 Room 이 따로 본다)
     *
     * @return 되면 null, 안 되면 이유
     */
    public static String helpPositionProblem(PlayerState helper, PlayerState target) {
        if (helper == null || target == null) {
            return "아직 위치 정보가 없습니다";
        }
        double heightDiff = helper.y() - target.y();
        if (heightDiff + EPSILON < GameConfig.HELP_MIN_HEIGHT_DIFF) {
            return "손을 내미는 사람이 " + GameConfig.HELP_MIN_HEIGHT_DIFF + "m 이상 위에 있어야 합니다";
        }
        double distance = Math.hypot(helper.x() - target.x(), helper.y() - target.y());
        if (distance - EPSILON > GameConfig.HELP_RANGE) {
            return "두 사람이 너무 멉니다 (" + GameConfig.HELP_RANGE + "m 이내)";
        }
        return null;
    }

    /** 손을 내민 지 HELP_TIMEOUT_MS(10초)가 지났는지 */
    public static boolean helpExpired(long offeredAtMs, long nowMs) {
        return nowMs - offeredAtMs > GameConfig.HELP_TIMEOUT_MS;
    }

    // ------------------------------------------------------------------
    // 박사의 인형 (12주차)
    // ------------------------------------------------------------------

    /**
     * 인형을 내보낼 때인지.
     *   - 마지막으로 누군가 1m 이상 올라간 때(idleSinceMs)부터 idleMs 이상 지났고
     *   - 지난 인형이 사라진 뒤 THREAT_COOLDOWN_SECONDS(20초)도 지났으면 true.
     *
     * @param lastDollGoneMs 지난 인형이 사라진 시각(밀어냄·도망침·다시 시작). 한 번도 없었으면 음수
     */
    public static boolean dollDue(long nowMs, long idleSinceMs, long lastDollGoneMs, long idleMs) {
        if (nowMs - idleSinceMs < idleMs) {
            return false;
        }
        long cooldownMs = GameConfig.THREAT_COOLDOWN_SECONDS * 1000L;
        return lastDollGoneMs < 0 || nowMs - lastDollGoneMs >= cooldownMs;
    }

    /**
     * 구간 = 도착한 체크포인트 수 (0~3). 체크포인트 번호를 0~STORY_CHECKPOINTS 로 자른 값이다.
     * 인형 종류·빠르기·필요 연타 수가 구간으로 정해진다(올라갈수록 어렵다).
     * 게임오버 뒤 돌아갈 세이브 포인트도 이걸로 자른다(정상 4 는 세이브 포인트가 아니므로).
     */
    public static int section(int checkpoint) {
        return Math.max(0, Math.min(checkpoint, GameConfig.STORY_CHECKPOINTS));
    }

    /** 구간의 인형 종류: 0 RABBIT, 1 PORCELAIN, 2 SLICE, 3 ROLYPOLY */
    public static String dollKind(int section) {
        String[] kinds = GameConfig.DOLL_KINDS;
        return kinds[Math.max(0, Math.min(section, kinds.length - 1))];
    }

    /**
     * 나올 인형 종류: 넷 중 무작위, 바로 앞에 나온 것(last)은 피한다 (12주차: "쫓아오는 인형이 계속 똑같다")
     *
     * @param last 바로 앞에 나온 종류 (없으면 null)
     */
    public static String pickDollKind(String last, java.util.Random rnd) {
        String[] kinds = GameConfig.DOLL_KINDS;
        String k;
        do {
            k = kinds[rnd.nextInt(kinds.length)];
        } while (kinds.length > 1 && k.equals(last));
        return k;
    }

    /** 인형 빠르기 (m/s) = 1.0 + 0.5 × 구간 */
    public static double dollSpeed(int section) {
        return GameConfig.DOLL_SPEED_BASE + GameConfig.DOLL_SPEED_PER_SECTION * section;
    }

    /** 밀어내는 데 필요한 연타 수 (두 사람 합) = 24 + 10 × 구간 */
    public static int mashRequired(int section) {
        return GameConfig.MASH_BASE + GameConfig.MASH_PER_SECTION * section;
    }

    // ------------------------------------------------------------------
    // 협동 장치 (12주차)
    // ------------------------------------------------------------------

    /**
     * 협동 장치 id 검사 (SWITCH|장치id|1/0).
     * @return 문제가 없으면 null, 있으면 ERROR 에 넣을 이유
     */
    public static String deviceIdProblem(String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            return "장치 id 가 비어 있습니다";
        }
        if (deviceId.length() > DEVICE_ID_MAX) {
            return "장치 id 는 " + DEVICE_ID_MAX + "자까지입니다";
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 기타
    // ------------------------------------------------------------------

    /** STATE 값이 모두 정상 숫자인지 (NaN, 무한대 거르기) */
    public static boolean isFinite(PlayerState s) {
        return Double.isFinite(s.x()) && Double.isFinite(s.y())
                && Double.isFinite(s.bodyAngle()) && Double.isFinite(s.hammerAngle())
                && Double.isFinite(s.hammerLen())
                && Double.isFinite(s.vx()) && Double.isFinite(s.vy());
    }
}
