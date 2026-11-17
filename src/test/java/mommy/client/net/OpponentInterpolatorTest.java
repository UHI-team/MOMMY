package mommy.client.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.PlayerState;

/**
 * 상대 보간기 단위 테스트. 시간을 직접 넣어서 결과가 매번 똑같이 나온다.
 * 지연은 100ms (GameConfig.INTERPOLATION_DELAY_MS 와 같음).
 *
 * 담당: 클라이언트 네트워크팀
 */
class OpponentInterpolatorTest {

    private static final double EPS = 1e-9;
    /** nanoTime 흉내: 아무 기준값 + ms */
    private static final long BASE = 7_000_000_000L;

    private static long ms(long millis) {
        return BASE + millis * 1_000_000L;
    }

    private static PlayerState at(double x, double y) {
        return new PlayerState(x, y, 0, 0, 1.0, 0, 0);
    }

    private final OpponentInterpolator interp = new OpponentInterpolator(100);

    @Test
    void emptyBufferReturnsNull() {
        assertNull(interp.sample(ms(5000)));
        interp.add(ms(1000), at(1, 1));
        interp.clear();
        assertNull(interp.sample(ms(1100)));
    }

    @Test
    void middleOfTwoSamples() {
        PlayerState a = new PlayerState(2.0, 10.0, 0.0, 0.0, 1.0, 0, 0);
        PlayerState b = new PlayerState(2.4, 11.0, 0.2, 1.0, 2.0, 0, 0);
        interp.add(ms(1000), a);
        interp.add(ms(1040), b);

        // 지금 1120ms → 그릴 시점 1020ms → 정확히 가운데
        PlayerState mid = interp.sample(ms(1120));
        assertEquals(2.2, mid.x(), EPS);
        assertEquals(10.5, mid.y(), EPS);
        assertEquals(0.1, mid.bodyAngle(), EPS);
        assertEquals(0.5, mid.hammerAngle(), EPS);
        assertEquals(1.5, mid.hammerLen(), EPS);

        // 그릴 시점이 1010ms → 25% 지점
        assertEquals(2.1, interp.sample(ms(1110)).x(), EPS);
    }

    @Test
    void beforeFirstSampleShowsFirstSample() {
        PlayerState a = at(1, 1);
        interp.add(ms(1000), a);
        // 받은 지 50ms → 그릴 시점(950ms)은 첫 샘플보다 앞 → 첫 샘플 그대로
        assertSame(a, interp.sample(ms(1050)));
    }

    @Test
    void angleTurnsTheShortWay() {
        // 3.0rad 에서 -3.0rad 로: 긴 쪽(0 을 지나 6rad)이 아니라 π 를 지나는 짧은 쪽(약 0.28rad)으로 돌아야 한다
        interp.add(ms(1000), new PlayerState(0, 0, 3.0, 3.0, 1, 0, 0));
        interp.add(ms(1040), new PlayerState(0, 0, -3.0, -3.0, 1, 0, 0));
        PlayerState mid = interp.sample(ms(1120));
        assertEquals(-1.0, Math.cos(mid.bodyAngle()), 1e-3); // 가운데는 π 근처
        assertEquals(-1.0, Math.cos(mid.hammerAngle()), 1e-3);
    }

    @Test
    void teleportJumpsInsteadOfSliding() {
        PlayerState a = at(0, 10);
        PlayerState b = at(0, 13.5); // 3.5m 차이 → 순간이동 (끌어올리기 등)
        interp.add(ms(1000), a);
        interp.add(ms(1040), b);
        // 가운데 시점이라도 중간(11.75)을 그리지 않고 바로 새 위치
        assertSame(b, interp.sample(ms(1120)));

        // 3m 보다 가까우면 평소처럼 보간
        OpponentInterpolator near = new OpponentInterpolator(100);
        near.add(ms(1000), at(0, 10));
        near.add(ms(1040), at(0, 12));
        assertEquals(11.0, near.sample(ms(1120)).y(), EPS);
    }

    @Test
    void futureIsExtrapolatedAtMost100msThenHeld() {
        interp.add(ms(1000), new PlayerState(0, 0, 0, 0, 1, 10, 0));
        interp.add(ms(1040), new PlayerState(1, 0, 0, 0, 1, 10, -5)); // 10 m/s 오른쪽, 5 m/s 아래

        // 그릴 시점 1090ms: 최신(1040ms)보다 50ms 미래 → 속도로 0.05초만큼 앞질러 그림
        PlayerState p = interp.sample(ms(1190));
        assertEquals(1.5, p.x(), EPS);
        assertEquals(-0.25, p.y(), EPS);

        // 그릴 시점 1240ms: 200ms 미래지만 100ms 까지만 → x = 1 + 10 × 0.1 = 2
        assertEquals(2.0, interp.sample(ms(1340)).x(), EPS);
        // 더 지나도 그 자리에 멈춤
        assertEquals(2.0, interp.sample(ms(1900)).x(), EPS);

        // 1초 넘게 안 오면 예측을 그만두고 마지막으로 받은 값
        PlayerState stale = interp.sample(ms(2100));
        assertEquals(1.0, stale.x(), EPS);
        assertEquals(0.0, stale.y(), EPS);
    }

    @Test
    void keepsAboutOneSecondOfSamples() {
        // 30Hz 로 3초 동안 넣으면 최근 1초 정도(31개 안팎)만 남는다
        for (int i = 0; i <= 90; i++) {
            interp.add(ms(1000 + i * 1000L / 30), at(i * 0.01, 0));
        }
        int n = interp.size();
        assertTrue(n >= 29 && n <= 32, "보관 개수: " + n);
        // 최신 쪽 보간은 그대로 동작
        assertNotNull(interp.sample(ms(4000)));
    }

    @Test
    void ignoresOlderSampleAndReplacesSameTime() {
        interp.add(ms(1000), at(1, 0));
        interp.add(ms(900), at(99, 0));   // 시간이 거꾸로 → 무시
        interp.add(ms(1000), at(2, 0));   // 같은 시각 → 새 값으로 교체
        assertEquals(1, interp.size());
        assertEquals(2.0, interp.sample(ms(1000)).x(), EPS);
    }
}
