package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 12주차 규칙: 협동 장치(문·다리·승강판)의 충돌, 버튼(망치 머리)·발판(몸) 누름 알림, 어려운 구간에서 떨어져 게임오버,
 * 세이브 포인트로 되돌리기(respawnAt). PotClimbGame 을 루프 스레드 없이 stepOnce/stepFrames 로 돌려 결정적으로 본다.
 * 지형은 TestTerrain.deviceMap / fallMap / towerMap (좌표 px, 1 px = 1/40 m).
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 담당: 게임플레이팀(조작)
 */
class CoopDeviceTest {

    private static final double PX = GameConfig.SCRATCH_PX_PER_M;
    private static final double STAND = TestTerrain.standY(TestTerrain.FLOOR_TOP);

    private final List<Integer> reached = new CopyOnWriteArrayList<>();
    private final List<String> switches = new CopyOnWriteArrayList<>();
    private final List<Integer> fellOut = new CopyOnWriteArrayList<>();

    private PotClimbGame newGame(MapData map) {
        PotClimbGame g = new PotClimbGame(new Tuning(), () -> map);
        g.setListener(new ClimbListener() {
            @Override
            public void onCheckpointReached(int index) {
                reached.add(index);
            }

            @Override
            public void onSwitchChanged(String deviceId, boolean pressed) {
                switches.add(deviceId + (pressed ? "+" : "-"));
            }

            @Override
            public void onFellOut(int savePoint) {
                fellOut.add(savePoint);
            }
        });
        g.setViewportSize(960, 720);
        g.setup(Role.MOM);
        return g;
    }

    private static boolean bodyStuck(ScratchClimber c) {
        return c.collider().bodyTouches(Math.floor(c.playerX() + 0.5), Math.floor(c.playerY() + 0.5));
    }

    private static boolean hammerStuck(ScratchClimber c) {
        return c.collider().hammerTouches(Math.floor(c.hammerX() + 0.5), Math.floor(c.hammerY() + 0.5));
    }

    /** 몸 기준점을 (x, y) px 허공에 바로 옮긴다 (순간이동과 달리 떨어짐 기록은 그대로). 망치는 몸 오른쪽 옆 허공에 */
    private static void placeInAir(PotClimbGame g, double x, double y) {
        ScratchClimber c = g.climber();
        c.placePlayer(x, y);
        c.setSpeed(0, 0);
        c.placeHammer(x + 30, y + ScratchClimber.COY);
        g.setStageMouse(30, 0); // 망치를 그 자리(쥔 점 오른쪽 30)에 들고 있기
    }

    // ==================================================================
    // 장치 충돌
    // ==================================================================

    @Test
    void closedGateBlocksTheBodyAndOpenGateLetsItThrough() {
        for (boolean open : new boolean[] {false, true}) {
            PotClimbGame g = newGame(TestTerrain.deviceMap());
            assertFalse(g.isDeviceOn(TestTerrain.GATE), "처음엔 모든 장치가 꺼짐(문 닫힘)");
            if (open) g.setDeviceState(TestTerrain.GATE, true); // 멈춰 있으면 바로 반영
            assertEquals(open, g.isDeviceOn(TestTerrain.GATE));
            g.setStageMouse(-30, 20); // 망치는 몸 뒤(왼쪽 위)에
            g.teleport(640 / PX, 300 / PX);
            g.climber().setSpeed(6, 0); // 오른쪽으로 날아가며 떨어진다 (허공이라 마찰 없음)
            double maxRight = 0;
            for (int i = 0; i < 40; i++) {
                g.stepFrames(1);
                maxRight = Math.max(maxRight, g.climber().playerX() + TerrainCollider.BODY_R);
            }
            double x = g.climber().playerX();
            if (open) {
                assertTrue(x + TerrainCollider.BODY_L > TestTerrain.GATE_X1, "열린 문은 지나간다: " + x);
            } else {
                assertTrue(maxRight <= TestTerrain.GATE_X0 + 0.5, "닫힌 문을 뚫으면 안 된다: " + maxRight);
                assertTrue(maxRight > TestTerrain.GATE_X0 - 3, "문까지는 간다: " + maxRight);
            }
            assertEquals(STAND, g.climber().playerY(), 1.5, "바닥에 내려선다");
        }
    }

