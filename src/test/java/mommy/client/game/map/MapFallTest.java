package mommy.client.game.map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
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
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;

/**
 * 낙하 검사: 길 위 서는 자리마다 발밑 받침의 가장자리(좌우 3 m 안)에서 실제 조작 물리(ScratchClimber, 망치 77 px)로
 * 몸을 떨어뜨려 어디에 받쳐지는지 본다. 망치는 머리 위로 든 채(마우스 고정) 손을 놓은 것처럼 떨어진다.
 * <ul>
 *   <li><b>보통 자리</b>(어려운 곳 밖): 살짝 미끄러져(0.75 m/s) 떨어지든 세게 튕겨(2.6 m/s) 떨어지든 그 구간 세이브 포인트
 *       바닥이나 그 위의 턱에 받쳐진다 = 몸 기준점이 세이브 포인트 y − 0.05 m 아래로 가지 않는다(게임오버 선은 − 1.5 m).
 *       단, 세이브 포인트 바닥 위에서 떨어지는 것("장난치다 떨어지면 그냥 떨어지는 것")은 빼고 본다.</li>
 *   <li><b>어려운 곳</b>(HardZone 안): 어느 한쪽 가장자리에서 살짝 떨어지기만 해도 세이브 포인트 y − 1.5 m(게임오버 선)
 *       아래로 "뚝" 떨어진다.</li>
 * </ul>
 * 결과 표: build/map/drops.txt
 *
 * 담당: 맵팀
 */
class MapFallTest {

    /** 가장자리를 찾는 거리 (m). 서는 자리에서 이보다 먼 가장자리는 그 걸음의 일이 아니다 */
    private static final double EDGE_SEARCH = 3.0;
    /** 떨어뜨릴 때 가장자리 밖으로 미는 빠르기 (원본 px/프레임): 살짝 미끄러짐, 세게 튕김 */
    private static final double SLIP = 1.0, FLING = 3.5;
    /** 한 번 떨어뜨려 보는 최대 프레임 (20 초) */
    private static final int MAX_FRAMES = 600;

    private static MapData map;
    private static List<RouteStep> route;

    /** 떨어뜨려 본 결과 하나 */
    record Drop(RouteStep step, int dir, double speed, double edgeX, double startX, double startY, double minY,
                double endX, double endY, boolean settled) {
    }

    private static final List<Drop> drops = new ArrayList<>();

    @BeforeAll
    static void dropEverywhere() throws IOException {
        map = BasementCliffMap.create();
        route = BasementCliffMap.route();
        for (RouteStep s : route) {
            if (s.section() > 4 || s.checkpoint() == GameConfig.SUMMIT_INDEX) continue;
            for (int dir : new int[] {-1, 1}) {
                double[] edge = findEdge(s, dir);
                if (edge == null) continue;
                for (double v : new double[] {SLIP, FLING}) drops.add(drop(s, dir, v, edge));
            }
        }
        writeTable();
    }

    // =====================================================================

    @Test
    void ordinaryFallsAreCaughtAtOrAboveTheSavePoint() {
        int checked = 0;
        for (Drop d : drops) {
            RouteStep s = d.step();
            if (s.hard() || onSavePoint(s)) continue;
            checked++;
            double save = map.savePointY(s.section() - 1);
            String id = String.format("%d %s (%s쪽 가장자리 x %.2f, %.1f px/프레임)", s.index(), s.name(),
                    d.dir() < 0 ? "왼" : "오른", d.edgeX(), d.speed());
            // 망치가 받침에 걸려 매달린 채 흔들리면 20 초 안에 안 멈출 수 있다. 그동안 가장 낮았던 높이로 본다
            assertTrue(d.minY() >= save - 0.05, String.format("%s: 세이브 포인트(%.2f) 아래 y %.2f 까지 떨어졌다", id,
                    save, d.minY()));
        }
        assertTrue(checked >= 60, "보통 자리 낙하를 충분히 봤다: " + checked);
    }

