package mommy.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void roomListRoundTrip() {
        List<RoomSummary> rooms = List.of(new RoomSummary(1, "A", 1, false), new RoomSummary(2, "B", 2, true));
        List<RoomSummary> back = Protocol.parseRoomList(Message.parse(Protocol.roomList(rooms)));
        assertEquals(rooms, back);
        assertEquals(0, Protocol.parseRoomList(Message.parse(Protocol.roomList(List.of()))).size());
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
