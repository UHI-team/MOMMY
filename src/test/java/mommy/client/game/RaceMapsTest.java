package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.RaceMap;

/** 경쟁 맵: 서버가 정상 도착을 확인하는 높이(RaceMap.finishY)가 그 맵의 정상 체크포인트 높이와 같아야 한다 */
class RaceMapsTest {

    @Test
    void finishHeightMatchesEachMapSummit() {
        for (RaceMap rm : RaceMap.values()) {
            MapData m = GameMaps.race(rm);
            MapData.Checkpoint top = m.checkpoint(GameConfig.SUMMIT_INDEX);
            assertNotNull(top, rm + " 정상 체크포인트");
            assertEquals(top.y(), rm.finishY(), 0.05, rm + " 정상 높이");
        }
    }
}
