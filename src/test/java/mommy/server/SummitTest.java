package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.RoomState;
import mommy.common.SceneId;

/**
 * 대개편: 정상의 큰 망치 규칙과 DOOR → ESCAPE(임시 EscapePhase) → ENDING → GAME_OVER 흐름 (서버 판정).
 *   - 큰 망치는 한 명만 든다. 내려놓아야 상대가 주울 수 있다
 *   - 줍기는 항아리 바닥이 망치에서 1.2 m(+여유) 안일 때만, 깬 사람은 다시 못 줍는다
 *   - POT_HIT 는 든 사람만, 0.3초 간격, 5번이면 깨짐
 *   - 둘 다 깨야 SUMMIT_DOOR_DELAY_MS 뒤 DOOR
 *   - 정상 단계·탈출 단계에서 나가면 게임이 끝나고 대기실로
 *
 * DOOR 까지 기다리는 시간은 서버 타이머를 끄고 tick(now) 에 미래 시각을 넣어 바로 확인한다.
 * POT_HIT 간격은 실제 시각이라 깰 때는 SummitSteps.HIT_GAP_MS 만큼 잔다.
 *
 * 담당: 서버팀
 */
class SummitTest extends ServerTestBase {

    private static final double HX = GameConfig.SUMMIT_HAMMER_X, HY = GameConfig.SUMMIT_HAMMER_Y;

    private TestClient a;
    private TestClient b;

    @Override
    protected boolean runTimer() {
        return false; // tick 은 테스트가 직접 부른다
    }

