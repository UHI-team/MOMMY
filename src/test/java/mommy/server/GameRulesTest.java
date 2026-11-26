package mommy.server;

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
        assertEquals(24, GameRules.mashRequired(0));
        assertEquals(54, GameRules.mashRequired(3));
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
