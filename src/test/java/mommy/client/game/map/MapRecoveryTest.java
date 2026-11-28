package mommy.client.game.map;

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
import mommy.client.game.map.BasementCliffMap.Move;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;

/**
 * 떨어진 곳에서 혼자(망치만, 장치 없이) 돌아올 수 있는지 (12주차 검증팀이 찾은 구덩이 소프트락의 재발 방지).
 * <ul>
 *   <li><b>낮은 천장 검사</b>: 맵 어디에도 "설 수 있는 바닥 바로 위 1.24 m(몸 높이) + 0.36 m 안에 천장"이 없다
 *       (장치 모두 꺼짐·모두 켜짐). 지난번 소프트락은 트러스 토막 A 아랫면이 구덩이 가장자리 바닥에서 1.20 m 위라
 *       몸이 가장자리로 기어 나오지 못한 것이었다.</li>
 *   <li><b>돌아오기</b>: 길 밖의 떨어지는 곳(MapFallTest 의 낙하에서 길·세이브 바닥이 아닌 곳에 서는 곳)은 두 군데다.
 *       ① 시작 바닥 옆 구덩이(바닥·안쪽 계단) ② 구간 ① 셔터 너머 갱도 바닥. 여기서 검증팀 등반 봇이 혼자 돌아오는 짧은 길을
 *       시작 자리 3 × 손 빠르기 3 = 9 번 해서 7 번 이상 성공해야 한다.
 *       ① → 안쪽 계단에 걸기 → 가장자리에 걸기 → 시작 바닥(세이브 0, 그 위 잔해 상자 포함),
 *       ② → 칸막이 밑 구멍으로 걸어 나와 무대 둔덕(길).</li>
 * </ul>
 * 다른 낙하 지점은 모두 길 위 받침이나 세이브 바닥에 서는 것을 MapFallTest.everyLandingSpotIsOnTheRouteOrRecoverable 이 확인한다.
 * 결과: build/map/recovery.txt
 *
 * 담당: 맵팀
 */
class MapRecoveryTest {

    /** 몸 높이 + 움직일 여유 (m). 바닥과 천장 사이가 이보다 좁으면 안 된다 */
    static final double MIN_HEADROOM = GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM + 0.36;
    private static final double PX = MapPhysicsLab.PX;
    private static final double STAND = BasementCliffMap.STAND;
    /** 시작 바닥 위 무대 잔해 상자 윗면 (시작 바닥의 일부: 길의 첫 서는 자리가 그 위) */
    private static final double CRATE = 4.75, IN_L = BasementCliffMap.IN_L;

    private static MapData map;

    /** 돌아오기 한 가지: 시작 자리들, 짧은 길, 도착 상자 (몸 기준점 x0~x1, y0~y1) */
    record Scenario(String name, double[] startX, double startGround, List<RouteStep> steps, double tx0, double tx1,
                    double ty0, double ty1) {
    }

    record Result(Scenario sc, int ok, int tries, double avgSec, String detail) {
    }

    private static final List<Result> results = new ArrayList<>();

