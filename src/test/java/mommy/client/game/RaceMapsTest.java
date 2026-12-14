package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.RaceMap;

/**
 * 경쟁 맵: 서버가 점수를 매기는 높이 범위(RaceMap.baseY ~ finishY)가 실제 맵과 맞아야 한다.
 * baseY = 바닥에 선 높이(0점), finishY = 정상 체크포인트 높이(만점).
 */
class RaceMapsTest {

    @Test
    void finishHeightMatchesEachMapSummit() {
        for (RaceMap rm : RaceMap.values()) {
            MapData m = GameMaps.race(rm);
            MapData.Checkpoint top = m.checkpoint(GameConfig.SUMMIT_INDEX);
            assertNotNull(top, rm + " 정상 체크포인트");
            assertEquals(top.y(), rm.finishY(), 0.05, rm + " 정상 높이 " + top.y());
        }
    }

    @Test
    void baseHeightMatchesEachMapSpawn() {
        for (RaceMap rm : RaceMap.values()) {
            MapData m = GameMaps.race(rm);
            assertEquals(m.spawnY(), rm.baseY(), 0.1, rm + " 바닥 높이 " + m.spawnY());
            assertEquals(0, rm.points(m.spawnY()), rm + " 바닥은 0점 근처");
        }
    }

    @Test
    void pointsGrowWithHeightAndCapAtSummit() {
        for (RaceMap rm : RaceMap.values()) {
            assertEquals(0, rm.points(rm.baseY() - 3));
            int full = rm.points(rm.finishY());
            assertTrue(full > 300, rm + " 만점 " + full);
            assertEquals(full, rm.points(rm.finishY() + 10));
            assertTrue(rm.points(rm.baseY() + 5) == 50, rm + " 5 m = 50점");
        }
    }
}
