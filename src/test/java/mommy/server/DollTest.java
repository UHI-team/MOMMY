package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.SceneId;

/**
 * 박사의 인형 추격 테스트 (12주차, 예전 THREAT 를 대체).
 *   - 둘 다 45초 동안 1m 도 못 올라가면 더 낮은 사람(정상 도착자 제외) 8m 아래에 인형
 *   - 종류·빠르기는 쫓는 사람의 구간(도착한 체크포인트 수)
 *   - 지형을 무시하고 목표의 최신 위치로 똑바로 다가감, 0.9m 안 → MASH_START, 14m 넘게 멀어짐 → ESCAPED
 *   - 구간 0 은 한 번에 하나, 사라진 뒤 20초 쿨다운, 컷신 중엔 멈춤
 *   - 대개편: 구간이 높을수록 정체 문턱·쿨다운이 짧고 한 번에 여러 마리 (아래 "여러 마리" 시험)
 *
 * 45초를 실제로 기다릴 수는 없으니 서버 타이머를 끄고, 방의 tick(now) 를 테스트가 직접 부르면서
 * now 에 미래 시각을 넣는다. 그래서 sleep 없이 바로 끝나고 결과도 항상 같다.
 * 실제 타이머로 인형이 오는지는 DollRealTimerTest 에서 본다.
 *
 * 담당: 서버팀
 */
class DollTest extends ServerTestBase {

    static final long IDLE_MS = GameConfig.THREAT_IDLE_SECONDS * 1000L;
    static final long COOLDOWN_MS = GameConfig.THREAT_COOLDOWN_SECONDS * 1000L;

    private TestClient a;
    private TestClient b;
    private Room room;

    @Override
    protected boolean runTimer() {
        return false; // tick 은 테스트가 직접 부른다
    }

