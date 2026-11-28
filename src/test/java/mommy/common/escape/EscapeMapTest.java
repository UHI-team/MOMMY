package mommy.common.escape;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import mommy.common.escape.EscapeMap.Zone;

/** 탈출 맵이 말이 되는지: 열쇠 자리·출구·계단이 시작 자리에서 걸어서 닿는지 (담당: 허윤) */
class EscapeMapTest {

    private final EscapeMap map = EscapeMap.get();

    @Test
    void hasKeySpotsDoorAndStair() {
        assertTrue(map.keySpots().size() >= 6, "열쇠 후보 6곳 이상");
        assertEquals(Zone.DOOR, map.zone(EscapeMap.F1, EscapeMap.DOOR_CX, EscapeMap.DOOR_CZ0));
        EscapeMap.Stair st = map.stair();
        assertEquals(Zone.STAIR, map.zone(EscapeMap.F1, st.x0(), st.z0() + 3));
        assertEquals(Zone.STAIR, map.zone(EscapeMap.B1, st.x1(), st.z1() - 2));
        assertEquals(Zone.LOBBY, map.zoneAt(EscapeMap.START_X, 0, EscapeMap.START_Z));
        // 지하 열쇠 자리가 있다
        assertTrue(map.keySpots().stream().anyMatch(k -> EscapeMap.levelOf(k.y()) == EscapeMap.B1));
        assertTrue(map.keySpots().stream().anyMatch(k -> EscapeMap.levelOf(k.y()) == EscapeMap.F1));
    }

    @Test
    void stairRampConnectsFloors() {
        EscapeMap.Stair s = map.stair();
        assertEquals(0.0, s.floorAt(s.z0()), 1e-9);
        assertEquals(EscapeMap.B1_FLOOR, s.floorAt(s.z1() + 1), 1e-9);
        // 계단 위쪽 끝은 1층 계단참, 아래쪽 끝은 지하 복도로 이어진다
        assertEquals(Zone.CORRIDOR, map.zone(EscapeMap.F1, s.x0(), s.z0() - 1));
        assertEquals(Zone.B_CORRIDOR, map.zone(EscapeMap.B1, s.x0(), s.z1() + 1));
        // 계단 옆은 두 층 모두 벽
        for (int z = s.z0(); z <= s.z1(); z++) {
            assertEquals(Zone.SOLID, map.zone(EscapeMap.F1, s.x0() - 1, z));
            assertEquals(Zone.SOLID, map.zone(EscapeMap.B1, s.x1() + 1, z));
        }
    }

    @Test
    void everyKeySpotIsReachableFromStart() {
        Set<Long> reach = reachableCells(false);
        for (EscapeMap.KeySpot k : map.keySpots()) {
            int level = EscapeMap.levelOf(k.y());
            boolean near = false;
            for (int dz = -1; dz <= 1 && !near; dz++) {
                for (int dx = -1; dx <= 1 && !near; dx++) {
                    int cx = (int) Math.floor(k.x()) + dx, cz = (int) Math.floor(k.z()) + dz;
                    near = reach.contains(key(level, cx, cz));
                }
            }
            assertTrue(near, "열쇠 자리에 걸어서 닿아야 함: " + k.label());
        }
    }

    @Test
    void exitZoneOnlyReachableWhenDoorOpen() {
        int ex = (int) Math.floor(EscapeMap.EXIT_ZONE.centerX()), ez = (int) Math.floor(EscapeMap.EXIT_ZONE.centerZ());
        assertFalse(reachableCells(false).contains(key(EscapeMap.F1, ex, ez)), "문이 닫혀 있으면 골목에 못 감");
        assertTrue(reachableCells(true).contains(key(EscapeMap.F1, ex, ez)), "문이 열리면 골목에 감");
        assertTrue(EscapeMap.inExitZone(ex + 0.5, 0, ez + 0.5));
        assertFalse(EscapeMap.inExitZone(EscapeMap.doorX() - 1, 0, EscapeMap.doorZ()));
    }

