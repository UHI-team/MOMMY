package mommy.client.fps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mommy.common.Role;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/** 3D 탈출 내 쪽 게임 상태: 걷기·시선, E 로 줍기·열기, 잡힘, 추격자 높이 (담당: 허윤) */
class EscapeGameTest {

    private static final int ME = 1, OPP = 2;
    private EscapeGame game;
    private final AtomicInteger picks = new AtomicInteger(), opens = new AtomicInteger();
    private final List<String> notices = new ArrayList<>();
    private long now = System.nanoTime();

    @BeforeEach
    void setUp() {
        game = new EscapeGame();
        game.setListener(new EscapeGame.Listener() {
            @Override
            public void keyPickRequested() {
                picks.incrementAndGet();
            }

            @Override
            public void doorOpenRequested() {
                opens.incrementAndGet();
            }
        });
        game.setNoticeSink(notices::add);
        game.start(ME, Role.MOM, "허윤", Role.DAD, "이성수", () -> null, 0, EscapeMap.START_X, EscapeMap.START_Z);
        step(1);
    }

    private void step(int frames) {
        for (int i = 0; i < frames; i++) {
            now += 16_666_667L;
            game.update(1 / 60.0, now);
        }
    }

    @Test
    void momStartsLeftDadRight() {
        FpsState me = game.me();
        assertEquals(EscapeMap.START_X - EscapeRules.START_SIDE_OFFSET, me.x(), 1e-9);
        assertEquals(EscapeMap.START_Z, me.z(), 1e-9);
        assertEquals(0, me.yaw(), 1e-9);
        EscapeGame dad = new EscapeGame();
        dad.start(OPP, Role.DAD, "이성수", Role.MOM, "허윤", () -> null, 0, EscapeMap.START_X, EscapeMap.START_Z);
        dad.update(1 / 60.0, now);
        assertEquals(EscapeMap.START_X + EscapeRules.START_SIDE_OFFSET, dad.me().x(), 1e-9);
    }

    @Test
    void walkForwardFollowsYawAndRunIsFaster() {
        game.addLook(90, 0); // 동쪽을 봄
        step(1);
        assertEquals(90, game.me().yaw(), 1e-9);
        game.addLook(-90, 0); // 다시 북쪽 (로비 → 홀 가운데 길은 비어 있다)
        step(1);
        game.setMoveKeys(true, false, false, false, false);
        double z0 = game.me().z();
        step(60);
        double walked = z0 - game.me().z();
        assertTrue(walked > 2.5 && walked < EscapeRules.WALK_SPEED + 0.01, "1초에 약 3 m: " + walked);
        assertEquals(EscapeMap.START_X - EscapeRules.START_SIDE_OFFSET, game.me().x(), 1e-6, "옆으로 새지 않음");
        // 달리기
        EscapeGame g2 = new EscapeGame();
        g2.start(ME, Role.MOM, "a", Role.DAD, "b", () -> null, 0, EscapeMap.START_X, EscapeMap.START_Z);
        g2.update(1 / 60.0, now);
        g2.setMoveKeys(true, false, false, false, true);
        double gz = g2.me().z();
        for (int i = 0; i < 60; i++) g2.update(1 / 60.0, now + i);
        assertTrue(gz - g2.me().z() > walked + 1.0, "Shift 로 더 빠르게");
    }

    @Test
    void pitchIsClampedAndYawWraps() {
        game.addLook(200, 500);
        step(1);
        assertEquals(EscapeRules.PITCH_LIMIT, game.me().pitch(), 1e-9);
        assertEquals(-160, game.me().yaw(), 1e-9);
    }

    @Test
    void interactNearKeyRequestsPickOnlyThere() {
        EscapeMap.KeySpot k = EscapeMap.get().keySpot(0);
        game.requestInteract();
        step(1);
        assertEquals(0, picks.get(), "멀면 요청 안 함");
        game.teleport(k.x() + 0.8, 0, k.z(), 270, -30);
        step(1);
        assertEquals("E  열쇠 줍기", game.prompt());
        game.requestInteract();
        step(1);
        assertEquals(1, picks.get());
        game.setKeyHolder(ME);
        step(1);
        assertNull(game.prompt(), "들고 나면 줍기 안내가 사라짐");
        assertTrue(game.keyPickedNanos() >= 0, "광란 연출 시작");
    }

