package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.SceneId;

/**
 * 끌어올려주기 테스트 (12주차 후반: 순간이동 대신 망치 내밀어 잡기).
 *   - E(HELP_REQ): 위 사람이 망치를 내밂 → 둘에게 HELP_STATE|helper|target|OFFER|, 다시 E → NONE|거둠·놓음
 *   - F(HELP_ACCEPT): 아래 사람 손이 망치 머리에 닿으면 HOLD, 멀면 ERROR|HELP_INVALID (OFFER 유지), 다시 F → NONE|놓음
 *   - 저절로 끝: 시간 끝, 오래 매달림, 놓침(벌어짐), 인형, 게임오버, 컷신, 정상, 나감
 *
 * 서버 타이머를 끄고 tick(now) 을 직접 불러 시간을 넘긴다.
 *
 * 위치: 엄마(a) 는 (2, 10) 에서 망치를 아래로 2.5m 내림 → 망치 머리 (2, 7.5).
 *       아빠(b) 손 = 기준점 + HAMMER_PIVOT_DY(0.5m). b 가 (2, 7) 이면 손이 (2, 7.5) 로 딱 머리 위치.
 *
 * 담당: 서버팀
 */
class HelpTest extends ServerTestBase {

    private static final double DOWN = -Math.PI / 2;
    private static final double PIVOT = GameConfig.HAMMER_PIVOT_DY;

    private TestClient a;
    private TestClient b;

    @Override
    protected boolean runTimer() {
        return false; // tick 은 테스트가 직접 부른다
    }

