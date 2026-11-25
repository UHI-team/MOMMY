package mommy.client.game.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.dyn4j.geometry.Convex;
import org.dyn4j.geometry.Vector2;
import org.dyn4j.geometry.decompose.Bayazit;
import org.dyn4j.geometry.decompose.Decomposer;
import org.dyn4j.geometry.decompose.EarClipping;
import org.dyn4j.geometry.decompose.SweepLine;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.Move;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;

/**
 * 새 맵 BasementCliffMap 검사 (창 없이).
 * <ul>
 *   <li>다각형: 단순(자기 교차 없음), 넓이 &gt; 0, 맵 안, dyn4j 볼록 분해 가능</li>
 *   <li>망치 끼임: 격자(2.5 cm)로 훑어 0.15~0.6 m 폭에 0.5 m 넘게 깊은 틈, 0.15 m 보다 좁은 깊은 금, 0.1 m 보다 얇은 가시가 없음</li>
 *   <li>스폰·체크포인트: 몸 상자가 지형 밖, 바로 아래 땅, 체크포인트 번호 순서대로 높아짐, 턱이 넓음</li>
 *   <li>의도한 길(route): 서는 자리 유효, 망치 닿는 거리, 걷는 구간 턱 높이·머리 위 공간, 떨어지면 받쳐 주는 턱</li>
 * </ul>
 * 미리보기 그림은 {@link #writePreviewImages()} 가 build/map/ 에 저장한다.
 *
 * 담당: 맵팀
 */
class BasementCliffMapTest {

    /** 격자 칸 크기 (m) */
    private static final double RES = 0.025;
    /** 망치 머리가 닿는 최대 거리 (몸 기준점 → 머리 중심). 원래 2.55 m 에서 0.1 m 여유 */
    private static final double REACH = GameConfig.HAMMER_MAX_LEN - 0.1;

    private static MapData map;
    private static List<RouteStep> route;
    private static MapRaster raster;

    @BeforeAll
    static void build() {
        map = BasementCliffMap.create();
        route = BasementCliffMap.route();
        raster = new MapRaster(map, RES);
    }

    // =====================================================================
    // 다각형
    // =====================================================================

    @Test
    void sizeIsInRange() {
        assertTrue(map.height() >= 90 && map.height() <= 130, "높이 90~130 m");
        assertTrue(map.width() >= 30 && map.width() <= 60, "너비 30~60 m");
        assertTrue(BasementCliffMap.SUMMIT_TOP >= 85, "정상이 충분히 높다");
    }

    @Test
    void polygonsAreSimpleWithPositiveAreaInsideMap() {
        int total = 0;
        for (int i = 0; i < map.terrain().size(); i++) {
            List<double[]> v = vertices(map.terrain().get(i));
            String id = "다각형 " + i + " (" + map.terrainKinds().get(i) + ")";
            assertTrue(v.size() >= 3, id + ": 꼭짓점 3개 이상");
            total += v.size();
            for (int k = 0; k < v.size(); k++) {
                double[] a = v.get(k), b = v.get((k + 1) % v.size());
                assertTrue(a[0] >= -1e-9 && a[0] <= map.width() + 1e-9 && a[1] >= -1e-9 && a[1] <= map.height() + 1e-9,
                        id + ": 맵 밖 꼭짓점 " + a[0] + ", " + a[1]);
                assertTrue(Math.hypot(b[0] - a[0], b[1] - a[1]) >= 0.015, id + ": 너무 짧은 변 at " + a[0] + "," + a[1]);
            }
            assertTrue(area(v) > 0.05, id + ": 넓이가 너무 작다");
            String cross = selfIntersection(v);
            assertTrue(cross == null, id + ": 자기 교차 " + cross);
        }
        assertTrue(map.terrain().size() <= 300, "다각형 " + map.terrain().size() + "개");
        assertTrue(total <= 4000, "꼭짓점 " + total + "개");
        System.out.printf("[map] 다각형 %d개, 꼭짓점 %d개, 장식 %d개, 길 %d걸음%n",
                map.terrain().size(), total, map.decor().size(), route.size());
    }

    @Test
    void terrainKindsMatch() {
        assertEquals(map.terrain().size(), map.terrainKinds().size());
        Set<String> ok = Set.of(MapData.KIND_ROCK, MapData.KIND_CONCRETE, MapData.KIND_WOOD, MapData.KIND_METAL,
                MapData.KIND_BOX);
        for (String k : map.terrainKinds()) assertTrue(ok.contains(k), "모르는 재질 " + k);
    }