    @Test
    void doorNeedsKeyHolder() {
        game.teleport(EscapeMap.doorX() - 1.0, 0, EscapeMap.doorZ(), 90, 0);
        step(1);
        assertEquals("잠겨 있다. 열쇠를 찾아야 한다", game.prompt());
        game.requestInteract();
        step(1);
        assertEquals(0, opens.get());
        assertFalse(notices.isEmpty(), "잠겨 있다는 알림");
        game.setKeyHolder(OPP);
        step(1);
        assertTrue(game.prompt().contains("이성수"));
        game.setKeyHolder(ME);
        step(1);
        assertEquals("E  출구 문 열기", game.prompt());
        game.requestInteract();
        step(1);
        assertEquals(1, opens.get());
        game.setExitOpen(true);
        step(1);
        assertNull(game.prompt());
    }

    @Test
    void caughtFreezesThenSendsBothToStart() {
        game.teleport(20, 0, 12, 90, 0);
        step(1);
        game.updateChaser(3, "PORCELAIN", 21, 12, 270);
        step(1);
        game.caught(ME);
        assertTrue(game.isScaring(System.nanoTime()));
        assertTrue(game.caughtWasMe());
        assertEquals("PORCELAIN", game.caughtKind(), "가장 가까운 추격자의 얼굴");
        step(1);
        assertEquals(EscapeMap.START_X - EscapeRules.START_SIDE_OFFSET, game.me().x(), 1e-9);
        assertEquals(EscapeMap.START_Z, game.me().z(), 1e-9);
        game.setMoveKeys(true, false, false, false, false);
        double z0 = game.me().z();
        step(10);
        assertEquals(z0, game.me().z(), 1e-9, "점프스케어 동안은 못 움직임");
    }

    @Test
    void chaserHeightFollowsItsFloorAndStairs() {
        // 지하에서 출발하는 3번 인형: 처음 위치는 지하 바닥
        game.updateChaser(3, "PORCELAIN", 35.5, 24.0, 0);
        step(1);
        EscapeGame.Chaser c = game.chasers().iterator().next();
        assertEquals(EscapeMap.B1_FLOOR, c.y, 1e-9);
        // 박사가 계단을 따라 내려가면 높이가 이어진다
        double sx = EscapeMap.get().stair().x0() + 0.9;
        game.updateChaser(1, "DOCTOR", sx, 15.5, 180);
        step(1);
        for (double z = 15.5; z <= 28.0; z += 0.3) {
            game.updateChaser(1, "DOCTOR", sx, z, 180);
            step(1);
        }
        step(30);
        EscapeGame.Chaser doc = game.chasers().stream().filter(EscapeGame.Chaser::isDoctor).findFirst().orElseThrow();
        assertEquals(EscapeMap.B1_FLOOR, doc.y, 1e-6, "계단 아래 지하 복도");
        // GONE 이면 치운다
        game.updateChaser(1, EscapeRules.FDOLL_GONE, 0, 0, 0);
        assertTrue(game.chasers().stream().noneMatch(EscapeGame.Chaser::isDoctor));
    }

    @Test
    void localStateIsNullWhenStopped() {
        assertNotNull(game.localState());
        game.stop();
        assertNull(game.localState());
    }

    @Test
    void outsideAfterDoorOpensIsReported() {
        game.setExitOpen(true);
        game.teleport(EscapeMap.EXIT_ZONE.centerX(), 0, EscapeMap.EXIT_ZONE.centerZ(), 90, 0);
        step(2);
        assertTrue(game.isOutside());
        assertTrue(notices.stream().anyMatch(n -> n.contains("밖으로 나왔다")));
    }
}
