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

/** 3D 탈출 내 쪽 게임 상태: 걷기·시선, E 로 줍기·열기, 잡힘, 추격자 높이, 점프·발소리·휘두르기 (담당: 허윤) */
class EscapeGameTest {

    private static final int ME = 1, OPP = 2;
    private EscapeGame game;
    private final AtomicInteger picks = new AtomicInteger(), opens = new AtomicInteger();
    private final List<String> notices = new ArrayList<>();
    /** 나온 소리 (이름, 세기, 크기, 좌우) */
    private final List<Object[]> sounds = new ArrayList<>();
    /** 서버로 보낸 휘두르기 (분류) */
    private final List<String> swings = new ArrayList<>();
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

            @Override
            public void swingRequested(String kind, double x, double y, double z) {
                swings.add(kind);
            }
        });
        game.setNoticeSink(notices::add);
        game.setSoundSink((n, st, v, p) -> sounds.add(new Object[]{n, st, v, p}));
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
        step(12);            // 시선은 몇 프레임에 걸쳐 부드럽게 들어간다 (EscapeGame.LOOK_SMOOTH_S)
        assertEquals(90, game.me().yaw(), 1e-9);
        game.addLook(-90, 0); // 다시 북쪽 (로비 → 홀 가운데 길은 비어 있다)
        step(12);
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
    void mouseLookIsSpreadOverFramesButArrivesQuickly() {
        game.addLook(30, 0);
        step(1);
        double first = game.me().yaw();
        assertTrue(first > 15 && first < 30, "첫 프레임에 대부분: " + first);
        step(5);
        assertEquals(30, game.me().yaw(), 0.05, "0.1초 안에 다 들어간다");
    }

    @Test
    void pitchIsClampedAndYawWraps() {
        game.addLook(200, 500);
        step(12);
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

    // ==================================================================
    // 점프·발소리·휘두르기
    // ==================================================================

    private List<Object[]> soundsStarting(String prefix) {
        return sounds.stream().filter(x -> ((String) x[0]).startsWith(prefix)).toList();
    }

    @Test
    void footstepsUseFloorMaterialAndRunningIsLouderWithLongerStrides() {
        String floor = FpsSounds.floorOf(EscapeMap.get().zoneAt(game.me().x(), 0, game.me().z()));
        sounds.clear();
        game.setMoveKeys(true, false, false, false, false);
        step(120); // 2초 걷기 ≈ 6 m
        List<Object[]> walk = soundsStarting("step_");
        assertTrue(walk.size() >= 4 && walk.size() <= 7, "걸음 1.1 m 마다: " + walk.size());
        assertEquals("step_" + floor, walk.get(0)[0]);
        assertEquals(0.45, (double) walk.get(0)[1], 1e-9, "걷기는 작게");
        assertTrue(sounds.stream().noneMatch(x -> ((String) x[0]).startsWith("hit_")), "망치 소리는 안 씀");
        game.teleport(31.0, 0, 44.0, 0, 0);
        sounds.clear();
        game.setMoveKeys(true, false, false, false, true);
        step(60); // 1초 달리기 ≈ 5 m (가속 포함)
        List<Object[]> run = soundsStarting("step_");
        assertTrue(run.size() >= 2 && run.size() <= 4, "달리기는 1.5 m 마다: " + run.size());
        assertEquals(0.8, (double) run.get(run.size() - 1)[1], 1e-9, "달리기는 크게");
    }

    @Test
    void jumpLandsWithLandSoundOfThatFloor() {
        game.teleport(45.2, 0, 24.5, 90, 0); // 주방 (타일)
        step(1);
        sounds.clear();
        game.requestJump();
        step(1);
        assertFalse(game.isOnGround(), "뛰어오름");
        assertTrue(game.me().y() > 0);
        step(45);
        assertTrue(game.isOnGround());
        assertEquals(0.0, game.me().y(), 1e-9);
        List<Object[]> land = soundsStarting("land_");
        assertEquals(1, land.size(), "착지음 한 번");
        assertEquals("land_tile", land.get(0)[0]);
        assertTrue(game.landNanos() > 0 && game.landSpeed() > 3);
        // 공중에서 또 눌러도 두 번 뛰지 않는다
        game.requestJump();
        step(5);
        double y = game.me().y();
        game.requestJump();
        step(1);
        assertTrue(game.me().y() < y + 0.2);
    }

    @Test
    void floorMaterialsFollowZonesAndProps() {
        EscapeMap map = EscapeMap.get();
        assertEquals(FpsSounds.TILE, FpsSounds.floorUnder(map, 45.2, 0, 24.5));               // 주방
        assertEquals(FpsSounds.GRAVEL, FpsSounds.floorUnder(map, 67.5, 0, 35.5));             // 뒷골목
        assertEquals(FpsSounds.WOOD, FpsSounds.floorUnder(map, 49.5, 0, 10.6));               // 박사 방
        assertEquals(FpsSounds.CONCRETE, FpsSounds.floorUnder(map, 55.0, EscapeMap.B1_FLOOR, 27.6)); // 지하 복도
        assertEquals(FpsSounds.WOOD, FpsSounds.floorUnder(map, 33.35, EscapeMap.B1_FLOOR + 0.6, 39.55), "종이 상자 위");
        java.util.Set<String> all = new java.util.HashSet<>();
        for (EscapeMap.Zone z : EscapeMap.Zone.values()) all.add(FpsSounds.floorOf(z));
        assertEquals(java.util.Set.of("wood", "tile", "carpet", "concrete", "metal", "gravel"), all, "재질 여섯 가지");
    }

    @Test
    void swingHitsWallWithCooldownAndMissesInOpenAir() {
        game.teleport(15.0, 0, 27.0, 270, 0); // 홀 서쪽 벽(x 14)을 1 m 앞에 두고
        step(1);
        sounds.clear();
        game.requestSwing();
        step(1);
        assertEquals(List.of("wall"), swings);
        assertEquals(1, soundsStarting("swing").size(), "휘두르는 소리는 바로");
        assertTrue(soundsStarting("punch_").isEmpty(), "타격음은 아직 (팔이 다 뻗기 전)");
        step((int) Math.ceil(EscapeRules.SWING_HIT_DELAY_MS / 1000.0 * 60));
        assertEquals(1, soundsStarting("punch_wall").size(), "팔이 다 뻗은 순간 타격음");
        assertEquals("wall", game.lastSwing().hit().kind());
        assertEquals(14.0, game.lastSwing().hit().x(), 0.03, "벽 면에서 맞음");
        game.requestSwing();
        step(1);
        assertEquals(1, swings.size(), "0.3초 안에는 다시 못 휘두름");
        step((int) Math.ceil(EscapeRules.SWING_COOLDOWN_MS / 1000.0 * 60));
        game.requestSwing();
        step(1);
        assertEquals(2, swings.size(), "쿨다운이 지나면 다시");
        // 홀 가운데 허공
        game.teleport(31.0, 0, 37.0, 0, 0);
        step(20);
        sounds.clear();
        game.requestSwing();
        step(1);
        assertEquals(EscapeRules.SWING_NONE, swings.get(2));
        assertNull(game.lastSwing().hit());
        assertEquals(1, soundsStarting("swing").size());
        assertTrue(soundsStarting("punch_").isEmpty(), "헛손질은 휘두르는 소리만");
    }

    @Test
    void swingAtCardboardBoxSoundsLikeABox() {
        game.teleport(32.2, EscapeMap.B1_FLOOR, 39.55, 90, -55); // 지하 복도 종이 상자를 내려다보며
        step(1);
        game.requestSwing();
        step(8);
        assertEquals(List.of("box"), swings);
        assertEquals(EscapeMap.Surface.CARDBOARD, game.lastSwing().hit().surface());
        assertTrue(sounds.stream().anyMatch(x -> "punch_box".equals(x[0])));
    }

    @Test
    void remoteSwingIsHeardByDistance() {
        game.teleport(31.0, 0, 37.0, 0, 0);
        step(1);
        sounds.clear();
        game.remoteSwing(OPP, "metal", 33.0, 1.5, 37.0); // 오른쪽 2 m
        game.remoteSwing(OPP, "wood", 31.0, 1.5, 37.0 + EscapeRules.HEAR_RANGE_M + 5); // 너무 멂
        game.remoteSwing(ME, "wall", 31.0, 1.5, 36.0); // 내 것은 무시
        step(1);
        assertEquals(1, soundsStarting("swing").size(), "가까운 쪽 휘두르는 소리는 바로");
        step(8);
        List<Object[]> heard = soundsStarting("punch_");
        assertEquals(1, heard.size());
        assertEquals("punch_metal", heard.get(0)[0]);
        assertTrue((double) heard.get(0)[2] > 0.7, "가까우면 크게: " + heard.get(0)[2]);
        assertTrue((double) heard.get(0)[3] > 0.3, "오른쪽에서 들림: " + heard.get(0)[3]);
        assertEquals(2, game.takeRemoteSwings().size(), "상대 휘두르기는 멀어도 팔 몸짓에 쓴다 (내 것은 빼고)");
    }
}
