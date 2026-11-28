package mommy.common.escape;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.Message;
import mommy.common.Protocol;

/** 3D 탈출 메시지 만들기 ↔ 해석이 서로 맞는지 (담당: 허윤) */
class EscapeProtocolTest {

    @Test
    void fstateRoundTrip() {
        FpsState s = new FpsState(38.5, -1.234, 21.75, -135.5, 12.25);
        Message c2s = Message.parse(Protocol.fstate(s));
        assertEquals(Protocol.FSTATE, c2s.command());
        assertEquals(5, c2s.argCount());
        FpsState a = Protocol.parseClientFstate(c2s);
        assertEquals(38.5, a.x(), 1e-3);
        assertEquals(-1.234, a.y(), 1e-3);
        assertEquals(21.75, a.z(), 1e-3);
        assertEquals(-135.5, a.yaw(), 1e-3);
        assertEquals(12.25, a.pitch(), 1e-3);

        Message s2c = Message.parse(Protocol.relayFstate(9, a));
        assertEquals(9, s2c.intArg(0));
        FpsState b = Protocol.parseRelayedFstate(s2c);
        assertEquals(a, new FpsState(b.x(), b.y(), b.z(), b.yaw(), b.pitch()));
    }

    @Test
    void escapeMessagesRoundTrip() {
        Message start = Message.parse(Protocol.escapeStart(5, 10.0, 26.6));
        assertEquals(Protocol.ESCAPE_START, start.command());
        assertEquals(5, start.intArg(0));
        assertEquals(10.0, start.doubleArg(1), 1e-3);
        assertEquals(26.6, start.doubleArg(2), 1e-3);

        assertEquals("KEY_PICK", Protocol.keyPick());
        assertEquals("DOOR_OPEN", Protocol.doorOpen());
        assertEquals("KEY_STATE|3", Protocol.keyState(3));
        assertEquals("KEY_STATE|0", Protocol.keyState(0));
        assertEquals("EXIT_STATE|1", Protocol.exitState(true));
        assertEquals("EXIT_STATE|0", Protocol.exitState(false));
        assertEquals("ESCAPE_CAUGHT|2", Protocol.escapeCaught(2));

        Message doll = Message.parse(Protocol.fdoll(1, Protocol.FDOLL_DOCTOR, 38.5, 6.25, 90));
        assertEquals(Protocol.FDOLL, doll.command());
        assertEquals(1, doll.intArg(0));
        assertEquals("DOCTOR", doll.arg(1));
        assertEquals(38.5, doll.doubleArg(2), 1e-3);
        assertEquals(6.25, doll.doubleArg(3), 1e-3);
        assertEquals(90, doll.doubleArg(4), 1e-3);
    }

    @Test
    void wrapAndLerpUseShortestTurn() {
        assertEquals(-170, FpsState.wrapDegrees(190), 1e-9);
        assertEquals(170, FpsState.wrapDegrees(-190), 1e-9);
        assertEquals(-180, FpsState.wrapDegrees(180), 1e-9);
        FpsState a = new FpsState(0, 0, 0, 170, 0), b = new FpsState(2, 0, 0, -170, 10);
        FpsState mid = FpsState.lerp(a, b, 0.5);
        assertEquals(1, mid.x(), 1e-9);
        assertEquals(5, mid.pitch(), 1e-9);
        assertEquals(180, Math.abs(mid.yaw()), 1e-9); // 340도 돌지 않고 20도만
    }

    @Test
    void finiteCheck() {
        assertTrue(new FpsState(1, 2, 3, 4, 5).isFinite());
        assertFalse(new FpsState(Double.NaN, 2, 3, 4, 5).isFinite());
        assertFalse(new FpsState(1, 2, 3, Double.POSITIVE_INFINITY, 5).isFinite());
    }
}