    /** 등반 시작 → 둘 다 정상 → SUMMIT_START */
    private void summit() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startClimbing(a, b);
        SummitSteps.reachSummit(a, b);
    }

    // ------------------------------------------------------------------
    // 줍기·내려놓기
    // ------------------------------------------------------------------

    @Test
    void onlyOneHolderAndOtherMustWaitForDrop() throws Exception {
        summit();
        SummitSteps.pick(a, b, HX, HY);

        // b 가 바로 옆에 와서 주우려 해도 상대가 들고 있으면 안 된다 (b 에게만 거절)
        SummitSteps.moveTo(b, a, HX - 0.3, SummitSteps.standY());
        b.send(Protocol.hammerPick());
        Message err = b.waitForError(Protocol.ERR_HAMMER_INVALID);
        assertTrue(err.arg(1).contains("상대가 망치를 쓰는 중"), err.raw());
        expectNothing(a);

        // a 가 내려놓으면 b 가 주울 수 있다
        SummitSteps.drop(a, b, HX - 0.2, HY);
        b.send(Protocol.hammerPick());
        expectNext(Protocol.hammerState(b.id, HX - 0.2, HY), b, a);
    }

    @Test
    void pickNeedsPositionAndDistance() throws Exception {
        summit();
        // 정상 단계가 시작된 뒤 STATE 를 아직 안 보냄 → 등반 때 마지막 STATE 도 없음 → 위치 모름
        a.send(Protocol.hammerPick());
        assertTrue(a.waitForError(Protocol.ERR_HAMMER_INVALID).arg(1).contains("위치"));

        // 망치에서 2 m 떨어짐 (1.2 + 여유 0.4 넘음) → 거절
        SummitSteps.moveTo(a, b, HX - 2.0, SummitSteps.standY());
        a.send(Protocol.hammerPick());
        assertTrue(a.waitForError(Protocol.ERR_HAMMER_INVALID).arg(1).contains("멉니다"));

        // 1.5 m (판정 여유 안) → 줍는다
        SummitSteps.moveTo(a, b, HX - 1.5, SummitSteps.standY());
        a.send(Protocol.hammerPick());
        expectNext(Protocol.hammerState(a.id, HX, HY), a, b);
        a.send(Protocol.hammerPick()); // 이미 들고 있음 → 아무 일 없음
        expectNothing(a, b);
    }

    @Test
    void dropFarOrBadPlaceGoesToHolderFeet() throws Exception {
        summit();
        SummitSteps.pick(a, b, HX, HY); // a 는 (HX+0.3, standY) 에 서 있다
        // STATE 는 소수 셋째 자리까지 가므로 서버가 아는 y 도 그만큼 반올림된 값
        double footX = HX + 0.3, footY = Math.round(SummitSteps.standY() * 1000) / 1000.0 + GameConfig.BODY_BOTTOM;

        a.send(Protocol.hammerDrop(HX + 10, HY)); // 3 m 넘게 먼 곳 → 발밑으로
        expectNext(Protocol.hammerState(0, footX, footY), a, b);

        SummitSteps.pick(a, b, footX, footY); // pick 은 망치에서 0.3 m 옆에 선다 → 새 발밑 x = footX + 0.3
        a.send("HAMMER_DROP|abc|"); // 숫자가 아님 → 발밑으로
        expectNext(Protocol.hammerState(0, footX + 0.3, footY), a, b);

        b.send(Protocol.hammerDrop(HX, HY)); // 들고 있지 않은 사람의 내려놓기 → 무시
        expectNothing(b, a);
    }

    // ------------------------------------------------------------------
    // 내려치기
    // ------------------------------------------------------------------

    @Test
    void onlyHolderHitsAndHitsAreRateLimited() throws Exception {
        summit();
        a.send(Protocol.potHit()); // 아무도 안 들었음 → 무시
        expectNothing(a, b);

        SummitSteps.pick(a, b, HX, HY);
        b.send(Protocol.potHit()); // 안 든 사람 → 무시
        expectNothing(b, a);

        a.send(Protocol.potHit());
        a.send(Protocol.potHit()); // 0.3초 안에 또 → 버림
        expectNext(Protocol.potState(a.id, 1, false), a, b);
        expectNothing(a, b);

        Thread.sleep(SummitSteps.HIT_GAP_MS);
        a.send(Protocol.potHit());
        expectNext(Protocol.potState(a.id, 2, false), a, b);
    }

    @Test
    void doorNeedsBothBrokenAndBrokenPlayerCannotPickAgain() throws Exception {
        summit();
        SummitSteps.pick(a, b, HX, HY);
        SummitSteps.smash(a, b); // a 깨짐 (5번째에 POT_STATE|a|5|1)

        // 깨진 뒤에도 망치는 a 손에. 더 쳐도 무시
        Thread.sleep(SummitSteps.HIT_GAP_MS);
        a.send(Protocol.potHit());
        expectNothing(a, b);
        // 한 명만 깼으면 아무리 기다려도 DOOR 없음
        room().tick(Room.now() + 60_000);
        expectNothing(a, b);

        SummitSteps.drop(a, b, HX, HY);
        a.send(Protocol.hammerPick()); // 이미 깬 사람은 다시 못 줍는다
        assertTrue(a.waitForError(Protocol.ERR_HAMMER_INVALID).arg(1).contains("이미 항아리를 깼습니다"));

        SummitSteps.pick(b, a, HX, HY);
        SummitSteps.smash(b, a);
        long brokenAt = Room.now();
        room().tick(brokenAt + GameConfig.SUMMIT_DOOR_DELAY_MS - 200); // 아직 (깨진 모습을 보여 주는 중)
        expectNothing(a, b);
        room().tick(Room.now() + GameConfig.SUMMIT_DOOR_DELAY_MS);
        expectNext(Protocol.scenePlay(SceneId.DOOR), a, b);
        room().tick(Room.now() + 60_000); // DOOR 는 한 번만
        expectNothing(a, b);
    }

    @Test
    void stateIsRelayedDuringSummitButSummitMessagesAreIgnoredWhileClimbing() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startClimbing(a, b);
        // 등반 중의 정상 메시지는 조용히 버린다
        a.send(Protocol.hammerPick());
        a.send(Protocol.potHit());
        a.send(Protocol.hammerDrop(HX, HY));
        expectNothing(a, b);

        SummitSteps.reachSummit(a, b);
        PlayerState s = new PlayerState(HX - 3, SummitSteps.standY(), 0, 0.5, 1.2, 0, 0);
        a.send(Protocol.state(s));
        Message relayed = b.waitFor(Protocol.STATE);
        assertEquals(a.id, relayed.intArg(0), "정상 단계에서도 STATE 는 상대에게 중계");
        // 정상 단계에서는 체크포인트·떨어짐·끌어올리기가 없다
        a.send(Protocol.checkpoint(1));
        a.send(Protocol.fallOut(3));
        expectNothing(a, b);
    }

    // ------------------------------------------------------------------
    // DOOR → ESCAPE(임시) → ENDING → GAME_OVER
    // ------------------------------------------------------------------

    @Test
    void doorEscapeEndingGameOverWithTemporaryEscapePhase() throws Exception {
        summit();
        SummitSteps.breakBoth(a, b);
        room().tick(Room.now() + GameConfig.SUMMIT_DOOR_DELAY_MS);
        expectNext(Protocol.scenePlay(SceneId.DOOR), a, b);

        // 탈출 메시지는 탈출 단계가 아니면 무시
        a.send("DOOR_OPEN");
        expectNothing(a, b);

        bothDone(SceneId.DOOR, a, b);
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.SCENE_PROGRESS, m -> m.intArg(1) == 2);
            assertEquals("ESCAPE_START|0|0|0", c.next().raw());
        }

        // 임시 EscapePhase: FSTATE 는 보낸 사람을 뺀 상대에게 playerId 를 붙여 넘김, KEY_PICK 은 무시
        a.send("FSTATE|1.000|1.600|2.000|0.500|0.000");
        assertEquals("FSTATE|" + a.id + "|1.000|1.600|2.000|0.500|0.000", b.next().raw());
        a.send("KEY_PICK");
        expectNothing(a, b);

        // DOOR_OPEN → CLEAR(첫 등반부터 걸린 시간) → SCENE_PLAY|ENDING
        b.send("DOOR_OPEN");
        for (TestClient c : List.of(a, b)) {
            Message clear = c.next();
            assertEquals(Protocol.CLEAR, clear.command());
            assertTrue(clear.longArg(0) > 0);
            assertScene(c.next(), SceneId.ENDING);
        }
        a.send("DOOR_OPEN"); // 이미 탈출함
        expectNothing(a, b);

        bothDone(SceneId.ENDING, a, b);
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.SCENE_PROGRESS, m -> m.intArg(1) == 2);
            assertEquals(Protocol.GAME_OVER, c.next().command());
            RoomState rs = Protocol.parseRoomState(c.next());
            assertEquals(2, rs.players().size());
            assertFalse(rs.find(a.id).ready());
        }
    }

    // ------------------------------------------------------------------
    // 나감
    // ------------------------------------------------------------------

    @Test
    void leavingDuringSummitEndsGameAndNextGameStartsFresh() throws Exception {
        summit();
        SummitSteps.pick(a, b, HX, HY);
        a.send(Protocol.potHit());
        expectNext(Protocol.potState(a.id, 1, false), a, b);

        b.send(Protocol.leave()); // 망치를 안 든 사람이 나가도 게임은 끝
        assertEquals(Protocol.left(b.id, b.nickname), a.waitFor(Protocol.LEAVE).raw());
        assertEquals(1, Protocol.parseRoomState(a.next()).players().size());
        a.send(Protocol.potHit()); // 게임이 끝났으니 무시
        a.send(Protocol.hammerDrop(HX, HY));
        expectNothing(a);

        // 다시 들어와 새 판: 정상 단계는 처음부터 (망치는 원래 자리, 항아리 멀쩡)
        b.send(Protocol.roomJoin(roomId));
        b.waitFor(Protocol.ROOM_STATE);
        a.waitFor(Protocol.ROOM_STATE, m -> Protocol.parseRoomState(m).players().size() == 2);
        b.send(Protocol.role(mommy.common.Role.DAD));
        a.send(Protocol.ready(true));
        b.send(Protocol.ready(true));
        a.waitFor(Protocol.START);
        b.waitFor(Protocol.START);
        for (SceneId scene : new SceneId[]{SceneId.PROLOGUE, SceneId.PIZZERIA, SceneId.FALL}) {
            waitScene(scene, a, b);
            bothDone(scene, a, b);
        }
        a.waitFor(Protocol.CLIMB_START);
        b.waitFor(Protocol.CLIMB_START);
        SummitSteps.reachSummit(a, b);
        SummitSteps.pick(b, a, HX, HY); // 망치는 원래 자리
        b.send(Protocol.potHit());
        expectNext(Protocol.potState(b.id, 1, false), b, a);
    }

    @Test
    void disconnectDuringEscapeEndsGame() throws Exception {
        summit();
        SummitSteps.breakBoth(a, b);
        room().tick(Room.now() + GameConfig.SUMMIT_DOOR_DELAY_MS);
        expectNext(Protocol.scenePlay(SceneId.DOOR), a, b);
        bothDone(SceneId.DOOR, a, b);
        a.waitFor("ESCAPE_START");
        b.waitFor("ESCAPE_START");

        b.close(); // 탈출 중에 끊김
        assertEquals(Protocol.left(b.id, b.nickname), a.waitFor(Protocol.LEAVE).raw());
        assertEquals(1, Protocol.parseRoomState(a.next()).players().size());
        a.send("DOOR_OPEN"); // 대기실이라 무시
        a.send("FSTATE|0|0|0|0|0");
        expectNothing(a);
    }
}