    @Test
    void hardSpotsDropBelowTheSavePoint() {
        // 어려운 곳의 서는 자리 중 절반 넘게는 한쪽 가장자리에서 살짝만 떨어져도 게임오버 선 아래로 "뚝" 간다.
        // (지그재그로 쌓인 받침의 위 칸은 아래 칸에 받쳐질 수 있다 — 그것도 어려운 곳 안이라 아직 위험하다)
        int deepAll = 0, all = 0;
        for (MapData.HardZone z : map.hardZones()) {
            int deep = 0, n = 0;
            StringBuilder seen = new StringBuilder();
            for (RouteStep s : route) {
                if (!s.hard() || !z.area().contains(s.x(), s.y())) continue;
                n++;
                double line = map.savePointY(z.savePoint()) - GameConfig.FALL_OUT_MARGIN_M;
                boolean d = false;
                for (Drop dr : drops) {
                    if (dr.step() == s && dr.speed() == SLIP) d |= dr.minY() < line;
                }
                if (d) deep++;
                seen.append(String.format(" %d%s", s.index(), d ? "(뚝)" : "(받쳐짐)"));
            }
            assertTrue(n >= 3, "어려운 곳마다 서는 자리 3곳 이상: " + z + seen);
            assertTrue(deep * 2 > n, "어려운 곳 " + z.savePoint() + ": 떨어지면 게임오버인 자리가 절반 넘게:" + seen);
            System.out.printf("[fall] 어려운 곳 (세이브 %d): %d/%d 자리에서 뚝 —%s%n", z.savePoint(), deep, n, seen);
            deepAll += deep;
            all += n;
        }
        assertTrue(all >= 12, "어려운 걸음이 충분하다: " + all);
        assertTrue(deepAll >= all * 0.6, "어려운 자리 60% 이상이 뚝: " + deepAll + "/" + all);
    }

    @Test
    void everySectionHasHardSpotsAndOrdinarySpots() {
        for (int sec = 1; sec <= 4; sec++) {
            final int k = sec;
            long hard = route.stream().filter(s -> s.section() == k && s.hard()).count();
            long ordinary = drops.stream().filter(d -> d.step().section() == k && !d.step().hard()).count();
            assertTrue(hard >= 1 && hard <= 9, "구간 " + sec + " 어려운 걸음 " + hard);
            assertTrue(ordinary >= 6, "구간 " + sec + " 보통 자리 낙하 " + ordinary);
        }
    }

    @Test
    void dropCheckerReallyFalls() {
        // 검사기가 정말 떨어뜨리는지: 체크포인트 1 바닥 오른쪽 끝(낭떠러지 RS)에서 떨어지면 아래층(구간 ①의 갱도)으로 간다.
        // 세이브 포인트 위에서 장난치다 떨어지는 것이라 게임오버는 아니지만, 높이는 게임오버 선 아래다
        RouteStep cp1 = route.stream().filter(s -> s.section() == 1 && s.name().startsWith("체크포인트 1 바닥"))
                .findFirst().orElseThrow();
        double[] edge = findEdge(cp1, +1);
        assertTrue(edge != null, "체크포인트 1 오른쪽 가장자리");
        Drop d = drop(cp1, +1, SLIP, edge);
        assertTrue(d.minY() < map.savePointY(1) - GameConfig.FALL_OUT_MARGIN_M, "아래층으로 떨어져야 한다: " + d);
        assertFalse(cp1.hard(), "세이브 포인트 위는 어려운 곳이 아니다");
    }

    // =====================================================================
    // 도구
    // =====================================================================

    /** 세이브 포인트 바닥 위에 서 있는 걸음인가 (스폰·체크포인트 높이와 같은 바닥) */
    static boolean onSavePoint(RouteStep s) {
        double save = map.savePointY(s.section() - 1);
        return Math.abs(s.y() - save) < 0.05;
    }

