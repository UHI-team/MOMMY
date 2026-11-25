package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap;

/**
 * 유령 충돌·끼임 검사 (새 맵 BasementCliffMap).
 *
 * 원본 조작은 "지형과 겹치나"만 본다(접촉 법선·마찰 없음, 반올림한 정수 위치에서 겹침 검사). 그래서 조각 이음매에서
 * 망치·몸이 이유 없이 멈추는 "유령 충돌"은 충돌 검사기(TerrainCollider: dyn4j 볼록 분해 + SAT)가 맵 다각형과
 * 다르게 판정할 때만 생긴다: 분해 조각이 다각형 밖으로 삐져나오면(유령 벽) 멈추고, 조각 사이가 비면(구멍) 빠진다.
 *
 * ① 모든 지형 변을 따라 1~2 px 마다, 변에 수직으로 −2 ~ +10 px 떨어진 정수 위치에 망치 머리(팔각형)·몸 상자를 놓고
 *    검사기 판정을 정확한 다각형 겹침 판정과 비교한다. 0.01 px 보다 확실히 겹치는데 "안 닿음"(구멍)이거나
 *    0.01 px 보다 확실히 떨어졌는데 "닿음"(유령 벽)이면 실패.
 * ② 다각형끼리 맞닿은 이음매(같은 선을 나눠 쓰는 곳) 목록과 길이를 적는다. 이음매 위·옆도 ①에 포함된다.
 * ③ 볼록 조각 수·가장 작은 조각을 적는다(아주 얇은 조각은 SAT 계산이 흔들릴 수 있다).
 *
 * 결과: build/climb/seams.txt
 *
 * 담당: 검증팀
 */
class MapSeamCollisionTest {

    private static final double PX = ScratchClimber.PX_PER_M;
    /** 이만큼 안쪽으로 줄인 모양이 겹치면 "확실히 겹침", 키운 모양이 안 겹치면 "확실히 떨어짐" (px) */
    private static final double TOL = 0.01;

    private static MapData map;
    private static TerrainCollider col;
    /** 지형 다각형 (px, 반시계) */
    private static List<double[][]> polys;

    @BeforeAll
    static void build() {
        map = BasementCliffMap.create();
        col = new TerrainCollider(map.terrain());
        polys = new ArrayList<>();
        for (Shape s : map.terrain()) polys.add(ccw(vertices(s)));
    }

    // =====================================================================

    @Test
    void colliderMatchesExactPolygonsForHammerAndBody() throws IOException {
        int hamTests = 0, bodyTests = 0, holes = 0, ghosts = 0;
        List<String> bad = new ArrayList<>();
        for (double[][] p : polys) {
            int n = p.length;
            for (int i = 0; i < n; i++) {
                double[] a = p[i], b = p[(i + 1) % n];
                double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
                double nx = (b[1] - a[1]) / len, ny = -(b[0] - a[0]) / len;   // 반시계 → 바깥쪽 법선
                for (double t = 0; t <= len; t += 1) {
                    double ex = a[0] + (b[0] - a[0]) * t / len, ey = a[1] + (b[1] - a[1]) * t / len;
                    // 망치 머리: 가운데가 변에서 −2 ~ +10 px
                    for (int d = -2; d <= 10; d++) {
                        double hx = Math.floor(ex + nx * d + 0.5), hy = Math.floor(ey + ny * d + 0.5);
                        int r = compare(col.hammerTouches(hx, hy), hammerPoly(hx, hy));
                        hamTests++;
                        if (r != 0) {
                            if (r > 0) ghosts++;
                            else holes++;
                            if (bad.size() < 20) bad.add(String.format(Locale.ROOT, "망치 (%.0f, %.0f) %s", hx, hy, r > 0 ? "유령 벽" : "구멍"));
                        }
                    }
                    if (((int) t) % 2 != 0) continue;
                    // 몸 상자: 변 쪽 모서리(바깥 법선 반대쪽 극점)가 변에서 −2 ~ +4 px
                    double sx = nx > 0 ? TerrainCollider.BODY_L : TerrainCollider.BODY_R;
                    double sy = ny > 0 ? TerrainCollider.BODY_B : TerrainCollider.BODY_T;
                    for (int d = -2; d <= 4; d++) {
                        double bx = Math.floor(ex + nx * d - sx + 0.5), by = Math.floor(ey + ny * d - sy + 0.5);
                        int r = compare(col.bodyTouches(bx, by), bodyPoly(bx, by));
                        bodyTests++;
                        if (r != 0) {
                            if (r > 0) ghosts++;
                            else holes++;
                            if (bad.size() < 20) bad.add(String.format(Locale.ROOT, "몸 (%.0f, %.0f) %s", bx, by, r > 0 ? "유령 벽" : "구멍"));
                        }
                    }
                }
            }
        }
        String text = String.format(Locale.ROOT, "[이음매] 망치 %d 자리, 몸 %d 자리 검사: 구멍 %d, 유령 벽 %d%n", hamTests, bodyTests,
                holes, ghosts);
        report("exact", text + String.join("\n", bad));
        System.out.print(text);
        assertEquals(0, holes + ghosts, "검사기와 다각형 판정이 다른 곳: " + bad);
    }

