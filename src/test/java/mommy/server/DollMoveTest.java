package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;

/**
 * 인형 움직임(Doll.chase)과 연타 속도 제한(MashLimiter) 단위 테스트. 소켓 없이 계산만 확인한다.
 *
 * 담당: 서버팀
 */
class DollMoveTest {

    @Test
    void dollMovesStraightBySpeedTimesTime() {
        Doll doll = new Doll(1, 0, null, 0, 0, 1000); // 구간 0 → 0.9 m/s
        double left = doll.chase(3, 4, 2000);           // 1초 → 거리 5 쪽으로 0.9m
        assertEquals(0.54, doll.x, 1e-9);
        assertEquals(0.72, doll.y, 1e-9);
        assertEquals(4.1, left, 1e-9);

        left = doll.chase(3, 4, 2000); // 시간이 안 지났으면 그대로
        assertEquals(0.54, doll.x, 1e-9);
        assertEquals(4.1, left, 1e-9);
    }

    @Test
    void dollStopsAtTargetWithoutOvershooting() {
        Doll doll = new Doll(1, 3, null, 0, 0, 0); // 구간 3 → 1.65 m/s
        assertEquals(0, doll.chase(1, 0, 10_000), 1e-9);
        assertEquals(1.0, doll.x, 1e-9, "목표를 지나치지 않음");
        assertEquals(0.0, doll.y, 1e-9);
    }

    @Test
    void mashLimiterAllowsAtMostNPerSlidingSecond() {
        MashLimiter limiter = new MashLimiter(GameConfig.MASH_MAX_PER_SECOND);
        for (int i = 0; i < GameConfig.MASH_MAX_PER_SECOND; i++) {
            assertTrue(limiter.tryCount(1000 + i), (i + 1) + "번째는 셈");
        }
        assertFalse(limiter.tryCount(1500), "1초 안에 15번째는 버림");
        assertFalse(limiter.tryCount(1999), "아직 첫 번째 기록(1000)에서 1초가 안 됨");
        assertTrue(limiter.tryCount(2000), "첫 번째 기록이 1초 지나 빠지면 다시 셈");
        assertFalse(limiter.tryCount(2000), "한 자리만 비었으므로 바로 다음은 버림");

        limiter.reset();
        assertTrue(limiter.tryCount(2001), "새 연타는 처음부터");
    }
}
