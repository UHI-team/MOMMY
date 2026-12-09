package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * PotClimbGame 을 루프 스레드 없이 stepOnce()(60 Hz 루프 틱 하나)로 돌려 결정적으로 확인한다.
 * 맵은 테스트용 체크포인트 탑(TestTerrain.towerMap)과 1 m 턱 맵을 쓴다.
 *
 * 담당: 게임플레이팀(조작)
 */
class PotClimbGameTest {

    private static final double PX = GameConfig.SCRATCH_PX_PER_M;
    private final List<Integer> reached = new CopyOnWriteArrayList<>();

    private PotClimbGame newGame(Role role) {
        return newGame(role, TestTerrain.towerMap());
    }

    private PotClimbGame newGame(Role role, MapData map) {
        PotClimbGame g = new PotClimbGame(new Tuning(), () -> map);
        g.setListener(reached::add);
        g.setViewportSize(960, 720);
        g.setup(role);
        return g;
    }

    /** 원본 프레임 n 개 (루프 틱 2n 개) */
    private static void frames(PotClimbGame g, int n) {
        g.stepFrames(n);
    }

    @Test
    void nothingBeforeSetup() {
        PotClimbGame g = new PotClimbGame(new Tuning(), TestTerrain::towerMap);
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
    void spawnsByRoleAndStandsStillOnTheFloor() {
        for (Role role : Role.values()) {
            PotClimbGame g = newGame(role);
            MapData map = g.getMap();
            PlayerState s0 = g.getLocalState();
            assertEquals(map.spawnX(role), s0.x(), 1e-9);
            assertEquals(map.spawnY(), s0.y(), 1e-9);
            frames(g, 60);
            PlayerState s = g.getLocalState();
            assertEquals(map.spawnY(), s.y(), 1.5 / PX, "바닥에 가라앉거나 뚫고 떨어지면 안 된다");
            assertEquals(map.spawnX(role), s.x(), 1e-9, "평지에서 옆으로 움직이지 않는다");
            assertEquals(0, s.bodyAngle(), 0, "원본처럼 몸은 회전하지 않는다");
            assertTrue(Math.abs(s.vx()) < 0.05 && Math.abs(s.vy()) < 1.3 * 30 / PX + 1e-9);
            double len = s.hammerLen() * PX;
            assertTrue(len >= ScratchClimber.MIN_LEN - 0.5 && len <= ScratchClimber.MAX_LEN + 0.5, "망치 길이 " + len);
        }
        assertTrue(reached.isEmpty());
    }

    @Test
    void runsOriginalFramesAtThirtyHertzAndInterpolatesAtSixty() {
        MapData sky = new MapData(100, 400, List.of(), List.of(), 50, 51, 300); // 지형 없음 → 자유 낙하
        PotClimbGame g = newGame(Role.MOM, sky);
        ScratchClimber c = g.climber();
        double y0 = c.playerY();

        g.stepOnce(); // 루프 틱 0: 원본 프레임 1 계산, 내놓는 값은 프레임 0~1 가운데
        assertEquals(1, c.frameNo());
        double y1 = c.playerY();
        assertEquals((y0 + y1) / 2 / PX, g.getLocalState().y(), 1e-9);

        g.stepOnce(); // 루프 틱 1: 계산 없음, 프레임 1 그대로
        assertEquals(1, c.frameNo(), "두 루프 틱에 원본 프레임 한 번");
        assertEquals(y1 / PX, g.getLocalState().y(), 1e-9);

        g.stepOnce(); // 루프 틱 2: 프레임 2, 1~2 가운데
        double y2 = c.playerY();
        assertEquals((y1 + y2) / 2 / PX, g.getLocalState().y(), 1e-9);
        assertEquals(-2.6, c.speedY(), 1e-9, "원본 중력: 프레임마다 1.3 px/프레임 씩");

        for (int i = 0; i < 57; i++) g.stepOnce();
        assertEquals(30, c.frameNo(), "60 루프 틱(1초) = 원본 30 프레임");

        // 60 Hz 로 내놓는 높이는 매 틱 고르게 내려간다(중간값이 튀지 않음)
        List<Double> ys = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            g.stepOnce();
            ys.add(g.getLocalState().y());
        }
        for (int i = 1; i < ys.size(); i++) assertTrue(ys.get(i) < ys.get(i - 1), "자유 낙하는 틱마다 내려간다");
    }