    /**
     * 서는 자리에서 dir 쪽으로 받침 윗면을 따라가다 처음 나오는 가장자리 {가장자리 x, 몸을 놓을 x, 몸을 놓을 y}.
     * 0.8 m 넘는 벽에 막히거나 EDGE_SEARCH 안에 가장자리가 없으면 null.
     */
    static double[] findEdge(RouteStep s, int dir) {
        List<Shape> sh = BasementCliffMap.solids(map, List.of());
        double g = s.groundY();
        for (double t = 0.05; t <= EDGE_SEARCH; t += 0.05) {
            double x = s.x() + dir * t;
            if (x <= BasementCliffMap.IN_L + 0.3 || x >= BasementCliffMap.IN_R - 0.3) return null;
            double probe = g + 0.85;
            if (BasementCliffMap.inside(sh, x, probe)) return null; // 벽·턱
            double ng = BasementCliffMap.surfaceBelow(sh, x, probe);
            if (Double.isNaN(ng) || g - ng > 0.6) {
                // 가장자리: 몸 상자가 받침에서 완전히 벗어나는 자리 (+ 3 cm), 같은 높이 공중
                double body = dir > 0 ? -GameConfig.BODY_LEFT : GameConfig.BODY_RIGHT;
                double px = x + dir * (body + 0.03);
                double py = g + BasementCliffMap.STAND;
                if (!BasementCliffMapTest.bodyFree(sh, px, py)) return null;
                return new double[] {x, px, py};
            }
            g = Math.max(ng, g - 0.6);
            if (ng > g) g = ng;
        }
        return null;
    }

    /** 가장자리 밖 공중에 몸을 두고 dir 쪽으로 speed 만큼 밀어 떨어뜨린다. 장치는 모두 꺼짐 */
    static Drop drop(RouteStep s, int dir, double speed, double[] edge) {
        Object col = MapPhysicsLab.collider(map, List.of());
        MapPhysicsLab.Climber c = MapPhysicsLab.climber(col, edge[1], edge[2], map.width());
        c.standAt(edge[1], edge[2]);
        c.setSpeed(dir * speed, 0);
        double minY = c.y();
        int still = 0;
        boolean settled = false;
        for (int f = 0; f < MAX_FRAMES; f++) {
            c.frame(dir * 6, 45);   // 망치는 머리 위로 들고 있다 (손을 놓은 채 떨어짐)
            minY = Math.min(minY, c.y());
            boolean quiet = c.onGround() && Math.abs(c.speedX()) < 0.6 && Math.abs(c.speedY()) < 1.6;
            still = quiet ? still + 1 : 0;
            if (still >= 15 && f > 20) {
                settled = true;
                break;
            }
        }
        return new Drop(s, dir, speed, edge[0], edge[1], edge[2], minY, c.x(), c.y(), settled);
    }

    private static void writeTable() throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# 낙하 검사 (MapFallTest): 서는 자리 받침 가장자리에서 떨어뜨림. 빠르기 1.0 = 살짝, 3.5 = 세게 (px/프레임)\n");
        sb.append("# 번호 구간 이름 | 어려움 | 방향 | 빠르기 | 떨어진 x | 가장 낮은 y | 멈춘 (x, y) | 세이브 y | 게임오버 선 | 판정\n");
        for (Drop d : drops) {
            RouteStep s = d.step();
            double save = map.savePointY(s.section() - 1), line = save - GameConfig.FALL_OUT_MARGIN_M;
            String verdict = d.minY() < line ? "게임오버" : d.minY() < save - 0.05 ? "세이브 아래" : "받쳐짐";
            sb.append(String.format(Locale.ROOT, "%2d %d %-20s | %s | %s | %.1f | %6.2f | %6.2f | (%6.2f, %6.2f) | %6.2f | %6.2f | %s%n",
                    s.index(), s.section(), s.name(), s.hard() ? "어려움" : (onSavePoint(s) ? "세이브" : "보통"),
                    d.dir() < 0 ? "왼" : "오른", d.speed(), d.edgeX(), d.minY(), d.endX(), d.endY(), save, line,
                    verdict));
        }
        Path dir = Path.of("build", "map");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("drops.txt"), sb.toString(), StandardCharsets.UTF_8);
    }
}
