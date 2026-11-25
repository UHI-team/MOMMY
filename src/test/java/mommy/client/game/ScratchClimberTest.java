package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 원본 블록을 옮긴 ScratchClimber 를 원본 프레임 단위(frame())로 직접 돌려 결정적으로 확인한다.
 * 좌표·속도는 모두 원본 px, px/프레임. 마우스는 원본 무대 좌표(망치 쥔 점 기준 망치 목표).
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 담당: 게임플레이팀(조작)
 */
class ScratchClimberTest {

    private static final double STAND = TestTerrain.standY(TestTerrain.FLOOR_TOP); // 바닥 위 기준점 y

    /** 지형 없는 허공 (중력만) */
    private static ScratchClimber air(double x, double y) {
        return TestTerrain.climber(List.of(), x, y, 5000);
    }

    /** 바닥 위에 세우고 망치를 몸 옆에 늘어뜨려 안정될 때까지 */
    private static ScratchClimber standing(List<Shape> terrain, double x) {
        ScratchClimber c = TestTerrain.climber(terrain, x, STAND, 2000);
        for (int i = 0; i < 20; i++) c.frame(60, -40);
        return c;
    }

    /** 망치 머리 가운데 - 망치 쥔 점 (px) */
    private static double offX(ScratchClimber c) {
        return c.hammerX() - (c.playerX() + ScratchClimber.COX);
    }

    private static double offY(ScratchClimber c) {
        return c.hammerY() - (c.playerY() + ScratchClimber.COY);
    }

    private static boolean bodyStuck(ScratchClimber c) {
        return c.collider().bodyTouches(Math.floor(c.playerX() + 0.5), Math.floor(c.playerY() + 0.5));
    }

    private static boolean hammerStuck(ScratchClimber c) {
        return c.collider().hammerTouches(Math.floor(c.hammerX() + 0.5), Math.floor(c.hammerY() + 0.5));
    }

    // ------------------------------------------------------------------
    // 망치: 따라가기 40%, 변화량 40, 속도 50, 길이 26~77 (원본 102, 12주차에 줄임)
    // ------------------------------------------------------------------

    @Test
    void hammerInAirMovesFortyPercentOfTheWayEachFrame() {
        ScratchClimber c = air(1000, 3000);
        c.placeHammer(c.playerX() + 30, c.playerY() + 20); // 쥔 점에서 오른쪽 30
        double remaining = 60 - offX(c);                    // 마우스 (60, 0) 까지 30 남음
        for (int i = 0; i < 6; i++) {
            c.frame(60, 0);
            double now = 60 - offX(c);
            assertEquals(remaining * 0.6, now, 1e-6, "프레임 " + i + ": 남은 거리의 40% 만큼 간다");
            assertEquals(0, offY(c), 1e-6, "몸이 떨어져도 망치는 같이 움직인다(상대 위치 그대로)");
            remaining = now;
        }
    }

    @Test
    void swingChangeIsLimitedToFortyAndSpeedToFifty() {
        // 변화량 제한: 멈춰 있다가 마우스를 멀리 → 0.4 x 210 = 84 이지만 지난 프레임(0)보다 40 까지만
        ScratchClimber c = air(1000, 3000);
        c.placeHammer(c.playerX() + 30, c.playerY() + 20);
        double before = c.hammerX() - c.playerX();
        c.frame(240, 0);
        assertEquals(40, (c.hammerX() - c.playerX()) - before, 1e-6, "한 프레임 변화는 40 까지");

        // 속도 제한: 30 → 68 (변화 38 ≤ 40) 이지만 한 프레임 이동은 50 까지
        ScratchClimber d = air(1000, 3000);
        d.placeHammer(d.playerX() - 50, d.playerY() + 20);
        d.frame(25, 0); // 0.4 x 75 = 30
        assertEquals(-20, offX(d), 1e-6);
        double x0 = d.hammerX() - d.playerX();
        d.frame(150, 0); // 0.4 x 170 = 68 → 50
        assertEquals(50, (d.hammerX() - d.playerX()) - x0, 1e-6, "한 프레임 이동은 50 까지");
    }

