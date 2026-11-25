package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;
import mommy.common.Role;

/**
 * 전체 등반 검사: 실제 게임 본체(PotClimbGame, 60 Hz 루프를 stepFrames 로 한 틱씩)에 등반 봇이 무대 마우스만 넣어
 * 맨 아래 스폰에서 정상까지 오른다. 순간이동·F9 없음. 떨어지면 지금 서 있는 곳에 맞는 걸음(ClimbBot.locate)부터 다시 간다.
 * 손 빠르기 셋(느림·보통·빠름)마다 한 번씩 올라 게임 시간, 떨어진 횟수, 구간별 시간, 체크포인트 콜백을 적는다.
 *
 * <p>12주차 협동 장치·게임오버: 혼자 오르는 봇이므로 서버와 상대가 할 일을 흉내 낸다.
 * <ul>
 *   <li>걸음을 고를 때마다 그 걸음의 장치(RouteStep.device)만 켜고 나머지는 끈다 — 서버 DEVICE 처럼 setDeviceState.
 *       (상대가 버튼·발판을 눌러 주는 것으로 본다)</li>
 *   <li>어려운 곳에서 떨어져 onFellOut(세이브 포인트)이 오면 그 걸음을 바로 멈추고(서버 FALL_GAMEOVER → pause)
 *       respawnAt(세이브 포인트)으로 되돌린다(서버 RESPAWN). 게임오버 화면 3 초는 게임 시간에 넣지 않는다.</li>
 * </ul>
 *
 * <p>떨어짐 세기 (팀장 기준, 12주차): 새 맵은 "어려운 곳에서 실수하면 뚝 떨어지는" 맵이라 일부러 만든 위험한 곳에서
 * 떨어지는 것은 기준에 넣지 않고, 맵이 엉뚱한 곳에서 사람을 떨어뜨리지 않는지를 본다.
 * <ul>
 *   <li>떨어짐 = 몸이 땅을 디딘 곳(게임의 게임오버 판정과 같은 bodyOnGround)보다 1 m 넘게 낮은 곳을 다시 디딤, 또는 게임오버.
 *       떨어지기 시작한 곳 = 마지막으로 디딘 곳.</li>
 *   <li>뜻밖의 추락 = 시작한 곳이 어떤 HardZone 안도 아니고, 그때 하던 길 걸음도 어려운 곳 걸음(RouteStep.hard,
 *       예: 50 기름 비탈)이 아닌 것. 손마다 6 번 이하.</li>
 *   <li>게임오버는 따로: 느린·보통 손 2 번 이하, 빠른·서툰 손 5 번 이하.</li>
 *   <li>HardZone 밖에서 3 m 넘게 떨어진 것은 위치를 결과 글에 적는다(맵팀에 넘김).</li>
 * </ul>
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 결과: build/climb/full_climb.txt, 궤적 그림 build/climb/full_climb.png 와 어려운 구간 확대 그림 build/climb/zoom_*.png
 *
 * 담당: 검증팀
 */
class FullRouteClimbTest {

    /** 한 번 오르는 데 줄 게임 시간 (원본 프레임, 40 분) */
    static final int BUDGET_FRAMES = 30 * 60 * 40;

    /** 이만큼(m) 넘게 낮은 곳을 다시 디디면 떨어짐 하나 */
    static final double FALL_M = 1.0;
    /** HardZone 밖에서 이만큼(m) 넘게 떨어지면 결과 글에 위치를 적는다 (맵팀에 넘길 것) */
    static final double BIG_FALL_M = 3.0;
    /** 뜻밖의 추락 기준 (손마다) */
    static final int MAX_UNEXPECTED_FALLS = 6;

    /** 손마다 게임오버 기준: 느린·보통 손 2 번, 빠른·서툰 손 5 번 이하 */
    static int maxGameOvers(ClimbBot.Style s) {
        return s == ClimbBot.SLOW || s == ClimbBot.NORMAL ? 2 : 5;
    }