    @Test
    void dyn4jCanDecomposeEveryPolygon() {
        // 조작팀이 어느 분해기를 쓰든 되도록 세 가지 모두 확인한다
        Decomposer[] decomposers = {new Bayazit(), new EarClipping(), new SweepLine()};
        int[] pieces = new int[decomposers.length];
        for (int i = 0; i < map.terrain().size(); i++) {
            Vector2[] pts = ccw(vertices(map.terrain().get(i)));
            for (int d = 0; d < decomposers.length; d++) {
                try {
                    List<Convex> out = decomposers[d].decompose(pts);
                    pieces[d] += out.size();
                } catch (RuntimeException e) {
                    fail("다각형 " + i + " " + decomposers[d].getClass().getSimpleName() + " 볼록 분해 실패: " + e);
                }
            }
        }
        System.out.printf("[map] dyn4j 볼록 조각: Bayazit %d개, EarClipping %d개, SweepLine %d개%n",
                pieces[0], pieces[1], pieces[2]);
    }

    // =====================================================================
    // 망치 끼임 · 얇은 조각
    // =====================================================================

    @Test
    void noNarrowDeepGapsWhereHammerHeadCanJam() {
        float[] depth = raster.narrowDepth(0.15, 0.6);
        float max = 0;
        for (float d : depth) max = Math.max(max, d);
        System.out.printf("[map] 0.15~0.6 m 폭 좁은 곳의 가장 깊은 깊이: %.2f m (기준 0.5 m)%n", max);
        List<MapRaster.Blob> bad = raster.blobs(depth, 0.5);
        assertTrue(bad.isEmpty(), "0.15~0.6 m 폭, 0.5 m 넘게 깊은 틈: " + bad);
    }

    @Test
    void noHairlineCracks() {
        // 0.15 m 원판도 못 들어가는 좁은 곳이 0.3 m 넘게 깊으면 (예: 딱 붙지 않은 조각 사이 금, 아주 좁은 V 홈) 실패
        boolean[] free = raster.free();
        boolean[] small = raster.open(free, 0.075, false);
        float[] d2 = raster.distSq(small, false);
        float[] depth = new float[free.length];
        for (int k = 0; k < free.length; k++) {
            if (free[k] && !small[k]) depth[k] = (float) (Math.sqrt(d2[k]) * raster.res);
        }
        List<MapRaster.Blob> bad = raster.blobs(depth, 0.3);
        assertTrue(bad.isEmpty(), "좁은 금: " + bad);
    }

    @Test
    void detectorsCatchPlantedProblems() {
        // 검사기가 정말 잡는지: 0.3 m 폭 깊은 틈, 25도 V 홈, 0.06 m 얇은 판을 일부러 넣은 작은 맵
        List<Shape> t = List.of(
                Outline.box(0, 0, 12, 1, 0).toPath(),
                Outline.box(2, 1, 3.5, 3, 0).toPath(),     // 이 둘 사이 0.3 m 틈 (깊이 2 m)
                Outline.box(3.8, 1, 5, 3, 0).toPath(),
                new Outline().sharp(6.2, 1).sharp(6.2, 2.5).sharp(9.5, 2.5).toPath(), // 바닥과 24도 V 홈
                Outline.box(9.8, 4, 11.8, 4.06, 0).toPath()); // 얇은 판
        MapData m = new MapData(12, 6, t, List.of(), 1, 1.5, 1.93);
        MapRaster r = new MapRaster(m, RES);
        List<MapRaster.Blob> gaps = r.blobs(r.narrowDepth(0.15, 0.6), 0.5);
        assertTrue(gaps.stream().anyMatch(bl -> bl.x0() >= 3.3 && bl.x1() <= 4.0), "0.3 m 틈을 찾아야 한다: " + gaps);
        assertTrue(gaps.stream().anyMatch(bl -> bl.x0() >= 6.2 && bl.x1() <= 9.6 && bl.y1() <= 2.6),
                "V 홈을 찾아야 한다: " + gaps);
        assertTrue(gaps.stream().noneMatch(bl -> bl.x1() <= 3.0 || (bl.x0() >= 5.0 && bl.x1() <= 6.1)),
                "직각 모서리는 문제가 아니다: " + gaps);
        List<MapRaster.Blob> thin = r.blobs(r.thinDepth(0.1), 0.1);
        assertTrue(thin.stream().anyMatch(bl -> bl.x0() >= 9.7 && bl.y0() >= 3.9), "얇은 판을 찾아야 한다: " + thin);
    }

