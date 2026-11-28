package mommy.client.fps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.escape.EscapeMap;

/** 미니맵 평면도 그림과 방 이름 자리, 타격음 분류 (담당: 허윤) */
class MiniMapTest {

    private final EscapeMap map = EscapeMap.get();

    private static int alphaAt(BufferedImage img, double x, double z) {
        int px = (int) ((x + MiniMap.MARGIN) * MiniMap.PX), pz = (int) ((z + MiniMap.MARGIN) * MiniMap.PX);
        return img.getRGB(px, pz) >>> 24;
    }

    @Test
    void planShowsRoomsAndLeavesWallsAndOutsideTransparent() {
        for (int level = 0; level < 2; level++) {
            BufferedImage img = MiniMap.renderPlan(map, level);
            assertEquals((EscapeMap.W + 2 * MiniMap.MARGIN) * MiniMap.PX, img.getWidth());
            assertEquals((EscapeMap.H + 2 * MiniMap.MARGIN) * MiniMap.PX, img.getHeight());
            assertEquals(0, alphaAt(img, -10, -10), "맵 바깥 빈 칸은 투명");
        }
        BufferedImage f1 = MiniMap.renderPlan(map, EscapeMap.F1);
        assertTrue(alphaAt(f1, 31.5, 37.5) > 150, "식당 홀 바닥은 보임");
        BufferedImage b1 = MiniMap.renderPlan(map, EscapeMap.B1);
        assertTrue(alphaAt(b1, 55.5, 27.5) > 150, "지하 복도 바닥은 보임");
        // 한 칸 안쪽 깊은 벽 (양쪽이 다 벽인 곳) 은 투명
        int solidDeep = 0;
        for (int cz = 1; cz < EscapeMap.H - 1; cz++) {
            for (int cx = 1; cx < EscapeMap.W - 1; cx++) {
                boolean allSolid = true;
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) allSolid &= map.zone(EscapeMap.F1, cx + dx, cz + dz) == EscapeMap.Zone.SOLID;
                }
                if (allSolid) {
                    assertEquals(0, alphaAt(f1, cx + 0.5, cz + 0.5), "벽 속 " + cx + "," + cz);
                    solidDeep++;
                }
            }
        }
        assertTrue(solidDeep > 10);
    }

    @Test
    void roomLabelsNameTheBigRoomsOnEachFloor() {
        List<String> f1 = MiniMap.roomLabels(map, EscapeMap.F1).stream().map(MiniMap.RoomLabel::text).toList();
        List<String> b1 = MiniMap.roomLabels(map, EscapeMap.B1).stream().map(MiniMap.RoomLabel::text).toList();
        for (String name : List.of("식당 홀", "주방", "박사 방", "무대", "계단", "뒷골목")) assertTrue(f1.contains(name), "1층: " + name + " " + f1);
        for (String name : List.of("보일러실", "냉동 창고", "인형 창고", "박사의 작업실", "계단")) assertTrue(b1.contains(name), "지하: " + name + " " + b1);
        assertEquals(1, f1.stream().filter("복도"::equals).count(), "복도 이름은 한 번만");
        for (MiniMap.RoomLabel l : MiniMap.roomLabels(map, EscapeMap.F1)) {
            assertTrue(l.x() > 0 && l.x() < EscapeMap.W && l.z() > 0 && l.z() < EscapeMap.H);
        }
    }

    @Test
    void punchKindsFollowSurfaces() {
        assertEquals("wood", FpsSounds.punchOf(EscapeMap.Surface.DOOR_WOOD));
        assertEquals("metal", FpsSounds.punchOf(EscapeMap.Surface.FROST));
        assertEquals("box", FpsSounds.punchOf(EscapeMap.Surface.CARDBOARD));
        assertEquals("wall", FpsSounds.punchOf(EscapeMap.Surface.MIRROR));
        assertEquals("soft", FpsSounds.punchOf(EscapeMap.Surface.TABLECLOTH));
        assertEquals("plastic", FpsSounds.punchOf(EscapeMap.Surface.PLASTIC_GREEN));
        for (EscapeMap.Surface s : EscapeMap.Surface.values()) {
            assertTrue(mommy.common.escape.EscapeRules.SWING_KINDS.contains(FpsSounds.punchOf(s)), "분류가 FSWING 목록 안: " + s);
        }
        assertEquals("swing", FpsSounds.swingSound(mommy.common.escape.EscapeRules.SWING_NONE));
        assertEquals("punch_box", FpsSounds.swingSound("box"));
        assertEquals(0.0, FpsSounds.distanceVolume(mommy.common.escape.EscapeRules.HEAR_RANGE_M + 1, true, true), 1e-9);
        assertTrue(FpsSounds.distanceVolume(3, true, true) > FpsSounds.distanceVolume(3, true, false));
        assertTrue(FpsSounds.distanceVolume(3, true, false) > FpsSounds.distanceVolume(3, false, false));
        assertTrue(FpsSounds.pan(0, 1, 0) > 0 && FpsSounds.pan(0, -1, 0) < 0, "북쪽을 볼 때 동쪽은 오른쪽");
        assertTrue(FpsSounds.pan(90, 0, 1) > 0, "동쪽을 볼 때 남쪽은 오른쪽");
    }
}