    @Test
    void lineOfSightIsBlockedByWalls() {
        // 홀 안은 보이고, 홀과 주방 사이는 벽이 가린다
        assertTrue(map.lineOfSight(EscapeMap.F1, 16, 24, 40, 36, false));
        assertFalse(map.lineOfSight(EscapeMap.F1, 20, 30, 50, 22, false));
        // 출구 문은 닫혀 있으면 가린다
        double dz = EscapeMap.doorZ();
        assertFalse(map.lineOfSight(EscapeMap.F1, EscapeMap.DOOR_CX - 2, dz, EscapeMap.DOOR_CX + 4, dz, false));
        assertTrue(map.lineOfSight(EscapeMap.F1, EscapeMap.DOOR_CX - 2, dz, EscapeMap.DOOR_CX + 4, dz, true));
    }

    @Test
    void doorwaysHaveLintels() {
        // 로비 → 홀 입구는 천장이 문틀 높이로 낮다
        assertEquals(EscapeMap.DOORWAY_H, map.ceilingAt(EscapeMap.F1, 30, 38), 1e-9);
        assertEquals(EscapeMap.F1_CEIL, map.ceilingAt(EscapeMap.F1, 20, 30), 1e-9);
        double[][] stairOpen = map.openIntervals(map.stair().x0(), map.stair().z0() + 3);
        assertEquals(1, stairOpen.length);
        assertEquals(EscapeMap.B1_FLOOR, stairOpen[0][0], 1e-9);
        assertEquals(0, map.openIntervals(0, 0).length);
    }

    @Test
    void chaserSpawnsStandOnTheirFloor() {
        for (EscapeMap.ChaserSpawn c : map.chaserSpawns()) {
            Zone zn = map.zone(c.level(), (int) Math.floor(c.x()), (int) Math.floor(c.z()));
            assertNotEquals(Zone.SOLID, zn, "추격자 " + c.id());
            assertTrue(c.roam().contains(zn), "추격자 " + c.id() + " 은 자기 구역에서 출발");
            assertNotNull(map.chaserSpawn(c.id()));
        }
    }

    @Test
    void lampsKnowTheirFloor() {
        // 지하 천장 전구는 y 가 -1.0 쯤이지만 지하 전등이다 (빛 굽기가 1층 바닥을 물들이지 않게)
        long basement = map.lamps().stream().filter(l -> l.level() == EscapeMap.B1).count();
        assertTrue(basement >= 8, "지하 전등: " + basement);
        for (EscapeMap.Lamp l : map.lamps()) {
            if (l.level() == EscapeMap.B1) {
                assertTrue(l.y() < EscapeMap.B1_CEIL && l.y() > EscapeMap.B1_FLOOR, "지하 전등 높이: " + l);
                assertNotEquals(Zone.SOLID, map.zone(EscapeMap.B1, (int) Math.floor(l.x()), (int) Math.floor(l.z())), "지하 방 안: " + l);
            }
        }
    }

    @Test
    void asciiShowsBothFloors() {
        String f1 = map.toAscii(EscapeMap.F1), b1 = map.toAscii(EscapeMap.B1);
        assertEquals(EscapeMap.H, f1.lines().count());
        assertTrue(f1.contains("D"));
        assertTrue(f1.contains("S") && b1.contains("S"));
        assertTrue(b1.contains("k"));
    }

    /** 시작 자리에서 걸어서 닿는 칸 (층, 계단으로 오르내림 포함). 소품은 무시 */
    private Set<Long> reachableCells(boolean doorOpen) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        int[] start = {EscapeMap.F1, (int) EscapeMap.START_X, (int) EscapeMap.START_Z};
        q.add(start);
        seen.add(key(start[0], start[1], start[2]));
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : dirs) {
                int nx = c[1] + d[0], nz = c[2] + d[1];
                if (map.walkable(c[0], nx, nz, doorOpen) && seen.add(key(c[0], nx, nz))) q.add(new int[]{c[0], nx, nz});
            }
            if (map.zone(c[0], c[1], c[2]) == Zone.STAIR) { // 계단 칸에서는 다른 층으로
                int other = 1 - c[0];
                if (seen.add(key(other, c[1], c[2]))) q.add(new int[]{other, c[1], c[2]});
            }
        }
        return seen;
    }

    private static long key(int level, int cx, int cz) {
        return ((long) level << 32) | ((long) cz << 16) | cx;
    }
}