    @Test
    void bridgeAndLiftCanBeSteppedOnOnlyInTheirState() {
        // 다리: 꺼져 있으면 구덩이 바닥까지 떨어지고, 켜져 있으면 다리 위에 선다
        assertEquals(TestTerrain.standY(TestTerrain.PIT_TOP), dropOnto(TestTerrain.BRIDGE, false, 1100), 1.5);
        assertEquals(TestTerrain.standY(TestTerrain.BRIDGE_TOP), dropOnto(TestTerrain.BRIDGE, true, 1100), 1.5);
        // 승강판: 꺼지면 낮은 판, 켜지면 높은 판 (지금 상태 모양만 부딪힌다)
        assertEquals(TestTerrain.standY(TestTerrain.LIFT_LOW_TOP), dropOnto(TestTerrain.LIFT, false, 1450), 1.5);
        assertEquals(TestTerrain.standY(TestTerrain.LIFT_HIGH_TOP), dropOnto(TestTerrain.LIFT, true, 1450), 1.5);
    }

    /** 장치 id 를 on 상태로 두고 x px, 높이 450 px 에서 떨어뜨려 멈춘 높이 (px) */
    private double dropOnto(String id, boolean on, double x) {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setDeviceState(id, on);
        g.setStageMouse(30, 0);
        g.teleport(x / PX, 450 / PX);
        g.stepFrames(60);
        assertEquals(x, g.climber().playerX(), 1.0, id + " 곧게 떨어져 선다");
        return g.climber().playerY();
    }

    @Test
    void deviceStateAppliesOnlyToKnownDevicesAndCanTurnBackOff() {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setDeviceState("nope", true); // 맵에 없는 장치는 무시
        assertFalse(g.isDeviceOn("nope"));
        assertFalse(g.isDeviceOn(null));
        g.setDeviceState(TestTerrain.BRIDGE, true);
        g.setDeviceState(TestTerrain.LIFT, true);
        assertTrue(g.isDeviceOn(TestTerrain.BRIDGE) && g.isDeviceOn(TestTerrain.LIFT));
        g.setDeviceState(TestTerrain.BRIDGE, false);
        assertFalse(g.isDeviceOn(TestTerrain.BRIDGE));
        assertTrue(g.isDeviceOn(TestTerrain.LIFT));
        g.setup(Role.DAD); // 새 판: 모두 꺼짐
        assertFalse(g.isDeviceOn(TestTerrain.LIFT));
    }

    // ==================================================================
    // 상태가 바뀔 때 끼면 빠져나오기
    // ==================================================================

    @Test
    void gateClosingOnTheBodyPushesItOutSidewaysNotOverTheTop() {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setDeviceState(TestTerrain.GATE, true); // 열어 두고
        g.setStageMouse(-40, 10);
        g.teleport(706 / PX, STAND / PX); // 문 자리 한가운데에 선다
        g.stepFrames(10);
        ScratchClimber c = g.climber();
        double x0 = c.playerX(), y0 = c.playerY();
        assertEquals(706, x0, 1.0);

        g.setDeviceState(TestTerrain.GATE, false); // 문이 닫힘 (멈춰 있으니 바로 반영)
        assertFalse(bodyStuck(c), "닫힌 문에 끼어 있으면 안 된다");
        assertTrue(c.playerX() + TerrainCollider.BODY_R <= TestTerrain.GATE_X0 + 0.5, "가까운 왼쪽으로 빠진다: " + c.playerX());
        assertTrue(x0 - c.playerX() < 20, "조금만 밀린다: " + (x0 - c.playerX()));
        assertEquals(y0, c.playerY(), 2, "원본 fix 처럼 위로 들려 문을 넘어가지 않는다");
        assertEquals(c.playerX() / PX, g.getLocalState().x(), 1e-9, "그림용 상태도 빼낸 자리");
        g.stepFrames(20);
        assertFalse(bodyStuck(c));
        assertTrue(c.playerX() + TerrainCollider.BODY_R <= TestTerrain.GATE_X0 + 0.5, "문 왼쪽에 그대로 선다");
        assertEquals(STAND, c.playerY(), 1.5);
    }

