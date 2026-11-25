package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 실제 60Hz 루프 스레드로 setup → resume → pause → resume → shutdown → setup ... 을 반복해 본다.
 *
 * 담당: 게임플레이팀(조작)
 */
@Timeout(30)
class GameLoopLifecycleTest {

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void loopRunsAtAboutSixtyHertzAndPausesAndStops() {
        PotClimbGame g = new PotClimbGame();
        AtomicInteger ticks = new AtomicInteger();
        AtomicReference<String> hookThread = new AtomicReference<>();
        g.setRepaintHook(() -> {
            ticks.incrementAndGet();
            hookThread.set(Thread.currentThread().getName());
        });
        g.setup(Role.MOM);
        sleep(150);
        assertEquals(0, ticks.get(), "setup 만 하면 루프는 멈춰 있다");
        assertFalse(g.isLoopAlive());

        g.resume();
        sleep(1000);
        int perSecond = ticks.get();
        assertTrue(perSecond >= 45 && perSecond <= 70, "초당 틱 수 " + perSecond);
        assertEquals("game-loop", hookThread.get());

        g.pause();
        sleep(50);
        int paused = ticks.get();
        sleep(300);
        assertEquals(paused, ticks.get(), "pause 중에는 틱이 없다");
        assertTrue(g.isLoopAlive(), "pause 는 스레드를 끝내지 않는다");

        g.resume();
        sleep(300);
        assertTrue(ticks.get() > paused + 10, "resume 후 다시 돈다");

        g.shutdown();
        assertFalse(g.isLoopAlive());
        int stopped = ticks.get();
        sleep(200);
        assertEquals(stopped, ticks.get());
        g.shutdown(); // 두 번 불러도 안전
        g.pause();
    }