    @Test
    void extentKeepsHammerBetweenMinAndMaxLength() {
        ScratchClimber c = air(1000, 3000);
        double maxSeen = 0;
        for (int i = 0; i < 40; i++) {
            c.frame(240, 180); // 멀리
            double len = Math.hypot(c.hammerX() - c.playerX(), c.hammerY() - c.playerY());
            maxSeen = Math.max(maxSeen, len);
        }
        assertEquals(77, ScratchClimber.MAX_LEN, 0, "12주차: 최대 길이 원본 102 → 77 px (1.93 m)");
        assertTrue(maxSeen <= ScratchClimber.MAX_LEN + 1e-6, "최대 길이 77 을 넘으면 안 됨: " + maxSeen);
        assertEquals(ScratchClimber.MAX_LEN, maxSeen, 0.5, "멀리 가리키면 77 까지 뻗는다");

        for (int i = 0; i < 40; i++) c.frame(0, -20); // 목표 = 기준점 바로 위 → 너무 가까움
        double len = Math.hypot(c.hammerX() - c.playerX(), c.hammerY() - c.playerY());
        assertEquals(ScratchClimber.MIN_LEN, len, 0.5, "최소 길이 26 아래로 줄지 않는다");
    }

    // ------------------------------------------------------------------
    // 망치가 박혀 있으면 몸이 움직인다, 빨리 밀면 튕긴다
    // ------------------------------------------------------------------

    @Test
    void sliderMaxLengthChangesTheReach() {
        // 손맛 창의 "망치 최대 길이"(기본 77)를 바꾸면 다음 프레임부터 그 길이까지 뻗는다
        for (double len : new double[] {40, 77, 102, 110}) {
            Tuning t = new Tuning();
            t.set(Tuning.Param.MAX_LEN, len);
            ScratchClimber c = new ScratchClimber(new TerrainCollider(List.of()), t, 1000, 3000, 5000);
            double maxSeen = 0;
            for (int i = 0; i < 40; i++) {
                c.frame(240, 180);
                maxSeen = Math.max(maxSeen, Math.hypot(c.hammerX() - c.playerX(), c.hammerY() - c.playerY()));
            }
            assertEquals(len, maxSeen, 0.5, "최대 길이 슬라이더 " + len);
        }
        assertEquals(40, Tuning.Param.MAX_LEN.min, 0);
        assertEquals(110, Tuning.Param.MAX_LEN.max, 0);
    }

    @Test
    void plantedHammerMovesTheBodyOppositeToTheMouse() {
        // ── 아래로: 망치를 바닥에 짚고 마우스를 30 내리면 몸이 거의 30 올라간다
        ScratchClimber c = standing(TestTerrain.floor(), 500);
        double hx = c.playerX() + 40, hy = TestTerrain.FLOOR_TOP + 4; // 머리 바닥이 바닥 윗면에 딱 닿게
        c.placeHammer(hx, hy);
        double y0 = c.playerY(), my0 = offY(c);
        for (int i = 1; i <= 40; i++) c.frame(40, my0 - Math.min(i, 10) * 3);
        double rise = c.playerY() - y0;
        System.out.printf("[망치 짚고 마우스 30 아래로] 몸이 %.1f px 올라감%n", rise);
        assertEquals(30, rise, 8, "마우스를 내린 만큼(중력에 버티느라 6~7 px 덜) 몸이 올라간다");
        assertEquals(hx, c.hammerX(), 1e-9, "망치는 박힌 자리 그대로");
        assertEquals(hy, c.hammerY(), 1e-9);

        // ── 옆으로: 망치를 벽에 대고 마우스를 오른쪽으로 20 → 몸이 왼쪽으로 거의 20
        //    (12주차 전에는 40 밀었지만 망치가 77 px 로 짧아져 46 + 40 = 86 px 은 못 편다)
        List<Shape> t = TestTerrain.floor();
        t.add(TestTerrain.box(700, 0, 760, 600));
        ScratchClimber w = standing(t, 650);
        w.placeHammer(696, w.playerY() + 20); // 머리 오른쪽이 벽(x 700)에 딱 닿음, 쥔 점에서 46 px
        double x0 = w.playerX(), mx0 = offX(w);
        for (int i = 1; i <= 40; i++) w.frame(mx0 + Math.min(i, 10) * 2, 0);
        double moved = w.playerX() - x0;
        System.out.printf("[망치 벽에 대고 마우스 20 오른쪽] 몸이 %.1f px 움직임%n", moved);
        assertEquals(-20, moved, 5, "몸이 반대(왼쪽)로 거의 그만큼");
        assertEquals(696, w.hammerX(), 1.5, "망치는 벽에 박힌 채 (끝에 왼쪽으로 가는 몸 속도 때문에 1 px 쯤 떨어질 수 있음)");
    }

