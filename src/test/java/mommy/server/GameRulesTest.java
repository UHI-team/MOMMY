package mommy.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 판정 규칙(GameRules) 단위 테스트. 소켓 없이 계산만 확인한다.
 *
 * 담당: 서버팀
 */
class GameRulesTest {

    private static PlayerState at(double x, double y) {
        return new PlayerState(x, y, 0, 0, 1, 0, 0);
    }

    @Test
    void nickname() {
        assertNull(GameRules.nicknameProblem("허윤"));
        assertNull(GameRules.nicknameProblem("123456789012")); // 12자
        assertNotNull(GameRules.nicknameProblem(""));
        assertNotNull(GameRules.nicknameProblem("1234567890123")); // 13자
    }

    @Test
    void grabDistanceIsFromHandToHammerHead() {
        // 위 사람 (2, 10) 이 망치를 아래로 2.5m → 머리 (2, 7.5)
        PlayerState helper = new PlayerState(2, 10, 0, -Math.PI / 2, 2.5, 0, 0);
        double pivot = GameConfig.HAMMER_PIVOT_DY; // 아래 사람 손 = 기준점에서 위로 이만큼
        assertEquals(0.0, GameRules.handToHeadDistance(at(2, 7.5 - pivot), helper), 1e-9);
        assertEquals(2.0, GameRules.handToHeadDistance(at(2, 5.5 - pivot), helper), 1e-9);
        assertEquals(5.0, GameRules.handToHeadDistance(at(5, 3.5 - pivot), helper), 1e-9);
        assertTrue(Double.isNaN(GameRules.handToHeadDistance(null, helper)), "위치 모름");
        assertTrue(Double.isNaN(GameRules.handToHeadDistance(at(0, 0), null)), "위치 모름");
    }

    @Test
    void grabAndBreakDistances() {
        double reach = GameConfig.HELP_GRAB_RADIUS + GameConfig.HELP_GRAB_TOLERANCE; // 0.8 + 0.5
        assertTrue(GameRules.canGrab(0));
        assertTrue(GameRules.canGrab(reach), "딱 1.3m 는 잡힘");
        assertFalse(GameRules.canGrab(reach + 0.01));
        assertFalse(GameRules.canGrab(Double.NaN));

        assertFalse(GameRules.holdBroken(GameConfig.HELP_HOLD_BREAK_M), "딱 2.5m 는 아직 매달림");
        assertTrue(GameRules.holdBroken(GameConfig.HELP_HOLD_BREAK_M + 0.01));
        assertFalse(GameRules.holdBroken(Double.NaN), "위치를 모르면 놓치지 않음");
    }

    @Test
    void helpTimers() {
        assertFalse(GameRules.helpOfferExpired(1000, 999 + GameConfig.HELP_OFFER_MS));
        assertTrue(GameRules.helpOfferExpired(1000, 1000 + GameConfig.HELP_OFFER_MS));
        assertFalse(GameRules.helpHoldTooLong(1000, 999 + GameConfig.HELP_HOLD_MAX_MS));
        assertTrue(GameRules.helpHoldTooLong(1000, 1000 + GameConfig.HELP_HOLD_MAX_MS));
    }

    @Test
    void sectionDecidesDollKindSpeedAndMashCount() {
        assertEquals(0, GameRules.section(0));
        assertEquals(3, GameRules.section(3));
        assertEquals(3, GameRules.section(GameConfig.SUMMIT_INDEX), "정상(4)은 3으로 자름");
        assertEquals("RABBIT", GameRules.dollKind(0));
        assertEquals("PORCELAIN", GameRules.dollKind(1));
        assertEquals("SLICE", GameRules.dollKind(2));
        assertEquals("ROLYPOLY", GameRules.dollKind(3));
        assertEquals(1.0, GameRules.dollSpeed(0), 1e-9);
        assertEquals(2.5, GameRules.dollSpeed(3), 1e-9);
        assertEquals(30, GameRules.mashRequired(0));
        assertEquals(45, GameRules.mashRequired(1));
        assertEquals(60, GameRules.mashRequired(2));
        assertEquals(75, GameRules.mashRequired(3));
        assertEquals(75, GameRules.mashRequired(9), "표보다 크면 마지막 칸");
    }

    /** 대개편: 올라갈수록 연타가 확 늘지만 두 사람이 5초에 칠 수 있는 범위 안 */
    @Test
    void mashGrowsEverySectionButStaysHumanlyPossible() {
        int seconds = GameConfig.MASH_DURATION_MS / 1000;
        for (int sec = 1; sec <= 3; sec++) {
            assertTrue(GameRules.mashRequired(sec) >= GameRules.mashRequired(sec - 1) + 10, "구간마다 10번 넘게 늘어남");
        }
        // 서버가 받아 주는 한계(사람마다 초당 14번)의 절반 남짓: 사람 손(초당 6~8번)으로 둘이 채울 수 있다
        int serverMax = 2 * GameConfig.MASH_MAX_PER_SECOND * seconds;
        assertTrue(GameRules.mashRequired(3) <= serverMax * 0.6, "마지막 구간도 서버 한계의 60% 안");
        assertTrue(GameRules.mashRequired(3) <= 2 * 8 * seconds, "둘이 초당 8번씩이면 마지막 구간도 된다");
        // 혼자서는 마지막 구간을 못 채운다 (한 사람 한계 14 × 5 = 70 < 75) = 둘이 같이 쳐야 한다
        assertTrue(GameRules.mashRequired(3) > GameConfig.MASH_MAX_PER_SECOND * seconds);
    }