    /**
     * 떨어짐 하나 (m). from = 떨어지기 시작한 곳(마지막으로 디딘 몸 기준점), to = 다시 디딘 곳(게임오버면 되돌리기 직전 자리).
     * step = 마지막으로 디뎠을 때 하던 길 걸음, inZone = from 이 HardZone 안, hardStep = 그 걸음이 어려운 곳 걸음(RouteStep.hard)
     */
    record Fall(double fromX, double fromY, double toX, double toY, int step, boolean inZone, boolean hardStep,
                boolean gameOver) {
        double drop() {
            return fromY - toY;
        }

        /** 뜻밖의 추락: HardZone 밖에서, 어려운 곳 걸음도 아닌 때 떨어짐 */
        boolean unexpected() {
            return !inZone && !hardStep;
        }

        /** HardZone 밖에서 크게(3 m 넘게) 떨어짐 — 맵팀에 넘길 것 */
        boolean bigOutsideZone() {
            return !inZone && drop() > BIG_FALL_M;
        }

        String describe() {
            return String.format(Locale.ROOT, "(%.2f, %.2f) → (%.2f, %.2f) %.1f m, 걸음 %d %s, %s%s", fromX, fromY, toX, toY,
                    drop(), step, route.get(step).name(), inZone ? "HardZone 안" : hardStep ? "HardZone 밖·어려운 걸음" : "뜻밖",
                    gameOver ? ", 게임오버" : "");
        }
    }

    /** 한 번 오른 결과 */
    record Run(ClimbBot.Style style, boolean summit, int frames, List<Fall> falls, int backs, int originalFalls,
               int stepsRun, int backOffs, List<Integer> gameOverSavePoints,
               int[] checkpointFrame, List<Integer> checkpoints, List<double[]> trail,
               int overlapFrames, int stuck, String hardest, int twitches) {
        double minutes() {
            return frames / 30.0 / 60;
        }

        int gameOvers() {
            return gameOverSavePoints.size();
        }

        int unexpectedFalls() {
            return (int) falls.stream().filter(Fall::unexpected).count();
        }

        int zoneFalls() {
            return (int) falls.stream().filter(Fall::inZone).count();
        }

        double maxDrop() {
            return falls.stream().mapToDouble(Fall::drop).max().orElse(0);
        }

        List<Fall> bigFallsOutsideZones() {
            return falls.stream().filter(Fall::bigOutsideZone).toList();
        }
    }

    private static MapData map;
    private static List<RouteStep> route;
    private static final List<Run> runs = new ArrayList<>();

    @BeforeAll
    static void climbAll() throws IOException {
        map = BasementCliffMap.create();
        route = BasementCliffMap.route();
        for (ClimbBot.Style st : ClimbBot.STYLES) runs.add(climb(st, 20261126L + st.name().hashCode()));
        runs.add(climb(ClimbBot.CLUMSY, 777));
        writeReport();
        drawPictures();
    }

    /** 게임 본체가 알리는 것 (체크포인트 도착, 어려운 곳에서 떨어짐) */
    static final class Events implements ClimbListener {
        final List<Integer> checkpoints = new ArrayList<>();
        final List<Integer> fellOut = new ArrayList<>();
        /** 알림을 받았지만 아직 되돌리지 않은 게임오버 (서버라면 이 동안 게임이 멈춰 있다) */
        Integer pendingGameOver;
        /** 지금 하는 길 걸음 번호 (climbLoop 가 넣는다) */
        int step;
        /** 마지막으로 디딘 곳 (m) 과 그때 하던 걸음. NaN = 아직 없음 (시작·순간이동·되돌리기 직후) */
        private double groundX = Double.NaN, groundY = Double.NaN;
        private int groundStep;
        final List<Fall> falls = new ArrayList<>();

        /**
         * 원본 프레임마다: 몸이 땅을 디디고 있으면(bodyOnGround — 게임의 게임오버 판정과 같은 기준) 앞서 디딘 곳보다
         * 1 m 넘게 낮은지 보고 떨어짐으로 적은 뒤, 디딘 곳을 지금 자리로 바꾼다. 게임오버 알림 뒤(게임이 멈춘 동안)는 안 본다.
         */
        void track(ScratchClimber c) {
            if (pendingGameOver != null || !c.bodyOnGround()) return;
            double x = c.playerX() / ClimbBot.PX, y = c.playerY() / ClimbBot.PX;
            if (!Double.isNaN(groundY) && groundY - y > FALL_M) falls.add(fallTo(x, y, false));
            groundX = x;
            groundY = y;
            groundStep = step;
        }