    @Test
    void gateClosingOnTheHammerHeadPushesItOut() {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setDeviceState(TestTerrain.GATE, true);
        g.teleport(650 / PX, STAND / PX);
        g.setStageMouse(56, 12); // 망치 머리 목표 = 쥔 점 + (56, 12) = 문 자리 (706, 170)
        g.stepFrames(30);
        ScratchClimber c = g.climber();
        assertEquals(706, c.hammerX(), 1.5, "망치 머리가 열린 문 자리에 있다");

        g.setDeviceState(TestTerrain.GATE, false);
        assertFalse(hammerStuck(c), "닫힌 문에 망치가 끼어 있으면 안 된다");
        double half = TerrainCollider.HAMMER_HALF;
        assertTrue(c.hammerX() + half <= TestTerrain.GATE_X0 + 0.5 || c.hammerX() - half >= TestTerrain.GATE_X1 - 0.5,
                "망치가 문 옆으로 빠진다: " + c.hammerX());
        g.stepFrames(10);
        assertFalse(hammerStuck(c) || bodyStuck(c), "그 뒤에도 끼지 않는다");
    }

    @Test
    void liftPlankAppearingInsideTheBodyPutsItOnTop() {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setStageMouse(30, 0);
        g.teleport(1450 / PX, 320 / PX); // 높은 판 자리(y 300~308)가 몸 상자 안에 들어오는 허공
        ScratchClimber c = g.climber();
        assertFalse(bodyStuck(c), "승강판이 꺼져 있을 때는 허공");

        g.setDeviceState(TestTerrain.LIFT, true);
        assertFalse(bodyStuck(c), "켜진 판에 끼어 있으면 안 된다");
        assertTrue(c.playerY() - TestTerrain.BODY_DOWN >= TestTerrain.LIFT_HIGH_TOP - 0.5,
                "가장 가까운 빈자리 = 판 위: " + c.playerY());
        g.stepFrames(20);
        assertEquals(TestTerrain.standY(TestTerrain.LIFT_HIGH_TOP), c.playerY(), 1.5, "판 위에 선다");
    }

    // ==================================================================
    // 버튼(망치 머리) · 발판(몸)
    // ==================================================================

    @Test
    void buttonUnderTheHammerHeadReportsPressAndReleaseOnceEach() {
        PotClimbGame g = newGame(TestTerrain.deviceMap()); // 몸 x 300 에 서 있다
        g.setStageMouse(-50, 0);
        g.stepFrames(20);
        assertTrue(switches.isEmpty(), "버튼에서 먼 곳: " + switches);
        assertEquals(Set.of(), g.pressedDevices());

        g.setStageMouse(50, 0); // 망치 머리가 (350, 158) → 버튼 (335~365, 140~175)
        g.stepFrames(20);
        assertEquals(List.of("gate+"), switches, "누르기 시작할 때 한 번");
        assertEquals(Set.of(TestTerrain.GATE), g.pressedDevices());
        g.stepFrames(30);
        assertEquals(List.of("gate+"), switches, "누르고 있는 동안은 다시 알리지 않는다");
        assertFalse(g.isDeviceOn(TestTerrain.GATE), "장치를 켜는 건 서버(DEVICE)가 한다");

        g.setStageMouse(-50, 0);
        g.stepFrames(20);
        assertEquals(List.of("gate+", "gate-"), switches, "뗄 때 한 번");
        assertEquals(Set.of(), g.pressedDevices());
    }

    @Test
    void plateUnderTheBodyReportsWhileStandingOnIt() {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setStageMouse(-50, 0);
        g.teleport(510 / PX, STAND / PX); // 발판 "lift" (480~540) 위
        g.stepFrames(10);
        assertEquals(List.of("lift+"), switches);
        assertEquals(Set.of(TestTerrain.LIFT), g.pressedDevices());
        g.stepFrames(20);
        assertEquals(List.of("lift+"), switches);
        g.teleport(430 / PX, STAND / PX); // 발판 밖 (망치 머리는 버튼 ① 왼쪽)
        g.stepFrames(5);
        assertEquals(List.of("lift+", "lift-"), switches);
    }

