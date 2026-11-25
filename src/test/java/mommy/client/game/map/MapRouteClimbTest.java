package mommy.client.game.map;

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
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;

/**
 * 검증팀 등반 봇(ClimbBot)으로 새 맵을 실제 조작(망치 77 px)으로 올라 본다 — 협동 장치를 "상대가 눌러 주는" 채로.
 * 검증팀 RouteStepClimbTest·FullRouteClimbTest 와 같은 방법·같은 기준이고, 다른 점은 장치뿐이다:
 * 걸음마다 그 걸음의 장치(RouteStep.device)만 켜고 나머지는 끈다 (게임 본체에는 서버 DEVICE 처럼 setDeviceState 로 넣는다).
 * 어려운 곳에서 떨어져 게임오버가 나면(onFellOut) 서버처럼 그 세이브 포인트로 되돌린다(respawnAt).
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 결과: build/map/route_climb.txt (걸음별), build/map/full_climb.txt (전체 등반)
 *
 * 담당: 맵팀 (검증팀 봇을 빌려 씀)
 */
class MapRouteClimbTest {

    /** 시작 위치를 옮겨 보는 양 (m) — 검증팀과 같다 */
    private static final double[] JITTER = {-0.15, 0, 0.15};
    /** 걸음 하나에 줄 시간 (원본 프레임, 40 초) */
    private static final int MAX_FRAMES = 1200;
    /** 전체 등반 한 번에 줄 게임 시간 (원본 프레임, 40 분) */
    private static final int BUDGET = 30 * 60 * 40;
    private static final double PX = MapPhysicsLab.PX;

    private static MapData map;
    private static List<RouteStep> route;

    record StepResult(RouteStep step, int ok, int tries, double avgSec, int fell) {
    }

    record Run(String style, boolean summit, double minutes, int falls, int gameOvers, List<Integer> checkpoints,
               double[] cpMinutes) {
    }

    private static final List<StepResult> steps = new ArrayList<>();
    private static final List<Run> runs = new ArrayList<>();

    @BeforeAll
    static void climb() throws IOException {
        map = BasementCliffMap.create();
        route = BasementCliffMap.route();
        for (int i = 1; i < route.size(); i++) steps.add(tryStep(i));
        for (String st : List.of("SLOW", "NORMAL", "FAST", "CLUMSY")) runs.add(fullClimb(st, 20261126L + st.hashCode()));
        writeReport();
    }

    // =====================================================================

    @Test
    void everyStepIsClimbableWithThePartnerHoldingTheDevice() {
        int ok = 0, tries = 0;
        for (StepResult r : steps) {
            ok += r.ok();
            tries += r.tries();
            // 검증팀 기준: 걸음마다 9 번 중 6 번 이상, 성공 평균 25 초 안
            assertTrue(r.ok() >= 6, String.format("%d %s: %d/9", r.step().index(), r.step().name(), r.ok()));
            assertTrue(r.avgSec() <= 25, String.format("%d %s: 평균 %.1f 초", r.step().index(), r.step().name(),
                    r.avgSec()));
        }
        assertTrue(ok >= tries * 0.95, "전체 성공률 95% 이상: " + ok + "/" + tries);
    }