    @Test
    void dollsComeSoonerAndInLargerGroupsHigherUp() {
        assertEquals(1, GameRules.dollCount(0));
        assertEquals(2, GameRules.dollCount(1));
        assertEquals(2, GameRules.dollCount(2));
        assertEquals(3, GameRules.dollCount(3));
        long base = 45_000;
        assertEquals(45_000, GameRules.dollIdleMs(base, 0));
        assertEquals(36_000, GameRules.dollIdleMs(base, 1));
        assertEquals(29_250, GameRules.dollIdleMs(base, 2));
        assertEquals(22_500, GameRules.dollIdleMs(base, 3));
        assertEquals(2_000, GameRules.dollIdleMs(4_000, 3), "시연용 짧은 문턱도 같은 비율");
        for (int sec = 1; sec <= 3; sec++) {
            assertTrue(GameRules.dollIdleMs(base, sec) < GameRules.dollIdleMs(base, sec - 1), "문턱이 줄어듦");
            assertTrue(GameRules.dollCooldownMs(sec) < GameRules.dollCooldownMs(sec - 1), "쉬는 시간이 줄어듦");
        }
        assertEquals(GameConfig.THREAT_COOLDOWN_SECONDS * 1000L, GameRules.dollCooldownMs(0), "구간 0 은 예전과 같음");
    }

    @Test
    void dollTargetsSplitBetweenPlayers() {
        assertArrayEquals(new int[] {0}, GameRules.dollTargets(1, 2));
        assertArrayEquals(new int[] {0, 1}, GameRules.dollTargets(2, 2), "두 마리면 한 명씩 따로");
        assertArrayEquals(new int[] {0, 0}, GameRules.dollTargets(2, 1), "한 명만 남으면 둘 다 그 사람");
        assertArrayEquals(new int[] {0, 0, 1}, GameRules.dollTargets(3, 2), "세 마리면 낮은 사람에게 둘");
        assertArrayEquals(new int[] {0, 0, 0}, GameRules.dollTargets(3, 1));
    }

    @Test
    void secondDollOnSamePlayerComesFromAboveTowardMapCenter() {
        assertArrayEquals(new double[] {10, 2}, GameRules.dollSpawnAt(10, 10, 0), 1e-9);
        assertArrayEquals(new double[] {15, 16}, GameRules.dollSpawnAt(10, 10, 1), 1e-9, "왼쪽 사람 → 오른쪽 위");
        assertArrayEquals(new double[] {25, 16}, GameRules.dollSpawnAt(30, 10, 1), 1e-9, "오른쪽 사람 → 왼쪽 위");
        assertArrayEquals(new double[] {5, 16}, GameRules.dollSpawnAt(10, 10, 2), 1e-9, "셋째는 반대쪽 위");
        assertArrayEquals(new double[] {GameConfig.DOLL_SPAWN_X_MAX, 16}, GameRules.dollSpawnAt(36, 10, 2), 1e-9,
                "맵 밖으로는 안 나감");
    }

    @Test
    void deviceId() {
        assertNull(GameRules.deviceIdProblem("gate2"));
        assertNotNull(GameRules.deviceIdProblem(""));
        assertNotNull(GameRules.deviceIdProblem("  "));
        assertNotNull(GameRules.deviceIdProblem("x".repeat(GameRules.DEVICE_ID_MAX + 1)));
    }

    @Test
    void dollNeedsIdleTimeAndCooldownAfterLastDollGone() {
        long idle = 45_000;
        long cooldown = GameConfig.THREAT_COOLDOWN_SECONDS * 1000L;
        assertFalse(GameRules.dollDue(44_999, 0, -1, idle), "아직 45초 안 됨");
        assertTrue(GameRules.dollDue(45_000, 0, -1, idle), "45초, 처음");
        assertFalse(GameRules.dollDue(50_000, 0, 45_000, idle), "지난 인형이 사라진 뒤 쿨다운 중");
        assertTrue(GameRules.dollDue(45_000 + cooldown, 0, 45_000, idle), "쿨다운 끝");
        // 구간별 쉬는 시간을 따로 줄 수 있다
        assertFalse(GameRules.dollDue(54_999, 0, 45_000, idle, 10_000));
        assertTrue(GameRules.dollDue(55_000, 0, 45_000, idle, 10_000));
    }

    /** 12주차: 인형은 나올 때마다 넷 중 무작위, 같은 인형이 연달아 나오지 않고, 넷 모두 나온다 */
    @org.junit.jupiter.api.Test
    void dollKindVariesAndNeverRepeatsBackToBack() {
        java.util.Random rnd = new java.util.Random(7);
        java.util.Set<String> seen = new java.util.HashSet<>();
        String last = null;
        for (int i = 0; i < 200; i++) {
            String k = GameRules.pickDollKind(last, rnd);
            org.junit.jupiter.api.Assertions.assertNotEquals(last, k, "연달아 같은 인형");
            seen.add(k);
            last = k;
        }
        assertEquals(java.util.Set.of(mommy.common.GameConfig.DOLL_KINDS), seen);
    }
}