    @Test
    void detectorFindsPlantedGhostWallAndHole() {
        // 검사기가 정말 잡는지: 정답은 1 m 상자 두 개, 충돌 검사기는 하나를 1.5 px 키우고(유령 벽) 하나를 1.5 px 줄인(구멍) 지형
        List<Shape> truth = List.of(TestTerrain.box(100, 100, 140, 140), TestTerrain.box(300, 100, 340, 140));
        List<Shape> broken = List.of(TestTerrain.box(98.5, 100, 140, 140), TestTerrain.box(301.5, 100, 340, 140));
        TerrainCollider bad = new TerrainCollider(broken);
        List<double[][]> exact = new ArrayList<>();
        for (Shape s : truth) exact.add(ccw(vertices(s)));
        int ghosts = 0, holes = 0;
        for (int y = 90; y <= 150; y++) {
            for (int x = 85; x <= 355; x++) {
                int r = compare(bad.hammerTouches(x, y), hammerPoly(x, y), exact);
                if (r > 0) ghosts++;
                if (r < 0) holes++;
            }
        }
        assertTrue(ghosts > 0, "1.5 px 삐져나온 조각(유령 벽)을 찾아야 한다");
        assertTrue(holes > 0, "1.5 px 모자란 조각(구멍)을 찾아야 한다");
        // 정답 그대로 만든 검사기는 0
        TerrainCollider good = new TerrainCollider(truth);
        for (int y = 90; y <= 150; y++) {
            for (int x = 85; x <= 355; x++) assertEquals(0, compare(good.hammerTouches(x, y), hammerPoly(x, y), exact));
        }
    }

    @Test
    void listSeamsAndConvexPieces() throws IOException {
        StringBuilder sb = new StringBuilder();
        double total = 0;
        int pairs = 0;
        for (int i = 0; i < polys.size(); i++) {
            for (int j = i + 1; j < polys.size(); j++) {
                double shared = sharedLength(polys.get(i), polys.get(j));
                if (shared < 0.5) continue;
                pairs++;
                total += shared;
                sb.append(String.format(Locale.ROOT, "  %2d (%s) ─ %2d (%s): 같은 선 %.2f m%n", i, map.terrainKinds().get(i), j,
                        map.terrainKinds().get(j), shared / PX));
            }
        }
        String head = String.format(Locale.ROOT, "[이음매] 같은 선을 나눠 쓰는 다각형 %d 쌍, 합 %.1f m. 볼록 조각 %d 개%n", pairs,
                total / PX, col.pieceCount());
        report("seam_list", head + sb);
        System.out.print(head);
        assertTrue(pairs >= 10, "띠-벽, 상자 더미-판 같은 이음매가 있어야 한다");
        assertTrue(col.pieceCount() < 400, "볼록 조각이 너무 많다: " + col.pieceCount());
    }

    // =====================================================================
    // 정확한 판정
    // =====================================================================

    /** 검사기 판정 vs 정확한 판정. 0 = 같음(또는 0.01 px 안쪽 경계), +1 = 유령 벽, −1 = 구멍 */
    private static int compare(boolean colliderHit, double[][] shape) {
        return compare(colliderHit, shape, polys);
    }

