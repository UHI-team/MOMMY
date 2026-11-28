package mommy.client.fps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;

/** 1인칭 몸 충돌(축별 AABB)과 계단 오르내리기, 점프 (담당: 허윤) */
class FpsPhysicsTest {

    private final EscapeMap map = EscapeMap.get();
    private static final double R = EscapeRules.BODY_RADIUS;

    /** 한 방향으로 dt 마다 조금씩 seconds 초 동안 걷는다 */
    private void walk(FpsPhysics.Body b, double dirX, double dirZ, double speed, double seconds, boolean doorOpen) {
        double len = Math.hypot(dirX, dirZ);
        for (int i = 0; i < (int) (seconds * 60); i++) {
            FpsPhysics.move(map, b, dirX / len * speed / 60, dirZ / len * speed / 60, doorOpen);
        }
    }

    @Test
    void startPositionsAreFree() {
        for (double off : new double[]{-EscapeRules.START_SIDE_OFFSET, EscapeRules.START_SIDE_OFFSET}) {
            assertFalse(FpsPhysics.blocked(map, EscapeMap.START_X + off, 0, EscapeMap.START_Z, false));
        }
    }

    @Test
    void wallStopsBodyAtItsSurface() {
        // 홀 서쪽 벽(x = 14) 쪽으로 걷는다 (z 27 줄은 탁자·의자 사이라 비어 있음)
        FpsPhysics.Body b = new FpsPhysics.Body(16.0, 0, 27.0);
        walk(b, -1, 0, EscapeRules.WALK_SPEED, 2, false);
        assertEquals(14.0 + R, b.x, 1e-3);
        assertEquals(27.0, b.z, 1e-9);
    }

    @Test
    void slidesAlongWallWhenWalkingDiagonally() {
        FpsPhysics.Body b = new FpsPhysics.Body(15.0, 0, 27.0);
        walk(b, -1, 1, EscapeRules.WALK_SPEED, 0.6, false);
        assertEquals(14.0 + R, b.x, 1e-3);
        assertTrue(b.z > 27.7, "벽을 따라 z 쪽으로 미끄러짐: " + b.z);
    }

    @Test
    void propsBlockButRoomStaysWalkable() {
        // 홀 탁자 (x 21.5~23.5, z 24.5~25.5) 북쪽 의자(z 23.83~) 에 부딪친다
        FpsPhysics.Body b = new FpsPhysics.Body(22.5, 0, 22.6);
        walk(b, 0, 1, EscapeRules.WALK_SPEED, 2, false);
        assertEquals(24.05 - 0.22 - R - FpsPhysics.EPS, b.z, 1e-3, "의자 앞에서 멈춤");
        assertTrue(b.z > 22.9, "그 앞까지는 감");
    }

    @Test
    void closedExitDoorBlocksAndOpenDoorLetsThrough() {
        FpsPhysics.Body b = new FpsPhysics.Body(EscapeMap.DOOR_CX - 1.5, 0, EscapeMap.doorZ());
        walk(b, 1, 0, EscapeRules.WALK_SPEED, 2, false);
        assertEquals(EscapeMap.DOOR_CX - R, b.x, 1e-3, "잠긴 문 앞에서 멈춤");
        walk(b, 1, 0, EscapeRules.WALK_SPEED, 3, true);
        assertTrue(EscapeMap.inExitZone(b.x, b.y, b.z), "문이 열리면 골목으로 나감: " + b.x);
    }

