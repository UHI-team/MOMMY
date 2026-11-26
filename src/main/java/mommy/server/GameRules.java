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
    // 끌어올려주기 (12주차 후반: 순간이동 대신 망치 내밀어 잡기)
    // ------------------------------------------------------------------

    /**
     * 아래 사람 "손"(망치 쥔 점 = 몸 기준점에서 위로 HAMMER_PIVOT_DY)과
     * 위 사람 망치 머리 사이 거리 (m). 위치를 모르면 NaN.
     */
    public static double handToHeadDistance(PlayerState target, PlayerState helper) {
        if (target == null || helper == null) {
            return Double.NaN;
        }
        double handX = target.x();
        double handY = target.y() + GameConfig.HAMMER_PIVOT_DY;
        return Math.hypot(handX - helper.hammerHeadX(), handY - helper.hammerHeadY());
    }

    /** F 로 잡을 수 있는 거리인지: HELP_GRAB_RADIUS(0.8m) + 서버 여유 HELP_GRAB_TOLERANCE(0.5m) 이내 */
    public static boolean canGrab(double distance) {
        return !Double.isNaN(distance)
                && distance <= GameConfig.HELP_GRAB_RADIUS + GameConfig.HELP_GRAB_TOLERANCE + EPSILON;
    }

    /** 매달린 손이 망치 머리에서 HELP_HOLD_BREAK_M(2.5m) 넘게 벌어졌는지 (위치를 모르면 false) */
    public static boolean holdBroken(double distance) {
        return !Double.isNaN(distance) && distance > GameConfig.HELP_HOLD_BREAK_M + EPSILON;
    }

    /** 망치를 내민 지(OFFER) HELP_OFFER_MS(12초)가 지났는지 */
    public static boolean helpOfferExpired(long offeredAtMs, long nowMs) {
        return nowMs - offeredAtMs >= GameConfig.HELP_OFFER_MS;
    }

    /** 매달린 지(HOLD) HELP_HOLD_MAX_MS(15초)가 지났는지 */
    public static boolean helpHoldTooLong(long heldAtMs, long nowMs) {
        return nowMs - heldAtMs >= GameConfig.HELP_HOLD_MAX_MS;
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
