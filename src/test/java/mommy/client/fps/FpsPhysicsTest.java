package mommy.client.fps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;

/** 1인칭 몸 충돌(축별 AABB)과 계단 오르내리기 (담당: 허윤) */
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
}