    @Test
    void repeatedSetupResumePauseShutdownCycles() {
        PotClimbGame g = new PotClimbGame();
        AtomicInteger ticks = new AtomicInteger();
        g.setRepaintHook(ticks::incrementAndGet);
        for (int round = 0; round < 5; round++) {
            Role role = (round % 2 == 0) ? Role.MOM : Role.DAD;
            g.setup(role);
            assertEquals(0, g.getReachedCheckpoint());
            assertEquals(g.getMap().spawnX(role), g.getLocalState().x(), 1e-9);
            g.resume();
            sleep(120);
            g.pause();
            g.resume();
            sleep(60);
            if (round % 2 == 0) {
                g.shutdown();
            } // 홀수 판은 shutdown 없이 바로 setup (setup 이 이전 루프를 정리해야 한다)
            assertTrue(ticks.get() > 0);
        }
        g.shutdown();
        sleep(100);
        assertFalse(g.isLoopAlive());
        long loops = Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().equals("game-loop") && t.isAlive()).count();
        assertEquals(0, loops, "루프 스레드가 남으면 안 된다");
    }

    @Test
    void pausedTeleportAppliesImmediatelyAndRunningTeleportOnNextTick() {
        PotClimbGame g = new PotClimbGame();
        List<Integer> reached = new CopyOnWriteArrayList<>();
        List<String> listenerThreads = new CopyOnWriteArrayList<>();
        g.setListener(i -> {
            reached.add(i);
            listenerThreads.add(Thread.currentThread().getName());
        });
        g.setup(Role.MOM);
        MapData.Checkpoint cp1 = g.getMap().checkpoint(1);
        g.teleport(cp1.x(), cp1.y() + 0.5);
        assertEquals(cp1.y() + 0.5, g.getLocalState().y(), 1e-9, "멈춰 있을 때는 바로 반영");
        assertTrue(reached.isEmpty(), "판정은 루프 틱에서");

        g.resume();
        sleep(200);
        assertEquals(List.of(1), reached);
        MapData.Checkpoint cp3 = g.getMap().checkpoint(3);
        g.teleport(cp3.x(), cp3.y() + 0.5); // EDT 대신 테스트 스레드에서 (아무 스레드 허용)
        sleep(200);
        assertEquals(List.of(1, 2, 3), reached);
        assertTrue(listenerThreads.stream().allMatch("game-loop"::equals), "콜백은 게임 루프 스레드에서");
        g.shutdown();
    }

    /** cond 가 참이 될 때까지 최대 ms 기다린다 */
    private static boolean waitFor(java.util.function.BooleanSupplier cond, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (!cond.getAsBoolean()) {
            if (System.currentTimeMillis() > end) return false;
            sleep(5);
        }
        return true;
    }

    @Test
    void devicesSwitchesAndRespawnWorkWithTheRealLoop() {
        MapData map = TestTerrain.deviceMap();
        PotClimbGame g = new PotClimbGame(new Tuning(), () -> map);
        List<String> switches = new CopyOnWriteArrayList<>();
        List<String> threads = new CopyOnWriteArrayList<>();
        g.setListener(new mommy.client.api.ClimbListener() {
            @Override
            public void onCheckpointReached(int index) {
            }

            @Override
            public void onSwitchChanged(String deviceId, boolean pressed) {
                switches.add(deviceId + (pressed ? "+" : "-"));
                threads.add(Thread.currentThread().getName());
            }
        });
        g.setup(Role.MOM);
        g.setStageMouse(50, 0); // 망치 머리를 버튼 "gate" 위로
        g.resume();
        assertTrue(waitFor(() -> switches.contains("gate+"), 2000), "버튼 누름 알림: " + switches);

        // 다른 스레드(테스트)에서 장치 상태 → 다음 틱에 반영
        g.setDeviceState(TestTerrain.GATE, true);
        assertTrue(waitFor(() -> g.isDeviceOn(TestTerrain.GATE), 1000), "다음 틱에 장치 상태가 반영된다");

        // 멈추면 루프가 멈추기 전에 뗌을 알린다 (게임 루프 스레드에서)
        g.pause();
        assertTrue(waitFor(() -> switches.contains("gate-"), 1000), "pause → 뗌: " + switches);
        assertEquals(List.of("gate+", "gate-"), switches);
        assertTrue(threads.stream().allMatch("game-loop"::equals), "스위치 콜백은 게임 루프 스레드에서: " + threads);

        // 멈춘 동안 되돌리기는 바로, 도는 동안은 다음 틱에
        g.teleport(900 / TestTerrain.PX, 400 / TestTerrain.PX);
        g.respawnAt(0);
        assertEquals(map.spawnX(Role.MOM), g.getLocalState().x(), 1e-9, "멈춰 있으면 바로");
        g.resume();
        assertTrue(waitFor(() -> switches.size() >= 3, 2000), "다시 돌면 다시 누른다: " + switches);
        g.teleport(900 / TestTerrain.PX, 400 / TestTerrain.PX);
        assertTrue(waitFor(() -> g.getLocalState().x() > 800 / TestTerrain.PX, 1000));
        g.respawnAt(0);
        assertTrue(waitFor(() -> Math.abs(g.getLocalState().x() - map.spawnX(Role.MOM)) < 1e-6, 1000), "다음 틱에");
        g.shutdown();
        assertEquals("gate-", switches.get(switches.size() - 1), "끝낼 때 뗌: " + switches);
        assertTrue(threads.stream().allMatch("game-loop"::equals), "스위치 콜백은 게임 루프 스레드에서: " + threads);
    }

    @Test
    void exceptionInListenerDoesNotStopTheLoop() {
        PotClimbGame g = new PotClimbGame();
        AtomicInteger ticks = new AtomicInteger();
        g.setRepaintHook(ticks::incrementAndGet);
        g.setListener(i -> {
            throw new IllegalStateException("일부러 낸 오류 (테스트)");
        });
        g.setup(Role.MOM);
        g.resume();
        MapData.Checkpoint cp1 = g.getMap().checkpoint(1);
        g.teleport(cp1.x(), cp1.y() + 0.5);
        sleep(200);
        int afterError = ticks.get();
        sleep(200);
        assertTrue(ticks.get() > afterError + 5, "콜백에서 예외가 나도 루프는 계속 돈다");
        assertEquals(1, g.getReachedCheckpoint());
        g.shutdown();
    }

    @Test
    void readersOnOtherThreadsAlwaysSeeCompleteSnapshots() throws InterruptedException {
        PotClimbGame g = new PotClimbGame();
        g.setup(Role.DAD);
        g.resume();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            int seed = k;
            Thread t = new Thread(() -> {
                try {
                    for (int i = 0; i < 400; i++) {
                        PlayerState s = g.getLocalState();
                        assertNotNull(s);
                        assertNotNull(g.getCamera());
                        // 망치가 걸린 채 몸이 빨리 떨어지면 한 프레임 동안 최대 길이를 넘을 수 있다(원본과 같음)
                        assertTrue(Double.isFinite(s.hammerLen()) && s.hammerLen() >= 0
                                && s.hammerLen() <= GameConfig.HAMMER_MAX_LEN + 2.0, "망치 길이 " + s.hammerLen());
                        assertEquals(0, s.bodyAngle(), 0);
                        g.setMouseScreenPosition(100 + (i * 7 + seed) % 600, 100 + (i * 13) % 400);
                        if (i % 50 == 0) g.teleport(5 + seed, 3);
                        if (i % 97 == 0) g.setViewportSize(800 + i, 600);
                        Thread.sleep(1);
                    }
                } catch (Throwable e) {
                    errors.add(e);
                }
            });
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) t.join();
        g.shutdown();
        assertTrue(errors.isEmpty(), "다른 스레드에서 읽기·입력 중 오류: " + errors);
    }
}