    @Test
    void twoTriggersOfOneDeviceCountAsOnePress() {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setStageMouse(-50, 0);
        g.teleport(590 / PX, STAND / PX); // 발판 "gate" 위
        g.stepFrames(10);
        assertEquals(List.of("gate+"), switches);
        g.setStageMouse(50, 0); // 망치로 버튼 "gate" ② 도 누른다
        g.stepFrames(20);
        assertTrue(g.climber().hammerX() > 625, "망치 머리가 버튼 ② 위: " + g.climber().hammerX());
        g.setStageMouse(-50, 0); // 버튼에서 망치를 떼도 발판은 그대로
        g.stepFrames(20);
        assertEquals(List.of("gate+"), switches, "하나라도 누르고 있으면 그대로 (한 번만 알림)");
        g.teleport(450 / PX, STAND / PX); // 발판에서도 내려옴
        g.stepFrames(5);
        assertEquals(List.of("gate+", "gate-"), switches);
    }

    @Test
    void pauseRespawnAndShutdownReleaseWhatWasPressed() {
        PotClimbGame g = newGame(TestTerrain.deviceMap());
        g.setStageMouse(50, 0);
        g.stepFrames(20);
        assertEquals(List.of("gate+"), switches);

        g.pause(); // 루프 스레드가 없으면 부른 스레드에서 바로 알린다
        assertEquals(List.of("gate+", "gate-"), switches, "멈추면 뗀 것으로");
        assertEquals(Set.of(), g.pressedDevices());
        g.stepFrames(1); // 다시 돌면 다시 누른다
        assertEquals(List.of("gate+", "gate-", "gate+"), switches);

        g.respawnAt(0);
        assertEquals(List.of("gate+", "gate-", "gate+", "gate-"), switches, "되돌리면 뗀 것으로");
        g.stepFrames(20); // 마우스가 그대로라 망치가 다시 버튼으로
        assertEquals("gate+", switches.get(switches.size() - 1));

        g.shutdown();
        assertEquals("gate-", switches.get(switches.size() - 1), "끝낼 때도 뗀 것으로");
        g.shutdown(); // 두 번 불러도 더 알리지 않는다
        assertEquals(6, switches.size());
    }

    // ==================================================================
    // 어려운 구간에서 떨어져 게임오버
    // ==================================================================

    @Test
    void fallingFromAHardZoneBelowTheSavePointReportsOnce() {
        PotClimbGame g = newGame(TestTerrain.fallMap());
        double line = TestTerrain.standY(TestTerrain.SAVE_TOP) - GameConfig.FALL_OUT_MARGIN_M * PX; // 240 px
        assertEquals(240, line, 0.1);
        // 구간 안 높은 판 위에 서서 (마지막으로 디딘 곳 = 구간 안)
        g.setStageMouse(30, 0);
        g.teleport(500 / PX, (TestTerrain.standY(TestTerrain.HIGH_TOP) + 5) / PX);
        g.stepFrames(15);
        assertTrue(fellOut.isEmpty());
        // 판 오른쪽 허공으로 밀려나 바닥까지 떨어진다
        placeInAir(g, 650, g.climber().playerY());
        int crossedAt = -1, reportedAt = -1;
        for (int i = 0; i < 60; i++) {
            g.stepFrames(1);
            if (crossedAt < 0 && g.climber().playerY() < line) crossedAt = i;
            if (reportedAt < 0 && !fellOut.isEmpty()) reportedAt = i;
        }
        assertEquals(STAND, g.climber().playerY(), 1.5, "바닥까지 떨어졌다");
        assertEquals(List.of(1), fellOut, "세이브 포인트 1 − 1.5 m 아래로 가면 한 번 알린다");
        assertTrue(crossedAt > 0, "떨어짐 선은 몇 프레임 떨어진 뒤에 넘는다");
        assertEquals(crossedAt, reportedAt, "떨어짐 선을 넘은 그 프레임에 알린다 (먼저 알리면 안 됨)");
        g.stepFrames(60);
        assertEquals(List.of(1), fellOut, "바닥에 서 있는 동안 다시 알리지 않는다");

        // 다시 올라가서 또 떨어지면 또 한 번
        g.teleport(500 / PX, (TestTerrain.standY(TestTerrain.HIGH_TOP) + 5) / PX);
        g.stepFrames(15);
        placeInAir(g, 650, g.climber().playerY());
        g.stepFrames(60);
        assertEquals(List.of(1, 1), fellOut, "다시 디딘 뒤 또 떨어지면 다시 알린다");
    }