    @Test
    void plantedHammerLiftsTheBodyOnlyUpToTheMaxLength() {
        // 12주차에 망치를 줄인 효과: 옆 40 px 바닥에 짚고 마우스를 60 내려도 망치 길이 77 에서 멈춘다.
        // (원본 102 로 돌리면 60 거의 다 올라간다)
        double shortRise = pushUp(new Tuning());
        Tuning original = new Tuning();
        original.applyPreset(Tuning.Preset.ORIGINAL);
        double longRise = pushUp(original);
        double limit = Math.sqrt(77 * 77 - 40 * 40) - (STAND - (TestTerrain.FLOOR_TOP + 4)); // 길이 77 일 때 오를 수 있는 높이
        System.out.printf("[망치 짚고 마우스 60 아래로] 77 px: %.1f px, 원본 102 px: %.1f px 올라감 (77 이면 계산상 %.1f)%n",
                shortRise, longRise, limit);
        assertEquals(limit, shortRise, 4, "망치 길이 77 이 다 펴지면 더 못 올라간다");
        assertEquals(60, longRise, 10, "원본 길이 102 면 마우스를 내린 만큼 올라간다");
    }

    /** 몸 오른쪽 40 px 바닥에 망치를 짚고 마우스를 60 내렸을 때 몸이 올라간 높이 */
    private static double pushUp(Tuning tuning) {
        ScratchClimber c = new ScratchClimber(new TerrainCollider(TestTerrain.floor()), tuning, 500, STAND, 2000);
        for (int i = 0; i < 20; i++) c.frame(60, -40);
        c.placeHammer(c.playerX() + 40, TestTerrain.FLOOR_TOP + 4);
        double y0 = c.playerY(), my0 = offY(c);
        for (int i = 1; i <= 40; i++) {
            c.frame(40, my0 - Math.min(i, 20) * 3);
            double len = Math.hypot(c.hammerX() - c.playerX(), c.hammerY() - c.playerY());
            assertTrue(len <= tuning.get(Tuning.Param.MAX_LEN) + 1.5, "망치 길이 " + len);
        }
        return c.playerY() - y0;
    }

    @Test
    void fastPushLaunchesTheBodyWithMomentum() {
        double slowPeak = pushPeak(60);  // 60 프레임에 걸쳐 천천히
        double fastPeak = pushPeak(2);   // 2 프레임 만에 홱
        System.out.printf("[같은 거리 밀기] 천천히 최고 %.1f px, 홱 최고 %.1f px%n", slowPeak, fastPeak);
        assertTrue(fastPeak > slowPeak + 30, "빨리 밀면 momentum 으로 더 높이 튕겨 올라간다");
    }

    /** 망치를 바닥에 짚고 마우스를 frames 동안 100 내린 뒤, 망치를 들어 올리며 몸이 가장 높이 간 높이(시작 기준) */
    private static double pushPeak(int frames) {
        ScratchClimber c = standing(TestTerrain.floor(), 500);
        c.placeHammer(c.playerX(), TestTerrain.FLOOR_TOP + 4); // 몸 바로 아래 → 장대 짚기(momentum 1.0)
        double y0 = c.playerY(), my0 = offY(c);
        double peak = 0;
        for (int i = 1; i <= frames + 40; i++) {
            double my = (i <= frames) ? my0 - 100.0 * i / frames : my0 - 100;
            c.frame(0, my);
            peak = Math.max(peak, c.playerY() - y0);
        }
        return peak;
    }

    // ------------------------------------------------------------------
    // 중력, 착지
    // ------------------------------------------------------------------

