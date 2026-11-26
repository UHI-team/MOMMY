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
    void helpNeedsHeightDifferenceAndRange() {
        assertNull(GameRules.helpPositionProblem(at(2, 10), at(3, 5)));
        assertNull(GameRules.helpPositionProblem(at(0, 5.3), at(0, 4.3)), "딱 1.0m 차이는 허용 (실수 오차 무시)");
        assertNotNull(GameRules.helpPositionProblem(at(0, 5.2), at(0, 4.3)), "0.9m 차이");
        assertNotNull(GameRules.helpPositionProblem(at(0, 4), at(0, 10)), "아래 사람이 요청");
        assertNull(GameRules.helpPositionProblem(at(0, 8), at(0, 0)), "딱 8.0m 거리는 허용");
        assertNotNull(GameRules.helpPositionProblem(at(8, 10), at(0, 5)), "거리 9.4m");
        assertNotNull(GameRules.helpPositionProblem(null, at(0, 0)), "위치 모름");
    }

    @Test
    void helpExpiresAfterTimeout() {
        assertFalse(GameRules.helpExpired(1000, 1000 + GameConfig.HELP_TIMEOUT_MS));
        assertTrue(GameRules.helpExpired(1000, 1001 + GameConfig.HELP_TIMEOUT_MS));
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
