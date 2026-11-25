package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;
import mommy.common.Role;

/**
 * 새 맵에서 원본 프레임 하나(ScratchClimber.frame) 계산 시간. 게임 루프는 60 Hz(틱 16.7 ms)이고 원본 프레임은
 * 두 틱에 한 번이므로, 프레임 하나가 틱 하나보다 훨씬 짧아야 그리기·네트워크에 여유가 있다.
 * ① 실제 등반(봇이 바닥에서 정상까지, 보통 손) 중 프레임마다 ② 마우스를 아무렇게나 휘두르며 맵 곳곳(순간이동)에서.
 * 앞 2000 프레임은 JIT 데우기로 빼고 잰다. 결과: build/climb/performance.txt
 *
 * 담당: 검증팀
 */
class ClimbPerformanceTest {

    private static final double PX = ScratchClimber.PX_PER_M;

    /** 프레임마다 걸린 시간(ns)을 모으는 대상 */
    private static final class TimedRig implements ClimbBot.Rig {
        final ScratchClimber c;
        long[] ns = new long[1 << 15];
        int n;

        TimedRig(ScratchClimber c) {
            this.c = c;
        }

        @Override
        public ScratchClimber climber() {
            return c;
        }

        @Override
        public void frame(double mx, double my) {
            long t0 = System.nanoTime();
            c.frame(mx, my);
            long dt = System.nanoTime() - t0;
            if (n == ns.length) ns = Arrays.copyOf(ns, n * 2);
            ns[n++] = dt;
        }
    }

    @Test
    void framesAreFastOnTheNewMap() throws IOException {
        long tb = System.nanoTime();
        MapData map = BasementCliffMap.create();
        TerrainCollider col = new TerrainCollider(map.terrain());
        double buildMs = (System.nanoTime() - tb) / 1e6;
        List<RouteStep> route = BasementCliffMap.route();

        // ① 실제 등반
        ScratchClimber c = new ScratchClimber(col, new Tuning(), map.spawnX(Role.MOM) * PX, map.spawnY() * PX,
                map.width() * PX);
        TimedRig rig = new TimedRig(c);
        ClimbBot bot = new ClimbBot(rig, ClimbBot.NORMAL, 99, false);
        bot.settle(40);
        long checks0 = col.checkCount();
        double summitY = map.checkpoint(GameConfig.SUMMIT_INDEX).y() * PX;
        while (c.playerY() < summitY - 2 && c.frameNo() < 30 * 60 * 30) {
            int k = ClimbBot.locate(route, c.playerX(), c.playerY());
            bot.runStepFrom(c.playerX(), c.playerY(), route.get(k), 1200);
        }
        double checksPerFrame = (col.checkCount() - checks0) / (double) rig.n;
        Stats climb = Stats.of(rig.ns, rig.n, 2000);

        // ② 마우스 아무렇게나 + 맵 곳곳
        ScratchClimber d = new ScratchClimber(col, new Tuning(), 5 * PX, 3 * PX, map.width() * PX);
        Random rnd = new Random(42);
        long[] ns = new long[20000];
        for (int i = 0; i < ns.length; i++) {
            if (i % 400 == 0) d.teleport((3 + rnd.nextDouble() * 30) * PX, (3 + rnd.nextDouble() * 92) * PX);
            double mx = rnd.nextDouble() * 480 - 240, my = rnd.nextDouble() * 360 - 180;
            long t0 = System.nanoTime();
            d.frame(mx, my);
            ns[i] = System.nanoTime() - t0;
        }
        Stats stress = Stats.of(ns, ns.length, 2000);

        String text = String.format(Locale.ROOT,
                "# 원본 프레임 하나 계산 시간 (새 맵: 다각형 %d 개 → 볼록 조각 %d 개, 검사기 만들기 %.1f ms)%n"
                        + "실제 등반 (보통 손, %d 프레임, 정상 %s): 평균 %.4f ms, 중앙 %.4f ms, 99%% %.4f ms, 최대 %.3f ms,"
                        + " 프레임당 SAT 검사 %.1f 번%n"
                        + "막 휘두르기 (맵 곳곳, %d 프레임): 평균 %.4f ms, 중앙 %.4f ms, 99%% %.4f ms, 최대 %.3f ms%n"
                        + "기준: 60 Hz 틱 16.7 ms (원본 프레임은 두 틱에 한 번)%n",
                map.terrain().size(), col.pieceCount(), buildMs, rig.n, c.playerY() >= summitY - 2 ? "도착" : "못 감",
                climb.avg, climb.p50, climb.p99, climb.max, checksPerFrame, ns.length, stress.avg, stress.p50,
                stress.p99, stress.max);
        Path dir = Path.of("build", "climb");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("performance.txt"), text, StandardCharsets.UTF_8);
        System.out.print(text);

        assertTrue(climb.avg < 0.5 && stress.avg < 0.5, "평균 0.5 ms 안: " + climb.avg + ", " + stress.avg);
        assertTrue(climb.p99 < 2 && stress.p99 < 2, "99% 가 2 ms 안: " + climb.p99 + ", " + stress.p99);
        // 최대값은 JIT·GC·스레드 전환이 섞여 흔들리므로 틱 하나(16.7 ms)만 넘지 않으면 된다
        assertTrue(climb.max < 16 && stress.max < 16, "최대 16 ms 안: " + climb.max + ", " + stress.max);
    }

    /** ms 단위 요약 */
    private record Stats(double avg, double p50, double p99, double max) {
        static Stats of(long[] ns, int n, int skip) {
            long[] v = Arrays.copyOfRange(ns, Math.min(skip, n / 2), n);
            Arrays.sort(v);
            double sum = 0;
            for (long x : v) sum += x;
            return new Stats(sum / v.length / 1e6, v[v.length / 2] / 1e6, v[(int) (v.length * 0.99)] / 1e6,
                    v[v.length - 1] / 1e6);
        }
    }
}
