package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.SceneId;
import mommy.common.StartPoint;

/**
 * 시작 지점 고르기 (ROOM_START_AT): 방장이 대기실에서 처음부터 / 마지막 등반 / 3D 탈출 중 하나를 고른다.
 */
class StartPointTest extends ServerTestBase {

    /** a=엄마, b=아빠로 둘 다 준비 (START 까지는 기다리지 않음) */
    private void bothReady(TestClient a, TestClient b) throws Exception {
        a.send(Protocol.role(Role.MOM));
        b.send(Protocol.role(Role.DAD));
        a.send(Protocol.ready(true));
        b.send(Protocol.ready(true));
    }

    /** 방장 a 가 시작 지점을 고르고 둘 다 그 값이 담긴 ROOM_STATE 를 받을 때까지 */
    private void pick(TestClient a, TestClient b, StartPoint sp) throws Exception {
        a.send(Protocol.roomStartAt(sp));
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.ROOM_STATE, m -> Protocol.parseRoomState(m).startPoint() == sp);
        }
    }

    @Test
    void onlyOwnerPicksAndBothSeeIt() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        twoInRoom(a, b);

        b.send(Protocol.roomStartAt(StartPoint.ESCAPE));
        b.waitForError(Protocol.ERR_NOT_ROOM_OWNER);

        pick(a, b, StartPoint.ESCAPE);
        b.send("ROOM_START_AT|SOMEWHERE");
        b.waitForError(Protocol.ERR_BAD_REQUEST);
    }

    @Test
    void escapeStartGoesStraightTo3dAndKeepsChoiceAfterwards() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        twoInRoom(a, b);
        pick(a, b, StartPoint.ESCAPE);
        bothReady(a, b);

        Message esc = null;
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.START);
            Message m = c.next();
            assertEquals(Protocol.ESCAPE_START, m.command(), "START 바로 다음이 ESCAPE_START (컷신·등반 없음)");
            if (c == a) esc = m;
        }

        a.send(Protocol.roomStartAt(StartPoint.BEGIN));
        a.waitForError(Protocol.ERR_ROOM_PLAYING);

        escapeTogether(a, b, esc);
        for (TestClient c : List.of(a, b)) {
            assertTrue(c.waitFor(Protocol.CLEAR).longArg(0) >= 0);
            assertScene(c.next(), SceneId.ENDING);
        }
        bothDone(SceneId.ENDING, a, b);
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.GAME_OVER);
            RoomState rs = Protocol.parseRoomState(c.waitFor(Protocol.ROOM_STATE));
            assertEquals(StartPoint.ESCAPE, rs.startPoint(), "끝나고 대기실로 와도 고른 값은 남는다");
        }
    }

    @Test
    void lastClimbStartsAtLastCheckpointWithoutCutscenes() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        twoInRoom(a, b);
        pick(a, b, StartPoint.LAST_CLIMB);
        bothReady(a, b);

        int last = GameConfig.STORY_CHECKPOINTS;
        for (TestClient c : List.of(a, b)) {
            c.waitFor(Protocol.START);
            assertEquals(Protocol.respawn(last), c.next().raw(), "마지막 체크포인트 위에서");
            assertEquals(Protocol.CLIMB_START, c.next().command(), "컷신 없이 바로 등반");
        }

        // 정상에 닿으면 스토리 없이 바로 정상 단계
        int summit = GameConfig.SUMMIT_INDEX;
        a.send(Protocol.checkpoint(summit));
        b.send(Protocol.checkpoint(summit));
        a.waitFor(Protocol.SUMMIT_START);
        b.waitFor(Protocol.SUMMIT_START);
    }
}