        /** 게임오버로 되돌리기 직전: 마지막으로 디딘 곳에서 시작한 떨어짐으로 적고 기억을 지운다 */
        void gameOver(ScratchClimber c) {
            if (!Double.isNaN(groundY)) falls.add(fallTo(c.playerX() / ClimbBot.PX, c.playerY() / ClimbBot.PX, true));
            forget();
        }

        /** 디딘 곳 기억을 지운다 (순간이동·되돌리기 뒤) */
        void forget() {
            groundX = groundY = Double.NaN;
        }

        private Fall fallTo(double x, double y, boolean gameOver) {
            return new Fall(groundX, groundY, x, y, groundStep, inHardZone(groundX, groundY), route.get(groundStep).hard(),
                    gameOver);
        }

        @Override
        public void onCheckpointReached(int index) {
            checkpoints.add(index);
        }

        @Override
        public void onFellOut(int savePoint) {
            fellOut.add(savePoint);
            pendingGameOver = savePoint;
        }
    }

    /** 게임 본체(PotClimbGame)에 알림 받기를 붙여 시작 자리에 세운다 */
    static PotClimbGame newGame(Events ev) {
        PotClimbGame game = new PotClimbGame(new Tuning(), BasementCliffMap::create);
        game.setListener(ev);
        game.setup(Role.MOM);
        return game;
    }

    /**
     * 게임 본체(PotClimbGame)를 봇이 조종하는 대상으로: 원본 프레임 하나 = 루프 틱 2 개.
     * 정상에 닿았거나 게임오버 알림을 받았으면 "끝남"이라 봇이 걸음을 멈춘다(서버가 게임을 멈추는 것과 같다).
     */
    static ClimbBot.Rig gameRig(PotClimbGame game, Events ev) {
        return new ClimbBot.Rig() {
            @Override
            public ScratchClimber climber() {
                return game.climber();
            }

            @Override
            public void frame(double mx, double my) {
                game.setStageMouse(mx, my);
                game.stepFrames(1);
                ev.track(game.climber());
            }

            @Override
            public boolean finished() {
                return game.isAtSummit() || ev.pendingGameOver != null;
            }
        };
    }

    /** 게임 본체로 스폰에서 정상까지 (또는 시간이 다 될 때까지) */
    static Run climb(ClimbBot.Style style, long seed) {
        Events ev = new Events();
        PotClimbGame game = newGame(ev);
        ClimbBot bot = new ClimbBot(gameRig(game, ev), style, seed, true);
        bot.settle(40);
        Loop loop = climbLoop(game, bot, ev, GameConfig.SUMMIT_INDEX, BUDGET_FRAMES);
        ScratchClimber c = game.climber();
        return new Run(style, game.isAtSummit(), c.frameNo(), List.copyOf(ev.falls), loop.backs, c.fallCount(),
                loop.steps, loop.backOffs, List.copyOf(loop.gameOvers), loop.cpFrame,
                List.copyOf(ev.checkpoints), bot.trail(), bot.bodyOverlapFrames,
                bot.stuckBody + bot.stuckHammer, loop.hardest(), bot.twitches);
    }

    /** (x, y) m 가 어떤 HardZone 안인가 (게임의 판정과 같은 몸 기준점 상자) */
    static boolean inHardZone(double x, double y) {
        for (MapData.HardZone z : map.hardZones()) {
            if (z.area().contains(x, y)) return true;
        }
        return false;
    }

    /** 등반 반복의 기록 */
    static final class Loop {
        int backs, steps;
        /** 같은 자리에서 걸음을 못 해 앞 걸음 자리로 물러난 횟수 */
        int backOffs;
        final int[] cpFrame = new int[GameConfig.SUMMIT_INDEX + 1];
        final int[] tries = new int[route.size()];
        /** 게임오버 때마다 되돌아간 세이브 포인트 */
        final List<Integer> gameOvers = new ArrayList<>();

        String hardest() {
            int worst = 0;
            for (int k = 1; k < tries.length; k++) if (tries[k] > tries[worst]) worst = k;
            return worst == 0 ? "-" : worst + " " + route.get(worst).name() + " (" + tries[worst] + " 번)";
        }
    }

