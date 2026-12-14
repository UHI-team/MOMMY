package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.KeyEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.RaceMap;
import mommy.common.Role;

/**
 * 경쟁 모드(RACE) 등반: 장치가 모두 켜진 채 시작, 자리 번호만큼 비킨 출발 자리, 디버그 순간이동 막힘,
 * 그리고 남의 망치가 내 항아리를 치면 밀린다.
 *
 * 담당: 팀장(경쟁 모드)
 */
class RaceClimbTest {

    private static PotClimbGame race(MapData map, int slot, Role look) {
        PotClimbGame g = new PotClimbGame(new Tuning(), TestTerrain::towerMap);
        g.setViewportSize(960, 720);
        g.setRace(map, slot);
        g.setup(look);
        return g;
    }

    @Test
    void cliffRaceStartsWithEveryCoopDeviceOn() {
        MapData cliff = GameMaps.race(RaceMap.CLIFF);
        PotClimbGame g = race(cliff, 0, Role.MOM);
        assertTrue(g.isRace());
        assertEquals(cliff, g.getMap());
        for (MapData.Device d : cliff.devices()) assertTrue(g.isDeviceOn(d.id()), d.id() + " 켜짐");
        g.shutdown();
    }

    @Test
    void racersStartSideBySideOnTheFloorBySlot() {
        MapData m = GameMaps.race(RaceMap.CLIFF);
        PlayerState s0 = race(m, 0, Role.MOM).getLocalState();
        PlayerState s1 = race(m, 1, Role.DAD).getLocalState();
        PlayerState s2 = race(m, 2, Role.MOM).getLocalState();
        assertEquals(m.spawnX(Role.MOM), s0.x(), 1e-6);
        assertEquals(m.spawnX(Role.DAD), s1.x(), 1e-6);
        assertEquals(m.spawnX(Role.MOM) + PotClimbGame.RACE_SPAWN_STEP, s2.x(), 1e-6, "같은 모습 다음 자리는 옆으로");
        assertEquals(s0.y(), s2.y(), 0.6, "모두 바닥 위");
    }

    @Test
    void debugTeleportIsOffInRace() {
        MapData m = GameMaps.race(RaceMap.PIZZERIA);
        PotClimbGame g = race(m, 0, Role.MOM);
        double y0 = g.getLocalState().y();
        g.keyPressed(KeyEvent.VK_F9);
        g.stepFrames(2);
        assertEquals(y0, g.getLocalState().y(), 0.3, "F9 로 체크포인트까지 뛰면 안 된다");
        g.shutdown();
    }

    /** 남의 망치 머리가 내 항아리 쪽으로 휘둘러 오면 반대쪽으로 밀린다 */
    @Test
    void anotherHammerSwungIntoMyPotPushesMeAway() {
        MapData m = GameMaps.race(RaceMap.PIZZERIA);
        PotClimbGame g = race(m, 0, Role.MOM);
        g.stepFrames(PotClimbGame.PUSH_GRACE_FRAMES); // 출발 직후 안 밀리는 시간이 지나게
        PlayerState me = g.getLocalState();
        double cx = me.x() + PotClimbGame.PUSH_CX, cy = me.y() + PotClimbGame.PUSH_CY;
        AtomicReference<Map<Integer, PlayerState>> others = new AtomicReference<>(Map.of());
        g.setPushSource(others::get);
        // 왼쪽 0.9 m 에서 오른쪽으로 프레임마다 0.15 m 씩 내 항아리 가운데까지 휘두른다
        for (int i = 0; i <= 6; i++) {
            double hx = cx - 0.9 + i * 0.15;
            others.set(Map.of(7, other(hx, cy)));
            g.stepFrames(1);
        }
        g.stepFrames(4);
        PlayerState after = g.getLocalState();
        assertTrue(after.x() > me.x() + 0.1, "오른쪽으로 밀려야 한다: " + me.x() + " → " + after.x());
        g.shutdown();
    }

    @Test
    void nobodyIsPushedRightAfterSpawning() {
        MapData m = GameMaps.race(RaceMap.PIZZERIA);
        PotClimbGame g = race(m, 0, Role.MOM);
        PlayerState me = g.getLocalState();
        double cx = me.x() + PotClimbGame.PUSH_CX, cy = me.y() + PotClimbGame.PUSH_CY;
        AtomicReference<Map<Integer, PlayerState>> others = new AtomicReference<>(Map.of());
        g.setPushSource(others::get);
        for (int i = 0; i <= 6; i++) {
            others.set(Map.of(7, other(cx - 0.9 + i * 0.15, cy)));
            g.stepFrames(1);
        }
        assertEquals(me.x(), g.getLocalState().x(), 0.02, "출발하고 바로는 안 밀린다");
        g.shutdown();
    }

    @Test
    void farAwayHammersDoNothing() {
        MapData m = GameMaps.race(RaceMap.PIZZERIA);
        PotClimbGame g = race(m, 0, Role.MOM);
        g.stepFrames(20);
        PlayerState me = g.getLocalState();
        Map<Integer, PlayerState> far = new HashMap<>();
        g.setPushSource(() -> far);
        for (int i = 0; i < 10; i++) {
            far.put(3, other(me.x() + 3 + i * 0.2, me.y()));
            g.stepFrames(1);
        }
        assertEquals(me.x(), g.getLocalState().x(), 1e-6);
        g.shutdown();
    }

    @Test
    void storyModeIsNeverPushed() {
        PotClimbGame g = new PotClimbGame(new Tuning(), () -> GameMaps.race(RaceMap.PIZZERIA));
        g.setup(Role.MOM);
        g.stepFrames(20);
        PlayerState me = g.getLocalState();
        g.setPushSource(() -> Map.of(1, other(me.x() + PotClimbGame.PUSH_CX - 0.2, me.y() + PotClimbGame.PUSH_CY)));
        g.stepFrames(10);
        assertEquals(me.x(), g.getLocalState().x(), 1e-6);
        g.shutdown();
    }

    /** 망치 머리가 (hx, hy) 에 오는 다른 사람 (몸은 머리 왼쪽 1 m) */
    private static PlayerState other(double hx, double hy) {
        return new PlayerState(hx - 1.0, hy, 0, 0, 1.0, 0, 0);
    }

    static {
        assertEquals(40.0, GameConfig.SCRATCH_PX_PER_M);
    }
}
