package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.KeyEvent;
import java.awt.geom.Point2D;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * PotClimbGame 을 루프 스레드 없이 stepOnce() 로 한 틱씩 돌려 결정적으로 확인한다.
 *
 * 담당: 게임플레이팀
 */
class PotClimbGameTest {

    private final List<Integer> reached = new CopyOnWriteArrayList<>();

    private PotClimbGame newGame(Role role) {
        PotClimbGame g = new PotClimbGame();
        g.setListener(reached::add);
        g.setup(role);
        return g;
    }

    private static void run(PotClimbGame g, double seconds) {
        int n = (int) Math.round(seconds * GameConfig.GAME_HZ);
        for (int i = 0; i < n; i++) g.stepOnce();
    }

    @Test
    void nothingBeforeSetup() {
        PotClimbGame g = new PotClimbGame();
        assertNull(g.getMap());
        assertNull(g.getLocalState());
        assertNull(g.getCamera());
        assertEquals(0, g.getReachedCheckpoint());
        assertFalse(g.isAtSummit());
        g.teleport(1, 1);   // setup 전 호출도 안전해야 한다
        g.keyPressed(KeyEvent.VK_F9);
        g.stepOnce();
        g.shutdown();
    }

    @Test
    void spawnsByRoleAndRestsOnTheFloor() {
        for (Role role : Role.values()) {
            PotClimbGame g = newGame(role);
            MapData map = g.getMap();
            PlayerState s0 = g.getLocalState();
            assertEquals(map.spawnX(role), s0.x(), 1e-9);
            assertEquals(map.spawnY(), s0.y(), 1e-9);
            run(g, 2.0);
            PlayerState s = g.getLocalState();
            assertEquals(map.spawnY(), s.y(), 0.03, "바닥에 가라앉거나 뚫고 떨어지면 안 된다");
            assertEquals(map.spawnX(role), s.x(), 0.1);
            assertTrue(Math.abs(s.bodyAngle()) < 0.05);
            assertTrue(Math.hypot(s.vx(), s.vy()) < 0.05);
        }
        assertTrue(reached.isEmpty());
    }

    @Test
    void teleportOntoEachCheckpointStandsOnItsLedge() {
        PotClimbGame probe = newGame(Role.MOM);
        for (MapData.Checkpoint cp : probe.getMap().checkpoints()) {
            reached.clear();
            PotClimbGame g = newGame(Role.MOM);
            g.teleport(cp.x(), cp.y() + 0.5); // 루프가 안 돌 때는 바로 반영
            assertEquals(cp.y() + 0.5, g.getLocalState().y(), 1e-9);
            run(g, 2.0);
            PlayerState s = g.getLocalState();
            assertEquals(cp.y() + 0.05, s.y(), 0.06, cp.label() + " 턱 위에 서 있어야 한다");
            assertEquals(cp.x(), s.x(), 0.5, cp.label());
            assertTrue(Math.hypot(s.vx(), s.vy()) < 0.05, cp.label() + " 에서 미끄러지면 안 된다");
            assertEquals(cp.index(), g.getReachedCheckpoint());
        }
    }