    /** 등반 시작, a 는 위에서 망치를 아래로 내밀고 있음, b 는 손이 망치 머리에서 2.0m 아래 */
    private void climb() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startClimbing(a, b);
        helperAt(2.0, 10.0);
        targetAt(2.0, 5.5 - PIVOT); // 손 (2, 5.5) → 머리 (2, 7.5) 와 2.0m
    }

    /** a 가 (x, y) 에서 망치를 아래로 2.5m 내린 STATE 를 보내고 b 가 중계받을 때까지 */
    private void helperAt(double x, double y) throws Exception {
        sendState(a, b, new PlayerState(x, y, 0, DOWN, 2.5, 0, 0));
    }

    /** b 가 (x, y) STATE 를 보내고 a 가 중계받을 때까지 */
    private void targetAt(double x, double y) throws Exception {
        sendState(b, a, new PlayerState(x, y, 0, Math.PI / 2, 1.0, 0, 0));
    }

    private static void sendState(TestClient from, TestClient to, PlayerState s) throws Exception {
        from.send(Protocol.state(s));
        to.waitFor(Protocol.STATE, m -> m.intArg(0) == from.id
                && Math.abs(m.doubleArg(1) - s.x()) < 1e-3 && Math.abs(m.doubleArg(2) - s.y()) < 1e-3);
    }

    private String helpState(String state, String reason) {
        return Protocol.helpState(a.id, b.id, state, reason);
    }

    /** a 가 E → 둘 다 바로 OFFER */
    private void offer() throws Exception {
        a.send(Protocol.helpRequest());
        expectNext(helpState(Protocol.HELP_OFFER, ""), a, b);
    }

    /** b 손을 망치 머리에 대고 F → 둘 다 바로 HOLD */
    private void grab() throws Exception {
        targetAt(2.0, 7.5 - PIVOT);
        b.send(Protocol.helpAccept());
        expectNext(helpState(Protocol.HELP_HOLD, ""), a, b);
    }

    // ------------------------------------------------------------------
    // E·F 로 내밀기·잡기·놓기
    // ------------------------------------------------------------------

    @Test
    void offerThenGrabWithinReachThenRelease() throws Exception {
        climb();
        offer();

        // 손이 2.0m 떨어져 있음 → 잡는 사람에게만 오류, OFFER 는 그대로
        b.send(Protocol.helpAccept());
        Message err = b.waitForError(Protocol.ERR_HELP_INVALID);
        assertEquals("망치 머리에 손이 닿지 않습니다 (2.0 m)", err.arg(1));
        expectNothing(b, a);

        // 1.2m (반지름 0.8 + 여유 0.5 안) → 잡힘
        targetAt(2.0, 7.5 - 1.2 - PIVOT);
        b.send(Protocol.helpAccept());
        expectNext(helpState(Protocol.HELP_HOLD, ""), a, b);

        // 매달린 동안 b 의 STATE 는 그냥 중계된다 (2.5m 안이면 놓치지 않음)
        targetAt(2.5, 7.5 - 2.0 - PIVOT);
        expectNothing(b, a);

        // F 다시 → 놓음
        b.send(Protocol.helpAccept());
        expectNext(helpState(Protocol.HELP_NONE, "놓음"), a, b);

        // 받은 망치가 없음
        b.send(Protocol.helpAccept());
        assertEquals("잡을 망치가 없습니다", b.waitForError(Protocol.ERR_HELP_INVALID).arg(1));
        expectNothing(b, a);
    }

    @Test
    void helperPressesEAgainToWithdrawOrLetGo() throws Exception {
        climb();
        offer();
        a.send(Protocol.helpRequest());
        expectNext(helpState(Protocol.HELP_NONE, "거둠"), a, b);

        offer();
        grab();
        a.send(Protocol.helpRequest());
        expectNext(helpState(Protocol.HELP_NONE, "놓음"), a, b);
        expectNothing(a, b);
    }

    @Test
    void onlyOneHammerAtATime() throws Exception {
        climb();
        offer();

        b.send(Protocol.helpRequest()); // 상대가 내밀고 있는 동안 나도 내밀기 → 안 됨
        assertEquals("상대가 망치를 내밀고 있습니다", b.waitForError(Protocol.ERR_HELP_INVALID).arg(1));
        a.send(Protocol.helpAccept()); // 내민 사람이 F → 잡을 망치 없음
        assertEquals("잡을 망치가 없습니다", a.waitForError(Protocol.ERR_HELP_INVALID).arg(1));
        expectNothing(a, b);

        grab();
        b.send(Protocol.helpRequest()); // 매달린 사람이 E → 안 됨 (HOLD 그대로)
        b.waitForError(Protocol.ERR_HELP_INVALID);
        expectNothing(b, a);
    }

    @Test
    void hammerCanBeOfferedAnywhereButOnlyWhileClimbing() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startGame(a, b);
        a.send(Protocol.helpRequest()); // 컷신 중
        assertEquals("등반 중이 아닙니다", a.waitForError(Protocol.ERR_HELP_INVALID).arg(1));

        bothDone(SceneId.PROLOGUE, a, b);
        waitScene(SceneId.PIZZERIA, a, b);
        bothDone(SceneId.PIZZERIA, a, b);
        waitScene(SceneId.FALL, a, b);
        finishSceneAndClimb(SceneId.FALL, a, b);

        // 위치를 몰라도 내밀 수는 있다. 잡기 판정은 위치가 와야 한다
        offer();
        b.send(Protocol.helpAccept());
        assertEquals("아직 위치 정보가 없습니다", b.waitForError(Protocol.ERR_HELP_INVALID).arg(1));
        a.send(Protocol.helpRequest());
        expectNext(helpState(Protocol.HELP_NONE, "거둠"), a, b);

        // 높이·거리 조건 없음: 아래에 멀리 있는 b 가 내밀어도 된다 (helper = b, target = a)
        helperAt(2.0, 10.0);
        targetAt(30.0, 2.0);
        b.send(Protocol.helpRequest());
        expectNext(Protocol.helpState(b.id, a.id, Protocol.HELP_OFFER, ""), a, b);
        b.send(Protocol.helpRequest());
        expectNext(Protocol.helpState(b.id, a.id, Protocol.HELP_NONE, "거둠"), a, b);

        // 정상에 먼저 간 사람(a)은 아래 사람(b)에게 내밀 수 있다. 정상에 있는 사람을 끌어올리는 건 안 된다
        a.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        expectNext("CHECKPOINT|" + a.id + "|" + GameConfig.SUMMIT_INDEX, a, b);
        a.send(Protocol.helpRequest());
        expectNext(Protocol.helpState(a.id, b.id, Protocol.HELP_OFFER, ""), a, b);
        a.send(Protocol.helpRequest());
        expectNext(Protocol.helpState(a.id, b.id, Protocol.HELP_NONE, "거둠"), a, b);
        b.send(Protocol.helpRequest());
        assertEquals("상대가 이미 정상에 있습니다", b.waitForError(Protocol.ERR_HELP_INVALID).arg(1));
        expectNothing(a, b);
    }

    // ------------------------------------------------------------------
    // 저절로 끝나기
    // ------------------------------------------------------------------

    @Test
    void offerIsWithdrawnWhenTimeIsUp() throws Exception {
        climb();
        long before = Room.now();
        offer();
        long after = Room.now();

        room().tick(before + GameConfig.HELP_OFFER_MS - 1);
        expectNothing(a, b);
        room().tick(after + GameConfig.HELP_OFFER_MS);
        expectNext(helpState(Protocol.HELP_NONE, "시간 끝"), a, b);

        b.send(Protocol.helpAccept()); // 이미 거둔 망치
        b.waitForError(Protocol.ERR_HELP_INVALID);
    }

    @Test
    void holdEndsWhenHangingTooLong() throws Exception {
        climb();
        offer();
        long before = Room.now();
        grab();
        long after = Room.now();

        room().tick(before + GameConfig.HELP_HOLD_MAX_MS - 1); // 잡은 뒤로 시간을 다시 잰다 (OFFER 12초는 지났음)
        expectNothing(a, b);
        room().tick(after + GameConfig.HELP_HOLD_MAX_MS);
        expectNext(helpState(Protocol.HELP_NONE, "오래 매달림"), a, b);
    }

    @Test
    void holdBreaksWhenHandAndHammerHeadGetTooFarApart() throws Exception {
        climb();
        offer();
        grab();

        helperAt(4.0, 10.0); // 머리 (4, 7.5), 손 (2, 7.5) → 2.0m: 아직 매달림
        expectNothing(a, b);

        helperAt(10.0, 10.0); // 8.0m → 놓침 (b 는 STATE 중계를 받은 뒤 바로)
        expectNext(helpState(Protocol.HELP_NONE, "놓침"), b, a);
    }

    @Test
    void dollCatchEndsHelpBeforeMash() throws Exception {
        climb();
        // 인형을 내보낸다: 더 낮은 b 아래 8m (2, -3.0) 에 나옴
        long t = Room.now();
        room().tick(t);
        room().tick(t + DollTest.IDLE_MS + 10);
        a.waitFor(Protocol.DOLL);
        b.waitFor(Protocol.DOLL);

        // 둘이 인형 쪽으로 내려가서 잡고 매달림 (b 가 인형 바로 위)
        double dollY = 5.5 - PIVOT - GameConfig.DOLL_SPAWN_BELOW_M;
        helperAt(2.0, dollY + PIVOT + 2.5);
        targetAt(2.0, dollY);
        offer();
        b.send(Protocol.helpAccept());
        expectNext(helpState(Protocol.HELP_HOLD, ""), a, b);

        // 지금 시각으로 tick → 인형이 붙잡음: DOLL → HELP_STATE NONE|인형 → MASH_START
        room().tick(Room.now());
        for (TestClient c : new TestClient[] {a, b}) {
            assertEquals(Protocol.DOLL, c.next().command());
            assertEquals(helpState(Protocol.HELP_NONE, "인형"), c.next().raw());
            assertEquals(Protocol.MASH_START, c.next().command());
        }
        a.send(Protocol.helpRequest()); // 연타 중에는 내밀 수 없다
        a.waitForError(Protocol.ERR_HELP_INVALID);
    }

    @Test
    void fallOutEndsHelpBeforeGameOver() throws Exception {
        climb();
        offer();
        grab();
        b.send(Protocol.fallOut(0));
        expectNext(helpState(Protocol.HELP_NONE, "게임오버"), a, b);
        expectNext("FALL_GAMEOVER|" + b.id + "|0", a, b);
    }

    @Test
    void storyCutsceneEndsHelp() throws Exception {
        climb();
        offer();
        a.send(Protocol.checkpoint(1));
        expectNext("CHECKPOINT|" + a.id + "|1", a, b);
        b.send(Protocol.checkpoint(1));
        expectNext("CHECKPOINT|" + b.id + "|1", a, b);
        expectNext(helpState(Protocol.HELP_NONE, "컷신"), a, b);
        for (TestClient c : new TestClient[] {a, b}) {
            assertScene(c.next(), SceneId.STORY_1);
        }
    }

    @Test
    void reachingSummitEndsHelp() throws Exception {
        climb();
        offer();
        grab();
        b.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX)); // 매달린 채 정상에 닿음
        expectNext("CHECKPOINT|" + b.id + "|" + GameConfig.SUMMIT_INDEX, a, b);
        expectNext(helpState(Protocol.HELP_NONE, "정상"), a, b);
    }

    @Test
    void leavingEndsHelpForTheOneWhoStays() throws Exception {
        climb();
        offer();
        grab();
        b.send(Protocol.leave());
        expectNext(helpState(Protocol.HELP_NONE, "나감"), a);
        assertEquals(b.id, a.next().intArg(0)); // LEAVE|b
        assertTrue(a.next().is(Protocol.ROOM_STATE));
    }
}