    /**
     * 체크포인트 untilCp 에 닿거나 프레임이 budget 을 넘을 때까지: 지금 선 곳에 맞는 걸음(locate)을 하나씩 간다.
     * 떨어지면 다음 locate 가 떨어진 곳의 걸음을 고르므로 거기서부터 다시 오른다. 떨어짐은 ev 가 프레임마다 센다.
     * 걸음마다 그 걸음의 장치만 켜 두고(상대가 눌러 줌), 게임오버 알림이 오면 서버처럼 그 세이브 포인트로 되돌린다.
     * 걸음을 못 했는데 자리가 0.3 m 도 안 바뀌었으면(같은 자세로 같은 실패를 되풀이할 자리) 사람처럼 앞 걸음 자리 쪽으로
     * 1 m 안쪽만큼 물러나 다시 한다 ({@link #backOff}).
     */
    static Loop climbLoop(PotClimbGame game, ClimbBot bot, Events ev, int untilCp, int budget) {
        Loop l = new Loop();
        ScratchClimber c = game.climber();
        int lastK = 0;
        while (!game.isAtSummit() && game.getReachedCheckpoint() < untilCp && c.frameNo() < budget) {
            int k = ClimbBot.locate(route, c.playerX(), c.playerY());
            RouteStep step = route.get(k);
            // 상대가 이 걸음의 장치만 눌러 준다 (서버 DEVICE). 멈춘 게임이라 바로 충돌 모양에 반영된다
            for (MapData.Device d : map.devices()) game.setDeviceState(d.id(), d.id().equals(step.device()));
            if (k < lastK) l.backs++;
            lastK = k;
            l.tries[k]++;
            l.steps++;
            ev.step = k;
            double x0 = c.playerX(), y0 = c.playerY();
            ClimbBot.Outcome o = bot.runStepFrom(x0, y0, step, 1200);
            if (o != ClimbBot.Outcome.OK && ev.pendingGameOver == null && !game.isAtSummit()
                    && Math.hypot(c.playerX() - x0, c.playerY() - y0) < 12 && backOff(bot, c, route.get(k - 1), step)) {
                l.backOffs++;
            }
            if (ev.pendingGameOver != null) {
                // 서버: FALL_GAMEOVER → (3 초) → RESPAWN. 혼자 오르는 봇이라 "둘 다 도착한 가장 높은 곳" = 그 구간 세이브 포인트
                l.gameOvers.add(ev.pendingGameOver);
                ev.gameOver(c);
                game.respawnAt(ev.pendingGameOver);
                ev.pendingGameOver = null;
                bot.settle(40);
            }
            for (int idx : ev.checkpoints) {
                if (l.cpFrame[idx] == 0) l.cpFrame[idx] = c.frameNo();
            }
        }
        return l;
    }

    /**
     * 앞 걸음 자리(prev) 쪽으로 물러난다: 같은 높이(±0.5 m)에 있고 0.1 m 넘게 떨어져 있으면, prev 쪽으로 1 m 까지 걷는다.
     * 예: 받침 D 에서 갱도 받침 1 에 걸 때, 앞 걸음 자리보다 0.6 m 안쪽(받침 1 바로 밑)에 서면 망치가 받침 1 밑에 걸려
     * 같은 실패를 되풀이한다 — 사람은 한 걸음 물러나서 다시 건다. 물러났으면 true
     */
    static boolean backOff(ClimbBot bot, ScratchClimber c, RouteStep prev, RouteStep step) {
        double bx = c.playerX() / ClimbBot.PX, by = c.playerY() / ClimbBot.PX;
        double dx = prev.x() - bx;
        if (Math.abs(by - prev.y()) > 0.5 || Math.abs(dx) < 0.1) return false;
        double tx = bx + Math.signum(dx) * Math.min(Math.abs(dx), 1.0);
        RouteStep back = new RouteStep(prev.index(), prev.section(), "물러나기", BasementCliffMap.Move.WALK, tx, prev.y(),
                Double.NaN, Double.NaN, (int) Math.signum(dx), 0, step.device(), prev.hard());
        bot.runStepFrom(c.playerX(), c.playerY(), back, 600);
        return true;
    }