    @Test
    void everyHandSpeedReachesTheSummitWithinHumanTime() {
        for (Run r : runs) {
            assertTrue(r.summit(), r.style() + ": 40 분 안에 정상에 못 감");
            assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), r.checkpoints(), r.style() + ": 체크포인트 순서");
            // 검증팀 기준(15 분 미만). 사람은 실수·떨어짐이 더해진다
            assertTrue(r.minutes() < 15, String.format(Locale.ROOT, "%s: %.1f 분", r.style(), r.minutes()));
        }
    }

    // =====================================================================

    /** 걸음 i 를 9 가지 조건(시작 위치 3 × 손 빠르기 3)으로. 장치는 그 걸음 것만 켬 */
    private static StepResult tryStep(int i) {
        RouteStep prev = route.get(i - 1), s = route.get(i);
        Object col = MapPhysicsLab.collider(map, s.device() == null ? List.of() : List.of(s.device()));
        int ok = 0, tries = 0, fell = 0;
        double sum = 0;
        for (String st : MapPhysicsLab.STYLES) {
            for (int j = 0; j < JITTER.length; j++) {
                double[] start = startAt(col, prev, JITTER[j]);
                MapPhysicsLab.Climber c = MapPhysicsLab.climber(col, start[0] / PX, start[1] / PX, map.width());
                MapPhysicsLab.Bot bot = new MapPhysicsLab.Bot(c, st, 1000L * i + 10L * j + st.length());
                bot.settle(40);
                long f0 = bot.frames();
                String o = bot.runStep(prev, s, MAX_FRAMES);
                if (o.equals("TIMEOUT") && c.onGround()
                        && MapPhysicsLab.Bot.locate(route, c.x() * PX, c.y() * PX) > i) {
                    o = "OK"; // 목표를 지나 다음 걸음 자리에 섰다 (검증팀과 같다)
                }
                tries++;
                if (o.equals("OK")) {
                    ok++;
                    sum += (bot.frames() - f0) / 30.0;
                } else if (o.equals("FELL")) {
                    fell++;
                }
            }
        }
        return new StepResult(s, ok, tries, ok == 0 ? 0 : sum / ok, fell);
    }

    /** 앞 걸음 자리에서 dx m 옮긴 시작 자리 (px). 발밑 높이가 다르면 옮기지 않는다 (검증팀 startAt 과 같다) */
    private static double[] startAt(Object col, RouteStep prev, double dx) {
        MapPhysicsLab.Climber probe = MapPhysicsLab.climber(col, prev.x(), prev.y(), map.width());
        double x = (prev.x() + dx) * PX;
        double y = probe.findStandYPx(x, prev.y() * PX + 2, 20, 30);
        if (Double.isNaN(y) || Math.abs(y - prev.y() * PX) > 6) {
            x = prev.x() * PX;
            y = probe.findStandYPx(x, prev.y() * PX + 2, 20, 30);
        }
        return new double[] {x, y};
    }

    /** 게임 본체로 시작 바닥에서 정상까지. 걸음마다 그 걸음 장치만 켜 둔다(상대가 눌러 줌) */
    private static Run fullClimb(String style, long seed) {
        MapPhysicsLab.Game g = new MapPhysicsLab.Game(BasementCliffMap::create);
        MapPhysicsLab.Bot bot = new MapPhysicsLab.Bot(g, style, seed);
        bot.settle(40);
        MapPhysicsLab.Climber c = g.climberView;
        int falls = 0, gameOvers = 0;
        double[] cpMin = new double[GameConfig.SUMMIT_INDEX + 1];
        while (!g.atSummit() && g.frameNo() < BUDGET) {
            int k = MapPhysicsLab.Bot.locate(route, c.x() * PX, c.y() * PX);
            RouteStep s = route.get(k);
            for (MapData.Device d : map.devices()) g.setDevice(d.id(), d.id().equals(s.device()));
            double y0 = c.y();
            int fo = g.fellOut.size();
            bot.runStepFrom(c.x() * PX, c.y() * PX, s, MAX_FRAMES);
            if (c.y() < y0 - 1) {
                falls++;
                if (System.getenv("LAB_FALLS") != null) {
                    System.out.printf("[fall-debug] %s 걸음 %d %s → (%.2f, %.2f)%n", style, k, s.name(), c.x(), c.y());
                }
            }
            if (g.fellOut.size() > fo) {
                // 게임오버: 서버처럼 그 세이브 포인트로 (혼자 오르는 봇이라 "둘 다 도착한 가장 높은 곳" = 그 구간 세이브)
                gameOvers++;
                g.respawnAt(g.fellOut.get(g.fellOut.size() - 1));
                bot.settle(40);
            }
            for (int idx : g.checkpoints) {
                if (cpMin[idx] == 0) cpMin[idx] = g.frameNo() / 1800.0;
            }
        }
        if (!g.atSummit()) {
            System.out.printf("[climb] %s 멈춘 곳 (%.2f, %.2f), 마지막 걸음 %d%n", style, c.x(), c.y(),
                    MapPhysicsLab.Bot.locate(route, c.x() * PX, c.y() * PX));
        }
        // 되돌리기 뒤 같은 체크포인트를 다시 알릴 수 있으므로 처음 도착 순서만 본다
        List<Integer> first = new ArrayList<>();
        for (int idx : g.checkpoints) {
            if (!first.contains(idx)) first.add(idx);
        }
        return new Run(style, g.atSummit(), g.frameNo() / 1800.0, falls, gameOvers, first, cpMin);
    }

    private static void writeReport() throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# 걸음별 등반 (검증팀 봇, 망치 77 px, 장치는 상대가 눌러 줌): 9 번 = 시작 −0.15/0/+0.15 m × 느린·보통·빠른 손\n");
        sb.append("# 번호 구간 종류 이름 | 장치 | 어려움 | 성공/시도 | 성공 평균 초 | 떨어짐\n");
        int ok = 0, tries = 0;
        for (StepResult r : steps) {
            RouteStep s = r.step();
            sb.append(String.format(Locale.ROOT, "%2d %d %-5s %-22s | %-7s | %s | %d/%d | %5.1f | %d%n", s.index(),
                    s.section(), s.move(), s.name(), s.device() == null ? "-" : s.device(), s.hard() ? "어려움" : "-",
                    r.ok(), r.tries(), r.avgSec(), r.fell()));
            ok += r.ok();
            tries += r.tries();
        }
        sb.append(String.format(Locale.ROOT, "# 전체 %d/%d (%.1f%%)%n", ok, tries, 100.0 * ok / tries));
        Path dir = Path.of("build", "map");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("route_climb.txt"), sb.toString(), StandardCharsets.UTF_8);
        StringBuilder fb = new StringBuilder("# 전체 등반 (게임 본체 PotClimbGame, 시작 바닥 → 정상, 장치는 상대가 눌러 줌)\n");
        for (Run r : runs) {
            fb.append(String.format(Locale.ROOT, "%s: 정상 %s, %.1f 분, 떨어짐 %d 번, 게임오버 %d 번, 체크포인트 %s, 구간 끝(분)",
                    r.style(), r.summit() ? "도착" : "못 감", r.minutes(), r.falls(), r.gameOvers(), r.checkpoints()));
            for (int i = 1; i <= GameConfig.SUMMIT_INDEX; i++) fb.append(String.format(Locale.ROOT, " %.1f", r.cpMinutes()[i]));
            fb.append('\n');
        }
        Files.writeString(dir.resolve("full_climb.txt"), fb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb);
        System.out.print(fb);
    }
}
