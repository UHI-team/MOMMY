package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import mommy.client.game.map.BasementCliffMap.Move;
import mommy.client.game.map.BasementCliffMap.RouteStep;

/**
 * 걸음별 등반 검사: BasementCliffMap.route() 의 걸음마다 그 앞 걸음 자리에서 시작해 등반 봇(ClimbBot)으로
 * 여러 조건(시작 위치 −0.15 / 0 / +0.15 m × 손 빠르기 느림·보통·빠름 = 9 번)으로 시도하고 성공률·걸린 시간을 적는다.
 * 성공 = 목표 자리 근처(같은 높이 ±0.3 m, 가로 0.6 m, 가는 방향으로 1.5 m 까지 지나침 허용)에 서거나, 목표를 지나
 * 다음 걸음 자리에 서는 것. 원본 조작(ScratchClimber)을 직접 돌리므로 결정적이다(같은 씨앗 = 같은 결과).
 * 협동 장치(12주차): 걸음마다 그 걸음의 장치(RouteStep.device)만 켜고 나머지는 끈다 — 상대가 버튼·발판을 눌러 주는 것으로 본다.
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 결과 표: build/climb/step_rates.txt, 어려운 걸음 그림: build/climb/step_NN_*.png
 *
 * 담당: 검증팀
 */
class RouteStepClimbTest {

    /** 시작 위치를 옮겨 보는 양 (m) */
    private static final double[] JITTER = {-0.15, 0, 0.15};
    /** 걸음 하나에 줄 시간 (원본 프레임, 40 초) */
    private static final int MAX_FRAMES = 1200;

    private static MapData map;
    private static List<RouteStep> route;
    private static TerrainCollider col;

    /** 걸음 하나의 결과 */
    record StepResult(RouteStep step, int ok, int tries, double avgSec, double maxSec, int fell, int overlap, int stuck) {
        double rate() {
            return ok / (double) tries;
        }
    }

    private static List<StepResult> results;

    @BeforeAll
    static void runAll() throws IOException {
        map = BasementCliffMap.create();
        route = BasementCliffMap.route();
        col = new TerrainCollider(map.terrain(), map.devices());
        results = new ArrayList<>();
        for (int i = 1; i < route.size(); i++) results.add(tryStep(i, false));
        writeTable();
    }

    /**
     * 걸음 s 를 하는 동안의 장치 상태: s.device() 만 켜고 나머지는 끈다 (상대가 눌러 줌).
     * 시작 자리(앞 걸음 자리)도 이 상태에서 찾는다 — 걸음 24 는 앞 자리가 켜진 승강판 위라, 끈 채로 찾으면 발밑이 없다.
     */
    static void devicesFor(RouteStep s) {
        for (MapData.Device d : map.devices()) col.setDeviceOn(d.id(), d.id().equals(s.device()));
    }

    /** 걸음 i 를 9 가지 조건으로. picture = 실패한 시도를 그림으로 남길지 */
    private static StepResult tryStep(int i, boolean picture) {
        RouteStep prev = route.get(i - 1), s = route.get(i);
        devicesFor(s);
        int ok = 0, tries = 0, fell = 0, overlap = 0, stuck = 0;
        double sum = 0, max = 0;
        for (ClimbBot.Style st : ClimbBot.STYLES) {
            for (int j = 0; j < JITTER.length; j++) {
                double[] start = startAt(prev, JITTER[j]);
                ScratchClimber c = new ScratchClimber(col, new Tuning(), start[0], start[1], map.width() * ClimbBot.PX);
                ClimbBot bot = new ClimbBot(ClimbBot.rig(c), st, 1000L * i + 10L * j + st.name().length(), picture);
                bot.settle(40);
                long f0 = bot.frames();
                ClimbBot.Outcome o = bot.runStep(prev, s, MAX_FRAMES);
                // 목표를 지나 다음 걸음 자리까지 가서 섰으면(빠른 손이 다음 턱까지 올라감) 그것도 성공
                if (o == ClimbBot.Outcome.TIMEOUT && bot.onGround() && ClimbBot.locate(route, c.playerX(), c.playerY()) > i) {
                    o = ClimbBot.Outcome.OK;
                }
                double sec = (bot.frames() - f0) / 30.0;
                tries++;
                overlap += bot.bodyOverlapFrames;
                stuck += bot.stuckBody + bot.stuckHammer;
                if (o == ClimbBot.Outcome.OK) {
                    ok++;
                    sum += sec;
                    max = Math.max(max, sec);
                } else if (o == ClimbBot.Outcome.FELL) {
                    fell++;
                }
            }
        }
        return new StepResult(s, ok, tries, ok == 0 ? 0 : sum / ok, max, fell, overlap, stuck);
    }