    private static void writeReport() throws IOException {
        StringBuilder sb = new StringBuilder("# 전체 등반 (PotClimbGame, 바닥 스폰 → 정상, 순간이동 없음, 장치는 상대가 눌러 줌,"
                + " 게임오버면 세이브 포인트로 — 게임오버 화면 3 초는 시간에 안 넣음)\n");
        sb.append(String.format(Locale.ROOT, "# 손 | 정상 | 시간(분) | 뜻밖의 추락 (기준 %d 이하) | 게임오버 (기준) |"
                + " 떨어짐 전체 (HardZone 안) | HardZone 밖 %.0f m 넘는 추락%n", MAX_UNEXPECTED_FALLS, BIG_FALL_M));
        for (Run r : runs) {
            sb.append(String.format(Locale.ROOT, "%s | %s | %.1f | %d | %d (%d 이하) | %d (%d) | %d%n", r.style().name(),
                    r.summit() ? "도착" : "못 감", r.minutes(), r.unexpectedFalls(), r.gameOvers(), maxGameOvers(r.style()),
                    r.falls().size(), r.zoneFalls(), r.bigFallsOutsideZones().size()));
        }
        sb.append('\n');
        for (Run r : runs) {
            sb.append(String.format(Locale.ROOT,
                    "%s: 정상 %s, 게임 시간 %.1f 분 (%d 프레임), 떨어짐 %d 번 (가장 크게 %.1f m, 원본 'Fall' 16 m 넘게 %d 번),"
                            + " 뜻밖의 추락 %d 번, 게임오버 %d 번 (되돌아간 세이브 포인트 %s), 앞 걸음으로 되돌아감 %d 번,"
                            + " 물러나 다시 %d 번, 걸음 실행 %d 번, 가장 많이 다시 한 걸음 %s, 1프레임 겹침 %d, 끼임 %d,"
                            + " 손 실수 %d 번%n",
                    r.style().name(), r.summit() ? "도착" : "못 감", r.minutes(), r.frames(), r.falls().size(),
                    r.maxDrop(), r.originalFalls(), r.unexpectedFalls(), r.gameOvers(), r.gameOverSavePoints(), r.backs(),
                    r.backOffs(), r.stepsRun(), r.hardest(), r.overlapFrames(), r.stuck(), r.twitches()));
            sb.append("    구간 끝난 시각(분):");
            for (int i = 1; i <= GameConfig.SUMMIT_INDEX; i++) {
                sb.append(String.format(Locale.ROOT, " %d=%.1f", i, r.checkpointFrame()[i] / 1800.0));
            }
            sb.append("  콜백 ").append(r.checkpoints()).append('\n');
            for (Fall f : r.falls()) sb.append("    떨어짐 ").append(f.describe()).append('\n');
        }
        Path dir = Path.of("build", "climb");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("full_climb.txt"), sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb);
    }

    private static void drawPictures() {
        Run normal = runs.get(1), slow = runs.get(0);
        ClimbPlot all = new ClimbPlot(map, 0, 0, map.width(), map.height(), 14).devices().route(route)
                .trail(normal.trail(), 0);
        // 떨어져 다시 디딘 곳: 빨강 = 뜻밖의 추락, 주황 = 어려운 곳에서 떨어짐
        for (Fall f : normal.falls()) {
            all.mark(f.toX(), f.toY(), f.unexpected() ? new Color(255, 60, 60) : new Color(255, 170, 40), 0.6);
        }
        all.caption(String.format(Locale.ROOT, "전체 등반 (%s) %.1f 분", normal.style().name(), normal.minutes()), 0)
           .caption("떨어짐 " + normal.falls().size() + " 번 (뜻밖 " + normal.unexpectedFalls() + "), 게임오버 "
                   + normal.gameOvers() + " 번", 1).save("full_climb");
        // 어려운 곳(HardZone) 4 곳 확대 (느린 손 궤적, 망치 자리도). 영역 둘레 1 m, 아래로는 세이브 포인트 바닥까지 보이게
        int n = 0;
        for (MapData.HardZone z : map.hardZones()) {
            n++;
            java.awt.geom.Rectangle2D a = z.area();
            double floor = map.savePointY(z.savePoint()) - BasementCliffMap.STAND;
            double x0 = Math.max(0, a.getMinX() - 1), x1 = Math.min(map.width(), a.getMaxX() + 1);
            double y0 = Math.max(0, Math.min(a.getMinY() - 1, floor - 2)), y1 = a.getMaxY() + 1.5;
            new ClimbPlot(map, x0, y0, x1, y1, 40).devices().route(route).trail(slow.trail(), 1)
                    .caption("어려운 곳 " + n + " (세이브 포인트 " + z.savePoint() + ") — " + slow.style().name()
                            + " 전체 등반 궤적, 옅은 점 = 망치", 0)
                    .save("zoom_hard_" + n);
        }
        // 협동 장치 4 곳 확대 (장치 걸음에서는 켜짐 — 주황 = 꺼짐 모양, 초록 점선 = 켜짐 모양)
        for (MapData.Device d : map.devices()) {
            java.awt.geom.Rectangle2D b = (d.offShape() != null ? d.offShape() : d.onShape()).getBounds2D();
            if (d.offShape() != null && d.onShape() != null) b = b.createUnion(d.onShape().getBounds2D());
            new ClimbPlot(map, Math.max(0, b.getCenterX() - 5), Math.max(0, b.getCenterY() - 4),
                    Math.min(map.width(), b.getCenterX() + 5), b.getCenterY() + 4, 60).devices().route(route)
                    .trail(slow.trail(), 1)
                    .caption("장치 " + d.id() + " (" + d.kind() + ") — " + slow.style().name() + " 전체 등반 궤적", 0)
                    .save("zoom_" + d.id());
        }
    }

    // =====================================================================

    @Test
    void everyHandSpeedReachesTheSummitWithoutTeleport() {
        for (Run r : runs) {
            assertTrue(r.summit(), r.style().name() + ": 40 분 안에 정상에 못 감");
            assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), r.checkpoints(),
                    r.style().name() + ": 체크포인트 콜백이 순서대로 한 번씩");
        }
    }

    @Test
    void climbTakesHumanTime() {
        // 맵 설계 목표 5~15 분. 봇은 사람보다 정확하니 15 분 안에는 와야 한다
        for (Run r : runs) {
            assertTrue(r.minutes() < 15, String.format(Locale.ROOT, "%s: %.1f 분", r.style().name(), r.minutes()));
        }
    }

    /**
     * 맵이 엉뚱한 곳에서 사람을 떨어뜨리지 않는가: 뜻밖의 추락(HardZone 밖, 어려운 곳 걸음도 아님)은 손마다 6 번 이하,
     * 게임오버는 느린·보통 손 2 번, 빠른·서툰 손 5 번 이하. 끼임은 없어야 한다. (어려운 곳에서 떨어지는 것은 맵 설계 의도)
     */
    @Test
    void unexpectedFallsAndGameOversAreFew() {
        for (Run r : runs) {
            String falls = r.falls().stream().filter(Fall::unexpected).map(Fall::describe).toList().toString();
            assertTrue(r.unexpectedFalls() <= MAX_UNEXPECTED_FALLS,
                    r.style().name() + ": 뜻밖의 추락 " + r.unexpectedFalls() + " 번 " + falls);
            assertTrue(r.gameOvers() <= maxGameOvers(r.style()),
                    r.style().name() + ": 게임오버 " + r.gameOvers() + " 번 (기준 " + maxGameOvers(r.style()) + " 번 이하)");
            assertEquals(0, r.stuck(), r.style().name() + ": 두 프레임 넘게 끼임");
        }
    }

    /**
     * 어려운 곳(HardZone) 밖의 떨어지기 쉬운 곳(사다리 받침 사이, 통로 끝)에서 몸을 허공에 놓아(게임의 디버그 순간이동으로
     * 준비만) 떨어뜨리고,
     * ① 게임오버 없이 그 구간 세이브 포인트 바닥이나 그 위에 걸리는지 (맵 설계 2-1 "어려운 곳 밖에서 떨어지면 세이브 포인트로"를
     *    실제 조작으로 확인 — docs/map.md 2-1·9-2)
     * ② 거기서부터 봇이 지금 선 곳에 맞는 걸음을 찾아 다음 체크포인트(정상)까지 8 분 안에 다시 오르는지 본다
     *    (다시 오르다 어려운 곳에서 떨어지면 서버처럼 세이브 포인트로 되돌린다).
     */
    @Test
    void fallsAreCaughtAndTheBotClimbsBackUp() throws IOException {
        double[][] drops = { // {x, y, 그 구간 세이브 포인트 바닥 높이, 다시 올라갈 체크포인트}
                // ① 셔터 너머 갱도 받침 1 오른쪽(받침과 벽 받침 사이) → 갱도 바닥, 칸막이 밑 구멍으로 걸어 나와 무대 단부터 다시
                //    (docs/map.md 5절 4번 "장치 때문에 갇히는 곳이 없다"를 실제 조작으로)
                {35.3, 15.0, BasementCliffMap.FLOOR_TOP, 1},
                // ① 갱도 마지막 받침 G1 밑 → 셔터 너머 받침 D
                {32.2, 22.8, BasementCliffMap.FLOOR_TOP, 1},
                // ② 윗선반 T2 왼쪽 끝 너머 (팔레트 사다리 B2 를 놓침) → 체크포인트 1 바닥 (docs/map.md 10절 예시)
                {9.0, 42.0, BasementCliffMap.CP1_TOP, 2},
                // ③ 철골 통로 T3 오른쪽 끝 너머 (RS 받침 U1 을 놓침) → 체크포인트 2 바닥 (docs/map.md 10절 예시)
                {32.9, 62.6, BasementCliffMap.CP2_TOP, 3},
                // ④ LS 바위 사다리 벽 받침 Zw 와 받침 Zb 사이 → 체크포인트 3 바닥
                {5.0, 88.0, BasementCliffMap.CP3_TOP, GameConfig.SUMMIT_INDEX}};
        StringBuilder sb = new StringBuilder("# 일부러 떨어뜨린 뒤 다시 오르기 (보통 손, 장치는 상대가 눌러 줌)\n");
        List<String> problems = new ArrayList<>();
        for (double[] d : drops) {
            Events ev = new Events();
            PotClimbGame game = newGame(ev);
            game.teleport(d[0], d[1]);
            ClimbBot bot = new ClimbBot(gameRig(game, ev), ClimbBot.NORMAL, (long) (d[0] * 100 + d[1]), false);
            ScratchClimber c = game.climber();
            bot.settle(150);
            double landY = c.playerY() / ClimbBot.PX, landX = c.playerX() / ClimbBot.PX;
            boolean gameOverOnDrop = !ev.fellOut.isEmpty();
            ev.pendingGameOver = null;
            int f0 = c.frameNo();
            Loop l = climbLoop(game, bot, ev, (int) d[3], f0 + 30 * 60 * 8);
            boolean back = game.getReachedCheckpoint() >= (int) d[3];
            sb.append(String.format(Locale.ROOT, "(%.2f, %.2f) 에서 떨어짐 → (%.2f, %.2f) 에 걸림 (%.1f m 아래, 발밑 %.2f, 세이브 바닥 %.1f)%s, "
                            + "체크포인트 %d 까지 %s %.1f 분, 걸음 %d 번 (물러나 다시 %d 번), 다시 오르다 게임오버 %d 번%n", d[0], d[1], landX,
                    landY, d[1] - landY, landY - BasementCliffMap.STAND, d[2], gameOverOnDrop ? " [게임오버]" : "",
                    (int) d[3], back ? "다시 오름" : "못 오름", (c.frameNo() - f0) / 1800.0, l.steps, l.backOffs,
                    l.gameOvers.size()));
            if (gameOverOnDrop) {
                problems.add(String.format(Locale.ROOT, "(%.2f, %.2f): 어려운 곳 밖인데 게임오버", d[0], d[1]));
            }
            if (landY - BasementCliffMap.STAND < d[2] - 0.05) {
                problems.add(String.format(Locale.ROOT, "(%.2f, %.2f): 세이브 포인트 바닥 %.1f 아래에 걸림 (발밑 %.2f)", d[0],
                        d[1], d[2], landY - BasementCliffMap.STAND));
            }
            if (!back) {
                problems.add(String.format(Locale.ROOT, "(%.2f, %.2f): 떨어진 뒤 8 분 안에 체크포인트 %d 까지 못 오름 (멈춘 곳 %.2f, %.2f)",
                        d[0], d[1], (int) d[3], c.playerX() / ClimbBot.PX, c.playerY() / ClimbBot.PX));
            }
        }
        Files.createDirectories(Path.of("build", "climb"));
        Files.writeString(Path.of("build", "climb", "fall_recovery.txt"), sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void picturesAreWritten() {
        assertTrue(Files.exists(Path.of("build", "climb", "full_climb.png")));
        for (int i = 1; i <= map.hardZones().size(); i++) {
            assertTrue(Files.exists(Path.of("build", "climb", "zoom_hard_" + i + ".png")));
        }
        for (MapData.Device d : map.devices()) assertTrue(Files.exists(Path.of("build", "climb", "zoom_" + d.id() + ".png")));
    }
}
