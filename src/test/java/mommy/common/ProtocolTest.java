package mommy.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 공통 프로토콜 인코딩/디코딩이 서로 맞는지 확인 (담당: 팀장) */
class ProtocolTest {

    @Test
    void stateRoundTrip() {
        PlayerState s = new PlayerState(3.2, 10.5, 0.1, 1.5708, 1.8, -0.25, 2.0);
        Message c2s = Message.parse(Protocol.state(s));
        assertEquals(Protocol.STATE, c2s.command());
        PlayerState a = Protocol.parseClientState(c2s);
        assertEquals(3.2, a.x(), 1e-3);
        assertEquals(1.5708, a.hammerAngle(), 1e-3);

        Message s2c = Message.parse(Protocol.relayState(7, a));
        assertEquals(7, s2c.intArg(0));
        PlayerState b = Protocol.parseRelayedState(s2c);
        assertEquals(10.5, b.y(), 1e-3);
        assertEquals(-0.25, b.vx(), 1e-3);
    }

    @Test
    void roomStateRoundTrip() {
        RoomState room = new RoomState(3, "엄마|아빠 방", List.of(
                new RoomState.Player(1, "허윤", Role.MOM, true),
                new RoomState.Player(2, "이성수", null, false)));
        String line = Protocol.roomState(room);
        RoomState back = Protocol.parseRoomState(Message.parse(line));
        assertEquals(3, back.roomId());
        assertEquals("엄마/아빠 방", back.name()); // 구분자는 '/' 로 바뀜
        assertEquals(Role.MOM, back.find(1).role());
        assertNull(back.find(2).role());
        assertTrue(back.find(1).ready());
        assertTrue(back.isRoleTakenByOther(Role.MOM, 2));
    }

    @Test
    void roomStateCarriesStartPointAndOldFormatMeansBegin() {
        RoomState room = new RoomState(5, "뒷부분 방", List.of(new RoomState.Player(1, "허윤", Role.MOM, false)),
                "", StartPoint.ESCAPE);
        assertEquals(StartPoint.ESCAPE, Protocol.parseRoomState(Message.parse(Protocol.roomState(room))).startPoint());
        // 예전 서버가 보낸 ROOM_STATE (끝에 시작 지점 없음) → 처음부터
        RoomState old = Protocol.parseRoomState(Message.parse("ROOM_STATE|5|방||1|1|허윤|MOM|0"));
        assertEquals(StartPoint.BEGIN, old.startPoint());
        assertEquals("ROOM_START_AT|LAST_CLIMB", Protocol.roomStartAt(StartPoint.LAST_CLIMB));
        assertNull(StartPoint.parse("SOMEWHERE"));
    }

    @Test
    void roomListRoundTrip() {
        List<RoomSummary> rooms = List.of(new RoomSummary(1, "A", 1, false), new RoomSummary(2, "B", 2, true));
        List<RoomSummary> back = Protocol.parseRoomList(Message.parse(Protocol.roomList(rooms)));
        assertEquals(rooms, back);
        assertEquals(0, Protocol.parseRoomList(Message.parse(Protocol.roomList(List.of()))).size());
    }

    @Test
    void roomPasswordGoesOnlyToMembersAndListShowsLock() {
        RoomState room = new RoomState(4, "비밀 방", List.of(new RoomState.Player(7, "허윤", null, false)), "1234");
        RoomState back = Protocol.parseRoomState(Message.parse(Protocol.roomState(room)));
        assertEquals("1234", back.password());
        assertTrue(back.locked());
        assertTrue(back.isOwner(7));
        assertFalse(new RoomState(4, "열린 방", List.of()).locked());

        // 로비 목록에는 자물쇠 표시만 가고 비밀번호 글자는 안 간다
        String list = Protocol.roomList(List.of(new RoomSummary(4, "비밀 방", 1, false, true)));
        assertFalse(list.contains("1234"));
        assertTrue(Protocol.parseRoomList(Message.parse(list)).get(0).locked());

        // 다듬기: '|' 는 '/', 최대 길이, null 은 빈 값(= 비밀번호 없음)
        assertEquals("ROOM_CREATE|방|a/b", Protocol.roomCreate("방", "a|b"));
        assertEquals("ROOM_CREATE|방|", Protocol.roomCreate("방"));
        assertEquals(GameConfig.ROOM_PASSWORD_MAX, Protocol.cleanPassword("12345678901234567890").length());
        assertEquals("ROOM_JOIN|3|", Protocol.roomJoin(3));
        assertEquals("ROOM_JOIN|3|abc", Protocol.roomJoin(3, " abc "));
        assertEquals("ROOM_PASSWORD|", Protocol.roomPassword(null));
    }

    @Test
    void chatKeepsSpacesAndDropsSeparator() {
        Message m = Message.parse(Protocol.chatFrom(2, "아빠", "여기 | 위로 와!"));
        assertEquals("여기 / 위로 와!", m.arg(2));
        assertEquals("CHAT|여기!", Protocol.chat("여기!"));
    }

    @Test
    void numbersUseDotEvenInOtherLocales() {
        java.util.Locale old = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY); // 소수점이 ',' 인 로케일
            assertEquals("THREAT|DOLL|1.500|2.000|4000", Protocol.threat("DOLL", 1.5, 2.0, 4000));
        } finally {
            java.util.Locale.setDefault(old);
        }
    }

    @Test
    void helpResultAndScene() {
        Message m = Message.parse(Protocol.helpResult(2, true, 4.0, 20.5, ""));
        assertEquals(6 - 1, m.argCount());
        assertTrue(m.boolArg(1));
        assertEquals(SceneId.PROLOGUE, SceneId.parse(Message.parse(Protocol.scenePlay(SceneId.PROLOGUE)).arg(0)));
        assertEquals(SceneId.STORY_2, SceneId.storyFor(2));
    }
}