    @Test
    void skippingCheckpointsReportsEachInOrder() {
        PotClimbGame g = newGame(Role.DAD);
        MapData.Checkpoint cp3 = g.getMap().checkpoint(3);
        g.teleport(cp3.x(), cp3.y() + 0.5);
        g.stepOnce();
        assertEquals(List.of(1, 2, 3), reached);
        assertEquals(3, g.getReachedCheckpoint());
        assertFalse(g.isAtSummit());
        run(g, 1.0);
        assertEquals(List.of(1, 2, 3), reached, "같은 체크포인트를 두 번 알리면 안 된다");
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        g.teleport(top.x(), top.y() + 0.5);
        g.stepOnce();
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached);
    }

    @Test
    void summitFreezesTheCharacter() {
        PotClimbGame g = newGame(Role.MOM);
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        g.teleport(top.x(), top.y() + 0.5);
        g.stepOnce();
        assertTrue(g.isAtSummit());
        assertEquals(GameConfig.SUMMIT_INDEX, g.getReachedCheckpoint());
        PlayerState frozen = g.getLocalState();
        assertEquals(PizzeriaMap.SUMMIT_TOP + GameConfig.POT_RADIUS, frozen.y(), 1e-6, "정상 평지 위에 세운다");

        // 망치를 마구 움직이고, 순간이동·디버그 키를 눌러도 그대로
        g.setAimWorld(new Point2D.Double(frozen.x() - 2, frozen.y() - 2));
        run(g, 1.0);
        g.teleport(3, 3);
        g.keyPressed(KeyEvent.VK_F10);
        run(g, 0.5);
        PlayerState later = g.getLocalState();
        assertEquals(frozen.x(), later.x(), 1e-9);
        assertEquals(frozen.y(), later.y(), 1e-9);
        assertEquals(frozen.hammerAngle(), later.hammerAngle(), 1e-9);
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached);
    }

    @Test
    void summitAtTheEdgeIsMovedOntoThePlateau() {
        PotClimbGame g = newGame(Role.MOM);
        g.teleport(PizzeriaMap.SUMMIT_X0 - 0.3, PizzeriaMap.SUMMIT_TOP + 0.6);
        g.stepOnce();
        assertTrue(g.isAtSummit());
        assertTrue(g.getLocalState().x() > PizzeriaMap.SUMMIT_X0 + GameConfig.POT_RADIUS);
    }

    @Test
    void debugKeysJumpToNextCheckpointAndBackToStart() {
        PotClimbGame g = newGame(Role.DAD);
        MapData map = g.getMap();
        g.keyPressed(KeyEvent.VK_F9);
        assertEquals(map.checkpoint(1).y() + 0.5, g.getLocalState().y(), 1e-9);
        g.stepOnce();
        assertEquals(1, g.getReachedCheckpoint());
        g.keyPressed(KeyEvent.VK_F9);
        g.stepOnce();
        assertEquals(2, g.getReachedCheckpoint());
        g.keyPressed(KeyEvent.VK_F10);
        assertEquals(map.spawnX(Role.DAD), g.getLocalState().x(), 1e-9);
        run(g, 1.0);
        assertEquals(map.spawnY(), g.getLocalState().y(), 0.03);
        assertEquals(2, g.getReachedCheckpoint(), "시작 위치로 가도 도착 기록은 그대로");
        assertEquals(List.of(1, 2), reached);
    }

    @Test
    void cameraFollowsAndStaysInsideTheMap() {
        PotClimbGame g = newGame(Role.MOM);
        g.setViewportSize(800, 600);
        run(g, 0.5);
        CameraView cam = g.getCamera();
        assertNotNull(cam);
        double ppm = 600 / CameraFollower.VIEW_HEIGHT_M;
        assertEquals(ppm, cam.pixelsPerMeter(), 1e-9);
        double halfW = 800 / ppm / 2, halfH = 600 / ppm / 2;
        assertTrue(cam.centerY() >= halfH - 1e-9, "바닥 아래를 비추면 안 된다");
        assertTrue(cam.centerX() >= halfW - 1e-9 && cam.centerX() <= g.getMap().width() - halfW + 1e-9);

        // 높은 곳으로 순간이동하면 카메라가 부드럽게 따라온다 (한 번에 뛰지 않음)
        MapData.Checkpoint cp2 = g.getMap().checkpoint(2);
        g.teleport(cp2.x(), cp2.y() + 0.5);
        g.stepOnce();
        double afterOne = g.getCamera().centerY();
        assertTrue(afterOne < cp2.y() - 5, "한 틱 만에 따라붙지 않는다");
        run(g, 3.0);
        assertEquals(cp2.y() + CameraFollower.LOOK_UP_M, g.getCamera().centerY(), 0.5);

        // 맵 꼭대기 근처에서는 위쪽 경계에 막힌다
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        g.teleport(top.x(), top.y() + 0.5);
        run(g, 3.0);
        assertTrue(g.getCamera().centerY() <= g.getMap().height() - halfH + 1e-9);
    }

    @Test
    void sandboxViewRendersHeadless() throws java.io.IOException {
        // GameSandbox 창이 그리는 것과 같은 그림을 PNG 로 (창을 띄우지 않고 확인)
        PotClimbGame g = newGame(Role.MOM);
        g.setViewportSize(1000, 700);
        MapData.Checkpoint cp1 = g.getMap().checkpoint(1);
        g.teleport(cp1.x() - 1.0, cp1.y() + 0.5);
        g.setAimWorld(new Point2D.Double(cp1.x() + 1.0, cp1.y() + 1.5));
        run(g, 3.0);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(1000, 700,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D gr = img.createGraphics();
        DebugRenderer.drawScene(gr, g.getMap(), g.getLocalState(), g.getCamera(), 1000, 700);
        DebugRenderer.drawHud(gr, g, 83);
        gr.dispose();
        java.io.File dir = new java.io.File("build/gameplay");
        dir.mkdirs();
        javax.imageio.ImageIO.write(img, "png", new java.io.File(dir, "sandbox_view.png"));
    }

    @Test
    void setupAgainStartsOver() {
        PotClimbGame g = newGame(Role.MOM);
        MapData.Checkpoint cp2 = g.getMap().checkpoint(2);
        g.teleport(cp2.x(), cp2.y() + 0.5);
        g.stepOnce();
        assertEquals(2, g.getReachedCheckpoint());
        g.setup(Role.DAD);
        assertEquals(0, g.getReachedCheckpoint());
        assertFalse(g.isAtSummit());
        assertEquals(g.getMap().spawnX(Role.DAD), g.getLocalState().x(), 1e-9);
    }
}