    @Test
    void noThinSpikes() {
        float[] depth = raster.thinDepth(0.1);
        List<MapRaster.Blob> bad = raster.blobs(depth, 0.1);
        assertTrue(bad.isEmpty(), "0.1 m 보다 얇은 조각: " + bad);
    }

    // =====================================================================
    // 스폰 · 체크포인트 · 장식
    // =====================================================================

    @Test
    void spawnIsFreeWithGroundRightBelow() {
        for (double x : new double[] {map.momSpawnX(), map.dadSpawnX()}) {
            assertTrue(bodyFree(x, map.spawnY()), "스폰 몸 상자가 지형과 겹친다 x=" + x);
            double g = BasementCliffMap.surfaceBelow(map.terrain(), x, map.spawnY());
            double feet = map.spawnY() + GameConfig.BODY_BOTTOM;
            assertTrue(feet - g >= 0 && feet - g < 0.1, "스폰 바로 아래 땅 (발 " + feet + ", 땅 " + g + ")");
        }
        assertTrue(map.momSpawnX() < map.dadSpawnX(), "엄마 왼쪽, 아빠 오른쪽");
        assertTrue(Math.abs(map.spawnY() - (BasementCliffMap.FLOOR_TOP + 0.93)) < 0.05);
    }

    @Test
    void checkpointsStandOnWideLedgesInOrder() {
        List<MapData.Checkpoint> cps = map.checkpoints();
        assertEquals(GameConfig.SUMMIT_INDEX, cps.size());
        double lastY = map.spawnY();
        for (int i = 0; i < cps.size(); i++) {
            MapData.Checkpoint c = cps.get(i);
            assertEquals(i + 1, c.index(), "번호 순서");
            assertNotNull(c.label());
            assertTrue(c.y() > lastY + 10, "체크포인트 " + c.index() + " 가 앞보다 충분히 높다");
            lastY = c.y();
            assertTrue(bodyFree(c.x(), c.y()), "체크포인트 " + c.index() + " 몸 상자가 지형과 겹친다");
            double g = BasementCliffMap.surfaceBelow(map.terrain(), c.x(), c.y());
            assertEquals(c.y() - 0.93, g, 0.05, "체크포인트 " + c.index() + " 아래 0.93 m 에 땅");
            // 넓은 턱: 좌우 1.5 m 까지 같은 높이 땅, 머리 위 3 m 비어 있음
            for (double dx = -1.5; dx <= 1.5; dx += 0.25) {
                double gx = BasementCliffMap.surfaceBelow(map.terrain(), c.x() + dx, c.y());
                assertEquals(g, gx, 0.05, "체크포인트 " + c.index() + " 턱이 평평하고 넓다 (dx " + dx + ")");
                for (double up = 0.1; up <= 3.0; up += 0.1) {
                    assertFalse(BasementCliffMap.inside(map.terrain(), c.x() + dx, g + up),
                            "체크포인트 " + c.index() + " 머리 위가 비어 있다");
                }
            }
        }
        // 정상은 위가 하늘
        MapData.Checkpoint top = cps.get(cps.size() - 1);
        for (double y = top.y(); y < map.height() - 0.1; y += 0.5) {
            assertFalse(BasementCliffMap.inside(map.terrain(), top.x(), y), "정상 위는 비어 있다");
        }
    }

    @Test
    void decorIsInsideMapWithKnownShape() {
        assertTrue(map.decor().size() >= 40, "장식이 충분하다: " + map.decor().size());
        for (MapData.Decor d : map.decor()) {
            assertFalse(d.kind() == null || d.kind().isBlank());
            assertTrue(d.w() > 0 && d.h() > 0, "크기 > 0: " + d);
            // 돌린 사각형의 네 꼭짓점이 모두 맵 안
            double c = Math.cos(d.angle()), sn = Math.sin(d.angle());
            for (int k = 0; k < 4; k++) {
                double lx = (k % 2 == 0 ? -0.5 : 0.5) * d.w(), ly = (k < 2 ? -0.5 : 0.5) * d.h();
                double px = d.x() + lx * c - ly * sn, py = d.y() + lx * sn + ly * c;
                assertTrue(px >= 0 && px <= map.width() && py >= 0 && py <= map.height(), "맵 안: " + d);
            }
        }
    }