    @Test
    void walkingDownTheStairsReachesBasementAndBackUp() {
        EscapeMap.Stair s = map.stair();
        double x = (s.x0() + s.x1() + 1) / 2.0;
        FpsPhysics.Body b = new FpsPhysics.Body(x, 0, 15.5); // 계단참
        walk(b, 0, 1, EscapeRules.WALK_SPEED, 5, false);
        assertEquals(EscapeMap.B1_FLOOR, b.y, 1e-9, "지하 바닥에 도착");
        assertTrue(b.z > s.z1() + 1, "계단 아래 지하 복도");
        assertEquals(EscapeMap.Zone.B_CORRIDOR, map.zoneAt(b.x, b.y, b.z));
        // 중간에서는 비탈 높이
        FpsPhysics.Body mid = new FpsPhysics.Body(x, 0, s.z0() - 0.5);
        walk(mid, 0, 1, EscapeRules.WALK_SPEED, (s.length() / 2 + 0.5) / EscapeRules.WALK_SPEED, false);
        assertEquals(s.floorAt(mid.z), mid.y, 1e-6);
        assertTrue(mid.y < -1.0 && mid.y > -2.6, "계단 중간 높이: " + mid.y);
        // 다시 올라간다
        walk(b, 0, -1, EscapeRules.WALK_SPEED, 6, false);
        assertEquals(0.0, b.y, 1e-9, "1층으로 돌아옴");
        assertEquals(EscapeMap.Zone.CORRIDOR, map.zoneAt(b.x, b.y, b.z));
    }

    @Test
    void stairSideWallsHoldOnBothFloors() {
        EscapeMap.Stair s = map.stair();
        // 계단 한가운데(층이 바뀌는 높이)에서 옆으로 걸어도 벽에 막힌다
        double z = s.z0() + s.length() / 2;
        FpsPhysics.Body b = new FpsPhysics.Body(s.x0() + 0.5, s.floorAt(z), z);
        walk(b, -1, 0, EscapeRules.WALK_SPEED, 1, false);
        assertEquals(s.x0() + R, b.x, 1e-3);
        b = new FpsPhysics.Body(s.x1() + 0.5, s.floorAt(z), z);
        walk(b, 1, 0, EscapeRules.WALK_SPEED, 1, false);
        assertEquals(s.x1() + 1 - R, b.x, 1e-3);
    }

    @Test
    void bigStepDoesNotTunnelThroughWalls() {
        FpsPhysics.Body b = new FpsPhysics.Body(16.0, 0, 27.0);
        FpsPhysics.move(map, b, -10, 0, false); // 렉으로 한 번에 10 m
        assertEquals(14.0 + R, b.x, 1e-3);
    }

    @Test
    void basementIsNotBlockedByFirstFloorWallsAbove() {
        // 지하 인형 창고 북쪽 통로(z 8~10) 위는 1층 파티룸 벽·막다른 복도가 섞여 있다. 지하에서는 지하 격자만 본다
        FpsPhysics.Body b = new FpsPhysics.Body(23.0, EscapeMap.B1_FLOOR, 9.0);
        walk(b, 1, 0, EscapeRules.WALK_SPEED, 1.5, false);
        assertTrue(b.x > 26.5, "1층 벽(x=23·27) 아래를 지나감: " + b.x);
        assertEquals(EscapeMap.B1_FLOOR, b.y, 1e-9);
    }

    // ==================================================================
    // 점프
    // ==================================================================

    /** dt = 1/60 로 seconds 동안 (dirX, dirZ) 로 걸으며 중력 적용. jumpEveryLanding 이면 땅에 닿을 때마다 다시 뛴다 */
    private double jumpWalk(FpsPhysics.Body b, double dirX, double dirZ, double seconds, boolean jumpEveryLanding) {
        double len = Math.max(1e-9, Math.hypot(dirX, dirZ)), maxY = b.y;
        for (int i = 0; i < (int) (seconds * 60); i++) {
            if (jumpEveryLanding) FpsPhysics.jump(b);
            FpsPhysics.move(map, b, dirX / len * EscapeRules.WALK_SPEED / 60, dirZ / len * EscapeRules.WALK_SPEED / 60, false);
            FpsPhysics.fall(map, b, 1 / 60.0);
            maxY = Math.max(maxY, b.y);
        }
        return maxY;
    }

    @Test
    void jumpRisesAboutJumpHeightAndLandsAgain() {
        FpsPhysics.Body b = new FpsPhysics.Body(31.0, 0, 37.0); // 홀 가운데 빈 곳
        assertTrue(FpsPhysics.jump(b));
        assertFalse(FpsPhysics.jump(b), "공중에서는 또 못 뜀");
        double maxY = 0;
        int landedAt = -1;
        double landSpeed = 0;
        for (int i = 0; i < 90 && landedAt < 0; i++) {
            FpsPhysics.Fall f = FpsPhysics.fall(map, b, 1 / 60.0);
            maxY = Math.max(maxY, b.y);
            if (f.landed()) {
                landedAt = i;
                landSpeed = f.landSpeed();
            }
        }
        assertEquals(EscapeRules.JUMP_HEIGHT, maxY, 0.04, "점프 높이");
        assertTrue(landedAt > 25 && landedAt < 40, "약 0.5초 뒤 착지: " + landedAt + "프레임");
        assertTrue(landSpeed > 3, "착지 빠르기: " + landSpeed);
        assertEquals(0.0, b.y, 1e-9);
        assertTrue(b.onGround);
    }