    /** 앞 걸음 자리에서 dx m 옮긴 시작 자리 (px). 옮긴 곳 발밑 높이가 다르면(턱 끝 등) 옮기지 않는다 */
    static double[] startAt(RouteStep prev, double dx) {
        double px = ClimbBot.PX;
        ScratchClimber probe = new ScratchClimber(col, new Tuning(), prev.x() * px, prev.y() * px, map.width() * px);
        double x = (prev.x() + dx) * px;
        double y = probe.findStandY(x, prev.y() * px + 2, 20, 30);
        if (Double.isNaN(y) || Math.abs(y - prev.y() * px) > 6) {
            x = prev.x() * px;
            y = probe.findStandY(x, prev.y() * px + 2, 20, 30);
        }
        return new double[] {x, y};
    }

    private static void writeTable() throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# 걸음별 등반 봇 성공률 (BasementCliffMap.route, 걸음마다 9 번: 시작 −0.15/0/+0.15 m × 느린·보통·빠른 손)\n");
        sb.append("# 장치 = 그 걸음 동안 켜 둔 장치(상대가 눌러 줌), 어려움 = 걸음을 마친 자리가 HardZone 안\n");
        sb.append("# 번호 구간 종류 이름 | 장치 | 어려움 | 성공/시도 | 성공 평균 초 | 성공 최대 초 | 떨어짐 | 1프레임 겹침 | 끼임(2프레임+)\n");
        int ok = 0, tries = 0;
        for (StepResult r : results) {
            RouteStep s = r.step();
            sb.append(String.format(Locale.ROOT, "%2d %d %-5s %-22s | %-7s | %s | %d/%d | %5.1f | %5.1f | %d | %d | %d%n",
                    s.index(), s.section(), s.move(), s.name(), s.device() == null ? "-" : s.device(),
                    s.hard() ? "어려움" : "-", r.ok(), r.tries(), r.avgSec(), r.maxSec(), r.fell(), r.overlap(),
                    r.stuck()));
            ok += r.ok();
            tries += r.tries();
        }
        sb.append(String.format(Locale.ROOT, "# 전체 %d/%d (%.1f%%)%n", ok, tries, 100.0 * ok / tries));
        Path dir = Path.of("build", "climb");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("step_rates.txt"), sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb);
    }

    // =====================================================================

    @Test
    void everyStepIsClimbableByTheBot() {
        for (StepResult r : results) {
            assertTrue(r.ok() >= 1, r.step().index() + " " + r.step().name() + ": 9 번 모두 실패 → 오를 수 없는 걸음일 수 있다");
        }
    }

    @Test
    void mostTriesSucceed() {
        int ok = 0, tries = 0;
        for (StepResult r : results) {
            ok += r.ok();
            tries += r.tries();
            // 걸음마다 9 번 중 6 번 이상 (사람 손 빠르기 셋 모두에서 대체로 된다)
            assertTrue(r.ok() >= 6, String.format("%d %s: %d/9 (너무 어렵다)", r.step().index(), r.step().name(), r.ok()));
        }
        assertTrue(ok >= tries * 0.95, "전체 성공률 95% 이상: " + ok + "/" + tries);
    }

    @Test
    void hooksAndWalksTakeHumanTime() {
        // 성공한 시도의 평균이 걸음마다 25 초 안 (원작 초반 난이도: 걸기 한 번 10~20 초 정도)
        for (StepResult r : results) {
            assertTrue(r.avgSec() <= 25, String.format("%d %s: 평균 %.1f 초", r.step().index(), r.step().name(), r.avgSec()));
        }
    }

    @Test
    void nothingStaysStuckInsideTerrain() {
        // 비스듬히 착지하면 원본 그대로 몸이 1 프레임 1 px 겹칠 수 있다(다음 프레임 fix player 가 빼냄).
        // 두 프레임 넘게 이어지는 겹침(fix 로도 못 빠지는 끼임)은 없어야 한다.
        int stuck = results.stream().mapToInt(StepResult::stuck).sum();
        int overlap = results.stream().mapToInt(StepResult::overlap).sum();
        System.out.printf("[끼임] 1 프레임 겹침 %d 번(원본 착지 갈래), 2 프레임 넘게 끼임 %d 번%n", overlap, stuck);
        assertEquals(0, stuck, "몸·망치가 두 프레임 넘게 지형에 끼면 안 된다");
    }

    @Test
    void drawHardestSteps() {
        // 성공률이 낮거나 오래 걸린 걸음 3 개를 실패 시도까지 그려 둔다
        List<StepResult> hard = new ArrayList<>(results);
        hard.sort((a, b) -> Double.compare(a.rate() - a.avgSec() / 100, b.rate() - b.avgSec() / 100));
        for (StepResult r : hard.subList(0, 3)) {
            int i = r.step().index();
            RouteStep prev = route.get(i - 1), s = route.get(i);
            devicesFor(s);
            ScratchClimber c = new ScratchClimber(col, new Tuning(), prev.x() * ClimbBot.PX, prev.y() * ClimbBot.PX,
                    map.width() * ClimbBot.PX);
            ClimbBot bot = new ClimbBot(ClimbBot.rig(c), ClimbBot.SLOW, 7L * i, true);
            bot.settle(40);
            ClimbBot.Outcome o = bot.runStep(prev, s, MAX_FRAMES);
            double x0 = Math.min(prev.x(), s.x()) - 2.5, x1 = Math.max(prev.x(), s.x()) + 2.5;
            double y0 = Math.min(prev.y(), s.y()) - 2, y1 = Math.max(prev.y(), s.y()) + 2.5;
            new ClimbPlot(map, x0, y0, x1, y1, 70).devices(s.device()).route(route).trail(bot.trail(), 1)
                    .caption(String.format("걸음 %d %s (%s) — 9 번 중 %d 성공, 평균 %.1f 초", i, s.name(), s.move(), r.ok(),
                            r.avgSec()), 0)
                    .caption("그림: 느린 손 한 번 " + o + ", " + bot.frames() / 30 + " 초", 1)
                    .save(String.format("step_%02d_hard", i));
        }
        assertTrue(Files.exists(Path.of("build", "climb", "step_rates.txt")));
        // 길이 바뀌면 표·문서(docs/map.md 6절)를 다시 본다. 대개편: 82걸음 (틈 건너기 0, 망치 걸기 52, 기어가기 3,
        // 장치 걸음 8, 어려운 곳 걸음 20)
        assertEquals(82, route.size());
        assertEquals(0, route.stream().filter(s -> s.move() == Move.GAP).count());
        assertEquals(52, route.stream().filter(s -> s.move() == Move.HOOK).count());
        assertEquals(3, route.stream().filter(s -> s.move() == Move.CRAWL).count());
        assertEquals(8, route.stream().filter(RouteStep::needsDevice).count());
        assertEquals(20, route.stream().filter(RouteStep::hard).count());
    }
}
