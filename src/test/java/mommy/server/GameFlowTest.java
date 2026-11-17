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
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.SceneId;

/**
 * 게임 진행 테스트 (protocol.md 3장 상태 기계): 컷신 동기화, STATE 중계, 체크포인트 스토리,
 * 정상 → CLEAR → 엔딩 → GAME_OVER, 게임 중 나가기·끊김, 끌어올려주기, 채팅.
 *
 * 담당: 서버팀
 */
class GameFlowTest extends ServerTestBase {

    // ------------------------------------------------------------------
    // 컷신 동기화
    // ------------------------------------------------------------------

    @Test
    void cutsceneWaitsForBoth() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startGame(a, b);

        // 한 명만 다 봄 → 진행 상황만 (다음 장면은 아직)
        a.send(Protocol.sceneDone(SceneId.PROLOGUE));
        for (TestClient c : List.of(a, b)) {
            Message p = c.next();
            assertEquals("SCENE_PROGRESS|PROLOGUE|1|2", p.raw());
        }
        a.send(Protocol.sceneDone(SceneId.PROLOGUE)); // 중복 → 무시
        a.send(Protocol.sceneDone(SceneId.FALL));     // 지금 장면이 아님 → 무시
        assertEquals(List.of(), a.sync(), "중복·다른 장면 SCENE_DONE 에는 아무 답도 없어야 함");

        // 둘 다 다 봄 → 2/2 다음에 바로 다음 장면
        b.send(Protocol.sceneDone(SceneId.PROLOGUE));
        for (TestClient c : List.of(a, b)) {
            assertEquals("SCENE_PROGRESS|PROLOGUE|2|2", c.next().raw());
            assertScene(c.next(), SceneId.PIZZERIA);
        }