    @Test
    void headStopsAtBasementCeilingWhenJumpingFromHighestCrate() {
        // 지하 냉동 창고의 1.2 m 상자 위 (올라설 수 있는 가장 높은 곳) 에서 뛰면 머리가 지하 천장(-0.4)에서 멈춘다
        EscapeMap.Box crate = null;
        for (EscapeMap.Box s : map.solids()) {
            if (EscapeMap.levelOf(s.y0() + 0.01) == EscapeMap.B1 && Math.abs(s.y1() - (EscapeMap.B1_FLOOR + 1.2)) < 1e-6) crate = s;
        }
        assertTrue(crate != null, "지하에 1.2 m 상자가 있다");
        FpsPhysics.Body b = new FpsPhysics.Body(crate.centerX(), crate.y1(), crate.centerZ());
        FpsPhysics.jump(b);
        double maxHead = -10;
        boolean bumped = false;
        for (int i = 0; i < 90; i++) {
            FpsPhysics.Fall f = FpsPhysics.fall(map, b, 1 / 60.0);
            bumped |= f.bumped();
            maxHead = Math.max(maxHead, b.y + EscapeRules.BODY_HEIGHT);
            assertEquals(EscapeMap.B1, EscapeMap.levelOf(b.y), "가장 높이 떠도 지하 격자");
        }
        assertTrue(bumped, "머리를 부딪침");
        assertTrue(maxHead <= EscapeMap.B1_CEIL + 1e-6, "천장을 뚫지 않음: " + maxHead);
        assertEquals(crate.y1(), b.y, 1e-9, "상자 위로 다시 착지");
    }

    @Test
    void standingPlusJumpStaysInsideItsFloor() {
        assertTrue(EscapeMap.B1_FLOOR + FpsPhysics.MAX_STAND + EscapeRules.JUMP_HEIGHT < EscapeMap.LEVEL_SPLIT_Y,
                "지하에서 가장 높이 떠도 1층으로 안 넘어감");
        assertTrue(FpsPhysics.MAX_STAND + EscapeRules.JUMP_HEIGHT < EscapeRules.CATCH_HEIGHT, "점프해도 잡힘 높이 안");
        assertTrue(EscapeRules.CATCH_HEIGHT < EscapeMap.F1_FLOOR - EscapeMap.B1_FLOOR, "위·아래층끼리는 안 잡힘");
    }

    @Test
    void canJumpOntoLowBoxButNotOntoTable() {
        // 놀이방 노란 상자 (x 10~11.8, z 26.3~27.5, 높이 0.5): 남쪽에서 뛰어 걸어가면 올라선다
        FpsPhysics.Body b = new FpsPhysics.Body(10.9, 0, 28.3);
        assertFalse(FpsPhysics.blocked(map, b.x, b.y, b.z, false));
        jumpWalk(b, 0, -1, 0.25, true);
        jumpWalk(b, 0, -1, 0.5, false);
        assertEquals(0.5, b.y, 1e-6, "상자 위");
        assertTrue(b.onGround);
        // 왔던 쪽(남쪽)으로 걸어 내려오면 떨어져 바닥에 착지
        jumpWalk(b, 0, 1, 1.0, false);
        assertEquals(0.0, b.y, 1e-9, "다시 방바닥");

        // 홀 탁자 (x 21.5~23.5, z 24.5~25.5, 높이 0.75): 서쪽에서 계속 뛰며 밀어도 못 올라간다
        FpsPhysics.Body t = new FpsPhysics.Body(20.6, 0, 25.0);
        assertFalse(FpsPhysics.blocked(map, t.x, t.y, t.z, false));
        jumpWalk(t, 1, 0, 2.0, true);
        jumpWalk(t, 1, 0, 0.6, false);
        assertEquals(0.0, t.y, 1e-9, "탁자 위에 못 올라감");
        assertTrue(t.x <= 21.5 - R + 1e-3, "탁자 앞에서 막힘: " + t.x);
    }