    // =====================================================================
    // 의도한 길
    // =====================================================================

    @Test
    void routeStartsAtSpawnAndVisitsCheckpointsInOrder() {
        RouteStep first = route.get(0);
        assertEquals(Move.START, first.move());
        assertEquals(map.spawnY(), first.y(), 0.05);
        assertTrue(first.x() >= map.momSpawnX() - 1 && first.x() <= map.dadSpawnX() + 1);
        int next = 1;
        for (RouteStep s : route) {
            if (s.checkpoint() == 0) continue;
            assertEquals(next, s.checkpoint(), "체크포인트 순서");
            MapData.Checkpoint c = map.checkpoint(next);
            assertEquals(c.x(), s.x(), 0.05);
            assertEquals(c.y(), s.y(), 0.05);
            next++;
        }
        assertEquals(GameConfig.SUMMIT_INDEX + 1, next, "모든 체크포인트를 지난다");
        assertEquals(GameConfig.SUMMIT_INDEX, route.get(route.size() - 1).checkpoint(), "정상에서 끝난다");
        for (int i = 0; i < route.size(); i++) {
            assertEquals(i, route.get(i).index());
            if (i > 0) assertTrue(route.get(i).section() >= route.get(i - 1).section());
        }
    }

    @Test
    void routeStandsAreValid() {
        for (RouteStep s : route) {
            assertTrue(bodyFree(s.x(), s.y()), s.index() + " " + s.name() + ": 몸 상자가 지형과 겹친다");
            // 몸 상자 폭 아래 땅 중 가장 높은 곳이 발밑 (비탈이면 한쪽 모서리가 닿는다)
            double g = Double.NEGATIVE_INFINITY;
            for (double dx = GameConfig.BODY_LEFT; dx <= GameConfig.BODY_RIGHT + 1e-9; dx += 0.02) {
                g = Math.max(g, BasementCliffMap.surfaceBelow(map.terrain(), s.x() + dx, s.y()));
            }
            assertEquals(s.y() - BasementCliffMap.STAND, g, 0.02, s.index() + " " + s.name() + ": 발밑 땅");
        }
    }

    @Test
    void hooksAreWithinHammerReach() {
        for (int i = 1; i < route.size(); i++) {
            RouteStep prev = route.get(i - 1), s = route.get(i);
            String id = s.index() + " " + s.name();
            if (s.move() == Move.HOOK || s.move() == Move.GAP) {
                assertTrue(s.hasHook(), id + ": 망치 걸 곳");
                double d = Math.hypot(s.hookX() - prev.x(), s.hookY() - prev.y());
                assertTrue(d <= REACH, String.format("%s: 망치가 안 닿는다 (%.2f m)", id, d));
                assertTrue(d >= GameConfig.HAMMER_MIN_LEN, id + ": 너무 가깝다");
                // 망치 머리 자리는 비어 있고, 바로 밑(0.25 m 안)이 땅
                double hr = GameConfig.HAMMER_HEAD_RADIUS * 0.9;
                for (double a = 0; a < 2 * Math.PI; a += Math.PI / 4) {
                    assertFalse(BasementCliffMap.inside(map.terrain(), s.hookX() + hr * Math.cos(a),
                            s.hookY() + hr * Math.sin(a)), id + ": 망치 머리 자리가 지형 안");
                }
                double g = BasementCliffMap.surfaceBelow(map.terrain(), s.hookX(), s.hookY());
                assertTrue(s.hookY() - g < 0.25, id + ": 망치 걸 곳 밑에 땅이 없다");
                double rise = s.groundY() - prev.groundY();
                assertTrue(rise <= 2.6, String.format("%s: 한 번에 %.2f m 는 너무 높다", id, rise));
            } else {
                assertFalse(s.hasHook(), id);
            }
        }
    }