    @Test
    void screenMouseBecomesStageCoordinates() {
        // 패널 960 x 720 → 원본 1 px = 2 화면 px, 가운데 (480, 360)
        double[] m = PotClimbGame.screenToStage(480 + 100, 360 - 50, 960, 720);
        assertEquals(50, m[0], 1e-9);
        assertEquals(25, m[1], 1e-9, "화면 위쪽이 무대 + 쪽");
        double[] corner = PotClimbGame.screenToStage(0, 720, 960, 720);
        assertEquals(-240, corner[0], 1e-9);
        assertEquals(-180, corner[1], 1e-9);
        double[] out = PotClimbGame.screenToStage(5000, -5000, 960, 720);
        assertEquals(240, out[0], 1e-9, "무대 밖은 무대 끝으로 자른다");
        assertEquals(180, out[1], 1e-9);

        PotClimbGame g = newGame(Role.MOM);
        assertEquals(PotClimbGame.REST_MOUSE_X, g.currentStageMouse()[0], 1e-9, "마우스를 안 움직였으면 쉬는 자세");
        g.setMouseScreenPosition(480 + 100, 360 - 50);
        assertEquals(50, g.currentStageMouse()[0], 1e-9);
    }

    @Test
    void teleportOntoEachCheckpointStandsOnItsLedge() {
        PotClimbGame probe = newGame(Role.MOM);
        for (MapData.Checkpoint cp : probe.getMap().checkpoints()) {
            if (cp.index() == GameConfig.SUMMIT_INDEX) continue; // 정상은 따로
            reached.clear();
            PotClimbGame g = newGame(Role.MOM);
            g.teleport(cp.x(), cp.y() + 0.5); // 루프가 안 돌 때는 바로 반영
            assertEquals(cp.y() + 0.5, g.getLocalState().y(), 1e-9);
            frames(g, 40);
            PlayerState s = g.getLocalState();
            assertEquals(cp.y() + 3 / PX, s.y(), 1.5 / PX, cp.label() + " 턱 위에 서 있어야 한다");
            assertEquals(cp.x(), s.x(), 1e-9, cp.label());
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
        frames(g, 30);
        assertEquals(List.of(1, 2, 3), reached, "같은 체크포인트를 두 번 알리면 안 된다");
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        g.teleport(top.x(), top.y() + 0.5);
        frames(g, 1); // 판정은 원본 프레임에서 (1/30 초 안)
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached);
    }