    @Test
    void tallPropsAndWallsBlockAtEveryJumpHeight() {
        // 선반·칸막이·상자 더미(MAX_STAND 보다 높은 소품)는 발이 어느 높이에 있어도 충돌 상자로 남는다
        int checked = 0;
        for (EscapeMap.Box s : map.solids()) {
            int level = EscapeMap.levelOf(s.y0() + 0.01);
            double base = EscapeMap.floorOf(level);
            if (s.y1() - base <= FpsPhysics.MAX_STAND) continue;
            for (double lift : new double[]{0, EscapeRules.JUMP_HEIGHT, FpsPhysics.MAX_STAND, FpsPhysics.MAX_STAND + EscapeRules.JUMP_HEIGHT}) {
                boolean found = false;
                for (double[] o : FpsPhysics.obstacles(map, base + lift, s.centerX(), s.centerZ(), false)) {
                    if (o[0] == s.x0() && o[1] == s.z0() && o[2] == s.x1() && o[3] == s.z1()) found = true;
                }
                assertTrue(found, "높은 소품 " + s + " 가 발 높이 +" + lift + " 에서도 막음");
            }
            checked++;
        }
        assertTrue(checked > 30, "선반 미로·칸막이 등 높은 소품 수: " + checked);
        // 잠긴 출구 문 앞에서 계속 뛰어도 못 나간다
        FpsPhysics.Body b = new FpsPhysics.Body(EscapeMap.DOOR_CX - 1.5, 0, EscapeMap.doorZ());
        jumpWalk(b, 1, 0, 3, true);
        assertTrue(b.x <= EscapeMap.DOOR_CX - R + 1e-3, "잠긴 문은 점프로 못 넘음: " + b.x);
        // 인형 창고 선반 미로: 선반 쪽으로 뛰며 걸어도 선반을 넘지 못한다
        for (EscapeMap.Box s : map.solids()) {
            if (map.zoneAt(s.centerX(), s.y0() + 0.01, s.centerZ()) != EscapeMap.Zone.DOLLROOM) continue;
            boolean alongX = s.x1() - s.x0() > s.z1() - s.z0(); // 긴 쪽
            double sx = alongX ? s.centerX() : s.x0() - R - 0.2, sz = alongX ? s.z0() - R - 0.2 : s.centerZ();
            if (FpsPhysics.blocked(map, sx, EscapeMap.B1_FLOOR, sz, false)) continue;
            FpsPhysics.Body m = new FpsPhysics.Body(sx, EscapeMap.B1_FLOOR, sz);
            jumpWalk(m, alongX ? 0 : 1, alongX ? 1 : 0, 2, true);
            if (alongX) assertTrue(m.z < s.z0(), "선반 " + s + " 을 못 넘음: z " + m.z);
            else assertTrue(m.x < s.x0(), "선반 " + s + " 을 못 넘음: x " + m.x);
        }
    }

    @Test
    void walkingOffABoxFallsAndLands() {
        // 지하 복도 종이 상자 (x 33~33.7, z 39.2~39.9, 높이 0.6) 위에서 걸어 내려온다
        FpsPhysics.Body b = new FpsPhysics.Body(33.35, EscapeMap.B1_FLOOR + 0.6, 39.55);
        FpsPhysics.move(map, b, 0, 0, false);
        assertTrue(b.onGround);
        boolean fell = false, landed = false;
        for (int i = 0; i < 60; i++) {
            FpsPhysics.move(map, b, -EscapeRules.WALK_SPEED / 60, 0, false);
            if (!b.onGround) fell = true;
            if (FpsPhysics.fall(map, b, 1 / 60.0).landed()) landed = true;
        }
        assertTrue(fell && landed, "떨어졌다가 착지");
        assertEquals(EscapeMap.B1_FLOOR, b.y, 1e-9);
    }
}