    /** 등반 시작, a 는 (2,10), b 는 (4,3) → b 가 더 낮다 */
    private void climbWithPositions() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startClimbing(a, b);
        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 4.0, 3.0);
        room = room();
    }

    /** DOLL|id|종류|x|y|목표 확인 (좌표는 소수 셋째 자리까지) */
    static void assertDoll(Message m, int id, String kind, double x, double y, int target) {
        assertEquals(Protocol.DOLL, m.command(), "DOLL 이어야 함: " + m);
        assertEquals(id, m.intArg(0), "인형 번호");
        // 12주차: 인형 종류는 나올 때마다 넷 중 무작위 (kind 는 예전 구간별 종류, 참고용)
        assertTrue(java.util.List.of(GameConfig.DOLL_KINDS).contains(m.arg(1)), "인형 종류: " + m.arg(1));
        assertEquals(x, m.doubleArg(2), 1e-3, "x");
        assertEquals(y, m.doubleArg(3), 1e-3, "y");
        assertEquals(target, m.intArg(4), "쫓는 사람");
    }

    /** 지금까지 a 에게 DOLL 이 왔는지 */
    private boolean dollArrived() throws Exception {
        return a.sync().stream().anyMatch(m -> m.is(Protocol.DOLL));
    }

    @Test
    void dollAppearsBelowLowerPlayerAfterIdleTime() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t); // 기준 높이 잡기
        room.tick(t + IDLE_MS - 1000);
        assertFalse(dollArrived(), "정체 시간 전에는 없음");

        room.tick(t + IDLE_MS + 10);
        for (TestClient c : new TestClient[] {a, b}) { // 두 사람 모두에게, b 의 8m 아래, 구간 0 = RABBIT
            assertDoll(c.next(), 1, "RABBIT", 4.0, -5.0, b.id);
        }
        assertTrue(a.sync().stream().noneMatch(m -> m.is(Protocol.THREAT)), "예전 THREAT 는 더 안 보냄");
    }

    @Test
    void climbingOneMeterResetsIdleTimer() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);

        moveTo(b, a, 4.0, 4.5); // b 가 1.5m 올라감
        room.tick(t + IDLE_MS + 10); // 오래 지났지만 방금 누군가 올라갔으니 정체 시간을 다시 잰다
        assertFalse(dollArrived());

        room.tick(t + 2 * IDLE_MS + 20); // 그 뒤로 다시 정체 시간이 지나면 나온다
        assertDoll(a.waitFor(Protocol.DOLL), 1, "RABBIT", 4.0, 4.5 - GameConfig.DOLL_SPAWN_BELOW_M, b.id);
    }

    @Test
    void smallMovesDoNotCountAsClimbing() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);

        moveTo(b, a, 4.0, 3.8); // 0.8m 는 "올라갔다"로 치지 않는다
        room.tick(t + IDLE_MS + 10);
        a.waitFor(Protocol.DOLL);
    }

    @Test
    void summitPlayerIsNotChased() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);

        // 아래에 있던 b 가 정상 도착 처리 → 판정 대상에서 빠지고 a 를 쫓는다
        b.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        a.waitFor(Protocol.CHECKPOINT);
        room.tick(t + IDLE_MS + 10);
        assertDoll(a.waitFor(Protocol.DOLL), 1, "RABBIT", 2.0, 2.0, a.id);
    }

    @Test
    void kindSpeedAndMashCountFollowTargetSection() throws Exception {
        climbWithPositions();
        b.send(Protocol.checkpoint(1));
        b.send(Protocol.checkpoint(2)); // b 만 체크포인트 2 → 구간 2 (a 는 0 이라 스토리 없음)
        a.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == 2);
        b.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == 2);

        long t = Room.now();
        room.tick(t);
        // 무리 구간 2 (b) → 정체 문턱 45 × 0.65 ≈ 29초, 두 마리: 1번은 더 낮은 b(구간 2), 2번은 a(구간 0)
        long spawn = t + GameRules.dollIdleMs(IDLE_MS, 2) + 10;
        room.tick(spawn);
        assertDoll(a.next(), 1, "SLICE", 4.0, -5.0, b.id);
        assertDoll(a.next(), 2, "RABBIT", 2.0, 2.0, a.id);

        room.tick(spawn + 1000); // 1번: 빠르기 1.0 + 0.5 × 2 = 2.0 m/s → 1초에 2.0m, 2번: 구간 0 → 1.0m
        assertDoll(a.next(), 1, "SLICE", 4.0, -5.0 + 2.0, b.id);
        assertDoll(a.next(), 2, "RABBIT", 2.0, 3.0, a.id);

        room.tick(spawn + 4_000); // 1번이 먼저 b 에 닿음. 필요 연타 = 구간 2 → 60
        a.next(); // 1번 마지막 위치
        assertEquals("MASH_START|1|" + b.id + "|" + GameRules.mashRequired(2) + "|" + GameConfig.MASH_DURATION_MS,
                a.next().raw());
    }

    /** DOLL 의 덤벼들기 상태(덧붙임 값) 확인 */
    static void assertMode(Message m, String mode) {
        assertEquals(mode, m.argOr(5, ""), "인형 상태: " + m);
    }

    /** 인형이 (10, 3)의 b 에게 다가와 2.5m 앞에서 멈춰 떨기 시작할 때까지 (b 는 (4,3) → (10,3) 으로 옮김). 떨기 시작 시각 */
    private long dollUpToWindup() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);
        long spawn = t + IDLE_MS + 10;
        room.tick(spawn);
        assertDoll(a.next(), 1, "RABBIT", 4.0, -5.0, b.id);

        // b 가 옆으로 움직임 → 인형은 최신 위치(10, 3)로 똑바로: 방향 (6, 8)/10, 1초에 1.0m
        moveTo(b, a, 10.0, 3.0);
        room.tick(spawn + 1000);
        Message m = a.next();
        assertDoll(m, 1, "RABBIT", 4.0 + 0.6, -5.0 + 0.8, b.id);
        assertMode(m, Protocol.DOLL_CHASE);

        room.tick(spawn + 7_000); // 6m 더 → 남은 거리 3.0m (아직 쫓는 중)
        m = a.next();
        assertDoll(m, 1, "RABBIT", 10.0 - 1.8, 3.0 - 2.4, b.id);
        assertMode(m, Protocol.DOLL_CHASE);

        long windup = spawn + 7_500; // 0.5m 더 → 남은 거리 2.5m ≤ DOLL_LUNGE_RANGE_M → 멈춰 떪 (b 자리를 노림)
        room.tick(windup);
        m = a.next();
        assertDoll(m, 1, "RABBIT", 10.0 - 1.5, 3.0 - 2.0, b.id);
        assertMode(m, Protocol.DOLL_WINDUP);
        room.tick(windup + GameConfig.DOLL_WINDUP_MS - 1); // 떠는 동안은 제자리
        m = a.next();
        assertDoll(m, 1, "RABBIT", 8.5, 1.0, b.id);
        assertMode(m, Protocol.DOLL_WINDUP);
        expectNothing(a);
        return windup;
    }

    @Test
    void dollStopsThenLungesAndCatchesWhenYouStayStill() throws Exception {
        long windup = dollUpToWindup();
        long lunge = windup + GameConfig.DOLL_WINDUP_MS;
        room.tick(lunge); // 덤벼들기 시작
        assertMode(a.next(), Protocol.DOLL_LUNGE);

        // 그대로 있으면 0.3초 동안 2.7m 덤벼든 길이 b 를 지나감 → 붙잡힘
        room.tick(lunge + 300);
        Message m = a.next();
        assertDoll(m, 1, "RABBIT", 8.5 + 0.6 * 2.7, 1.0 + 0.8 * 2.7, b.id);
        assertMode(m, Protocol.DOLL_LUNGE);
        String mashStart = "MASH_START|1|" + b.id + "|" + GameRules.mashRequired(0) + "|"
                + GameConfig.MASH_DURATION_MS; // 구간 0 → 30번
        assertEquals(mashStart, a.next().raw());
        assertEquals(mashStart, b.waitFor(Protocol.MASH_START).raw());

        // 연타 중에는 인형이 붙잡은 사람에게 붙어 다니고, 새 인형은 나오지 않는다
        moveTo(b, a, 11.0, 3.0);
        room.tick(lunge + 400);
        assertDoll(a.next(), 1, "RABBIT", 11.0, 3.0, b.id);
    }

    @Test
    void dodgingTheLungeSendsTheDollAwayWithoutMash() throws Exception {
        long windup = dollUpToWindup();
        // 떠는 동안 옆으로 1.8m 비킴 (덤벼드는 방향 (0.6, 0.8) 에 수직)
        moveTo(b, a, 11.5, 2.0);
        long lunge = windup + GameConfig.DOLL_WINDUP_MS;
        room.tick(lunge);
        assertMode(a.next(), Protocol.DOLL_LUNGE);

        // 노린 자리(10,3)를 지나 1.5m 더 = 4.0m 를 0.5초 안에 끝까지 → 빗나감 → 물러감 (연타 없음)
        room.tick(lunge + 500);
        String gone = "DOLL_GONE|1|" + Protocol.GONE_ESCAPED + "|" + Protocol.GONE_DODGED;
        assertEquals(gone, a.next().raw());
        assertEquals(gone, b.waitFor(Protocol.DOLL_GONE).raw());
        expectNothing(a);

        // 물러간 뒤 쉬는 시간 동안은 새 인형이 안 나온다
        room.tick(lunge + 500 + COOLDOWN_MS - 100);
        assertFalse(dollArrived(), "쉬는 시간에 인형이 나옴");
    }

    @Test
    void jumpingUpDodgesToo() throws Exception {
        long windup = dollUpToWindup();
        moveTo(b, a, 9.0, 5.5); // 떠는 동안 위로 뛰어오름
        long lunge = windup + GameConfig.DOLL_WINDUP_MS;
        room.tick(lunge);
        assertMode(a.next(), Protocol.DOLL_LUNGE);
        room.tick(lunge + 500);
        assertEquals("DOLL_GONE|1|" + Protocol.GONE_ESCAPED + "|" + Protocol.GONE_DODGED, a.next().raw());
    }

    @Test
    void dollGivesUpWhenTargetGetsFarThenCooldown() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);
        long spawn = t + IDLE_MS + 10;
        room.tick(spawn);
        a.waitFor(Protocol.DOLL);
        b.waitFor(Protocol.DOLL);

        // b 가 옆으로 멀리 (올라간 건 아님) → 인형과 14m 넘게 떨어짐 → 도망 성공
        moveTo(b, a, 20.0, 3.0);
        long escaped = spawn + 100;
        room.tick(escaped);
        for (TestClient c : new TestClient[] {a, b}) {
            assertEquals(Protocol.DOLL, c.next().command());
            assertEquals("DOLL_GONE|1|" + Protocol.GONE_ESCAPED, c.next().raw());
        }

        // 여전히 아무도 못 올라갔지만, 사라진 뒤 20초 쿨다운 동안은 안 나온다
        room.tick(escaped + COOLDOWN_MS - 100);
        assertFalse(dollArrived(), "쿨다운 중에 인형이 나옴");
        room.tick(escaped + COOLDOWN_MS);
        assertDoll(a.next(), 2, "RABBIT", 20.0, -5.0, b.id); // 다음 인형은 2번
    }

    @Test
    void storyCutsceneSendsDollAwayAndStopsTimer() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);
        room.tick(t + IDLE_MS + 10);
        a.waitFor(Protocol.DOLL);
        b.waitFor(Protocol.DOLL);

        // 쫓기는 중에 둘 다 체크포인트 1 → 인형은 물러가고 스토리
        a.send(Protocol.checkpoint(1));
        a.waitFor(Protocol.CHECKPOINT);
        b.send(Protocol.checkpoint(1));
        for (TestClient c : new TestClient[] {a, b}) {
            c.waitFor(Protocol.CHECKPOINT, m -> m.intArg(0) == b.id);
            assertEquals("DOLL_GONE|1|" + Protocol.GONE_ESCAPED, c.next().raw());
            assertScene(c.next(), SceneId.STORY_1);
        }

        room.tick(t + 10 * IDLE_MS); // 컷신 중에는 아무리 지나도 없음
        assertFalse(dollArrived(), "컷신 중에 인형이 나옴");

        finishSceneAndClimb(SceneId.STORY_1, a, b);
        long resumed = Room.now();
        long idle1 = GameRules.dollIdleMs(IDLE_MS, 1); // 이제 구간 1 → 문턱 36초
        room.tick(resumed + idle1 - 1000); // CLIMB_START 때 기준 시간을 다시 잡았으므로 아직
        assertFalse(dollArrived(), "재개 직후 바로 인형이 나옴");
        room.tick(resumed + idle1 + 10);
        assertDoll(a.waitFor(Protocol.DOLL), 2, "PORCELAIN", 4.0, -5.0, b.id); // 구간 1: 두 마리 중 첫째(b 아래)
        assertDoll(a.next(), 3, "RABBIT", 2.0, 2.0, a.id);                       // 둘째는 a 를 따로 쫓음
    }

    @Test
    void targetReachingSummitEscapes() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);
        room.tick(t + IDLE_MS + 10);
        a.waitFor(Protocol.DOLL);
        b.waitFor(Protocol.DOLL);

        b.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX)); // 쫓기던 b 가 정상에 닿음
        for (TestClient c : new TestClient[] {a, b}) {
            expectNext("CHECKPOINT|" + b.id + "|" + GameConfig.SUMMIT_INDEX, c);
            expectNext("DOLL_GONE|1|" + Protocol.GONE_ESCAPED, c);
        }
    }

    // ------------------------------------------------------------------
    // 대개편: 여러 마리
    // ------------------------------------------------------------------

    @Test
    void sectionThreeSendsThreeDollsTwoOnLowerPlayerOneFromAbove() throws Exception {
        climbWithPositions();
        for (int cp = 1; cp <= 3; cp++) { // b 만 체크포인트 3 (a 는 0 이라 스토리 없음) → 무리 구간 3
            b.send(Protocol.checkpoint(cp));
            final int want = cp;
            a.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == want);
        }
        long t = Room.now();
        room.tick(t);
        long idle3 = GameRules.dollIdleMs(IDLE_MS, 3); // 45 × 0.5 = 22.5초
        room.tick(t + idle3 - 100);
        assertFalse(dollArrived(), "구간 3 문턱 전에는 없음");
        room.tick(t + idle3 + 10);
        // 1번: 더 낮은 b 아래 8m, 2번: b 의 위쪽 비스듬히 (맵 가운데 쪽 +5m, 위로 6m), 3번: a 아래 8m
        assertDoll(a.next(), 1, "?", 4.0, 3.0 - GameConfig.DOLL_SPAWN_BELOW_M, b.id);
        assertDoll(a.next(), 2, "?", 4.0 + GameConfig.DOLL_SPAWN_SIDE_M, 3.0 + GameConfig.DOLL_SPAWN_ABOVE_M, b.id);
        assertDoll(a.next(), 3, "?", 2.0, 10.0 - GameConfig.DOLL_SPAWN_BELOW_M, a.id);
        expectNothing(a);
    }

    @Test
    void mashSuccessPushesOnlyDollsOnThatPlayerOthersWaitThenChaseAgain() throws Exception {
        climbWithPositions();
        b.send(Protocol.checkpoint(1)); // b 만 체크포인트 1 → 무리 구간 1 → 두 마리, 한 명씩 따로
        a.waitFor(Protocol.CHECKPOINT);
        b.waitFor(Protocol.CHECKPOINT);
        long t = Room.now();
        room.tick(t);
        long spawn = t + GameRules.dollIdleMs(IDLE_MS, 1) + 10;
        room.tick(spawn);
        assertDoll(a.next(), 1, "?", 4.0, -5.0, b.id);
        assertDoll(a.next(), 2, "?", 2.0, 2.0, a.id);

        // 1번(구간 1, 1.5 m/s)이 b 를 8m 쫓아 붙잡음. 같은 tick 에 2번은 움직이지 않는다
        long caught = spawn + 6_000;
        room.tick(caught);
        a.next(); // 1번 마지막 위치
        assertEquals("MASH_START|1|" + b.id + "|" + GameRules.mashRequired(1) + "|" + GameConfig.MASH_DURATION_MS,
                a.next().raw());
        b.sync();

        // 연타 중: 2번은 제자리에서 기다린다 (a 에게 다가가지 않음)
        long open = caught + GameConfig.CATCH_SCARE_MS;
        room.tick(open);
        room.tick(open + 2_000);
        java.util.List<Message> during = a.sync();
        Message lastTwo = during.stream().filter(m -> m.is(Protocol.DOLL) && m.intArg(0) == 2)
                .reduce((x, y) -> y).orElseThrow();
        assertEquals(2.0, lastTwo.doubleArg(3), 1e-3, "연타 중 2번은 멈춰 있음");
        b.sync();

        // 두 사람이 채움 → 1번만 밀려나고 2번은 남는다
        int need = GameRules.mashRequired(1);
        for (int i = 0; i < need; i++) {
            (i % 2 == 0 ? a : b).send(Protocol.mash());
            if (i % 20 == 19) {
                Thread.sleep(1100); // 사람마다 초당 14번 제한 안으로 (20번 = 한 사람 10번)
            }
        }
        a.waitFor(Protocol.MASH_RESULT, m -> m.boolArg(0));
        expectNext("DOLL_GONE|1|" + Protocol.GONE_PUSHED, a);
        expectNothing(a);

        // 2번은 이어서 a 를 쫓는다 (멈춰 있던 시간만큼 한 번에 뛰지 않음): 1초에 1.0m
        long resume = Room.now();
        room.tick(resume);
        Message m0 = a.next();
        assertEquals(2, m0.intArg(0));
        assertEquals(2.0, m0.doubleArg(3), 0.05, "멈춰 있던 자리에서 다시 시작");
        room.tick(resume + 1000);
        Message m1 = a.next();
        assertEquals(m0.doubleArg(3) + 1.0, m1.doubleArg(3), 1e-3, "1초에 1.0m");
        room.tick(resume + 8000); // a 에게 닿음 → a 의 구간 0 → 30번
        a.next();
        assertEquals("MASH_START|2|" + a.id + "|" + GameRules.mashRequired(0) + "|" + GameConfig.MASH_DURATION_MS,
                a.next().raw());
    }

    @Test
    void cooldownIsShorterHigherUp() throws Exception {
        climbWithPositions();
        b.send(Protocol.checkpoint(1));
        b.send(Protocol.checkpoint(2)); // 무리 구간 2 → 쉬는 시간 13초
        a.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == 2);
        long t = Room.now();
        room.tick(t);
        long spawn = t + GameRules.dollIdleMs(IDLE_MS, 2) + 10;
        room.tick(spawn);
        a.sync();
        // 둘 다 옆으로 멀리 도망 → 두 마리 모두 물러남
        moveTo(b, a, 30.0, 3.0);
        moveTo(a, b, 30.0, 10.0);
        long escaped = spawn + 100;
        room.tick(escaped);
        java.util.List<Message> gone = a.sync();
        assertEquals(2, gone.stream().filter(m -> m.is(Protocol.DOLL_GONE)).count(), "두 마리 모두 물러남: " + gone);
        long cooldown2 = GameRules.dollCooldownMs(2);
        assertTrue(cooldown2 < COOLDOWN_MS, "구간 2 쉬는 시간이 구간 0 보다 짧다");
        room.tick(escaped + cooldown2 - 100);
        assertFalse(dollArrived(), "쉬는 시간 중");
        room.tick(escaped + cooldown2);
        assertTrue(dollArrived(), "구간 2 쉬는 시간이 지나면 바로 다시");
    }
}
