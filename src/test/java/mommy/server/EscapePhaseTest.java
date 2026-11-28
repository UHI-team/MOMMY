package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/**
 * 3D 탈출 서버 판정 (EscapePhase): 열쇠 거리, 든 사람만 문 열기, 둘 다 출구일 때만 탈출, 나감 처리, 추격.
 * Room 없이 보내기 함수만 꽂아서 시험한다. (담당: 이성수)
 */
class EscapePhaseTest {

    private static final int MOM = 1, DAD = 2;

    private final List<String> all = new ArrayList<>();
    private final List<String> toOthers = new ArrayList<>();
    private final AtomicInteger escapedCalls = new AtomicInteger();
    private EscapePhase phase;
    private EscapeMap.KeySpot key;

    @BeforeEach
    void setUp() {
        phase = new EscapePhase(all::add, (from, line) -> toOthers.add(from + ">" + line), escapedCalls::incrementAndGet, 42);
        phase.setChaseEnabled(false);
        phase.start(List.of(MOM, DAD));
        key = EscapeMap.get().keySpot(phase.keySpot());
    }

    private void at(int player, double x, double y, double z) {
        assertTrue(phase.handle(player, Message.parse(Protocol.fstate(new FpsState(x, y, z, 0, 0)))));
    }

    private void cmd(int player, String line) {
        assertTrue(phase.handle(player, Message.parse(line)));
    }

    @Test
    void startSendsEscapeStartWithKeySpot() {
        assertEquals(1, all.size());
        Message m = Message.parse(all.get(0));
        assertEquals(Protocol.ESCAPE_START, m.command());
        assertEquals(phase.keySpot(), m.intArg(0));
        assertEquals(EscapeMap.START_X, m.doubleArg(1), 1e-3);
        assertEquals(EscapeMap.START_Z, m.doubleArg(2), 1e-3);
        assertTrue(phase.isRunning());
        assertEquals(0, phase.keyHolder());
    }

    @Test
    void keySpotIsRandomButReproducibleBySeed() {
        java.util.Set<Integer> spots = new java.util.HashSet<>();
        for (long seed = 0; seed < 40; seed++) {
            EscapePhase p = new EscapePhase(l -> { }, (a, b) -> { }, () -> { }, seed);
            p.start(List.of(MOM, DAD));
            spots.add(p.keySpot());
            EscapePhase again = new EscapePhase(l -> { }, (a, b) -> { }, () -> { }, seed);
            again.start(List.of(MOM, DAD));
            assertEquals(p.keySpot(), again.keySpot());
        }
        assertTrue(spots.size() >= 5, "여러 자리에서 골라야 함: " + spots);
    }

    @Test
    void fstateIsRelayedOnlyToOthers() {
        at(MOM, 10, 0, 20);
        assertEquals(1, toOthers.size());
        assertTrue(toOthers.get(0).startsWith(MOM + ">FSTATE|" + MOM + "|10.000|"));
        assertEquals(1, all.size(), "모두에게는 안 감");
    }

    @Test
    void strangeFstateIsDropped() {
        at(MOM, 999, 0, 20);                                       // 맵 밖
        assertTrue(phase.handle(MOM, Message.parse("FSTATE|NaN|0|1|0|0")));
        assertTrue(phase.handle(MOM, Message.parse("FSTATE|abc")));  // 값이 모자람
        assertTrue(toOthers.isEmpty());
    }

    @Test
    void otherCommandsAreNotHandled() {
        assertFalse(phase.handle(MOM, Message.parse("CHAT|안녕")));
        assertFalse(phase.handle(MOM, Message.parse(Protocol.climbStart())));
    }

