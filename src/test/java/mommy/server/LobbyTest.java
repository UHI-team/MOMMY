package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;

/**
 * 로비·대기실 테스트: 로그인, 방 만들기/입장/꽉 참, 역할·준비, 채팅, 잘못된 메시지, 나가기.
 *
 * 담당: 서버팀
 */
class LobbyTest extends ServerTestBase {

    @Test
    void loginGivesIdAndRoomList() throws Exception {
        TestClient a = connect("a");
        a.send(Protocol.login("허윤"));
        Message ok = a.next();
        assertEquals(Protocol.LOGIN_OK, ok.command());
        assertEquals("허윤", ok.arg(1));
        Message list = a.next(); // LOGIN_OK 바로 다음에 방 목록
        assertEquals(Protocol.ROOM_LIST, list.command());
        assertEquals(0, list.intArg(0));
        assertEquals(1, server.getPlayerCount());
    }

    @Test
    void duplicateOrBadNicknameFails() throws Exception {
        TestClient a = login("허윤");
        TestClient b = connect("b");

        b.send(Protocol.login("허윤"));
        assertEquals(Protocol.LOGIN_FAIL, b.next().command());

        b.send("LOGIN|");
        assertEquals(Protocol.LOGIN_FAIL, b.next().command());

        b.send("LOGIN|1234567890123"); // 13자
        assertEquals(Protocol.LOGIN_FAIL, b.next().command());

        b.login("이성수"); // 실패한 뒤에도 같은 연결로 다시 로그인할 수 있다
        assertNotEquals(a.id, b.id);
        assertEquals(2, server.getPlayerCount());
    }

    @Test
    void nicknameIsFreedWhenDisconnected() throws Exception {
        TestClient a = login("허윤");
        a.close();
        waitUntil("로그인 0명", () -> server.getPlayerCount() == 0);
        login("허윤"); // 같은 닉네임으로 다시 들어올 수 있다
    }

    @Test
    void commandsBeforeLoginAreRejected() throws Exception {
        TestClient a = connect("a");
        a.send(Protocol.roomListRequest());
        assertEquals(Protocol.ERR_NOT_LOGGED_IN, a.next().arg(0));
        assertEquals(0, server.getPlayerCount()); // 접속만 한 사람은 플레이어로 세지 않는다
        assertEquals(1, server.getConnectionCount());
    }

    @Test
    void badMessagesDoNotKillTheConnection() throws Exception {
        TestClient a = login("허윤");
        a.send("");
        assertEquals(Protocol.ERR_BAD_REQUEST, a.waitFor(Protocol.ERROR).arg(0));
        a.send("NONSENSE|1|2");
        assertEquals(Protocol.ERR_BAD_REQUEST, a.waitFor(Protocol.ERROR).arg(0));
        a.send("ROOM_JOIN|abc");
        assertEquals(Protocol.ERR_BAD_REQUEST, a.waitFor(Protocol.ERROR).arg(0));
        a.send("ROOM_JOIN");
        assertEquals(Protocol.ERR_BAD_REQUEST, a.waitFor(Protocol.ERROR).arg(0));
        a.send(Protocol.role(Role.MOM));
        assertEquals(Protocol.ERR_NOT_IN_ROOM, a.waitFor(Protocol.ERROR).arg(0));

        // 그래도 연결은 살아 있다
        a.send(Protocol.roomListRequest());
        a.waitFor(Protocol.ROOM_LIST);
    }

    @Test
    void createJoinFullAndNotFound() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        TestClient c = login("구경꾼");

        a.send(Protocol.roomCreate("허윤의 방"));
        RoomState rs = Protocol.parseRoomState(a.waitFor(Protocol.ROOM_STATE));
        assertEquals("허윤의 방", rs.name());
        assertEquals(1, rs.players().size());
        assertEquals(a.id, rs.players().get(0).playerId());
        assertNull(rs.players().get(0).role());

