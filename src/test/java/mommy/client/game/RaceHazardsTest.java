package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.RaceMap;

/** 스테이지 장애물: 시계만으로 정해지고(모두가 같은 것을 봄), 맵마다 자주 나오고, 닿으면 밀고, 경고는 안 민다 */
class RaceHazardsTest {

    @Test
    void sameClockSameHazards() {
        for (RaceMap m : RaceMap.values()) {
            for (long t : new long[] {0, 1234, 99_999_000}) {
                assertEquals(RaceHazards.at(m, t), RaceHazards.at(m, t), m + " " + t);
            }
        }
    }

    @Test
    void everyMapHasMovingHazardsOftenAndInsideTheMap() {
        for (RaceMap m : RaceMap.values()) {
            mommy.client.api.MapData md = GameMaps.race(m);
            int seen = 0;
            for (long t = 0; t < 20_000; t += 500) {
                List<RaceHazards.Hazard> list = RaceHazards.at(m, t);
                if (list.stream().anyMatch(h -> !h.warning())) seen++;
                for (RaceHazards.Hazard h : list) {
                    assertTrue(h.x() > 0 && h.x() < md.width(), m + " x " + h.x());
                    assertTrue(h.y() > 0 && h.y() < md.height(), m + " y " + h.y());
                }
            }
            assertTrue(seen >= 20, m + ": 20초 중 장애물이 보이는 때 " + seen + "/40");
        }
    }

    @Test
    void touchingPushesAndWarningsDoNot() {
        RaceHazards.Hazard ball = new RaceHazards.Hazard(RaceHazards.Kind.BALL, 5, 5, 0.55, 0, 0.2, 0, 5, 10, false);
        double[] p = RaceHazards.pushOf(ball, 5.3, 5.2, 0.5, 0.8);
        assertNotNull(p);
        assertTrue(p[0] > 0, "쇠공이 오른쪽으로 흔들리면 오른쪽으로 민다");
        assertNull(RaceHazards.pushOf(ball, 8, 5, 0.5, 0.8), "멀면 안 민다");
        RaceHazards.Hazard barrel = new RaceHazards.Hazard(RaceHazards.Kind.BARREL, 5, 5, 0.4, 0, -0.1, 0, 0, 0, false);
        assertTrue(RaceHazards.pushOf(barrel, 5, 5, 0.5, 0.8)[0] < 0, "굴러오는 쪽으로");
        RaceHazards.Hazard warn = new RaceHazards.Hazard(RaceHazards.Kind.BRICK, 5, 5, 0.28, 0, 0, 0, 0, 0, true);
        assertNull(RaceHazards.pushOf(warn, 5, 5, 0.5, 0.8), "경고는 안 민다");
        RaceHazards.Hazard brick = new RaceHazards.Hazard(RaceHazards.Kind.BRICK, 5, 5, 0.28, 0, 0, -0.2, 0, 0, false);
        assertTrue(RaceHazards.pushOf(brick, 5, 5, 0.5, 0.8)[1] < 0, "벽돌은 아래로");
    }

    @Test
    void bricksWarnBeforeTheyFall() {
        // 어떤 자리든 떨어지기 전에는 경고가 먼저 나온다: 경고가 보인 자리에서 곧 벽돌이 떨어진다
        for (long t = 0; t < 30_000; t += 100) {
            for (RaceHazards.Hazard w : RaceHazards.at(RaceMap.CLIFF, t)) {
                if (!w.warning()) continue;
                boolean falls = false;
                for (long dt = 100; dt <= RaceHazards.BRICK_WARN_MS + 200; dt += 100) {
                    for (RaceHazards.Hazard b : RaceHazards.at(RaceMap.CLIFF, t + dt)) {
                        if (!b.warning() && Math.abs(b.x() - w.x()) < 1e-9) falls = true;
                    }
                }
                assertTrue(falls, "경고 뒤에 벽돌이 떨어져야 한다 (t=" + t + ", x=" + w.x() + ")");
                return;
            }
        }
        throw new AssertionError("30초 동안 경고가 한 번도 없다");
    }
}