    @Test
    void keyPickNeedsToBeClose() {
        at(MOM, key.x() + EscapeRules.KEY_PICK_RADIUS + 0.5, key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        assertEquals(0, phase.keyHolder(), "멀면 못 주움");

        at(MOM, key.x() + 1.0, key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        assertEquals(MOM, phase.keyHolder());
        assertEquals(Protocol.keyState(MOM), all.get(all.size() - 1));
    }

    @Test
    void keyPickNeedsSameFloor() {
        double otherFloor = EscapeMap.levelOf(key.y()) == EscapeMap.F1 ? EscapeMap.B1_FLOOR : EscapeMap.F1_FLOOR;
        at(MOM, key.x(), otherFloor, key.z());
        cmd(MOM, Protocol.keyPick());
        assertEquals(0, phase.keyHolder(), "바로 위·아래층이면 못 주움");
    }

    @Test
    void keyPickWithoutAnyFstateIsIgnored() {
        cmd(MOM, Protocol.keyPick());
        assertEquals(0, phase.keyHolder());
    }

    @Test
    void secondPlayerCannotTakeHeldKey() {
        at(MOM, key.x(), key.y(), key.z());
        at(DAD, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        int before = all.size();
        cmd(DAD, Protocol.keyPick());
        assertEquals(MOM, phase.keyHolder());
        assertEquals(before, all.size(), "아무 메시지도 안 감");
    }

    @Test
    void onlyKeyHolderCanOpenDoorAndOnlyNearIt() {
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        // 아빠는 열쇠가 없다
        at(DAD, EscapeMap.doorX() - 1, 0, EscapeMap.doorZ());
        cmd(DAD, Protocol.doorOpen());
        assertFalse(phase.isExitOpen());
        // 엄마가 멀리서
        at(MOM, EscapeMap.doorX() - 6, 0, EscapeMap.doorZ());
        cmd(MOM, Protocol.doorOpen());
        assertFalse(phase.isExitOpen());
        // 엄마가 문 앞에서
        at(MOM, EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ() + 0.3);
        cmd(MOM, Protocol.doorOpen());
        assertTrue(phase.isExitOpen());
        assertEquals(Protocol.exitState(true), all.get(all.size() - 1));
    }

    @Test
    void doorCannotBeOpenedFromBasementBelow() {
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        at(MOM, EscapeMap.doorX() - 0.8, EscapeMap.B1_FLOOR, EscapeMap.doorZ());
        cmd(MOM, Protocol.doorOpen());
        assertFalse(phase.isExitOpen());
    }

    @Test
    void escapesOnlyWhenBothAreInExitZone() {
        openDoorByMom();
        double ex = EscapeMap.EXIT_ZONE.centerX(), ez = EscapeMap.EXIT_ZONE.centerZ();
        at(MOM, ex, 0, ez);
        assertEquals(0, escapedCalls.get(), "한 사람만 나가면 아직");
        assertTrue(phase.escapedPlayers().contains(MOM));
        at(DAD, ex + 0.5, 0, ez);
        assertEquals(1, escapedCalls.get());
        assertTrue(phase.isFinished());
        // 끝난 뒤 더 와도 다시 부르지 않는다
        at(DAD, ex, 0, ez);
        assertEquals(1, escapedCalls.get());
    }

    @Test
    void exitZoneDoesNotCountBeforeDoorOpens() {
        double ex = EscapeMap.EXIT_ZONE.centerX(), ez = EscapeMap.EXIT_ZONE.centerZ();
        at(MOM, ex, 0, ez);
        at(DAD, ex, 0, ez);
        assertEquals(0, escapedCalls.get());
        assertTrue(phase.escapedPlayers().isEmpty());
    }

    @Test
    void keyHolderLeavingReturnsKey() {
        at(DAD, key.x(), key.y(), key.z());
        cmd(DAD, Protocol.keyPick());
        assertEquals(DAD, phase.keyHolder());
        phase.playerLeft(DAD);
        assertEquals(0, phase.keyHolder());
        assertEquals(Protocol.keyState(0), all.get(all.size() - 1));
        // 남은 엄마가 다시 주울 수 있다
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        assertEquals(MOM, phase.keyHolder());
    }

    @Test
    void leavingWhileOtherIsOutsideFinishes() {
        openDoorByMom();
        at(MOM, EscapeMap.EXIT_ZONE.centerX(), 0, EscapeMap.EXIT_ZONE.centerZ());
        assertEquals(0, escapedCalls.get());
        phase.playerLeft(DAD); // 아빠가 끊김 → 남은 사람이 모두 밖
        assertEquals(1, escapedCalls.get());
    }

    @Test
    void messagesAfterLeavingAreIgnored() {
        phase.playerLeft(MOM);
        at(MOM, 10, 0, 20);
        assertTrue(toOthers.isEmpty());
        phase.playerLeft(MOM); // 두 번 나가도 괜찮다
    }

    @Test
    void restartResetsEverything() {
        openDoorByMom();
        phase.start(List.of(MOM, DAD));
        assertEquals(0, phase.keyHolder());
        assertFalse(phase.isExitOpen());
        assertTrue(phase.isRunning());
        assertTrue(phase.escapedPlayers().isEmpty());
    }

    // ------------------------------------------------------------------
    // 2단계: 추격
    // ------------------------------------------------------------------

    @Test
    void chasersWaitDuringGraceAndSendPositions() {
        phase.setChaseEnabled(true);
        at(MOM, 10, 0, 26);
        all.clear();
        phase.tick(1000);
        long dolls = all.stream().filter(l -> l.startsWith(Protocol.FDOLL + "|")).count();
        assertEquals(EscapeMap.get().chaserSpawns().size(), dolls);
        EscapeChase.Chaser doctor = phase.chasers().get(0);
        double x0 = doctor.x, z0 = doctor.z;
        phase.tick(1000 + EscapeRules.CHASE_GRACE_MS - 500);
        assertEquals(x0, phase.chasers().get(0).x, 1e-9, "둘러볼 시간에는 안 움직임");
        assertEquals(z0, phase.chasers().get(0).z, 1e-9);
    }

    @Test
    void doctorChasesAndCatchesVisiblePlayerThenEveryoneResets() {
        phase.setChaseEnabled(true);
        // 엄마가 열쇠를 들고, 박사가 있는 사장실에 서 있다 (박사 출발 자리 38.5, 6.5)
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        long t = 0;
        phase.tick(t); // 시작 시각
        t += EscapeRules.CHASE_GRACE_MS;
        boolean caught = false;
        for (int i = 0; i < 200 && !caught; i++) {
            at(MOM, 36.0, 0, 7.5);
            at(DAD, 10, 0, 26);
            t += 100;
            phase.tick(t);
            caught = all.contains(Protocol.escapeCaught(MOM));
        }
        assertTrue(caught, "같은 방에 서 있으면 박사에게 잡힌다");
        assertEquals(0, phase.keyHolder(), "열쇠는 제자리로");
        assertTrue(all.contains(Protocol.keyState(0)));
        // 잡힌 뒤 잠깐은 아무도 움직이지 않는다
        EscapeChase.Chaser doctor = phase.chasers().get(0);
        assertEquals(38.5, doctor.x, 1e-9);
        int before = (int) all.stream().filter(l -> l.startsWith("ESCAPE_CAUGHT")).count();
        for (int i = 0; i < 10; i++) {
            at(MOM, 38.5, 0, 6.5);
            t += 100;
            phase.tick(t);
        }
        assertEquals(before, all.stream().filter(l -> l.startsWith("ESCAPE_CAUGHT")).count(), "점프스케어 동안 또 안 잡힘");
    }

    @Test
    void chasersDoNotFollowPlayerOnOtherFloor() {
        phase.setChaseEnabled(true);
        long t = 0;
        phase.tick(t);
        t += EscapeRules.CHASE_GRACE_MS;
        for (int i = 0; i < 100; i++) {
            at(MOM, 19.0, EscapeMap.F1_FLOOR, 18.0); // 1층 홀, 지하 인형 창고 바로 위
            at(DAD, 19.0, EscapeMap.F1_FLOOR, 19.0);
            t += 100;
            phase.tick(t);
        }
        for (EscapeChase.Chaser c : phase.chasers()) {
            if (c.level() == EscapeMap.B1) assertEquals(EscapeChase.Mode.WANDER, c.mode, "지하 인형은 위층 사람을 못 봄");
        }
    }

    @Test
    void pathFindingGoesAroundWalls() {
        EscapeChase chase = phase.chase();
        List<int[]> path = chase.findPath(EscapeMap.F1, 38.5, 6.5, 10.5, 20.5); // 사장실 → 홀
        assertFalse(path.isEmpty());
        for (int[] c : path) assertTrue(chase.isFree(EscapeMap.F1, c[0], c[1]));
        int[] last = path.get(path.size() - 1);
        assertTrue(Math.abs(last[0] - 10) <= 2 && Math.abs(last[1] - 20) <= 2);
    }

    private void openDoorByMom() {
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        at(MOM, EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ());
        cmd(MOM, Protocol.doorOpen());
        assertTrue(phase.isExitOpen());
    }
}
