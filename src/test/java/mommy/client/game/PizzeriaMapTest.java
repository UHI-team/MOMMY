package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.Role;

/** 맵이 약속(MapData 주석)대로 만들어졌는지 확인하고, 맵 전체 그림을 build/gameplay 에 저장한다 (담당: 게임플레이팀) */
class PizzeriaMapTest {

    private final MapData map = PizzeriaMap.create();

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
    void sizeIsInPlannedRange() {
        assertTrue(map.width() >= 20 && map.width() <= 30);
        double summitY = map.checkpoint(GameConfig.SUMMIT_INDEX).y();
        assertTrue(summitY >= 50 && summitY <= 70, "정상 높이 " + summitY);
        assertTrue(map.height() > summitY + 2);
    }

    @Test
    void spawnsAreOnTheFloorAndNotInsideTerrain() {
        double mom = map.spawnX(Role.MOM), dad = map.spawnX(Role.DAD);
        assertTrue(mom < dad, "엄마가 왼쪽, 아빠가 오른쪽");
        for (double x : new double[] {mom, dad}) {
            assertFalse(overlapsTerrain(x, map.spawnY() + 0.02, GameConfig.POT_RADIUS), "스폰이 지형 안 x=" + x);
            assertTrue(overlapsTerrain(x, map.spawnY() - 0.1, GameConfig.POT_RADIUS), "스폰 바로 아래에 바닥이 있어야");
        }
    }

    @Test
    void everyCheckpointHasRoomToStandAndGroundBelow() {
        for (MapData.Checkpoint c : map.checkpoints()) {
            assertFalse(overlapsTerrain(c.x(), c.y() + 0.1, GameConfig.POT_RADIUS), c.label() + " 자리에 지형이 있다");
            assertFalse(overlapsTerrain(c.x(), c.y() + 1.3, GameConfig.POT_RADIUS), c.label() + " 위가 막혀 있다");
            assertTrue(overlapsTerrain(c.x(), c.y() - 0.1, GameConfig.POT_RADIUS), c.label() + " 아래에 단이 없다");
        }
    }

    @Test
    void terrainPiecesAreValidConvexPolygons() {
        for (Shape s : map.terrain()) {
            assertDoesNotThrow(() -> org.dyn4j.geometry.Geometry.createPolygon(ClimbWorld.toCcwVertices(s)),
                    "볼록 다각형이 아님: " + s.getBounds2D());
            Rectangle2D b = s.getBounds2D();
            assertTrue(b.getMinX() >= 0 && b.getMaxX() <= map.width() && b.getMinY() >= 0 && b.getMaxY() <= map.height(),
                    "맵 밖 지형: " + b);
        }
        assertDoesNotThrow(() -> new ClimbWorld(map.terrain(), map.spawnX(Role.MOM), map.spawnY()));
    }

    @Test
    void routeStepsAreGentleEnough() {
        for (PizzeriaMap.Step st : PizzeriaMap.route()) {
            assertTrue(st.rise() > 0.5 && st.rise() <= 1.6, st.name() + " 높이 " + st.rise());
        }
    }

    @Test
    void writeOverviewPng() throws IOException {
        File dir = new File("build/gameplay");
        dir.mkdirs();
        ImageIO.write(DebugRenderer.overview(map, List.of(), 20), "png", new File(dir, "map_overview.png"));
    }

    /** (x, y) 중심, 반지름 r 원이 지형과 겹치는지 */
    private boolean overlapsTerrain(double x, double y, double r) {
        Area circle = new Area(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
        for (Shape s : map.terrain()) {
            Area a = new Area(s);
            a.intersect(circle);
            if (!a.isEmpty()) return true;
        }
        return false;
    }
}