        // 로비에 있는 사람은 새 방 목록을 받는다
        List<RoomSummary> rooms = Protocol.parseRoomList(c.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1));
        assertEquals(rs.roomId(), rooms.get(0).roomId());
        assertEquals(1, rooms.get(0).playerCount());

        b.send(Protocol.roomJoin(rs.roomId()));
        RoomState both = Protocol.parseRoomState(a.waitFor(Protocol.ROOM_STATE));
        assertEquals(2, both.players().size());
        assertEquals(both, Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE)));
        c.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1 && m.intArg(3) == 2);

        c.send(Protocol.roomJoin(rs.roomId()));
        c.waitForError(Protocol.ERR_ROOM_FULL);
        c.send(Protocol.roomJoin(999));
        c.waitForError(Protocol.ERR_ROOM_NOT_FOUND);

        // 방 안에서 또 만들거나 들어가려 하면 거절
        a.send(Protocol.roomCreate("두 번째"));
        a.waitForError(Protocol.ERR_BAD_REQUEST);
    }

    @Test
    void passwordRoomJoinChangeAndClear() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        TestClient c = login("구경꾼");

        a.send(Protocol.roomCreate("비밀 방", "mommy"));
        RoomState rs = Protocol.parseRoomState(a.waitFor(Protocol.ROOM_STATE));
        assertEquals("mommy", rs.password());
        assertTrue(rs.isOwner(a.id));

        // 로비 목록에는 자물쇠 표시만 가고 비밀번호 글자는 안 간다
        Message list = c.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1);
        assertTrue(Protocol.parseRoomList(list).get(0).locked());
        assertFalse(list.raw().contains("mommy"));

        // 틀리면 못 들어온다 (빈 값, 대소문자 다름)
        b.send(Protocol.roomJoin(rs.roomId()));
        b.waitForError(Protocol.ERR_WRONG_PASSWORD);
        b.send(Protocol.roomJoin(rs.roomId(), "MOMMY"));
        b.waitForError(Protocol.ERR_WRONG_PASSWORD);
        b.send(Protocol.roomJoin(rs.roomId(), "mommy"));
        RoomState both = Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE));
        assertEquals(2, both.players().size());
        assertEquals("mommy", both.password()); // 들어온 사람도 비밀번호를 본다 (친구에게 알려 줄 수 있게)

        // 방장이 아니면 못 바꾼다
        b.send(Protocol.roomPassword("hack"));
        b.waitForError(Protocol.ERR_NOT_ROOM_OWNER);

        // 방장이 바꾸면 둘 다 새 비밀번호를 받는다
        a.send(Protocol.roomPassword("new1"));
        a.waitFor(Protocol.ROOM_STATE, m -> m.arg(2).equals("new1"));
        b.waitFor(Protocol.ROOM_STATE, m -> m.arg(2).equals("new1"));

        // 방장이 나가면 남은 사람이 방장이 되고, 풀면 누구나 들어온다
        a.send(Protocol.leave());
        RoomState alone = Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE, m -> m.intArg(3) == 1));
        assertTrue(alone.isOwner(b.id));
        b.send(Protocol.roomPassword(""));
        assertFalse(Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE, m -> m.arg(2).isEmpty())).locked());
        c.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1 && !m.boolArg(5));
        c.send(Protocol.roomJoin(rs.roomId()));
        assertEquals(2, Protocol.parseRoomState(c.waitFor(Protocol.ROOM_STATE)).players().size());
    }

    @Test
    void cannotChangePasswordWhilePlaying() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        a.send(Protocol.roomCreate("방", "1"));
        int roomId = Protocol.parseRoomState(a.waitFor(Protocol.ROOM_STATE)).roomId();
        b.send(Protocol.roomJoin(roomId, "1"));
        b.waitFor(Protocol.ROOM_STATE);
        a.send(Protocol.role(Role.MOM));
        b.send(Protocol.role(Role.DAD));
        a.send(Protocol.ready(true));
        b.send(Protocol.ready(true));
        a.waitFor(Protocol.START);
        a.send(Protocol.roomPassword(""));
        a.waitForError(Protocol.ERR_ROOM_PLAYING);
    }

    @Test
    void emptyRoomNameGetsDefault() throws Exception {
        TestClient a = login("허윤");
        a.send("ROOM_CREATE|");
        assertEquals("허윤의 방", a.waitFor(Protocol.ROOM_STATE).arg(1));
    }

    @Test
    void leaveWhileWaitingAndEmptyRoomIsRemoved() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        TestClient c = login("구경꾼");
        twoInRoom(a, b);

        a.send(Protocol.leave());
        Message left = b.waitFor(Protocol.LEAVE);
        assertEquals(a.id, left.intArg(0));
        assertEquals("허윤", left.arg(1));
        assertEquals(1, Protocol.parseRoomState(b.next()).players().size(), "LEAVE 다음에 1명짜리 ROOM_STATE");
        a.waitFor(Protocol.ROOM_LIST); // 나간 사람은 로비에서 목록을 받는다

        b.send(Protocol.leave());
        c.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 0); // 빈 방은 사라진다
        waitUntil("방 0개", () -> server.getRoomSummaries().isEmpty());
    }

    @Test
    void roleConflictAndReadyRules() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        twoInRoom(a, b);

        a.send(Protocol.role(Role.MOM));
        RoomState s = Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE));
        assertEquals(Role.MOM, s.find(a.id).role());

        b.send(Protocol.role(Role.MOM)); // 상대가 이미 고른 역할
        b.waitForError(Protocol.ERR_ROLE_TAKEN);
        b.send(Protocol.ready(true)); // 역할 없이 준비
        b.waitForError(Protocol.ERR_ROLE_REQUIRED);

        a.send(Protocol.ready(true));
        s = Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE));
        assertTrue(s.find(a.id).ready());

        a.send(Protocol.role(Role.DAD)); // 역할을 바꾸면 준비가 풀린다
        s = Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE));
        assertEquals(Role.DAD, s.find(a.id).role());
        assertFalse(s.find(a.id).ready());

        b.send(Protocol.role(Role.MOM)); // 이제 엄마는 비었다
        s = Protocol.parseRoomState(b.waitFor(Protocol.ROOM_STATE));
        assertEquals(Role.MOM, s.find(b.id).role());
    }

    @Test
    void bothReadyStartsGameAndRoomBecomesPlaying() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        TestClient c = login("구경꾼");
        startGame(a, b); // START, SCENE_PLAY|PROLOGUE 까지 확인

        c.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1 && m.boolArg(4)); // 진행 중
        c.send(Protocol.roomJoin(roomId));
        c.waitForError(Protocol.ERR_ROOM_PLAYING);

        a.send(Protocol.role(Role.DAD)); // 게임 중에는 역할을 못 바꾼다
        a.waitForError(Protocol.ERR_ROOM_PLAYING);
    }

    @Test
    void chatGoesToBothWithSender() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        twoInRoom(a, b);

        a.send(Protocol.chat("여기!"));
        for (TestClient c : List.of(a, b)) {
            Message m = c.waitFor(Protocol.CHAT);
            assertEquals(a.id, m.intArg(0));
            assertEquals("허윤", m.arg(1));
            assertEquals("여기!", m.arg(2));
        }
    }
}
