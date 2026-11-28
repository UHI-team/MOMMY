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
 * 떨어져서 게임오버 테스트 (12주차).
 *   FALL_OUT|세이브포인트 → FALL_GAMEOVER|떨어진사람|cp → (3초) → RESPAWN|cp → CLIMB_START
 *   cp = 두 사람이 모두 도착한 가장 높은 체크포인트 = 두 사람 도착 번호 중 작은 값.
 *   게임오버 화면 중의 FALL_OUT·MASH·SWITCH 는 무시, 연타 중에 떨어지면 인형·연타 취소.
 *
 * 3초 기다림은 서버 타이머를 끄고 tick(now) 에 미래 시각을 넣어 바로 확인한다.
 *
 * 담당: 서버팀
 */
class FallOutTest extends ServerTestBase {

    private TestClient a;
    private TestClient b;

    @Override
    protected boolean runTimer() {
        return false; // tick 은 테스트가 직접 부른다
    }

    private void climb() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startClimbing(a, b);
    }

    /** 체크포인트 도착을 보내고 두 사람이 알림을 받을 때까지 */
    private void reach(TestClient who, int index) throws Exception {
        who.send(Protocol.checkpoint(index));
        expectNext("CHECKPOINT|" + who.id + "|" + index, a, b);
    }

    @Test
    void fallOutRespawnsBothAtLowerCheckpoint() throws Exception {
        climb();
        reach(a, 1);
        reach(a, 2);           // a 는 2 까지
        b.send(Protocol.checkpoint(1)); // b 는 1 → 둘 다 1 → 스토리 1
        waitScene(SceneId.STORY_1, a, b);
        finishSceneAndClimb(SceneId.STORY_1, a, b);

        long before = Room.now();
        a.send(Protocol.fallOut(2)); // a 가 구간 2 의 어려운 곳에서 떨어짐
        expectNext("FALL_GAMEOVER|" + a.id + "|1", a, b); // 둘 다 도착한 가장 높은 곳 = min(2, 1) = 1

        room().tick(before + GameConfig.GAMEOVER_SCREEN_MS - 100); // 아직 게임오버 화면
        expectNothing(a, b);
        room().tick(Room.now() + GameConfig.GAMEOVER_SCREEN_MS); // 3초 지남
        for (TestClient c : new TestClient[] {a, b}) {
            expectNext("RESPAWN|1", c);
            expectNext(Protocol.CLIMB_START, c);
        }
        expectNothing(a, b); // 이미 본 스토리 1 은 다시 틀지 않는다

        // a 의 도착 기록은 1 로 내려갔으니 2 에 다시 오면 다시 알린다. 둘 다 2 → 아직 안 본 스토리 2
        reach(a, 2);
        b.send(Protocol.checkpoint(2));
        waitScene(SceneId.STORY_2, a, b);
    }

    @Test
    void messagesDuringGameOverAreIgnored() throws Exception {
        climb();
        b.send(Protocol.fallOut(0));
        expectNext("FALL_GAMEOVER|" + b.id + "|0", a, b);
        long gameOverEnds = Room.now() + GameConfig.GAMEOVER_SCREEN_MS;

        // 게임오버 화면 중: 또 떨어짐, 연타, 스위치, 체크포인트, 위치 → 모두 무시
        a.send(Protocol.fallOut(0));
        b.send(Protocol.fallOut(0));
        b.send(Protocol.mash());
        b.send(Protocol.switchState("gate1", true));
        a.send(Protocol.checkpoint(1));
        a.send(Protocol.state(new PlayerState(1, 1, 0, 0, 1, 0, 0)));
        expectNothing(a, b, a);
        a.send(Protocol.helpRequest());
        a.waitForError(Protocol.ERR_HELP_INVALID);

        room().tick(gameOverEnds - 500); // 인형도 나오지 않는다
        expectNothing(a, b);
        room().tick(gameOverEnds);
        for (TestClient c : new TestClient[] {a, b}) {
            expectNext("RESPAWN|0", c);
            expectNext(Protocol.CLIMB_START, c); // gate1 은 무시했으니 DEVICE 도 없음
        }
        expectNothing(a, b);

        // 다시 등반 중에는 평소대로
        reach(a, 1);
    }

    @Test
    void fallDuringMashCancelsDollAndMash() throws Exception {
        climb();
        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 4.0, 3.0);
        long t = Room.now();
        room().tick(t);
        long spawn = t + DollTest.IDLE_MS + 10;
        room().tick(spawn);
        room().tick(spawn + 20_000); // 인형이 b 를 붙잡음
        a.waitFor(Protocol.MASH_START);
        b.waitFor(Protocol.MASH_START);

        a.send(Protocol.fallOut(0)); // 연타 중에 a 가 떨어짐 → 인형·연타 취소 (MASH_RESULT 없음)
        for (TestClient c : new TestClient[] {a, b}) {
            expectNext("DOLL_GONE|1|" + Protocol.GONE_RESET, c);
            expectNext("FALL_GAMEOVER|" + a.id + "|0", c);
        }
        b.send(Protocol.mash());
        expectNothing(b, a);

        room().tick(Room.now() + GameConfig.GAMEOVER_SCREEN_MS);
        for (TestClient c : new TestClient[] {a, b}) {
            expectNext("RESPAWN|0", c);
            expectNext(Protocol.CLIMB_START, c);
        }
        room().tick(spawn + 30_000); // 인형은 사라졌고 위치도 새로 받아야 하니 아무것도 없음
        expectNothing(a, b);
    }

    @Test
    void clearTimeKeepsCountingAfterRespawn() throws Exception {
        climb();
        Thread.sleep(200); // 첫 CLIMB_START 뒤 0.2초 이상 지남

        a.send(Protocol.fallOut(0));
        expectNext("FALL_GAMEOVER|" + a.id + "|0", a, b);
        room().tick(Room.now() + GameConfig.GAMEOVER_SCREEN_MS);
        a.waitFor(Protocol.CLIMB_START);
        b.waitFor(Protocol.CLIMB_START);

        // 대개편: CLEAR 는 정상 → 항아리 깨기 → DOOR → 3D 탈출을 마친 때 온다
        SummitSteps.reachSummit(a, b);
        SummitSteps.breakBoth(a, b);
        room().tick(Room.now() + GameConfig.SUMMIT_DOOR_DELAY_MS);
        waitScene(SceneId.DOOR, a, b);
        bothDone(SceneId.DOOR, a, b);
        Message esc = a.waitFor("ESCAPE_START");
        b.waitFor("ESCAPE_START");
        escapeTogether(a, b, esc);
        Message clear = a.waitFor(Protocol.CLEAR);
        assertTrue(clear.longArg(0) >= 200, "걸린 시간은 첫 CLIMB_START 부터: " + clear);
    }

    @Test
    void fallOutOutsideClimbingIsIgnored() throws Exception {
        climb();
        reach(a, 1);
        b.send(Protocol.checkpoint(1));
        waitScene(SceneId.STORY_1, a, b);
        b.send(Protocol.fallOut(1)); // 컷신 중 → 무시
        expectNothing(b, a);
        finishSceneAndClimb(SceneId.STORY_1, a, b);

        reach(a, GameConfig.SUMMIT_INDEX);
        a.send(Protocol.fallOut(3)); // 정상에 도착한 사람은 정상에 고정되어 있다 → 무시
        expectNothing(a, b);
    }

    @Test
    void disconnectDuringGameOverEndsGame() throws Exception {
        climb();
        a.send(Protocol.fallOut(0));
        expectNext("FALL_GAMEOVER|" + a.id + "|0", a, b);

        b.close(); // 게임오버 화면 중에 끊김
        assertEquals("LEAVE|" + b.id + "|" + b.nickname, a.next().raw());
        assertEquals(1, Protocol.parseRoomState(a.next()).players().size());

        room().tick(Room.now() + 10 * GameConfig.GAMEOVER_SCREEN_MS); // 대기실이라 RESPAWN 은 없다
        expectNothing(a);
    }
}
