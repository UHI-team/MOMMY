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
 * ① 실제 등반(봇이 바닥에서 정상까지, 보통 손, 협동 장치는 걸음마다 상대가 눌러 줌) 중 프레임마다
 * ② 마우스를 아무렇게나 휘두르며 맵 곳곳(순간이동, 장치는 400 프레임마다 아무렇게나 켜고 끔)에서.
 * 앞 2000 프레임은 JIT 데우기로 빼고 잰다. 결과: build/climb/performance.txt
 *
 * <p>판정은 중앙값·99%·99.9% 와 "틱 하나(16.7 ms)를 넘긴 프레임 수"로 한다. 최대값 한 번은 GC 멈춤·JIT 다시 컴파일·
 * 다른 프로그램에 CPU 를 뺏긴 순간이 한 프레임에 걸리면 수십 ms 로 튀므로(전체 테스트를 같이 돌릴 때 35 ms 를 봤다)
 * 적기만 하고 판정에 쓰지 않는다. 진짜로 느려지면(검사기 격자가 망가져 모든 조각을 검사하는 등) 모든 프레임이 느려지므로
 * 중앙값·99% 가 바로 넘고, 어떤 자리에서만 느려지면 봇이 그 근처에 수십 프레임 머무르므로 "틱을 넘긴 프레임 수"가 넘는다.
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
        TerrainCollider col = new TerrainCollider(map.terrain(), map.devices());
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
            RouteStep step = route.get(k);
            // 상대가 이 걸음의 장치만 눌러 준다 (게임 본체 없이 검사기에 바로)
            for (MapData.Device dv : map.devices()) col.setDeviceOn(dv.id(), dv.id().equals(step.device()));
            if (c.unstick()) bot.settle(10);
            bot.runStepFrom(c.playerX(), c.playerY(), step, 1200);
        }
        double checksPerFrame = (col.checkCount() - checks0) / (double) rig.n;
        Stats climb = Stats.of(rig.ns, rig.n, 2000);

        // ② 마우스 아무렇게나 + 맵 곳곳
        ScratchClimber d = new ScratchClimber(col, new Tuning(), 5 * PX, 3 * PX, map.width() * PX);
        Random rnd = new Random(42);
        long[] ns = new long[20000];
        for (int i = 0; i < ns.length; i++) {
            if (i % 400 == 0) {
                for (MapData.Device dv : map.devices()) col.setDeviceOn(dv.id(), rnd.nextBoolean());
                d.teleport((3 + rnd.nextDouble() * 30) * PX, (3 + rnd.nextDouble() * 92) * PX);
            }
            double mx = rnd.nextDouble() * 480 - 240, my = rnd.nextDouble() * 360 - 180;
            long t0 = System.nanoTime();
            d.frame(mx, my);
            ns[i] = System.nanoTime() - t0;
        }
        Stats stress = Stats.of(ns, ns.length, 2000);

        String text = String.format(Locale.ROOT,
                "# 원본 프레임 하나 계산 시간 (새 맵: 다각형 %d 개 → 볼록 조각 %d 개 + 장치 %d 개, 검사기 만들기 %.1f ms)%n"
                        + "실제 등반 (보통 손, %d 프레임, 정상 %s): %s, 프레임당 SAT 검사 %.1f 번%n"
                        + "막 휘두르기 (맵 곳곳, %d 프레임): %s%n"
                        + "기준: 60 Hz 틱 16.7 ms (원본 프레임은 두 틱에 한 번). 판정 = 평균 0.5 ms·중앙 0.1 ms·99%% 2 ms·99.9%% 8 ms 안,"
                        + " 틱을 넘긴 프레임 %.2f%% 이하 (최대는 GC·JIT·CPU 뺏김이 섞여 적기만 함)%n",
                map.terrain().size(), col.pieceCount(), map.devices().size(), buildMs, rig.n,
                c.playerY() >= summitY - 2 ? "도착" : "못 감", climb, checksPerFrame, ns.length, stress,
                SLOW_SHARE * 100);
        Path dir = Path.of("build", "climb");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("performance.txt"), text, StandardCharsets.UTF_8);
        System.out.print(text);

        assertTrue(c.playerY() >= summitY - 2, "실제 등반이 정상까지 가야 맵 전체를 잰 것이다");
        for (Stats st : List.of(climb, stress)) {
            // 보통 프레임: 평균·중앙값 (GC·JIT 튐은 몇 프레임뿐이라 중앙값은 흔들리지 않는다)
            assertTrue(st.avg < 0.5, "평균 0.5 ms 안: " + st);
            assertTrue(st.p50 < 0.1, "중앙값 0.1 ms 안: " + st);
            // 드문 프레임: 99% 와 99.9% (1000 프레임 중 999 프레임)
            assertTrue(st.p99 < 2, "99% 가 2 ms 안: " + st);
            assertTrue(st.p999 < 8, "99.9% 가 8 ms 안: " + st);
            // 틱 하나를 넘긴 프레임: GC 멈춤 등으로 몇 번은 있을 수 있지만 한 자리에서 계속 느리면 여기서 걸린다
            assertTrue(st.overTick <= Math.max(3, st.n * SLOW_SHARE),
                    "틱(16.7 ms)을 넘긴 프레임이 " + SLOW_SHARE * 100 + "% 이하: " + st);
        }
    }

    /** 틱 하나(16.7 ms)를 넘겨도 되는 프레임 비율 (0.05% = 2000 프레임에 1 번) */
    private static final double SLOW_SHARE = 0.0005;

    /** ms 단위 요약. n = 잰 프레임 수 (데우기 뺀 뒤), overTick = 틱 하나(16.7 ms)를 넘긴 프레임 수 */
    private record Stats(int n, double avg, double p50, double p99, double p999, double max, int overTick) {
        static Stats of(long[] ns, int n, int skip) {
            long[] v = Arrays.copyOfRange(ns, Math.min(skip, n / 2), n);
            Arrays.sort(v);
            double sum = 0;
            int over = 0;
            for (long x : v) {
                sum += x;
                if (x > 16_700_000L) over++;
            }
            return new Stats(v.length, sum / v.length / 1e6, v[v.length / 2] / 1e6, v[(int) (v.length * 0.99)] / 1e6,
                    v[(int) (v.length * 0.999)] / 1e6, v[v.length - 1] / 1e6, over);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "평균 %.4f ms, 중앙 %.4f ms, 99%% %.4f ms, 99.9%% %.3f ms, 최대 %.3f ms,"
                    + " 틱을 넘긴 프레임 %d / %d", avg, p50, p99, p999, max, overTick, n);
        }
    }
}