    @Test
    void gravityAddsOnePointThreeEachFrameUpToSixtyFour() {
        ScratchClimber c = air(1000, 5000);
        double y = c.playerY();
        for (int n = 1; n <= 70; n++) {
            c.frame(60, -40);
            double expect = Math.max(-64, -1.3 * n);
            assertEquals(expect, c.speedY(), 1e-9, "프레임 " + n + " 낙하 속도");
            assertEquals(y + expect, c.playerY(), 1e-6, "프레임마다 속도만큼 내려간다");
            y = c.playerY();
        }
        PlayerState s = c.snapshot().toPlayerState();
        assertEquals(-64 * 30 / 40.0, s.vy(), 1e-9, "최대 낙하 64 px/프레임 = 48 m/s");
    }

    @Test
    void landsOnTheFloorAndStaysStill() {
        ScratchClimber c = TestTerrain.climber(TestTerrain.floor(), 500, 400, 2000);
        List<Double> ys = new ArrayList<>();
        for (int i = 0; i < 80; i++) {
            c.frame(60, -40);
            ys.add(c.playerY());
            assertTrue(c.playerY() - TestTerrain.BODY_DOWN >= TestTerrain.FLOOR_TOP - 0.5, "바닥을 뚫으면 안 됨");
        }
        double gap = c.playerY() - TestTerrain.BODY_DOWN - TestTerrain.FLOOR_TOP;
        assertTrue(gap >= 0 && gap <= 1.5, "몸 상자 바닥이 바닥 위 1 px 안쪽에 선다: " + gap);
        for (int i = 50; i < 80; i++) assertEquals(ys.get(49), ys.get(i), 1e-9, "선 뒤에는 떨리지 않는다");
        assertEquals(500, c.playerX(), 1e-9, "평지에서는 옆으로 미끄러지지 않는다");
    }

    // ------------------------------------------------------------------
    // 뚫지 않기, 끼었을 때 빼내기, 비탈 미끄럼
    // ------------------------------------------------------------------

    @Test
    void bodyDoesNotPassThroughWallsOrThinPlatforms() {
        // 벽으로 빠르게 (30 px/프레임)
        List<Shape> t = TestTerrain.floor();
        t.add(TestTerrain.box(700, 0, 704, 800)); // 4 px 얇은 벽
        ScratchClimber c = standing(t, 600);
        c.setSpeed(30, 0);
        for (int i = 0; i < 30; i++) {
            c.frame(-60, -40);
            assertTrue(c.playerX() + TerrainCollider.BODY_R <= 700 + 0.5, "벽을 뚫음: x=" + c.playerX());
        }
        assertTrue(c.playerX() + TerrainCollider.BODY_R > 690, "벽까지는 간다");

        // 최대 속도로 떨어져도 4 px 얇은 판을 뚫지 않는다
        List<Shape> p = new ArrayList<>();
        p.add(TestTerrain.box(0, 300, 2000, 304));
        ScratchClimber d = TestTerrain.climber(p, 500, 3000, 2000);
        for (int i = 0; i < 120; i++) {
            d.frame(60, -40);
            assertTrue(d.playerY() - TestTerrain.BODY_DOWN >= 304 - 0.5, "얇은 판을 뚫음: y=" + d.playerY());
        }
        assertEquals(304 + TestTerrain.BODY_DOWN, d.playerY(), 1.5, "판 위에 선다");
    }

