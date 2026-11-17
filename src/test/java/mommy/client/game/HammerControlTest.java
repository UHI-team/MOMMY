package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.geom.Point2D;
import java.io.File;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 망치 조작이 실제로 몸을 움직이는지 확인한다.
 * (마우스 목표 → 망치 머리 → 지형에 막힘 → 반작용으로 몸통이 밀리거나 끌려 올라감)
 *
 * 담당: 게임플레이팀
 */
class HammerControlTest {

    /** 평지(윗면 y=0) 위 x=10 부터 높이 rise 인 턱, 왼쪽 끝은 벽 */
    private static List<Shape> ledgeTerrain(double rise) {
        return List.of(PizzeriaMap.box(-2, -1, 20, 0), PizzeriaMap.box(10, -1, 20, rise),
                PizzeriaMap.box(-2, -1, -1, 10));
    }

    @ParameterizedTest(name = "높이 {0} m 턱")
    @ValueSource(doubles = {1.0, 1.2, 1.5})
    void scriptedMouseClimbsOntoLedge(double rise) throws IOException {
        double gap = 1.4;
        ClimbWorld w = new ClimbWorld(ledgeTerrain(rise), 10 - gap, GameConfig.POT_RADIUS);
        ClimbBot.play(w, new double[][] {{0, ClimbBot.READY_X, ClimbBot.READY_Y}}, 0.5);
        List<PlayerState> trail = ClimbBot.play(w, ClimbBot.ledgeClimb(1, rise, gap), ClimbBot.LEDGE_CLIMB_SECONDS);
        PlayerState end = trail.get(trail.size() - 1);

        assertEquals(rise + GameConfig.POT_RADIUS, end.y(), 0.1, "턱 위에 서 있어야 한다");
        assertTrue(end.x() > 10.2, "턱 안쪽으로 넘어가야 한다: x=" + end.x());
        assertTrue(Math.hypot(end.vx(), end.vy()) < 0.2, "멈춰 있어야 한다");

        // 동작 그림 저장 (build/gameplay/ledge_1.2.png 등)
        MapData m = new MapData(14, 6, ledgeTerrain(rise), List.of(), 1, 2, GameConfig.POT_RADIUS);
        File dir = new File("build/gameplay");
        dir.mkdirs();
        ImageIO.write(DebugRenderer.overview(m, trail, 50), "png", new File(dir, "ledge_" + rise + ".png"));
    }

    @Test
    void pressingHammerIntoGroundLiftsTheBody() {
        // 망치를 몸 바로 아래 땅에 대고 더 아래를 가리키면, 땅이 망치를 막으니 몸이 위로 밀려 올라간다
        ClimbWorld w = new ClimbWorld(ledgeTerrain(1), 3, GameConfig.POT_RADIUS);
        List<PlayerState> trail = ClimbBot.play(w,
                new double[][] {{0, 0.3, 0.9}, {0.4, 0.15, -0.4}, {1.0, 0.15, -2.2}}, 2.5);
        double avgY = trail.subList(trail.size() - 30, trail.size()).stream()
                .mapToDouble(PlayerState::y).average().orElse(0);
        assertTrue(avgY > 1.8, "장대처럼 몸이 들려야 한다 (바닥에 서면 0.5): y=" + avgY);
        assertTrue(w.snapshot().hammerLen() > 1.6, "망치가 길게 뻗어 땅을 짚고 있어야 한다");
    }

    @Test
    void hammerInTheAirBarelyMovesTheBody() {
        // 허공에서 망치를 크게 휘둘러도 가벼운 머리만 움직이고 몸통은 거의 그대로 (땅을 짚어야 움직인다)
        ClimbWorld w = new ClimbWorld(ledgeTerrain(1), 3, GameConfig.POT_RADIUS);
        double x0 = w.potCenter().x;
        ClimbBot.play(w, new double[][] {{0, 1.0, 0.5}, {0.5, -1.0, 1.5}, {1.0, 1.5, 1.0}, {1.5, -0.8, 0.6}}, 2.5);
        assertEquals(x0, w.potCenter().x, 0.25);
        assertEquals(GameConfig.POT_RADIUS, w.potCenter().y, 0.05);
    }

    @Test
    void hammerLengthStaysWithinLimits() {
        ClimbWorld w = new ClimbWorld(ledgeTerrain(1), 3, GameConfig.POT_RADIUS);
        // 아주 멀리 위를 가리키면 최대 길이, 몸 중심 바로 옆을 가리키면 최소 길이
        ClimbBot.play(w, new double[][] {{0, 0, 30}}, 1.0);
        PlayerState far = w.snapshot();
        assertEquals(GameConfig.HAMMER_MAX_LEN, far.hammerLen(), 0.08);
        assertEquals(Math.PI / 2, far.hammerAngle(), 0.08);
        ClimbBot.play(w, new double[][] {{0, 0.05, 0.1}}, 1.0);
        PlayerState near = w.snapshot();
        assertEquals(GameConfig.HAMMER_MIN_LEN, near.hammerLen(), 0.08);
    }

    @Test
    void mouseScreenPositionIsConvertedThroughTheCamera() {
        // UI 가 주는 화면 좌표(px) → 카메라 → 월드 좌표 → 망치 목표 경로 전체 확인
        PotClimbGame game = new PotClimbGame();
        game.setViewportSize(1000, 750);
        game.setup(Role.MOM);
        for (int i = 0; i < 30; i++) game.stepOnce();
        PlayerState s = game.getLocalState();
        CameraView cam = game.getCamera();
        assertEquals(750 / CameraFollower.VIEW_HEIGHT_M, cam.pixelsPerMeter(), 1e-9);
        // 항아리 바로 위 2 m 지점의 화면 좌표에 마우스를 둔다
        Point2D.Double screen = cam.toScreen(s.x(), s.y() + 2.0, 1000, 750);
        game.setMouseScreenPosition(screen.x, screen.y);
        for (int i = 0; i < 45; i++) game.stepOnce();
        PlayerState after = game.getLocalState();
        assertEquals(Math.PI / 2, after.hammerAngle(), 0.15, "망치가 위를 향해야 한다");
        assertEquals(2.0, after.hammerLen(), 0.25);
    }

    @Test
    void bodyStaysUprightWhileWalking() {
        ClimbWorld w = new ClimbWorld(ledgeTerrain(1), 2, GameConfig.POT_RADIUS);
        double maxTilt = 0;
        for (int k = 0; k < 3; k++) {
            for (PlayerState s : ClimbBot.play(w, ClimbBot.pullStride(1, 1.6, 0.9), ClimbBot.WALK_STRIDE_SECONDS)) {
                maxTilt = Math.max(maxTilt, Math.abs(s.bodyAngle()));
            }
        }
        assertTrue(w.potCenter().x > 4.5, "앞으로 걸어가야 한다: x=" + w.potCenter().x);
        assertTrue(maxTilt < 0.6, "걷는 동안 크게 넘어지지 않아야 한다: " + maxTilt);
    }
}
