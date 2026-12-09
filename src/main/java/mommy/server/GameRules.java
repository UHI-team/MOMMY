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
     * 인형을 내보낼 때인지 (쉬는 시간은 구간 0 의 THREAT_COOLDOWN_SECONDS 20초).
     *
     * @param lastDollGoneMs 지난 인형이 사라진 시각(밀어냄·도망침·다시 시작). 한 번도 없었으면 음수
     */
    public static boolean dollDue(long nowMs, long idleSinceMs, long lastDollGoneMs, long idleMs) {
        return dollDue(nowMs, idleSinceMs, lastDollGoneMs, idleMs, GameConfig.THREAT_COOLDOWN_SECONDS * 1000L);
    }

    /**
     * 인형을 내보낼 때인지.
     *   - 마지막으로 누군가 1m 이상 올라간 때(idleSinceMs)부터 idleMs 이상 지났고
     *   - 지난 인형(무리)이 모두 사라진 뒤 cooldownMs 도 지났으면 true.
     * 구간별 값은 {@link #dollIdleMs}, {@link #dollCooldownMs} 로 구한다(대개편: 올라갈수록 짧다).
     *
     * @param lastDollGoneMs 지난 인형이 사라진 시각. 한 번도 없었으면 음수
     */
    public static boolean dollDue(long nowMs, long idleSinceMs, long lastDollGoneMs, long idleMs, long cooldownMs) {
        if (nowMs - idleSinceMs < idleMs) {
            return false;
        }
        return lastDollGoneMs < 0 || nowMs - lastDollGoneMs >= cooldownMs;
    }

    /** 표에서 구간 칸을 고른다 (0 보다 작으면 0, 표보다 크면 마지막 칸) */
    private static int clampIndex(int section, int length) {
        return Math.max(0, Math.min(section, length - 1));
    }

    /**
     * 구간별 정체 시간 (ms) = 서버 정체 시간 × THREAT_IDLE_SCALE_BY_SECTION (1.0 · 0.8 · 0.65 · 0.5).
     * 서버 정체 시간이 기본 45초면 45 · 36 · 29 · 23초. 시연·테스트로 짧게 켠 서버도 같은 비율로 줄어든다.
     */
    public static long dollIdleMs(long baseIdleMs, int section) {
        double[] scale = GameConfig.THREAT_IDLE_SCALE_BY_SECTION;
        return Math.round(baseIdleMs * scale[clampIndex(section, scale.length)]);
    }

    /** 구간별 쉬는 시간 (ms): 20 · 16 · 13 · 10초 */
    public static long dollCooldownMs(int section) {
        int[] s = GameConfig.THREAT_COOLDOWN_BY_SECTION;
        return s[clampIndex(section, s.length)] * 1000L;
    }

    /** 구간별 한 번에 나오는 인형 수: 1 · 2 · 2 · 3 */
    public static int dollCount(int section) {
        int[] c = GameConfig.DOLL_COUNT_BY_SECTION;
        return c[clampIndex(section, c.length)];
    }

    /**
     * 인형 무리의 목표 나누기. 쫓을 수 있는 사람(정상 전, 위치를 앎)을 낮은 순서로 0, 1 이라 할 때
     * 인형마다 누구를 쫓을지 번호를 준다.
     *   - 1마리: [0]
     *   - 2마리: 둘이면 [0, 1] (한 명씩 따로), 한 명뿐이면 [0, 0]
     *   - 3마리: 둘이면 [0, 0, 1] (낮은 사람에게 둘), 한 명뿐이면 [0, 0, 0]
     *
     * @param chasable 쫓을 수 있는 사람 수 (1 또는 2)
     */
    public static int[] dollTargets(int count, int chasable) {
        int[] out = new int[Math.max(0, count)];
        if (chasable < 2) {
            return out; // 모두 0번(한 명뿐)
        }
        if (count == 2) {
            out[1] = 1;
        } else if (count >= 3) {
            for (int i = 2; i < count; i++) {
                out[i] = 1;
            }
        }
        return out;
    }

    /**
     * 인형이 나타나는 자리 (m). 같은 사람을 쫓는 인형 중 몇 번째인지(nth)로 정한다.
     *   - 0번째: 쫓는 사람 바로 아래 DOLL_SPAWN_BELOW_M(8m) (대개편 전과 같음)
     *   - 1번째: 위쪽 비스듬히 (가로 ±DOLL_SPAWN_SIDE_M, 위로 DOLL_SPAWN_ABOVE_M). 왼쪽·오른쪽은 맵 가운데(x 20) 쪽으로
     *   - 2번째 이상: 1번째의 반대쪽 위
     * 가로는 DOLL_SPAWN_X_MIN ~ MAX 안으로 자른다.
     *
     * @return {x, y}
     */
    public static double[] dollSpawnAt(double targetX, double targetY, int nth) {
        if (nth <= 0) {
            return new double[] {targetX, targetY - GameConfig.DOLL_SPAWN_BELOW_M};
        }
        double towardCenter = targetX <= (GameConfig.DOLL_SPAWN_X_MIN + GameConfig.DOLL_SPAWN_X_MAX) / 2 ? 1 : -1;
        double side = nth == 1 ? towardCenter : -towardCenter;
        double x = targetX + side * GameConfig.DOLL_SPAWN_SIDE_M;
        x = Math.max(GameConfig.DOLL_SPAWN_X_MIN, Math.min(GameConfig.DOLL_SPAWN_X_MAX, x));
        return new double[] {x, targetY + GameConfig.DOLL_SPAWN_ABOVE_M};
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

    /** 밀어내는 데 필요한 연타 수 (두 사람 합) = MASH_REQUIRED_BY_SECTION: 30 · 45 · 60 · 70 */
    public static int mashRequired(int section) {
        int[] m = GameConfig.MASH_REQUIRED_BY_SECTION;
        return m[clampIndex(section, m.length)];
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