    @BeforeAll
    static void run() throws IOException {
        map = BasementCliffMap.create();
        double floor = BasementCliffMap.FLOOR_TOP, pit = 0.6, step = 2.0, bank = 8.8;
        List<Scenario> scs = List.of(
                new Scenario("구덩이 바닥 → 안쪽 계단 → 시작 바닥", new double[] {15.6, 17.5, 19.6}, pit, List.of(
                        walk("안쪽 계단 앞까지", 15.35, pit),
                        hook("안쪽 계단에 걸기", 13.85, step, 14.75, step),
                        hook("구덩이 가장자리에 걸기 (트러스 A 밑)", 12.7, floor, 13.25, floor),
                        walk("시작 바닥으로 (트러스 A 밑)", 12.3, floor)), IN_L, 13.3, floor + STAND - 0.3, CRATE + STAND + 0.3),
                new Scenario("구덩이 안쪽 계단 → 시작 바닥", new double[] {13.8, 14.3, 14.7}, step, List.of(
                        hook("구덩이 가장자리에 걸기 (트러스 A 밑)", 12.7, floor, 13.25, floor),
                        walk("시작 바닥으로 (트러스 A 밑)", 12.3, floor)), IN_L, 13.3, floor + STAND - 0.3, CRATE + STAND + 0.3),
                new Scenario("셔터 너머 갱도 바닥 → 칸막이 밑 구멍 → 무대 둔덕", new double[] {32.0, 34.5, 37.0}, bank, List.of(
                        walk("칸막이 밑 구멍으로 걸어 나가기", 29.6, bank)), 20.4, 30.1, bank + STAND - 0.3, bank + STAND + 0.3));
        for (Scenario sc : scs) results.add(tryScenario(sc));
        StringBuilder sb = new StringBuilder("# 떨어진 곳에서 혼자 돌아오기 (검증팀 등반 봇, 망치 77 px, 장치 없음): 시작 3 × 손 3 = 9 번\n");
        for (Result r : results) {
            sb.append(String.format(Locale.ROOT, "%s: %d/%d, 성공 평균 %.1f 초 |%s%n", r.sc().name(), r.ok(), r.tries(),
                    r.avgSec(), r.detail()));
        }
        Path dir = Path.of("build", "map");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("recovery.txt"), sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb);
    }

    // =====================================================================

    @Test
    void noLowCeilingAboveAnyFloor() {
        // 0.05 m 마다 세로로 훑어, 땅 윗면 위 빈 높이가 MIN_HEADROOM 보다 낮은 곳이 0.2 m 넘게 이어지면 실패.
        // 대개편: 잡기 구간의 낮은 통로(천장 1.5 m, 봇이 기어감 — RouteStepClimbTest 의 CRAWL 걸음)는 일부러 낮게 만들었으니 뺀다
        List<String> all = new ArrayList<>();
        for (MapData.Device d : map.devices()) all.add(d.id());
        for (List<String> on : List.of(List.<String>of(), all)) {
            List<String> bad = new ArrayList<>(lowCeilings(BasementCliffMap.solids(map, on), map.height()));
            bad.removeIf(MapRecoveryTest::intendedTunnel);
            assertTrue(bad.isEmpty(), (on.isEmpty() ? "장치 꺼짐" : "장치 켜짐") + ": 몸이 못 지나가거나 겨우 들어가는 낮은 천장 "
                    + bad + " (기준 " + MIN_HEADROOM + " m)");
        }
    }

    @Test
    void lowCeilingDetectorFindsTheOldPitPinch() {
        // 지난 판의 소프트락 모양(트러스 토막 A 아랫면이 구덩이 가장자리 바닥 위 1.20 m)을 넣으면 잡아야 한다
        List<Shape> sh = new ArrayList<>(BasementCliffMap.solids(map, List.of()));
        sh.add(Outline.box(12.6, 5.2, 13.6, 5.6, 0.08).toPath());
        List<String> bad = lowCeilings(sh, map.height());
        assertTrue(bad.stream().anyMatch(b -> b.contains("바닥 4.0")), "옛 트러스 A 밑을 잡아야 한다: " + bad);
    }

    /** 대개편: 일부러 만든 낮은 통로(잡기 구간)인지: 바닥 높이가 잡기 구간 통로 바닥이고 빈 높이가 PULL_CLEARANCE */
    private static boolean intendedTunnel(String run) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("바닥 ([0-9.]+) 위 빈 높이 ([0-9.]+) m").matcher(run);
        if (!m.find()) return false;
        double floor = Double.parseDouble(m.group(1)), free = Double.parseDouble(m.group(2));
        for (BasementCliffMap.PullSpot p : BasementCliffMap.pullSpots()) {
            if (Math.abs(floor - p.floorY()) < 0.15 && Math.abs(free - BasementCliffMap.PULL_CLEARANCE) < 0.06) return true;
        }
        return false;
    }

    /** 땅 윗면 위 빈 높이가 MIN_HEADROOM 보다 낮은 곳이 0.2 m 넘게 이어지는 구간들 */
    static List<String> lowCeilings(List<Shape> sh, double height) {
        List<String> bad = new ArrayList<>();
        double runStart = Double.NaN, runY = Double.NaN, runMin = 99;
        for (double x = BasementCliffMap.IN_L + 0.05; x < BasementCliffMap.IN_R; x += 0.05) {
            double found = Double.NaN, free = 99;
            boolean prev = true;
            for (double y = 0.02; y < height; y += 0.02) {
                boolean s = BasementCliffMap.inside(sh, x, y);
                if (prev && !s) {
                    double yy = y;
                    while (yy < height && !BasementCliffMap.inside(sh, x, yy)) yy += 0.02;
                    if (yy < height && yy - y < MIN_HEADROOM && yy - y < free) {
                        found = y;
                        free = yy - y;
                    }
                }
                prev = s;
            }
            boolean low = !Double.isNaN(found);
            if (low && !Double.isNaN(runStart) && Math.abs(found - runY) > 0.3 && x - runStart > 0.2) {
                // 다른 높이의 낮은 곳이 바로 이어지면 앞 구간을 먼저 적는다 (대개편 전에는 덮어써서 앞 구간을 놓쳤다)
                bad.add(String.format(Locale.ROOT, "x %.2f~%.2f 바닥 %.1f 위 빈 높이 %.2f m", runStart, x, runY, runMin));
            }
            if (low && (Double.isNaN(runStart) || Math.abs(found - runY) > 0.3)) {
                runStart = x;
                runY = found;
                runMin = free;
            } else if (low) {
                runMin = Math.min(runMin, free);
            }
            if ((!low || x + 0.05 >= BasementCliffMap.IN_R) && !Double.isNaN(runStart)) {
                if (x - runStart > 0.2) {
                    bad.add(String.format(Locale.ROOT, "x %.2f~%.2f 바닥 %.1f 위 빈 높이 %.2f m", runStart, x, runY, runMin));
                }
                runStart = Double.NaN;
            }
        }
        return bad;
    }

    @Test
    void botClimbsBackAloneFromEveryOffRouteLandingSpot() {
        for (Result r : results) {
            assertTrue(r.ok() >= 7, r.sc().name() + ": 9 번 중 " + r.ok() + " 번만 돌아옴 |" + r.detail());
        }
    }

    // =====================================================================

    private static Result tryScenario(Scenario sc) {
        Object col = MapPhysicsLab.collider(map, List.of());
        int ok = 0, tries = 0;
        double sum = 0;
        StringBuilder detail = new StringBuilder();
        for (String st : MapPhysicsLab.STYLES) {
            for (int j = 0; j < sc.startX().length; j++) {
                double sx = sc.startX()[j], sy = sc.startGround() + STAND;
                MapPhysicsLab.Climber c = MapPhysicsLab.climber(col, sx, sy, map.width());
                c.standAt(sx, c.findStandYPx(sx * PX, sy * PX + 2, 20, 40) / PX);
                MapPhysicsLab.Bot bot = new MapPhysicsLab.Bot(c, st, 31L * j + st.length() * 7L);
                bot.settle(40);
                long f0 = bot.frames();
                RouteStep prev = new RouteStep(0, 1, "떨어진 곳", Move.START, c.x(), c.y(), Double.NaN, Double.NaN, 1, 0,
                        null, false);
                for (RouteStep s : sc.steps()) {
                    bot.runStep(prev, s, 1200);
                    prev = s;
                }
                bot.settle(30);
                boolean done = c.onGround() && c.x() >= sc.tx0() && c.x() <= sc.tx1() && c.y() >= sc.ty0()
                        && c.y() <= sc.ty1();
                tries++;
                if (done) {
                    ok++;
                    sum += (bot.frames() - f0) / 30.0;
                }
                detail.append(String.format(Locale.ROOT, " %s%.1f→%s(%.1f,%.1f)", st.charAt(0), sx, done ? "O" : "X",
                        c.x(), c.y()));
            }
        }
        return new Result(sc, ok, tries, ok == 0 ? 0 : sum / ok, detail.toString());
    }

    private static RouteStep walk(String name, double x, double ground) {
        return new RouteStep(1, 1, name, Move.WALK, x, ground + STAND, Double.NaN, Double.NaN, -1, 0, null, false);
    }

    private static RouteStep hook(String name, double x, double ground, double hx, double hground) {
        return new RouteStep(1, 1, name, Move.HOOK, x, ground + STAND, hx, hground + 0.12, -1, 0, null, false);
    }
}