    @Test
    void fallsThatAreCaughtAboveTheLineOrStartOutsideTheZoneAreNotReported() {
        PotClimbGame g = newGame(TestTerrain.fallMap());
        g.setStageMouse(30, 0);
        // ① 구간 안에서 떨어졌지만 떨어짐 선 위의 턱(서는 y 318 > 240)에 걸림 → 알리지 않음
        g.teleport(500 / PX, (TestTerrain.standY(TestTerrain.HIGH_TOP) + 5) / PX);
        g.stepFrames(15);
        placeInAir(g, 770, g.climber().playerY());
        g.stepFrames(60);
        assertEquals(TestTerrain.standY(TestTerrain.CATCH_TOP), g.climber().playerY(), 1.5, "턱에 걸렸다");
        assertTrue(fellOut.isEmpty(), "떨어짐 선 위에서 걸리면 게임오버 아님");
        // ② 그 턱(구간 밖, 세이브 포인트 근처)에서 다시 바닥으로 떨어져도 알리지 않음
        placeInAir(g, 860, g.climber().playerY());
        g.stepFrames(60);
        assertEquals(STAND, g.climber().playerY(), 1.5);
        assertTrue(fellOut.isEmpty(), "마지막으로 디딘 곳이 구간 밖이면 알리지 않는다");
        // ③ 구간 밖 높은 판에서 바닥으로
        g.teleport(1050 / PX, (TestTerrain.standY(TestTerrain.HIGH_TOP) + 5) / PX);
        g.stepFrames(15);
        placeInAir(g, 1150, g.climber().playerY());
        g.stepFrames(60);
        assertEquals(STAND, g.climber().playerY(), 1.5);
        assertTrue(fellOut.isEmpty(), "구간 밖에서 떨어진 것: " + fellOut);
    }

    @Test
    void onlyTheBodyOnTheGroundCountsAsStanding() {
        PotClimbGame g = newGame(TestTerrain.fallMap());
        g.setStageMouse(30, 0);
        g.teleport(500 / PX, (TestTerrain.standY(TestTerrain.HIGH_TOP) + 5) / PX);
        g.stepFrames(15);
        ScratchClimber c = g.climber();
        assertTrue(c.bodyOnGround(), "판 위에 서 있다");
        // 판 옆 허공, 망치 머리는 판 윗면에 닿아 있다 → 몸은 디딘 것이 아님
        placeInAir(g, 650, c.playerY() - 60);
        c.placeHammer(590, TestTerrain.HIGH_TOP + 4);
        assertTrue(c.collider().hammerTouches(590, TestTerrain.HIGH_TOP + 3.5), "망치는 판에 닿아 있다");
        assertFalse(c.bodyOnGround(), "몸이 허공이면 디딘 것이 아님 (망치가 닿아 있어도)");
        placeInAir(g, 200, STAND);
        assertTrue(c.bodyOnGround(), "바닥 위");
    }

    @Test
    void respawnAndTeleportForgetWhereTheBodyLastStood() {
        PotClimbGame g = newGame(TestTerrain.fallMap());
        g.setStageMouse(30, 0);
        g.teleport(500 / PX, (TestTerrain.standY(TestTerrain.HIGH_TOP) + 5) / PX);
        g.stepFrames(15);
        placeInAir(g, 650, g.climber().playerY());
        g.respawnAt(0); // 떨어지기 전에 시작 자리로 (게임오버 뒤 RESPAWN 과 같은 길)
        g.stepFrames(60);
        assertTrue(fellOut.isEmpty(), "되돌린 뒤에는 떨어짐 기록이 없다");
        assertEquals(STAND, g.climber().playerY(), 1.5);
    }

    // ==================================================================
    // 세이브 포인트로 되돌리기
    // ==================================================================