    private static int compare(boolean colliderHit, double[][] shape, List<double[][]> exact) {
        boolean sure = overlapsAny(scale(shape, -TOL), exact);
        boolean maybe = overlapsAny(scale(shape, +TOL), exact);
        if (sure && !colliderHit) return -1;
        if (!maybe && colliderHit) return +1;
        return 0;
    }

    /** 볼록 다각형을 가운데 기준으로 d px 만큼 키우거나(+) 줄인다(−) (변마다 평행 이동이 아니라 비례지만 0.01 px 에는 충분) */
    private static double[][] scale(double[][] c, double d) {
        double cx = 0, cy = 0;
        for (double[] v : c) {
            cx += v[0];
            cy += v[1];
        }
        cx /= c.length;
        cy /= c.length;
        double[][] out = new double[c.length][];
        for (int i = 0; i < c.length; i++) {
            double vx = c[i][0] - cx, vy = c[i][1] - cy, l = Math.hypot(vx, vy);
            out[i] = new double[] {c[i][0] + vx / l * d * 1.5, c[i][1] + vy / l * d * 1.5};
        }
        return out;
    }

    private static boolean overlapsAny(double[][] c, List<double[][]> exact) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double[] v : c) {
            minX = Math.min(minX, v[0]);
            minY = Math.min(minY, v[1]);
            maxX = Math.max(maxX, v[0]);
            maxY = Math.max(maxY, v[1]);
        }
        for (double[][] p : exact) {
            if (!bboxHit(p, minX, minY, maxX, maxY)) continue;
            if (intersects(c, p)) return true;
        }
        return false;
    }

    private static boolean bboxHit(double[][] p, double minX, double minY, double maxX, double maxY) {
        double a = Double.MAX_VALUE, b = Double.MAX_VALUE, cc = -Double.MAX_VALUE, d = -Double.MAX_VALUE;
        for (double[] v : p) {
            a = Math.min(a, v[0]);
            b = Math.min(b, v[1]);
            cc = Math.max(cc, v[0]);
            d = Math.max(d, v[1]);
        }
        return !(cc < minX || a > maxX || d < minY || b > maxY);
    }

    /** 볼록 c 와 단순 다각형 p 가 닿거나 겹치나 (경계 교차, 또는 한쪽 꼭짓점이 다른 쪽 안) */
    private static boolean intersects(double[][] c, double[][] p) {
        for (int i = 0; i < c.length; i++) {
            double[] a = c[i], b = c[(i + 1) % c.length];
            for (int j = 0; j < p.length; j++) {
                if (segmentsTouch(a, b, p[j], p[(j + 1) % p.length])) return true;
            }
        }
        if (inside(p, c[0][0], c[0][1])) return true;
        return insideConvex(c, p[0][0], p[0][1]);
    }

    private static boolean segmentsTouch(double[] a, double[] b, double[] c, double[] d) {
        if (Math.max(a[0], b[0]) < Math.min(c[0], d[0]) || Math.max(c[0], d[0]) < Math.min(a[0], b[0])
                || Math.max(a[1], b[1]) < Math.min(c[1], d[1]) || Math.max(c[1], d[1]) < Math.min(a[1], b[1])) {
            return false;
        }
        double d1 = cross(c, d, a), d2 = cross(c, d, b), d3 = cross(a, b, c), d4 = cross(a, b, d);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true;
        return (d1 == 0 && onSeg(c, d, a)) || (d2 == 0 && onSeg(c, d, b)) || (d3 == 0 && onSeg(a, b, c))
                || (d4 == 0 && onSeg(a, b, d));
    }

    private static double cross(double[] o, double[] p, double[] q) {
        return (p[0] - o[0]) * (q[1] - o[1]) - (p[1] - o[1]) * (q[0] - o[0]);
    }

    private static boolean onSeg(double[] p, double[] q, double[] r) {
        return Math.min(p[0], q[0]) <= r[0] && r[0] <= Math.max(p[0], q[0]) && Math.min(p[1], q[1]) <= r[1]
                && r[1] <= Math.max(p[1], q[1]);
    }

    /** 짝홀 규칙 점 포함 */
    private static boolean inside(double[][] p, double x, double y) {
        boolean in = false;
        for (int i = 0, j = p.length - 1; i < p.length; j = i++) {
            if ((p[i][1] > y) != (p[j][1] > y)
                    && x < (p[j][0] - p[i][0]) * (y - p[i][1]) / (p[j][1] - p[i][1]) + p[i][0]) {
                in = !in;
            }
        }
        return in;
    }

    private static boolean insideConvex(double[][] c, double x, double y) {
        for (int i = 0; i < c.length; i++) {
            double[] a = c[i], b = c[(i + 1) % c.length];
            if ((b[0] - a[0]) * (y - a[1]) - (b[1] - a[1]) * (x - a[0]) < 0) return false;
        }
        return true;
    }

    /** 망치 머리 팔각형 (TerrainCollider 와 같은 모양, 반시계) */
    private static double[][] hammerPoly(double x, double y) {
        double h = TerrainCollider.HAMMER_HALF, k = h - TerrainCollider.HAMMER_CORNER;
        return new double[][] {{x + h, y - k}, {x + h, y + k}, {x + k, y + h}, {x - k, y + h}, {x - h, y + k},
                {x - h, y - k}, {x - k, y - h}, {x + k, y - h}};
    }

    /** 몸 상자 (반시계) */
    private static double[][] bodyPoly(double x, double y) {
        return new double[][] {{x + TerrainCollider.BODY_L, y + TerrainCollider.BODY_B},
                {x + TerrainCollider.BODY_R, y + TerrainCollider.BODY_B}, {x + TerrainCollider.BODY_R, y + TerrainCollider.BODY_T},
                {x + TerrainCollider.BODY_L, y + TerrainCollider.BODY_T}};
    }

    /** 두 다각형이 같은 직선 위에서 겹쳐 나눠 쓰는 경계 길이 (px) */
    private static double sharedLength(double[][] p, double[][] q) {
        double sum = 0;
        for (int i = 0; i < p.length; i++) {
            double[] a = p[i], b = p[(i + 1) % p.length];
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            double ux = (b[0] - a[0]) / len, uy = (b[1] - a[1]) / len;
            for (int j = 0; j < q.length; j++) {
                double[] c = q[j], d = q[(j + 1) % q.length];
                // 같은 직선 위인지 (거리 0.05 px 안)
                if (Math.abs((c[0] - a[0]) * uy - (c[1] - a[1]) * ux) > 0.05) continue;
                if (Math.abs((d[0] - a[0]) * uy - (d[1] - a[1]) * ux) > 0.05) continue;
                double t1 = (c[0] - a[0]) * ux + (c[1] - a[1]) * uy, t2 = (d[0] - a[0]) * ux + (d[1] - a[1]) * uy;
                double lo = Math.max(0, Math.min(t1, t2)), hi = Math.min(len, Math.max(t1, t2));
                if (hi > lo) sum += hi - lo;
            }
        }
        return sum;
    }

    // =====================================================================

    static double[][] vertices(Shape s) {
        List<double[]> pts = new ArrayList<>();
        double[] c = new double[6];
        for (PathIterator it = s.getPathIterator(null); !it.isDone(); it.next()) {
            int type = it.currentSegment(c);
            if (type == PathIterator.SEG_MOVETO || type == PathIterator.SEG_LINETO) pts.add(new double[] {c[0] * PX, c[1] * PX});
        }
        if (pts.size() > 1) {
            double[] f = pts.get(0), l = pts.get(pts.size() - 1);
            if (Math.abs(f[0] - l[0]) < 1e-9 && Math.abs(f[1] - l[1]) < 1e-9) pts.remove(pts.size() - 1);
        }
        return pts.toArray(new double[0][]);
    }

    private static double[][] ccw(double[][] p) {
        double a = 0;
        for (int i = 0; i < p.length; i++) {
            double[] u = p[i], v = p[(i + 1) % p.length];
            a += u[0] * v[1] - v[0] * u[1];
        }
        if (a >= 0) return p;
        double[][] r = new double[p.length][];
        for (int i = 0; i < p.length; i++) r[i] = p[p.length - 1 - i];
        return r;
    }

    private static void report(String name, String text) throws IOException {
        Path dir = Path.of("build", "climb");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("seams_" + name + ".txt"), text, StandardCharsets.UTF_8);
    }
}