    @Test
    void summitPutsYouOnThePlateauAndYouCanStillMove() {
        PotClimbGame g = newGame(Role.MOM);
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        g.teleport(top.x() + 2, top.y() + 0.5); // 정상 평지 위 다른 자리
        g.stepOnce();
        assertTrue(g.isAtSummit());
        assertEquals(GameConfig.SUMMIT_INDEX, g.getReachedCheckpoint());
        PlayerState arrived = g.getLocalState();
        assertEquals(top.x() + 2, arrived.x(), 1e-9, "설 수 있는 자리면 그 x 그대로");
        assertEquals(TestTerrain.standY(1060), arrived.y() * PX, 1.0, "정상 평지 바로 위에 내려놓는다");

        // 상대를 기다리는 동안에도 마우스로 움직인다 (굳지 않음)
        g.setStageMouse(-200, -170);
        frames(g, 30);
        PlayerState later = g.getLocalState();
        assertNotEquals(arrived.hammerAngle(), later.hammerAngle(), 1e-6, "망치가 움직인다");
        assertTrue(g.isAtSummit(), "정상 도착은 그대로");
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached);
    }

    @Test
    void summitReachedBesideThePlateauIsMovedOntoIt() {
        PotClimbGame g = newGame(Role.MOM);
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        g.teleport(5.0, top.y() + 0.2); // 정상 평지(x 7.5 m ~) 왼쪽 허공
        g.stepOnce();
        assertTrue(g.isAtSummit());
        assertEquals(top.x(), g.getLocalState().x(), 1e-9, "허공이면 체크포인트 자리로 옮겨 세운다");
    }

    @Test
    void debugKeysJumpToNextCheckpointAndBackToStart() {
        PotClimbGame g = newGame(Role.DAD);
        MapData map = g.getMap();
        g.keyPressed(KeyEvent.VK_F9);
        assertEquals(map.checkpoint(1).y() + 0.5, g.getLocalState().y(), 1e-9);
        frames(g, 1); // 판정은 원본 프레임에서 (1/30 초 안)
        assertEquals(1, g.getReachedCheckpoint());
        g.keyPressed(KeyEvent.VK_F9);
        frames(g, 1);
        assertEquals(2, g.getReachedCheckpoint());
        g.keyPressed(KeyEvent.VK_F10);
        assertEquals(map.spawnX(Role.DAD), g.getLocalState().x(), 1e-9);
        frames(g, 30);
        assertEquals(map.spawnY(), g.getLocalState().y(), 1.5 / PX);
        assertEquals(2, g.getReachedCheckpoint(), "시작 위치로 가도 도착 기록은 그대로");
        assertEquals(List.of(1, 2), reached);
    }

    @Test
    void fallingOutOfTheMapReturnsToStart() {
        PotClimbGame g = newGame(Role.MOM);
        g.teleport(10, -3); // 바닥 아래 (원본 기준 -180 px = -4.5 m 보다 위)
        int n = 0;
        while (g.getLocalState().y() < 0 && n++ < 60) frames(g, 1);
        assertEquals(g.getMap().spawnY(), g.getLocalState().y(), 1e-9, "-180 px 아래로 빠지면 시작 위치로");
        assertEquals(g.getMap().spawnX(Role.MOM), g.getLocalState().x(), 1e-9);
    }

    @Test
    void cameraFollowsThePivotSmoothlyAndStaysInsideTheMap() {
        PotClimbGame g = newGame(Role.MOM);
        frames(g, 10);
        CameraView cam = g.getCamera();
        assertNotNull(cam);
        assertEquals(720 / 9.0, cam.pixelsPerMeter(), 1e-9, "화면 세로 = 원본 무대 360 px = 9 m");
        double halfW = 960 / cam.pixelsPerMeter() / 2, halfH = 4.5;
        assertTrue(cam.centerY() >= halfH - 1e-9, "바닥 아래를 비추면 안 된다");
        assertTrue(cam.centerX() >= halfW - 1e-9 && cam.centerX() <= g.getMap().width() - halfW + 1e-9);

        // 높은 곳으로 순간이동하면 카메라가 한 프레임 40 px(1 m) 씩 따라온다
        MapData.Checkpoint cp3 = g.getMap().checkpoint(3);
        g.teleport(cp3.x(), cp3.y() + 0.5);
        frames(g, 1);
        double afterOne = g.getCamera().centerY();
        assertTrue(afterOne < cp3.y() - 5, "한 프레임 만에 따라붙지 않는다");
        frames(g, 90);
        double pivotY = g.getLocalState().y() + GameConfig.HAMMER_PIVOT_DY;
        assertEquals(pivotY, g.getCamera().centerY(), 3.5 / PX, "망치 쥔 점을 3 px 안으로 따라붙는다");
    }

    @Test
    void soundHookGetsEventsOnTheGameThreadAndIgnoresErrors() {
        PotClimbGame g = newGame(Role.MOM);
        List<String> heard = new CopyOnWriteArrayList<>();
        g.setSoundHook((name, s) -> {
            heard.add(name);
            throw new IllegalStateException("일부러 낸 오류 (테스트)");
        });
        g.teleport(5, 20); // 선반이 없는 줄(x 5 m)에서 높이 20 m → 착지(clunk), 크게 떨어짐(fall)
        frames(g, 90);
        // 12주차: 재질이 붙어 온다 (clunk_rock 등)
        assertTrue(heard.stream().anyMatch(n -> n.startsWith(ClimbSounds.CLUNK)), "착지 소리: " + heard);
        assertTrue(heard.contains(ClimbSounds.FALL), "떨어짐: " + heard);
        assertTrue(heard.stream().allMatch(n -> ClimbSounds.ALL.contains(n.contains("_") ? n.substring(0, n.indexOf('_')) : n)), "소리 이름: " + heard);
        assertTrue(g.getLocalState().y() < 3, "훅에서 예외가 나도 게임은 계속 돈다");
    }

    @Test
    void scriptedScreenMouseClimbsTheLedgeThroughTheWholePipeline() {
        // 화면 마우스 → 무대 좌표 → 원본 프레임 → 보간 → PlayerState 전체를 지나 1 m 턱을 오른다
        MapData map = TestTerrain.ledgeMap();
        PotClimbGame g = newGame(Role.MOM, map);
        g.teleport(560 / PX, TestTerrain.standY(TestTerrain.FLOOR_TOP) / PX);
        double[][] waypoints = {{60, -40, 15}, {70, 15, 10}, {70, -30, 10}, {60, -90, 30},
                {-10, -70, 30}, {-10, 30, 10}, {-10, 30, 20}};
        double scale = 720 / 360.0;
        double mx = 60, my = -40;
        List<PlayerState> trail = new ArrayList<>();
        for (double[] w : waypoints) {
            double sx = mx, sy = my;
            for (int i = 1; i <= w[2]; i++) {
                mx = sx + (w[0] - sx) * i / w[2];
                my = sy + (w[1] - sy) * i / w[2];
                g.setMouseScreenPosition(480 + mx * scale, 360 - my * scale);
                for (int k = 0; k < PotClimbGame.LOOP_TICKS_PER_FRAME; k++) {
                    g.stepOnce();
                    trail.add(g.getLocalState());
                }
            }
        }
        TestTerrain.savePng("climb_1m_ledge_game", map, trail, 120, 12, 2, 18, 7);
        PlayerState s = g.getLocalState();
        assertEquals(1, g.getReachedCheckpoint(), "턱 위 체크포인트 도착");
        assertEquals(TestTerrain.standY(TestTerrain.LEDGE_TOP) / PX, s.y(), 1.5 / PX);
        assertTrue(s.x() + GameConfig.BODY_LEFT > TestTerrain.LEDGE_X / PX);
    }

    @Test
    void sandboxViewRendersHeadless() throws java.io.IOException {
        // GameSandbox 창이 그리는 것과 같은 그림을 PNG 로 (창을 띄우지 않고 확인)
        PotClimbGame g = new PotClimbGame(new Tuning());
        g.setViewportSize(1000, 700);
        g.setup(Role.MOM);
        g.setStageMouse(80, -30);
        frames(g, 40);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(1000, 700,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D gr = img.createGraphics();
        PlayerState s = g.getLocalState();
        double[] m = g.currentStageMouse();
        java.awt.geom.Point2D.Double target = new java.awt.geom.Point2D.Double(
                s.x() + m[0] / PX, s.y() + GameConfig.HAMMER_PIVOT_DY + m[1] / PX);
        DebugRenderer.drawScene(gr, g.getMap(), s, g.getCamera(), 1000, 700, target);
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
        assertEquals(0, g.climber().frameNo());
    }

    /** 12주차 후반: 상대 망치 머리에 매달리면 몸이 그쪽으로 끌려가고(벽은 못 뚫음), 놓으면 다시 떨어진다 */
    @Test
    void hangingFollowsAnchorAndFallsWhenReleased() {
        PotClimbGame g = newGame(Role.MOM, TestTerrain.ledgeMap());
        double x0 = g.getLocalState().x(), y0 = g.getLocalState().y();
        double[] anchor = {x0 + 1.0, y0 + 2.5}; // 1 m 옆, 2.5 m 위 (허공)
        g.setHangAnchor(() -> anchor);
        assertTrue(g.isHanging());
        frames(g, 45); // 1.5초
        PlayerState held = g.getLocalState();
        assertEquals(anchor[0], held.x(), 0.15, "매달린 몸이 망치 머리 쪽으로 끌려감 (x)");
        assertEquals(anchor[1], held.y(), 0.15, "매달린 몸이 망치 머리 쪽으로 끌려감 (y)");
        // 위 사람이 망치를 더 들어 올리면 따라 올라감
        anchor[1] += 1.0;
        frames(g, 30);
        assertEquals(anchor[1], g.getLocalState().y(), 0.15, "망치를 들면 따라 올라감");
        // 놓으면 떨어진다
        g.setHangAnchor(null);
        assertFalse(g.isHanging());
        frames(g, 90);
        assertTrue(g.getLocalState().y() < anchor[1] - 1.5, "놓으면 떨어짐: " + g.getLocalState().y());
    }

    /** 매달려 끌려가도 지형(바닥)은 뚫지 못한다 */
    @Test
    void hangingCannotPassThroughTerrain() {
        PotClimbGame g = newGame(Role.MOM, TestTerrain.ledgeMap());
        double x0 = g.getLocalState().x(), y0 = g.getLocalState().y();
        g.setHangAnchor(() -> new double[]{x0, y0 - 3.0}); // 바닥 아래로 끌어 내리려 함
        frames(g, 45);
        assertTrue(g.getLocalState().y() > y0 - 0.2, "바닥을 뚫고 내려가지 않음: " + g.getLocalState().y());
    }

    /** 망치 내밀기 중에는 망치가 평소보다 길게 닿는다 */
    @Test
    void helpReachMakesHammerLonger() {
        PotClimbGame g = newGame(Role.MOM, TestTerrain.ledgeMap());
        g.setStageMouse(200, 170); // 멀리 오른쪽 위로 뻗기
        frames(g, 60);
        double normal = g.getLocalState().hammerLen();
        g.setHelpReach(GameConfig.HELP_REACH_SCALE, false);
        frames(g, 60);
        double longer = g.getLocalState().hammerLen();
        assertTrue(longer > normal * 1.2, "내밀면 길어짐: " + normal + " → " + longer);
        g.setHelpReach(1, false);
        frames(g, 60);
        assertEquals(normal, g.getLocalState().hammerLen(), 0.05, "거두면 원래 길이");
    }
}