    @Test
    void hammerDoesNotPassThroughTerrain() {
        List<Shape> t = TestTerrain.floor();
        t.add(TestTerrain.box(700, 100, 704, 400)); // 4 px 얇은 벽
        ScratchClimber c = standing(t, 650);
        c.placeHammer(670, c.playerY() + 20);
        double reached = 0;
        for (int i = 0; i < 40; i++) {
            c.frame(240, 0); // 벽 너머를 세게 가리킴 (한 프레임에 40 px 씩 휘두름)
            assertTrue(c.hammerX() + TerrainCollider.HAMMER_HALF <= 700 + 0.5, "망치가 벽을 뚫음: " + c.hammerX());
            assertFalse(hammerStuck(c), "망치가 지형 안에 있으면 안 됨");
            reached = Math.max(reached, c.hammerX() + TerrainCollider.HAMMER_HALF);
        }
        assertTrue(reached > 699, "망치는 벽에 막혀 멈춘다: " + reached);
        assertTrue(c.playerX() < 630, "벽을 계속 밀면 몸이 반대로 밀려난다: " + c.playerX());
        assertEquals(696 - ScratchClimber.MAX_LEN, c.playerX(), 4, "망치가 최대 길이(77)로 펴질 때까지 밀려난다");

        // 바닥으로 내리쳐도 바닥 안으로 들어가지 않는다
        ScratchClimber d = standing(TestTerrain.floor(), 500);
        for (int i = 0; i < 30; i++) {
            d.frame(60, -180);
            assertTrue(d.hammerY() - TerrainCollider.HAMMER_HALF >= TestTerrain.FLOOR_TOP - 0.5, "바닥을 뚫음");
        }
    }

    @Test
    void fixPullsAStuckBodyAndHammerOut() {
        ScratchClimber c = TestTerrain.climber(TestTerrain.floor(), 500, STAND - 10, 2000); // 몸이 9 px 박힘
        assertTrue(bodyStuck(c));
        int frames = 0;
        while (bodyStuck(c) && frames < 20) {
            c.frame(60, -40);
            frames++;
        }
        assertFalse(bodyStuck(c), "fix player 로 빠져나와야 한다");
        assertTrue(frames <= 6, "프레임마다 2 px 씩 올라오므로 몇 프레임이면 된다: " + frames);

        ScratchClimber d = standing(TestTerrain.floor(), 500);
        d.placeHammer(d.playerX() + 50, TestTerrain.FLOOR_TOP + 2); // 머리가 2 px 박힘
        assertTrue(hammerStuck(d));
        d.frame(50, -40);
        assertFalse(hammerStuck(d), "fix hammer 로 한 프레임 만에 빠져나온다");
    }

    @Test
    void steepSlopeSlidesByOnePixelSidestepsButGentleSlopeHolds() {
        double steep = slideOn(60);
        double gentle = slideOn(20);
        System.out.printf("[비탈 30프레임] 60도 %.1f px, 20도 %.1f px 미끄러짐%n", steep, gentle);
        assertTrue(steep > 30, "가파른 비탈은 ±1 px 비켜 보기로 미끄러져 내려간다");
        assertTrue(gentle < 3, "완만한 비탈에서는 거의 멈춰 있다");
    }

    /** 오른쪽으로 올라가는 비탈(각도 deg) 위에 몸 오른쪽 아래 모서리를 얹고 30 프레임 뒤 왼쪽으로 간 거리 */
    private static double slideOn(double deg) {
        double tan = Math.tan(Math.toRadians(deg));
        List<Shape> t = TestTerrain.floor();
        t.add(TestTerrain.poly(400, 100, 1000, 100, 1000, 100 + 600 * tan));
        double x = 800;
        double cornerY = 100 + (x + TerrainCollider.BODY_R - 400) * tan;
        ScratchClimber c = TestTerrain.climber(t, x, cornerY + TestTerrain.BODY_DOWN + 1, 2000);
        for (int i = 0; i < 30; i++) {
            c.frame(60, 40); // 망치는 위로 들어 비탈에 안 닿게
            assertFalse(bodyStuck(c) && i > 2, "비탈 안으로 파고들면 안 됨");
        }
        return x - c.playerX();
    }

    // ------------------------------------------------------------------
    // 실제 조작: 1 m 턱 오르기
    // ------------------------------------------------------------------

