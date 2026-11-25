package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.GameConfig;

/**
 * 지형 겹침 검사(TerrainCollider: dyn4j 볼록 분해 + SAT) 확인.
 * 정답은 java.awt.geom.Area 로 모양끼리 정확히 겹쳐 본 결과와 비교한다.
 *
 * 담당: 게임플레이팀(조작)
 */
class TerrainColliderTest {

    /** 오목한 U 자 + 비스듬한 면이 섞인 다각형 (px) */
    private static final double[] U_SHAPE = {
            100, 100, 400, 100, 400, 300, 330, 300, 330, 160, 250, 200, 170, 160, 170, 300, 100, 300};

    @Test
    void concavePolygonIsSplitIntoConvexPiecesThatMatchTheShape() {
        Shape u = TestTerrain.poly(U_SHAPE);
        TerrainCollider col = new TerrainCollider(List.of(u));
        assertTrue(col.pieceCount() >= 2, "오목하면 여러 볼록 조각으로 나뉜다: " + col.pieceCount());

        Area terrainPx = new Area(AffineTransform.getScaleInstance(TestTerrain.PX, TestTerrain.PX)
                .createTransformedShape(u));
        Shape hammer = octagonShape();
        int checked = 0, hits = 0;
        for (double x = 60.37; x < 440; x += 3.1) {
            for (double y = 60.21; y < 340; y += 3.3) {
                Area h = new Area(AffineTransform.getTranslateInstance(x, y).createTransformedShape(hammer));
                h.intersect(terrainPx);
                boolean expect = !h.isEmpty();
                assertEquals(expect, col.hammerTouches(x, y), "망치 (" + x + ", " + y + ")");
                checked++;
                if (expect) hits++;
            }
        }
        assertTrue(hits > 100 && hits < checked, "골고루 검사했는지: " + hits + "/" + checked);
    }

    @Test
    void bodyBoxUsesTheOriginalHitboxOffsets() {
        TerrainCollider col = new TerrainCollider(TestTerrain.floor()); // 윗면 100 px
        double bottom = -TerrainCollider.BODY_B; // 37.06
        assertFalse(col.bodyTouches(500, 100 + bottom + 0.01), "상자 바닥이 바닥 위");
        assertTrue(col.bodyTouches(500, 100 + bottom - 0.01), "상자 바닥이 바닥 안");
        assertFalse(col.bodyTouches(500, 100 + bottom), "모서리가 딱 맞닿기만 하면 닿은 게 아니다(원본 픽셀 판정처럼)");

        // 왼쪽 10.43, 오른쪽 6.32 (비대칭)
        List<Shape> wall = List.of(TestTerrain.box(600, 0, 700, 1000));
        TerrainCollider w = new TerrainCollider(wall);
        assertTrue(w.bodyTouches(600 - 6.3, 500));
        assertFalse(w.bodyTouches(600 - 6.33, 500));
        assertTrue(w.bodyTouches(700 + 10.42, 500));
        assertFalse(w.bodyTouches(700 + 10.44, 500));
        assertEquals(-10.43, TerrainCollider.BODY_L, 1e-9);
        assertEquals(12.56, TerrainCollider.BODY_T, 1e-9);
        assertEquals(4, TerrainCollider.HAMMER_HALF, 1e-9);
    }

    @Test
    void emptyTerrainAndFarAwayQueriesAreFree() {
        TerrainCollider none = new TerrainCollider(List.of());
        assertFalse(none.bodyTouches(0, 0));
        assertFalse(none.hammerTouches(10, 10));
        TerrainCollider floor = new TerrainCollider(TestTerrain.floor());
        assertFalse(floor.bodyTouches(-5000, 3000), "격자 밖 왼쪽 위");
        assertFalse(floor.hammerTouches(99999, 50), "격자 밖 오른쪽");
        assertFalse(floor.hammerTouches(500, -5000), "격자 밖 아래");
        assertTrue(floor.hammerTouches(500, 50), "바닥 안");
    }

    @Test
    void gameConfigNumbersMatchTheOriginal() {
        // 공통 상수(m)를 px 로 되돌리면 원본 숫자 (망치 최대 길이만 12주차에 원본 102 → 77 px 로 줄임)
        assertEquals(26, GameConfig.HAMMER_MIN_LEN * GameConfig.SCRATCH_PX_PER_M, 1e-9);
        assertEquals(77, GameConfig.HAMMER_MAX_LEN * GameConfig.SCRATCH_PX_PER_M, 1e-9);
        assertEquals(77, ScratchClimber.MAX_LEN, 0, "계산기 기본 최대 길이 = 공통 상수");
        assertEquals(102, ScratchClimber.ORIGINAL_MAX_LEN, 0, "원본 MAX LEN 은 기록으로 남겨 둔다");
        assertEquals(77, Tuning.Param.MAX_LEN.defaultValue, 0, "손맛 창 기본값 = 77");
        assertEquals(102, Tuning.Param.MAX_LEN.originalValue, 0);
        assertEquals(20, GameConfig.HAMMER_PIVOT_DY * GameConfig.SCRATCH_PX_PER_M, 1e-9);
        assertEquals(ScratchClimber.COY, GameConfig.HAMMER_PIVOT_DY * GameConfig.SCRATCH_PX_PER_M, 1e-9);
    }

    @Test
    void realMapBuildsAndCurvedShapesAreFlattened() {
        MapData m = GameMaps.current();
        TerrainCollider col = new TerrainCollider(m.terrain());
        assertTrue(col.pieceCount() >= m.terrain().size());

        Path2D.Double rounded = new Path2D.Double(new java.awt.geom.RoundRectangle2D.Double(1, 1, 4, 2, 1, 1));
        TerrainCollider r = new TerrainCollider(List.of(rounded, new Rectangle2D.Double(10, 1, 2, 2)));
        assertTrue(r.hammerTouches(3 * 40, 2 * 40), "둥근 모양도 다각형으로 펴서 쓴다");
        assertTrue(r.hammerTouches(11 * 40, 2 * 40));
    }

    /** TerrainCollider 망치 팔각형과 같은 모양 (가운데 원점, px) */
    private static Shape octagonShape() {
        double h = TerrainCollider.HAMMER_HALF, k = h - TerrainCollider.HAMMER_CORNER;
        Path2D.Double p = new Path2D.Double();
        p.moveTo(h, -k);
        p.lineTo(h, k);
        p.lineTo(k, h);
        p.lineTo(-k, h);
        p.lineTo(-h, k);
        p.lineTo(-h, -k);
        p.lineTo(-k, -h);
        p.lineTo(k, -h);
        p.closePath();
        return p;
    }
}