    @Test
    void respawnPutsTheBodyOnTheSavePointAndRearmsHigherCheckpoints() {
        PotClimbGame g = newGame(TestTerrain.towerMap());
        MapData map = g.getMap();
        MapData.Checkpoint cp1 = map.checkpoint(1), cp3 = map.checkpoint(3);
        g.teleport(cp3.x(), cp3.y() + 0.5);
        g.stepOnce();
        assertEquals(List.of(1, 2, 3), reached);
        g.climber().setSpeed(5, 7);

        g.respawnAt(1); // 멈춰 있을 때는 바로
        PlayerState s = g.getLocalState();
        assertEquals(1, g.getReachedCheckpoint(), "도착 기록 = 세이브 포인트");
        assertEquals(cp1.x(), s.x(), 1e-9, "세이브 포인트 단 위");
        assertEquals(cp1.y() + 3 / PX, s.y(), 1.5 / PX, "단 바로 위에 선다");
        assertEquals(0, s.vx(), 0, "속도 0");
        assertEquals(0, s.vy(), 0);
        assertEquals(s.y(), g.getCamera().centerY(), 0.05, "카메라도 바로 그곳 (미끄러지듯 따라가지 않음)");
        g.stepFrames(30);
        assertEquals(cp1.y() + 3 / PX, g.getLocalState().y(), 1.5 / PX, "그대로 서 있다");
        assertEquals(List.of(1, 2, 3), reached, "되돌린다고 콜백이 오지는 않는다");

        g.teleport(cp3.x(), cp3.y() + 0.5);
        g.stepFrames(1); // 판정은 원본 프레임에서
        assertEquals(List.of(1, 2, 3, 2, 3), reached, "더 높은 체크포인트는 다시 도착하면 다시 알린다");

        g.respawnAt(0); // 맨 처음 시작 자리
        assertEquals(0, g.getReachedCheckpoint());
        assertEquals(map.spawnX(Role.MOM), g.getLocalState().x(), 1e-9);
        assertEquals(map.spawnY(), g.getLocalState().y(), 1.5 / PX);
        g.stepFrames(10);
        assertEquals(map.spawnY(), g.getLocalState().y(), 1.5 / PX);
    }

    @Test
    void respawnReleasesTheSummitFreeze() {
        PotClimbGame g = newGame(TestTerrain.towerMap());
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        g.teleport(top.x(), top.y() + 0.5);
        g.stepOnce();
        assertTrue(g.isAtSummit());
        g.respawnAt(2);
        assertFalse(g.isAtSummit(), "정상 고정이 풀린다");
        assertEquals(2, g.getReachedCheckpoint());
        int f0 = g.climber().frameNo();
        g.stepFrames(5);
        assertEquals(f0 + 5, g.climber().frameNo(), "다시 계산한다");
        g.teleport(top.x(), top.y() + 0.5);
        g.stepFrames(1);
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX, 3, GameConfig.SUMMIT_INDEX), reached);
        assertTrue(g.isAtSummit());
        g.respawnAt(99); // 없는 번호는 범위 안으로
        assertEquals(GameConfig.SUMMIT_INDEX - 1, g.getReachedCheckpoint());
        g.respawnAt(-1);
        assertEquals(0, g.getReachedCheckpoint());
    }

    @Test
    void beforeSetupNewCallsAreSafe() {
        PotClimbGame g = new PotClimbGame(new Tuning(), TestTerrain::deviceMap);
        g.setDeviceState(TestTerrain.GATE, true);
        g.respawnAt(1);
        assertFalse(g.isDeviceOn(TestTerrain.GATE));
        assertEquals(Set.of(), g.pressedDevices());
        g.pause();
        g.shutdown();
    }

    // ==================================================================
    // 그림 (샌드박스 디버그 그림: 장치·버튼·발판·어려운 구간)
    // ==================================================================

    @Test
    void sandboxPictureShowsDevicesSwitchesAndZones() throws IOException {
        PotClimbGame g = new PotClimbGame(new Tuning(), DevicePracticeMap::create);
        g.setViewportSize(1400, 700);
        g.setup(Role.MOM);
        g.setDeviceState(DevicePracticeMap.BRIDGE, true);
        g.setStageMouse(60, -60);
        g.teleport(11.1, DevicePracticeMap.FLOOR_TOP + DevicePracticeMap.STAND); // 다리 발판 위
        g.stepFrames(20);
        assertEquals(Set.of(DevicePracticeMap.BRIDGE), g.pressedDevices());
        BufferedImage img = new BufferedImage(1400, 700, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = img.createGraphics();
        DebugRenderer.drawScene(gr, g, 1400, 700, null, true);
        DebugRenderer.drawHud(gr, g, 12);
        gr.dispose();
        File dir = new File("build/gameplay");
        dir.mkdirs();
        ImageIO.write(img, "png", new File(dir, "sandbox_devices.png"));
        // 맵 전체 (장치는 꺼진 모양 + 켜진 모양 점선)
        ImageIO.write(DebugRenderer.overview(g.getMap(), List.of(g.getLocalState()), 40), "png",
                new File(dir, "device_practice_map.png"));
    }
}