    @Test
    void scriptedMouseClimbsAOneMeterLedge() {
        ScratchClimber c = TestTerrain.climber(TestTerrain.ledge(), 560, STAND, 2000);
        // 마우스 경유점: {무대 x, 무대 y, 걸리는 프레임}. 사람이 하는 그대로:
        //   ① 망치를 턱 위로 들고 ② 턱 윗면에 내려 짚고 ③ 마우스를 아래로 당겨 몸을 들어 올리고
        //   ④ 마우스를 왼쪽으로 당겨 몸을 턱 위로 옮기고 ⑤ 망치를 들어 턱 위에 내려앉는다
        double[][] waypoints = {{60, -40, 15}, {70, 15, 10}, {70, -30, 10}, {60, -90, 30},
                {-10, -70, 30}, {-10, 30, 10}, {-10, 30, 20}};
        List<PlayerState> trail = new ArrayList<>();
        double mx = 60, my = -40;
        for (double[] w : waypoints) {
            double sx = mx, sy = my;
            for (int i = 1; i <= w[2]; i++) {
                mx = sx + (w[0] - sx) * i / w[2];
                my = sy + (w[1] - sy) * i / w[2];
                c.frame(mx, my);
                trail.add(c.snapshot().toPlayerState());
            }
        }
        MapData map = TestTerrain.plainMap(TestTerrain.ledge(), 2000, 480);
        TestTerrain.savePng("climb_1m_ledge", map, trail, 120, 12, 2, 18, 7);

        double standOnLedge = TestTerrain.standY(TestTerrain.LEDGE_TOP);
        assertTrue(c.playerX() + TerrainCollider.BODY_L > TestTerrain.LEDGE_X, "몸 전체가 턱 위로 넘어감: " + c.playerX());
        assertEquals(standOnLedge, c.playerY(), 1.5, "턱 위에 서 있다");
        assertTrue(Math.abs(c.speedX()) < 0.5 && Math.abs(c.speedY()) < 1.5, "멈춰 있다");
    }

    // ------------------------------------------------------------------
    // 소리 사건
    // ------------------------------------------------------------------

    @Test
    void soundEventsFireWhereTheOriginalPlayedSounds() {
        // 높이 떨어져 착지 → clunk, 650 px 넘게 떨어졌으므로 → fall
        ScratchClimber c = TestTerrain.climber(TestTerrain.floor(), 500, 1200, 2000);
        List<String> heard = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            c.frame(60, -40);
            c.drainEvents((name, s) -> {
                heard.add(name);
                assertTrue(s >= 0 && s <= 1, "세기는 0~1");
            });
        }
        assertTrue(heard.contains(ClimbSounds.CLUNK), "착지 소리: " + heard);
        assertTrue(heard.contains(ClimbSounds.FALL), "크게 떨어짐: " + heard);
        assertEquals(1, c.fallCount());

        // 망치를 바닥에 세게 내리침 → hardhit
        ScratchClimber d = standing(TestTerrain.floor(), 500);
        heard.clear();
        d.frame(60, 40);
        d.frame(60, 40);
        d.drainEvents((name, s) -> heard.add(name));
        heard.clear();
        for (int i = 0; i < 4; i++) {
            d.frame(60, -150);
            d.drainEvents((name, s) -> heard.add(name));
        }
        assertTrue(heard.contains(ClimbSounds.HARDHIT), "세게 내리친 소리: " + heard);
    }

    // ------------------------------------------------------------------
    // 성능
    // ------------------------------------------------------------------

    @Test
    void framesAreFastOnTheRealMap() {
        MapData map = PizzeriaMap.create();
        double px = ScratchClimber.PX_PER_M;
        ScratchClimber c = new ScratchClimber(new TerrainCollider(map.terrain()), new Tuning(),
                map.spawnX(Role.MOM) * px, map.spawnY() * px, map.width() * px);
        java.util.Random rnd = new java.util.Random(42);
        for (int i = 0; i < 300; i++) c.frame(rnd.nextDouble() * 480 - 240, rnd.nextDouble() * 360 - 180); // 데우기
        int n = 3000;
        long t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            if (i % 500 == 0) c.teleport((2 + rnd.nextDouble() * 20) * px, (3 + rnd.nextDouble() * 50) * px);
            c.frame(rnd.nextDouble() * 480 - 240, rnd.nextDouble() * 360 - 180);
        }
        double msPerFrame = (System.nanoTime() - t0) / 1e6 / n;
        System.out.printf("[성능] 피자가게 맵 %d 조각, 프레임당 %.3f ms%n", c.collider().pieceCount(), msPerFrame);
        assertTrue(msPerFrame < 2.0, "원본 프레임 하나가 2 ms 안에 끝나야 한다: " + msPerFrame);
    }
}
