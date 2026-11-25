package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.Role;

/**
 * 임시 맵(PizzeriaMap)이 약속(MapData 주석)대로 만들어졌는지 확인하고, 맵 전체 그림을 build/gameplay 에 저장한다.
 * 몸이 서는 자리는 원본 몸 상자(BODY_*)로 검사한다.
 *
 * 담당: 게임플레이팀(조작)
 */
class PizzeriaMapTest {

    private static final double PX = GameConfig.SCRATCH_PX_PER_M;
    private final MapData map = PizzeriaMap.create();
    private final TerrainCollider col = new TerrainCollider(map.terrain());

    /** 기준점 (x, y) m 에 몸 상자를 두면 지형과 겹치는가 */
    private boolean blocked(double x, double y) {
        return col.bodyTouches(x * PX, y * PX);
    }

    @Test
    void checkpointsAreOrderedAndEndAtSummit() {
        List<MapData.Checkpoint> cps = map.checkpoints();
        assertEquals(GameConfig.SUMMIT_INDEX, cps.size());
        double prevY = map.spawnY();
        for (int i = 0; i < cps.size(); i++) {
            MapData.Checkpoint c = cps.get(i);
            assertEquals(i + 1, c.index());
            assertFalse(c.label().isBlank());
            assertTrue(c.y() > prevY + 5, "체크포인트 " + c.index() + " 이 앞 단계보다 충분히 높아야 한다");
            assertTrue(c.x() > 1 && c.x() < map.width() - 1);
            prevY = c.y();
        }
        assertNotNull(map.checkpoint(GameConfig.SUMMIT_INDEX));
        assertEquals("정상", map.checkpoint(GameConfig.SUMMIT_INDEX).label());
    }

    @Test
    void spawnsAreOnTheFloorAndNotInsideTerrain() {
        double mom = map.spawnX(Role.MOM), dad = map.spawnX(Role.DAD);
        assertTrue(mom < dad, "엄마가 왼쪽, 아빠가 오른쪽");
        for (double x : new double[] {mom, dad}) {
            assertFalse(blocked(x, map.spawnY()), "스폰이 지형 안 x=" + x);
            assertTrue(blocked(x, map.spawnY() - 2 / PX), "스폰 바로 아래에 바닥이 있어야");
        }
    }

    @Test
    void everyCheckpointHasRoomToStandAndGroundBelow() {
        for (MapData.Checkpoint c : map.checkpoints()) {
            assertFalse(blocked(c.x(), c.y() + 0.1), c.label() + " 자리에 지형이 있다");
            assertFalse(blocked(c.x(), c.y() + 0.5), c.label() + " 위가 막혀 있다 (F9 순간이동 자리)");
            assertTrue(blocked(c.x(), c.y() - 0.1), c.label() + " 아래에 단이 없다");
        }
    }

    @Test
    void terrainPiecesAreInsideTheMapAndBuild() {
        for (Shape s : map.terrain()) {
            Rectangle2D b = s.getBounds2D();
            assertTrue(b.getMinX() >= 0 && b.getMaxX() <= map.width() && b.getMinY() >= 0 && b.getMaxY() <= map.height(),
                    "맵 밖 지형: " + b);
        }
        assertDoesNotThrow(() -> new TerrainCollider(map.terrain()));
    }

    @Test
    void gameMapsCurrentGivesAPlayableMap() {
        MapData m = GameMaps.current();
        assertNotNull(m);
        assertFalse(m.terrain().isEmpty());
        TerrainCollider c = new TerrainCollider(m.terrain());
        for (Role r : Role.values()) {
            assertFalse(c.bodyTouches(m.spawnX(r) * PX, m.spawnY() * PX), "시작 자리가 지형 안이면 안 된다: " + r);
        }
    }

    @Test
    void writeOverviewPng() throws IOException {
        File dir = new File("build/gameplay");
        dir.mkdirs();
        ImageIO.write(DebugRenderer.overview(map, List.of(), 20), "png", new File(dir, "map_overview.png"));
    }
}
