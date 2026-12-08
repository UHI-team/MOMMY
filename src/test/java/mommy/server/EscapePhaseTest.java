package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
    private EscapeMap.KeySpot key, key2;

    @BeforeEach
    void setUp() {
        phase = new EscapePhase(all::add, (from, line) -> toOthers.add(from + ">" + line), escapedCalls::incrementAndGet, 42);
        phase.setChaseEnabled(false);
        phase.start(List.of(MOM, DAD));
        key = EscapeMap.get().keySpot(phase.keySpot(0));
        key2 = EscapeMap.get().keySpot(phase.keySpot(1));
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
        assertEquals(phase.keySpot(1), m.intArg(3), "두 번째 열쇠 자리");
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
            assertEquals(p.keySpot(1), again.keySpot(1));
            assertEquals(EscapeMap.F1, EscapeMap.levelOf(EscapeMap.get().keySpot(p.keySpot(0)).y()), "0번 열쇠는 1층");
            assertEquals(EscapeMap.B1, EscapeMap.levelOf(EscapeMap.get().keySpot(p.keySpot(1)).y()), "1번 열쇠는 지하");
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
        assertEquals(Protocol.keyState(MOM, 0), all.get(all.size() - 1));
    }

    @Test
    void keyPickByIndexOnlyTakesThatKey() {
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick(1)); // 1번 열쇠(지하)는 멀다
        assertEquals(0, phase.keyHolder(0));
        assertEquals(0, phase.keyHolder(1));
        cmd(MOM, Protocol.keyPick(0));
        assertEquals(MOM, phase.keyHolder(0));
        assertTrue(phase.handle(MOM, Message.parse("KEY_PICK|7")), "없는 번호는 무시");
        assertTrue(phase.handle(MOM, Message.parse("KEY_PICK|abc")));
        assertEquals(0, phase.keyHolder(1));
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
        assertEquals(MOM, phase.keyHolder(0), "멀면 안 꽂힘");
        // 엄마가 문 앞에서: 열쇠 하나는 꽂히지만 자물쇠가 하나 더 남았다
        at(MOM, EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ() + 0.3);
        cmd(MOM, Protocol.doorOpen());
        assertEquals(EscapeRules.KEY_IN_DOOR, phase.keyHolder(0));
        assertEquals(Protocol.keyState(EscapeRules.KEY_IN_DOOR, 0), all.get(all.size() - 1));
        assertFalse(phase.isExitOpen(), "열쇠 하나로는 안 열림");
        // 아빠가 지하에서 두 번째 열쇠를 가져와 꽂으면 열린다
        at(DAD, key2.x(), key2.y(), key2.z());
        cmd(DAD, Protocol.keyPick());
        assertEquals(DAD, phase.keyHolder(1));
        at(DAD, EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ());
        cmd(DAD, Protocol.doorOpen());
        assertTrue(phase.isExitOpen());
        assertEquals(Protocol.exitState(true), all.get(all.size() - 1));
    }

    @Test
    void insertedKeyStaysWhenCaughtButHeldKeyReturns() {
        phase.setChaseEnabled(true);
        long t = 0;
        phase.tick(t);
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        at(MOM, EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ());
        cmd(MOM, Protocol.doorOpen());
        at(DAD, key2.x(), key2.y(), key2.z());
        cmd(DAD, Protocol.keyPick());
        assertEquals(EscapeRules.KEY_IN_DOOR, phase.keyHolder(0));
        assertEquals(DAD, phase.keyHolder(1));
        // 아빠가 인형 옆에 서 있다가 잡힘
        t += EscapeRules.CHASE_GRACE_MS;
        EscapeChase.Chaser rabbit = phase.chasers().stream().filter(c -> c.spawn.id() == 2).findFirst().orElseThrow();
        boolean caught = false;
        for (int i = 0; i < 400 && !caught; i++) {
            at(DAD, rabbit.x + 0.5, 0, rabbit.z);
            at(MOM, EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ());
            t += 100;
            phase.tick(t);
            caught = all.contains(Protocol.escapeCaught(DAD));
        }
        assertTrue(caught);
        assertEquals(EscapeRules.KEY_IN_DOOR, phase.keyHolder(0), "꽂은 열쇠는 그대로");
        assertEquals(0, phase.keyHolder(1), "손에 든 열쇠는 제자리로");
        assertTrue(all.contains(Protocol.keyState(0, 1)));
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
    void keyHolderLeavingReturnsKeyToANewSpot() {
        int before = phase.keySpot(0);
        at(DAD, key.x(), key.y(), key.z());
        cmd(DAD, Protocol.keyPick());
        assertEquals(DAD, phase.keyHolder());
        phase.playerLeft(DAD);
        assertEquals(0, phase.keyHolder());
        int after = phase.keySpot(0);
        assertNotEquals(before, after, "돌아간 열쇠는 다른 자리로");
        assertEquals(EscapeMap.levelOf(key.y()), EscapeMap.levelOf(EscapeMap.get().keySpot(after).y()), "같은 층");
        assertEquals(Protocol.keyMove(0, after), all.get(all.size() - 2));
        assertEquals(Protocol.keyState(0, 0), all.get(all.size() - 1));
        // 남은 엄마가 새 자리에서 다시 주울 수 있다
        EscapeMap.KeySpot moved = EscapeMap.get().keySpot(after);
        at(MOM, moved.x(), moved.y(), moved.z());
        cmd(MOM, Protocol.keyPick());
        assertEquals(MOM, phase.keyHolder());
    }

    @Test
    void lyingKeysMoveByThemselvesOnlyWhenNobodyIsNear() {
        long t = 1;
        phase.tick(t); // 다음 옮길 시각을 정한다
        int s0 = phase.keySpot(0), s1 = phase.keySpot(1);
        // 엄마가 0번 열쇠 옆에 계속 서 있으면 0번은 안 옮겨진다
        at(MOM, key.x(), key.y(), key.z());
        at(DAD, EscapeMap.START_X, 0, EscapeMap.START_Z);
        t += EscapeRules.KEY_SHUFFLE_MS + EscapeRules.KEY_SHUFFLE_JITTER_MS + 1;
        phase.tick(t);
        assertEquals(s0, phase.keySpot(0), "사람이 옆에 있으면 그대로");
        assertNotEquals(s1, phase.keySpot(1), "아무도 없는 지하 열쇠는 옮겨진다");
        assertEquals(EscapeMap.B1, EscapeMap.levelOf(EscapeMap.get().keySpot(phase.keySpot(1)).y()));
        assertTrue(all.contains(Protocol.keyMove(1, phase.keySpot(1))));
        // 엄마가 떠나면 0번도 옮겨지고, 두 열쇠가 한 자리에 겹치지 않는다
        at(MOM, EscapeMap.START_X, 0, EscapeMap.START_Z);
        phase.tick(t + 100);
        assertNotEquals(s0, phase.keySpot(0));
        assertNotEquals(phase.keySpot(0), phase.keySpot(1));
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
    // 추격: 열쇠 전(조용함) → 열쇠 뒤(광란, 박사 등장)
    // ------------------------------------------------------------------

    private long fdollCount(String kind) {
        return all.stream().filter(l -> l.startsWith(Protocol.FDOLL + "|") && (kind == null || l.split("\\|")[2].equals(kind))).count();
    }

    @Test
    void calmDollsWaitDuringGraceAndSendPositions() {
        phase.setChaseEnabled(true);
        at(MOM, 10, 0, 26);
        all.clear();
        phase.tick(1000);
        assertEquals(3, fdollCount(null), "열쇠 전에는 인형 셋");
        assertEquals(0, fdollCount(Protocol.FDOLL_DOCTOR), "박사는 아직 없음");
        EscapeChase.Chaser first = phase.chasers().stream().filter(c -> c.active).findFirst().orElseThrow();
        double x0 = first.x, z0 = first.z;
        phase.tick(1000 + EscapeRules.CHASE_GRACE_MS - 500);
        EscapeChase.Chaser again = phase.chasers().stream().filter(c -> c.spawn.id() == first.spawn.id()).findFirst().orElseThrow();
        assertEquals(x0, again.x, 1e-9, "둘러볼 시간에는 안 움직임");
        assertEquals(z0, again.z, 1e-9);
    }

    @Test
    void eachKeyWakesTheBuildingOneStageAndSecondBringsDoctor() {
        phase.setChaseEnabled(true);
        long t = 0;
        phase.tick(t);
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        all.clear();
        t += EscapeRules.FRENZY_DELAY_MS - 200;
        phase.tick(t);
        assertEquals(3, fdollCount(null), "연출 동안은 아직 인형 셋");
        all.clear();
        t += 400;
        at(MOM, key.x(), key.y(), key.z());
        phase.tick(t);
        assertEquals(1, phase.chase().stage(), "열쇠 하나 → 깨어남");
        assertEquals(0, fdollCount(Protocol.FDOLL_DOCTOR), "박사는 아직");
        assertTrue(fdollCount(null) > 3, "인형이 늘어남: " + fdollCount(null));
        assertFalse(phase.chase().isFrenzy());
        // 두 번째 열쇠 → 광란 (박사)
        at(DAD, key2.x(), key2.y(), key2.z());
        cmd(DAD, Protocol.keyPick());
        all.clear();
        t += EscapeRules.FRENZY_DELAY_MS + 200;
        at(DAD, key2.x(), key2.y(), key2.z());
        phase.tick(t);
        assertEquals(1, fdollCount(Protocol.FDOLL_DOCTOR), "박사 등장");
        assertEquals(EscapeMap.get().chaserSpawns().size(), fdollCount(null), "인형이 모두 나옴");
        assertTrue(phase.chase().isFrenzy());
        EscapeChase.Chaser doctor = phase.chasers().stream().filter(EscapeChase.Chaser::isDoctor).findFirst().orElseThrow();
        int lv = doctor.level();
        int len = phase.chase().findPath(lv, doctor.x, doctor.z, lv, lv == EscapeMap.levelOf(key2.y()) ? key2.x() : key.x(),
                lv == EscapeMap.levelOf(key2.y()) ? key2.z() : key.z(), true).size();
        assertTrue(len >= 6, "열쇠 든 사람 바로 옆에 나타나지 않음: " + len);
    }

    @Test
    void doctorFollowsKeyHolderDownTheStairsAndCatches() {
        phase.setChaseEnabled(true);
        long t = 0;
        phase.tick(t);
        // 아빠가 1층에서 열쇠를 집었다고 치고(서버 시험용으로 열쇠 자리 근처에 세운 뒤) 지하 작업실로 가 있다
        at(DAD, key.x(), key.y(), key.z());
        cmd(DAD, Protocol.keyPick());
        at(DAD, key2.x(), key2.y(), key2.z());
        cmd(DAD, Protocol.keyPick());
        t = EscapeRules.CHASE_GRACE_MS + EscapeRules.FRENZY_DELAY_MS + 100;
        boolean caught = false;
        java.util.Set<Integer> levelsSeen = new java.util.HashSet<>();
        for (int i = 0; i < 1500 && !caught; i++) {
            at(DAD, 14.0, EscapeMap.B1_FLOOR, 35.5); // 지하 작업실 한가운데에 가만히
            at(MOM, 3.0, 0, 27.0);                  // 엄마는 1층 홀 구석
            t += 100;
            phase.tick(t);
            phase.chasers().stream().filter(EscapeChase.Chaser::isDoctor).filter(c -> c.active).forEach(c -> levelsSeen.add(c.level()));
            caught = all.contains(Protocol.escapeCaught(DAD));
        }
        assertTrue(caught, "박사(또는 인형)가 지하까지 쫓아와 잡는다");
        assertEquals(0, phase.keyHolder(0), "열쇠는 제자리로");
        assertEquals(0, phase.keyHolder(1));
        assertTrue(all.contains(Protocol.keyState(0, 0)));
        assertTrue(all.contains(Protocol.keyState(0, 1)));
        assertTrue(all.stream().anyMatch(l -> l.startsWith("FDOLL|1|" + EscapeRules.FDOLL_GONE)), "광란이 끝나 박사를 치움");
        assertFalse(phase.chase().isFrenzy());
    }

    @Test
    void afterCatchNobodyIsCaughtAgainDuringScare() {
        phase.setChaseEnabled(true);
        long t = 0;
        phase.tick(t);
        t += EscapeRules.CHASE_GRACE_MS;
        EscapeChase.Chaser rabbit = phase.chasers().stream().filter(c -> c.spawn.id() == 2).findFirst().orElseThrow();
        boolean caught = false;
        for (int i = 0; i < 400 && !caught; i++) {
            at(MOM, rabbit.spawn.x() + 1.5, 0, rabbit.spawn.z()); // 토끼 인형 바로 옆
            t += 100;
            phase.tick(t);
            caught = all.contains(Protocol.escapeCaught(MOM));
        }
        assertTrue(caught, "인형 옆에 서 있으면 잡힘");
        long count = all.stream().filter(l -> l.startsWith("ESCAPE_CAUGHT")).count();
        for (int i = 0; i < (EscapeRules.CAUGHT_SCARE_MS + EscapeRules.AFTER_CAUGHT_REST_MS) / 100 - 2; i++) {
            at(MOM, rabbit.spawn.x() + 0.3, 0, rabbit.spawn.z());
            t += 100;
            phase.tick(t);
        }
        assertEquals(count, all.stream().filter(l -> l.startsWith("ESCAPE_CAUGHT")).count(), "점프스케어·쉬는 동안 또 안 잡힘");
    }

    @Test
    void jumpingOrStandingOnPropsDoesNotAvoidCatch() {
        // 점프 꼭대기(+0.55)나 상자 위에서 뛴 높이(+1.75)여도 같은 층이면 잡힌다
        phase.setChaseEnabled(true);
        long t = 0;
        phase.tick(t);
        t += EscapeRules.CHASE_GRACE_MS;
        EscapeChase.Chaser rabbit = phase.chasers().stream().filter(c -> c.spawn.id() == 2).findFirst().orElseThrow();
        boolean caught = false;
        double[] heights = {EscapeRules.JUMP_HEIGHT, 1.2 + EscapeRules.JUMP_HEIGHT};
        for (int i = 0; i < 400 && !caught; i++) {
            at(MOM, rabbit.spawn.x() + 1.5, heights[i % 2], rabbit.spawn.z());
            t += 100;
            phase.tick(t);
            caught = all.contains(Protocol.escapeCaught(MOM));
        }
        assertTrue(caught, "점프로 잡힘을 피할 수 없음");
    }

    @Test
    void swingIsRelayedToOthersOnly() {
        at(MOM, 31.0, 0, 37.0);
        toOthers.clear();
        cmd(MOM, Protocol.fswing("wood", 31.2, 1.5, 36.0));
        assertEquals(List.of(MOM + ">" + Protocol.relayFswing(MOM, "wood", 31.2, 1.5, 36.0)), toOthers);
        assertEquals(1, all.size(), "모두에게는 안 감 (ESCAPE_START 만)");
        Message m = Message.parse(toOthers.get(0).substring(2));
        assertEquals(Protocol.FSWING, m.command());
        assertEquals(MOM, m.intArg(0));
        assertEquals("wood", m.arg(1));
        assertEquals(36.0, m.doubleArg(4), 1e-3);
    }

    @Test
    void strangeOrTooFrequentSwingsAreDropped() {
        long[] clock = {1000};
        phase.setClock(() -> clock[0]);
        cmd(MOM, Protocol.fswing("wall", 31, 1.5, 36));            // 아직 FSTATE 가 없음
        at(MOM, 31.0, 0, 37.0);
        toOthers.clear();
        cmd(MOM, Protocol.fswing("laser", 31, 1.5, 36));           // 모르는 분류
        cmd(MOM, Protocol.fswing("wall", 50, 1.5, 36));            // 주먹이 닿을 수 없는 먼 곳
        assertTrue(phase.handle(MOM, Message.parse("FSWING|wall|NaN|1|2")));
        assertTrue(phase.handle(MOM, Message.parse("FSWING|wall")));  // 값이 모자람
        assertTrue(toOthers.isEmpty(), "이상한 휘두르기는 버림: " + toOthers);
        cmd(MOM, Protocol.fswing(EscapeRules.SWING_NONE, 31, 1.5, 36));
        clock[0] += EscapeRules.SWING_RELAY_MIN_MS - 1;
        cmd(MOM, Protocol.fswing("wall", 31, 1.5, 36));            // 너무 잦음
        assertEquals(1, toOthers.size());
        clock[0] += 1;
        cmd(MOM, Protocol.fswing("wall", 31, 1.5, 36));
        assertEquals(2, toOthers.size(), "간격이 지나면 다시 중계");
        // 단계 밖 사람·끝난 뒤는 무시
        cmd(9, Protocol.fswing("wall", 31, 1.5, 36));
        assertEquals(2, toOthers.size());
    }

    @Test
    void calmDollsDoNotSeePlayerOnOtherFloor() {
        phase.setChaseEnabled(true);
        long t = 0;
        phase.tick(t);
        t += EscapeRules.CHASE_GRACE_MS;
        for (int i = 0; i < 100; i++) {
            at(MOM, 35.0, EscapeMap.F1_FLOOR, 13.5); // 1층 북쪽 복도, 지하 인형 창고 바로 위
            at(DAD, 40.0, EscapeMap.F1_FLOOR, 13.5);
            t += 100;
            phase.tick(t);
        }
        for (EscapeChase.Chaser c : phase.chasers()) {
            if (c.active && c.level() == EscapeMap.B1) assertEquals(EscapeChase.Mode.WANDER, c.mode, "지하 인형은 위층 사람을 못 봄");
        }
    }

    @Test
    void doctorPathUsesStairsBetweenFloors() {
        EscapeChase chase = phase.chase();
        List<int[]> path = chase.findPath(EscapeMap.F1, 49.5, 7.5, EscapeMap.B1, 13.5, 33.5, true); // 박사 방 → 지하 작업실
        assertFalse(path.isEmpty());
        assertTrue(path.stream().anyMatch(c -> EscapeMap.get().zone(c[0], c[1], c[2]) == EscapeMap.Zone.STAIR), "계단을 지난다");
        assertEquals(EscapeMap.B1, path.get(path.size() - 1)[0]);
        // 인형은 계단을 못 써서 길이 없다
        assertTrue(chase.findPath(EscapeMap.F1, 49.5, 7.5, EscapeMap.B1, 13.5, 33.5, false).isEmpty());
    }

    @Test
    void pathFindingGoesAroundWalls() {
        EscapeChase chase = phase.chase();
        List<int[]> path = chase.findPath(EscapeMap.F1, 49.5, 7.5, EscapeMap.F1, 20.5, 30.5, false); // 박사 방 → 홀
        assertFalse(path.isEmpty());
        for (int[] c : path) assertTrue(chase.isFree(c[0], c[1], c[2]));
        int[] last = path.get(path.size() - 1);
        assertTrue(Math.abs(last[1] - 20) <= 2 && Math.abs(last[2] - 30) <= 2);
    }

    private void openDoorByMom() {
        at(MOM, key.x(), key.y(), key.z());
        cmd(MOM, Protocol.keyPick());
        at(MOM, key2.x(), key2.y(), key2.z());
        cmd(MOM, Protocol.keyPick());
        at(MOM, EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ());
        cmd(MOM, Protocol.doorOpen());
        assertTrue(phase.isExitOpen());
    }
}