    @Test
    void walkSegmentsHaveSmallStepsAndHeadroom() {
        for (int i = 1; i < route.size(); i++) {
            RouteStep prev = route.get(i - 1), s = route.get(i);
            if (s.move() != Move.WALK && s.move() != Move.CLIMB) continue;
            String id = s.index() + " " + s.name();
            double dir = Math.signum(s.x() - prev.x());
            double g = prev.groundY();
            int n = (int) Math.ceil(Math.abs(s.x() - prev.x()) / 0.05);
            List<double[]> profile = new ArrayList<>();
            for (int k = 1; k <= n; k++) {
                double x = prev.x() + dir * Math.min(k * 0.05, Math.abs(s.x() - prev.x()));
                double start = g + 0.85;
                assertFalse(BasementCliffMap.inside(map.terrain(), x, start),
                        String.format("%s: x=%.2f 에서 0.85 m 넘는 턱 (걷기로 못 넘음)", id, x));
                double ng = BasementCliffMap.surfaceBelow(map.terrain(), x, start);
                assertTrue(g - ng <= 1.6, String.format("%s: x=%.2f 에서 %.2f m 낭떠러지", id, x, g - ng));
                g = ng;
                profile.add(new double[] {x, g});
                // 머리 위 공간: 몸(1.24 m)이 지나가고 망치를 휘두를 2.2 m
                for (double up = 0.05; up <= 2.2; up += 0.1) {
                    assertFalse(BasementCliffMap.inside(map.terrain(), x, g + up),
                            String.format("%s: x=%.2f 머리 위 %.1f m 에 지형 (공간 부족)", id, x, up));
                }
            }
            // 도착 자리의 발밑(몸 상자 폭에서 가장 높은 땅)은 가운데 땅보다 같거나 조금 높다
            assertTrue(s.groundY() >= g - 0.03 && s.groundY() - g < 0.3, id + ": 걸어서 도착한 높이");
            // 0.5 m 구간마다 오르막 0.8 m 이하 (경사 약 58도 이하, 짧은 혹은 허용)
            for (int a = 0; a < profile.size(); a++) {
                for (int b = a + 1; b < profile.size() && Math.abs(profile.get(b)[0] - profile.get(a)[0]) <= 0.5; b++) {
                    double up = profile.get(b)[1] - profile.get(a)[1];
                    assertTrue(up <= 0.8, String.format("%s: x=%.2f 근처 너무 가파름", id, profile.get(a)[0]));
                }
            }
        }
    }

    @Test
    void fallsAreCaughtWithinOneSection() {
        // 길 위 어느 자리에서 좌우 2.5 m 안으로 곧장 떨어져도, 앞 체크포인트 높이 - 3 m 아래로는 안 떨어진다
        double[] prevCp = {0, BasementCliffMap.FLOOR_TOP, BasementCliffMap.CP1_TOP, BasementCliffMap.CP2_TOP,
                BasementCliffMap.CP3_TOP};
        for (RouteStep s : route) {
            double floor = prevCp[s.section()] - (s.section() == 1 ? 0.01 : 3.0);
            for (double dx = -2.5; dx <= 2.5; dx += 0.25) {
                double x = s.x() + dx;
                if (x <= BasementCliffMap.IN_L || x >= BasementCliffMap.IN_R) continue;
                if (BasementCliffMap.inside(map.terrain(), x, s.y())) continue;
                double g = BasementCliffMap.surfaceBelow(map.terrain(), x, s.y());
                assertTrue(g >= floor, String.format("%d %s: x=%.2f 에서 떨어지면 y=%.2f 까지 (기준 %.2f)",
                        s.index(), s.name(), x, g, floor));
            }
        }
    }

    // =====================================================================
    // 미리보기 그림
    // =====================================================================

    @Test
    void writePreviewImages() throws Exception {
        Path dir = Path.of("build", "map");
        float[] problems = problemCells();
        MapPreview.save(MapPreview.render(map, route, 0, 0, map.width(), map.height(), 14, false, raster, problems),
                dir.resolve("overview.png"));
        double[][] sections = {
                {0, BasementCliffMap.CP1_TOP + 4},
                {BasementCliffMap.CP1_TOP - 3, BasementCliffMap.CP2_TOP + 4},
                {BasementCliffMap.CP2_TOP - 3, BasementCliffMap.CP3_TOP + 4},
                {BasementCliffMap.CP3_TOP - 3, map.height()}};
        for (int s = 0; s < sections.length; s++) {
            MapPreview.save(MapPreview.render(map, route, 0, sections[s][0], map.width(), sections[s][1], 36, true,
                    raster, problems), dir.resolve("section" + (s + 1) + ".png"));
        }
        assertTrue(dir.resolve("overview.png").toFile().length() > 0);
    }