        bothDone(SceneId.PIZZERIA, a, b);
        waitScene(SceneId.FALL, a, b);
        bothDone(SceneId.FALL, a, b);
        a.waitFor(Protocol.CLIMB_START);
        b.waitFor(Protocol.CLIMB_START);
    }

    // ------------------------------------------------------------------
    // STATE 중계
    // ------------------------------------------------------------------

    @Test
    void stateGoesOnlyToOpponentWithSenderId() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startGame(a, b);

        // 컷신 중 STATE 는 버린다
        a.send(Protocol.state(new PlayerState(1, 1, 0, 0, 1, 0, 0)));
        a.sync();
        assertTrue(b.sync().stream().noneMatch(m -> m.is(Protocol.STATE)), "컷신 중 STATE 가 중계됨");

        bothDone(SceneId.PROLOGUE, a, b);
        waitScene(SceneId.PIZZERIA, a, b);
        bothDone(SceneId.PIZZERIA, a, b);
        waitScene(SceneId.FALL, a, b);
        bothDone(SceneId.FALL, a, b);
        a.waitFor(Protocol.CLIMB_START);
        b.waitFor(Protocol.CLIMB_START);

        PlayerState s = new PlayerState(3.2, 10.5, 0.1, 1.571, 1.8, -0.25, 2.0);
        a.send(Protocol.state(s));
        Message relayed = b.waitFor(Protocol.STATE);
        assertEquals(a.id, relayed.intArg(0), "맨 앞에 보낸 사람 번호");
        PlayerState got = Protocol.parseRelayedState(relayed);
        assertEquals(3.2, got.x(), 1e-3);
        assertEquals(10.5, got.y(), 1e-3);
        assertEquals(-0.25, got.vx(), 1e-3);

        // 보낸 사람에게는 돌아오지 않는다
        assertTrue(a.sync().stream().noneMatch(m -> m.is(Protocol.STATE)), "보낸 사람에게 STATE 가 돌아옴");
    }

    // ------------------------------------------------------------------
    // 체크포인트와 스토리
    // ------------------------------------------------------------------

    @Test
    void checkpointStoryPlaysHighestUnseenOnly() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);

        a.send(Protocol.checkpoint(1));
        for (TestClient c : List.of(a, b)) {
            assertEquals("CHECKPOINT|" + a.id + "|1", c.next().raw());
        }
        a.send(Protocol.checkpoint(2));
        for (TestClient c : List.of(a, b)) {
            assertEquals("CHECKPOINT|" + a.id + "|2", c.next().raw());
        }
        a.send(Protocol.checkpoint(1)); // 더 낮은 번호 → 기록도 알림도 없음
        assertEquals(List.of(), a.sync());

        // b 가 곧바로 2 에 도착 → 둘 다 2 이상 → STORY_2 만 (STORY_1 은 본 것으로 침)
        b.send(Protocol.checkpoint(2));
        for (TestClient c : List.of(a, b)) {
            assertEquals("CHECKPOINT|" + b.id + "|2", c.next().raw());
            assertScene(c.next(), SceneId.STORY_2);
        }

        // 스토리 컷신 중 STATE 는 중계하지 않는다
        b.send(Protocol.state(new PlayerState(1, 1, 0, 0, 1, 0, 0)));
        b.sync();
        assertTrue(a.sync().stream().noneMatch(m -> m.is(Protocol.STATE)));

        bothDone(SceneId.STORY_2, a, b);
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.SCENE_PROGRESS, m -> m.intArg(1) == 2);
            assertEquals(Protocol.CLIMB_START, c.next().command());
        }

        // 1 은 이미 본 것으로 쳤으니 다시 나오지 않는다. 3 은 둘 다 와야 나온다.
        a.send(Protocol.checkpoint(3));
        a.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == 3);
        assertTrue(a.sync().stream().noneMatch(m -> m.is(Protocol.SCENE_PLAY)));
        b.send(Protocol.checkpoint(3));
        waitScene(SceneId.STORY_3, a, b);
    }

    @Test
    void summitClearEndingEpilogueGameOver() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        TestClient lobby = login("구경꾼");
        startClimbing(a, b);
        lobby.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1 && m.boolArg(4)); // 진행 중

        int summit = GameConfig.SUMMIT_INDEX;
        a.send(Protocol.checkpoint(summit));
        a.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == summit);
        // 한 명만 정상이면 CLEAR 없음. 아래 체크포인트 스토리도 b 가 안 왔으니 없음.
        assertTrue(a.sync().stream().noneMatch(m -> m.is(Protocol.CLEAR) || m.is(Protocol.SCENE_PLAY)));

        b.send(Protocol.checkpoint(summit));
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.CHECKPOINT, m -> m.intArg(0) == b.id && m.intArg(1) == summit);
            Message clear = c.next();
            assertEquals(Protocol.CLEAR, clear.command());
            assertTrue(clear.longArg(0) >= 0);
            assertScene(c.next(), SceneId.ENDING); // CLEAR 바로 다음 (스토리는 건너뜀)
        }

        bothDone(SceneId.ENDING, a, b);
        waitScene(SceneId.EPILOGUE, a, b);
        bothDone(SceneId.EPILOGUE, a, b);
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.SCENE_PROGRESS, m -> m.intArg(1) == 2);
            assertEquals(Protocol.GAME_OVER, c.next().command());
            RoomState rs = Protocol.parseRoomState(c.next()); // 뒤이어 대기실 상태
            assertEquals(2, rs.players().size());
            assertEquals(Role.MOM, rs.find(a.id).role(), "역할은 유지");
            assertEquals(Role.DAD, rs.find(b.id).role());
            assertFalse(rs.find(a.id).ready(), "준비는 풀림");
            assertFalse(rs.find(b.id).ready());
        }
        lobby.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1 && !m.boolArg(4)); // 진행 중 풀림

        // 다시 준비하면 새 게임이 시작된다
        a.send(Protocol.ready(true));
        b.send(Protocol.ready(true));
        a.waitFor(Protocol.START);
        assertScene(a.waitFor(Protocol.SCENE_PLAY), SceneId.PROLOGUE);
    }

    @Test
    void checkpointArrivingDuringStoryIsKept() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);

        a.send(Protocol.checkpoint(3));
        a.waitFor(Protocol.CHECKPOINT);
        b.send(Protocol.checkpoint(3));
        waitScene(SceneId.STORY_3, a, b);

        // 스토리 컷신 중에 늦게 도착한 정상 도착 → 기록은 되고, 등반을 재개하자마자 판정
        a.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        b.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        a.waitFor(Protocol.CHECKPOINT, m -> m.intArg(0) == b.id && m.intArg(1) == GameConfig.SUMMIT_INDEX);
        bothDone(SceneId.STORY_3, a, b);
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.CLIMB_START);
            assertEquals(Protocol.CLEAR, c.next().command());
            assertScene(c.next(), SceneId.ENDING);
        }
    }

    // ------------------------------------------------------------------
    // 게임 중 나가기·끊김
    // ------------------------------------------------------------------

    @Test
    void leaveDuringGameEndsGame() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        TestClient lobby = login("구경꾼");
        startClimbing(a, b);
        lobby.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1 && m.boolArg(4)); // 진행 중

        b.send(Protocol.leave());
        Message left = a.waitFor(Protocol.LEAVE);
        assertEquals(b.id, left.intArg(0));
        assertEquals("이성수", left.arg(1));
        RoomState rs = Protocol.parseRoomState(a.next());
        assertEquals(1, rs.players().size());
        assertEquals(Role.MOM, rs.find(a.id).role());
        assertFalse(rs.find(a.id).ready());

        lobby.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1 && m.intArg(3) == 1 && !m.boolArg(4));
        b.waitFor(Protocol.ROOM_LIST); // 나간 사람은 로비로

        // 게임이 끝났으니 STATE 는 더 이상 중계되지 않고, 새 사람이 들어올 수 있다
        b.send(Protocol.roomJoin(roomId));
        assertEquals(2, Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE)).players().size());
    }

    @Test
    void disconnectDuringGameIsSameAsLeave() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startGame(a, b);

        b.close(); // 창을 닫거나 네트워크가 끊긴 경우
        assertEquals(b.id, a.waitFor(Protocol.LEAVE).intArg(0));
        assertEquals(1, Protocol.parseRoomState(a.next()).players().size());

        // 닉네임이 풀려서 같은 이름으로 다시 들어올 수 있다
        login("이성수");
    }

    // ------------------------------------------------------------------
    // 끌어올려주기 (P2)
    // ------------------------------------------------------------------

    @Test
    void helpSuccess() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);
        moveTo(a, b, 2.0, 10.0); // a 가 위
        moveTo(b, a, 3.0, 5.0);  // b 가 아래 (거리 약 5.1m)

        a.send(Protocol.helpRequest());
        Message offer = b.waitFor(Protocol.HELP_REQ);
        assertEquals(a.id, offer.intArg(0));
        assertEquals("허윤", offer.arg(1));

        b.send(Protocol.helpAccept());
        String expected = "HELP_RESULT|" + b.id + "|1|2.000|11.300|"; // 도운 사람 위치에서 1.3m 위
        assertEquals(expected, a.waitFor(Protocol.HELP_RESULT).raw());
        assertEquals(expected, b.waitFor(Protocol.HELP_RESULT).raw());

        // 수락은 한 번만
        b.send(Protocol.helpAccept());
        b.waitForError(Protocol.ERR_HELP_INVALID);
    }

    @Test
    void helpRequestRejected() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startGame(a, b);

        a.send(Protocol.helpRequest()); // 컷신 중
        a.waitForError(Protocol.ERR_HELP_INVALID);

        bothDone(SceneId.PROLOGUE, a, b);
        waitScene(SceneId.PIZZERIA, a, b);
        bothDone(SceneId.PIZZERIA, a, b);
        waitScene(SceneId.FALL, a, b);
        bothDone(SceneId.FALL, a, b);
        a.waitFor(Protocol.CLIMB_START);
        b.waitFor(Protocol.CLIMB_START);

        a.send(Protocol.helpRequest()); // 아직 위치를 모름
        a.waitForError(Protocol.ERR_HELP_INVALID);

        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 3.0, 9.5);
        a.send(Protocol.helpRequest()); // 높이 차 0.5m < 1.0m
        a.waitForError(Protocol.ERR_HELP_INVALID);
        b.send(Protocol.helpRequest()); // 아래 사람이 요청
        b.waitForError(Protocol.ERR_HELP_INVALID);

        moveTo(b, a, 12.0, 5.0);
        a.send(Protocol.helpRequest()); // 거리 약 11.2m > 8.0m
        a.waitForError(Protocol.ERR_HELP_INVALID);

        b.send(Protocol.helpAccept()); // 받은 요청이 없음
        b.waitForError(Protocol.ERR_HELP_INVALID);
        assertTrue(b.sync().stream().noneMatch(m -> m.is(Protocol.HELP_REQ)), "실패한 요청이 전달됨");
    }

    @Test
    void helpFailsWhenPositionsChangedBeforeAccept() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);
        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 3.0, 5.0);

        a.send(Protocol.helpRequest());
        b.waitFor(Protocol.HELP_REQ);
        moveTo(a, b, 2.0, 5.5); // 수락 전에 a 가 미끄러져 내려옴 → 높이 차 0.5m

        b.send(Protocol.helpAccept());
        for (TestClient c : List.of(a, b)) {
            Message r = c.waitFor(Protocol.HELP_RESULT);
            assertEquals(b.id, r.intArg(0));
            assertFalse(r.boolArg(1));
            assertFalse(r.arg(4).isEmpty(), "실패 이유");
        }
    }

    @Test
    void summitPlayerCannotHelp() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);
        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 3.0, 5.0);
        a.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        a.waitFor(Protocol.CHECKPOINT);

        a.send(Protocol.helpRequest());
        a.waitForError(Protocol.ERR_HELP_INVALID);
    }

    // ------------------------------------------------------------------
    // 게임 중 채팅
    // ------------------------------------------------------------------

    @Test
    void chatDuringClimb() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);
        b.send(Protocol.chat("기다려! | 금방 감"));
        for (TestClient c : List.of(a, b)) {
            Message m = c.waitFor(Protocol.CHAT);
            assertEquals(b.id, m.intArg(0));
            assertEquals("기다려! / 금방 감", m.arg(2));
        }
    }
}