    /** 미리보기에 빨갛게 칠할 문제 칸 (깊은 틈 + 얇은 가시) */
    private static float[] problemCells() {
        float[] gap = raster.narrowDepth(0.15, 0.6);
        float[] thin = raster.thinDepth(0.1);
        float[] p = new float[gap.length];
        for (int k = 0; k < p.length; k++) {
            if (gap[k] > 0.5 || thin[k] > 0.1) p[k] = 1;
        }
        return p;
    }

    // =====================================================================
    // 도구
    // =====================================================================

    /** 몸 충돌 상자(가장자리에서 1 cm 안쪽)가 지형과 안 겹치는지 */
    private static boolean bodyFree(double x, double y) {
        double l = x + GameConfig.BODY_LEFT + 0.01, r = x + GameConfig.BODY_RIGHT - 0.01;
        double b = y + GameConfig.BODY_BOTTOM + 0.01, t = y + GameConfig.BODY_TOP - 0.01;
        for (double px = l; px <= r + 1e-9; px += (r - l) / 6) {
            for (double py = b; py <= t + 1e-9; py += (t - b) / 12) {
                if (BasementCliffMap.inside(map.terrain(), px, py)) return false;
            }
        }
        return true;
    }

    static List<double[]> vertices(Shape s) {
        List<double[]> pts = new ArrayList<>();
        double[] c = new double[6];
        for (PathIterator it = s.getPathIterator(null); !it.isDone(); it.next()) {
            int type = it.currentSegment(c);
            if (type == PathIterator.SEG_MOVETO || type == PathIterator.SEG_LINETO) {
                pts.add(new double[] {c[0], c[1]});
            } else if (type != PathIterator.SEG_CLOSE) {
                fail("지형은 직선만 써야 한다");
            }
        }
        if (pts.size() > 1) {
            double[] f = pts.get(0), l = pts.get(pts.size() - 1);
            if (f[0] == l[0] && f[1] == l[1]) pts.remove(pts.size() - 1);
        }
        return pts;
    }

    private static double area(List<double[]> v) {
        double a = 0;
        for (int i = 0; i < v.size(); i++) {
            double[] p = v.get(i), q = v.get((i + 1) % v.size());
            a += p[0] * q[1] - q[0] * p[1];
        }
        return Math.abs(a) / 2;
    }

    private static Vector2[] ccw(List<double[]> v) {
        List<Vector2> pts = new ArrayList<>();
        for (double[] p : v) pts.add(new Vector2(p[0], p[1]));
        double a = 0;
        for (int i = 0; i < v.size(); i++) {
            double[] p = v.get(i), q = v.get((i + 1) % v.size());
            a += p[0] * q[1] - q[0] * p[1];
        }
        if (a < 0) Collections.reverse(pts);
        return pts.toArray(new Vector2[0]);
    }

    /** 이웃하지 않은 두 변이 만나면 그 위치 설명, 없으면 null */
    private static String selfIntersection(List<double[]> v) {
        int n = v.size();
        for (int i = 0; i < n; i++) {
            double[] a = v.get(i), b = v.get((i + 1) % n);
            for (int j = i + 1; j < n; j++) {
                if (j == i || (j + 1) % n == i || (i + 1) % n == j) continue;
                double[] c = v.get(j), d = v.get((j + 1) % n);
                if (segmentsTouch(a, b, c, d)) {
                    return String.format("변 %d (%.2f,%.2f) 와 변 %d (%.2f,%.2f)", i, a[0], a[1], j, c[0], c[1]);
                }
            }
        }
        return null;
    }

    private static boolean segmentsTouch(double[] a, double[] b, double[] c, double[] d) {
        double d1 = cross(c, d, a), d2 = cross(c, d, b), d3 = cross(a, b, c), d4 = cross(a, b, d);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true;
        return (d1 == 0 && onSeg(c, d, a)) || (d2 == 0 && onSeg(c, d, b))
                || (d3 == 0 && onSeg(a, b, c)) || (d4 == 0 && onSeg(a, b, d));
    }

    private static double cross(double[] o, double[] p, double[] q) {
        return (p[0] - o[0]) * (q[1] - o[1]) - (p[1] - o[1]) * (q[0] - o[0]);
    }

    private static boolean onSeg(double[] p, double[] q, double[] r) {
        return Math.min(p[0], q[0]) <= r[0] && r[0] <= Math.max(p[0], q[0])
                && Math.min(p[1], q[1]) <= r[1] && r[1] <= Math.max(p[1], q[1]);
    }
}
