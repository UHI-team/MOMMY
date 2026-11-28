package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.SceneId;

/**
 * 스페이스 연타 테스트 (12주차).
 *   - 인형이 붙잡으면 MASH_START, 두 사람의 MASH 를 합쳐 MASH_PROGRESS
 *   - 5초 안에 채우면 MASH_RESULT|1 + DOLL_GONE|id|PUSHED
 *   - 못 채우면 MASH_RESULT|0 + DOLL_GONE|id|RESET → SCENE_PLAY|PUSHED → 둘 다 SCENE_DONE → RESPAWN|0 → CLIMB_START
 *   - 사람마다 초당 14번까지만 센다, 연타 중에는 스토리·끌어올리기를 미룬다, 연타 중 나가기
 *
 * 서버 타이머를 끄고 tick(now) 을 직접 불러 인형을 붙잡게 하고 연타 시간을 끝낸다.
 *
 * 담당: 서버팀
 */
class MashTest extends ServerTestBase {

    private TestClient a;
    private TestClient b;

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
    }

    /**
     * 정체 시간을 넘겨 인형을 내보내고, 충분히 시간을 보내 더 낮은 b 를 붙잡게 한다.
     * @return 붙잡은 시각 (연타 시작 시각)
     */
    private long dollCatchesB(int expectedRequired) throws Exception {
        long t = Room.now();
        room().tick(t);
        long spawn = t + DollTest.IDLE_MS + 10;
        room().tick(spawn);
        long caught = spawn + 20_000; // 8m 아래에서 20초면 충분히 닿는다
        room().tick(caught);
        String mashStart = "MASH_START|1|" + b.id + "|" + expectedRequired + "|" + GameConfig.MASH_DURATION_MS;
        assertEquals(mashStart, a.waitFor(Protocol.MASH_START).raw());
        assertEquals(mashStart, b.waitFor(Protocol.MASH_START).raw());
        // 붙잡힌 뒤 점프스케어(CATCH_SCARE_MS)가 끝나야 연타를 센다
        long open = caught + GameConfig.CATCH_SCARE_MS;
        room().tick(open);
        for (TestClient c : new TestClient[] {a, b}) { // 이 tick 이 보낸 인형 위치(구간에 따라 여러 마리)는 읽어서 버린다
            List<Message> got = c.sync();
            assertFalse(got.isEmpty(), "인형 위치가 와야 함");
            assertTrue(got.stream().allMatch(m -> m.is(Protocol.DOLL)), "인형 위치만 와야 함: " + got);
        }
        return open;
    }

    /**
     * 두 사람이 번갈아 required 번을 채운다. 한 사람은 1초에 MASH_MAX_PER_SECOND(14)번까지만 세므로
     * 둘이 14번씩 친 뒤 1초 쉬고 이어서 친다 (대개편: 구간 0 도 30번이라 한 번에 다 치면 넘친다).
     */
    private void mashTogether(int required) throws Exception {
        int left = required;
        while (left > 0) {
            int ma = Math.min(GameConfig.MASH_MAX_PER_SECOND, (left + 1) / 2);
            int mb = Math.min(GameConfig.MASH_MAX_PER_SECOND, left - ma);
            sendMash(a, ma);
            sendMash(b, mb);
            left -= ma + mb;
            if (left > 0) {
                Thread.sleep(1050);
            }
        }
    }

    private static void sendMash(TestClient c, int times) throws Exception {
        for (int i = 0; i < times; i++) {
            c.send(Protocol.mash());
        }
    }

    /** MASH_RESULT 가 올 때까지 받은 MASH_PROGRESS 의 "지금 횟수"들 */
    private static List<Integer> progressUntilResult(TestClient c) throws Exception {
        List<Integer> counts = new ArrayList<>();
        while (true) {
            Message m = c.next();
            if (m.is(Protocol.MASH_RESULT)) {
                assertEquals("MASH_RESULT|1", m.raw());
                return counts;
            }
            assertEquals(Protocol.MASH_PROGRESS, m.command(), "연타 중에는 MASH_PROGRESS 만 와야 함: " + m);
            counts.add(m.intArg(0));
        }
    }

    @Test
    void bothPlayersMashTogetherToPushDollAway() throws Exception {
        climbWithPositions();
        int required = GameRules.mashRequired(0);
        dollCatchesB(required); // 구간 0 → 30번

        // 붙잡혀 있는 동안은 끌어올려주기도 안 된다
        a.send(Protocol.helpRequest());
        a.waitForError(Protocol.ERR_HELP_INVALID);

        mashTogether(required);
        for (TestClient c : new TestClient[] {a, b}) {
            List<Integer> counts = progressUntilResult(c);
            assertEquals(required, counts.size(), "센 MASH 마다 MASH_PROGRESS");
            for (int i = 0; i < counts.size(); i++) {
                assertEquals(i + 1, counts.get(i), "두 사람 합이 1씩 늘어남");
            }
            assertEquals("DOLL_GONE|1|" + Protocol.GONE_PUSHED, c.next().raw());
        }

        // 결과가 난 뒤 늦게 온 MASH 는 조용히 버린다
        sendMash(a, 3);
        expectNothing(a, b);
    }

    @Test
    void mashIsCountedAtMost14PerPersonPerSecond() throws Exception {
        climbWithPositions();
        int required = GameRules.mashRequired(0);
        dollCatchesB(required);

        sendMash(a, 30); // 한꺼번에 30번 (매크로) → 1초 안에는 14번까지만
        List<Message> got = a.sync();
        assertEquals(GameConfig.MASH_MAX_PER_SECOND, got.size(), "센 것만 MASH_PROGRESS: " + got);
        assertEquals("MASH_PROGRESS|14|" + required, got.get(got.size() - 1).raw());

        sendMash(b, 14); // b 의 몫은 따로 센다 → 14 + 14 = 28
        b.waitFor(Protocol.MASH_PROGRESS, m -> m.intArg(0) == 28);
        Thread.sleep(1050); // 1초가 지나면 다시 센다 → 2번 더 = 30 → 성공
        sendMash(b, required - 28);
        b.waitFor(Protocol.MASH_RESULT, m -> m.boolArg(0));
        a.waitFor(Protocol.MASH_RESULT, m -> m.boolArg(0));
    }

    @Test
    void mashFailureSendsBothBackToStartWithoutReplayingStory() throws Exception {
        climbWithPositions();
        a.send(Protocol.checkpoint(1));
        b.send(Protocol.checkpoint(1));
        waitScene(SceneId.STORY_1, a, b);
        finishSceneAndClimb(SceneId.STORY_1, a, b); // 스토리 1 은 봤다
        a.send(Protocol.checkpoint(2));
        a.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == 2);
        b.waitFor(Protocol.CHECKPOINT, m -> m.intArg(1) == 2);

        // a 가 체크포인트 2 → 인형 무리 구간 2 → 두 마리(1번은 더 낮은 b, 2번은 a). b 는 체크포인트 1 → 1번 인형은 구간 1 → 45번
        long caught = dollCatchesB(GameRules.mashRequired(1));
        sendMash(a, 5);
        a.waitFor(Protocol.MASH_PROGRESS, m -> m.intArg(0) == 5);
        b.waitFor(Protocol.MASH_PROGRESS, m -> m.intArg(0) == 5);

        room().tick(caught + GameConfig.MASH_DURATION_MS - 100); // 아직 시간 안: 인형 두 마리 위치만
        for (TestClient c : new TestClient[] {a, b}) {
            assertEquals(Protocol.DOLL, c.next().command());
            assertEquals(Protocol.DOLL, c.next().command());
        }
        expectNothing(a, b);

        room().tick(caught + GameConfig.MASH_DURATION_MS); // 5초 끝 → 실패: 인형이 모두 물러감
        for (TestClient c : new TestClient[] {a, b}) {
            expectNext("MASH_RESULT|0", c);
            expectNext("DOLL_GONE|1|" + Protocol.GONE_RESET, c);
            expectNext("DOLL_GONE|2|" + Protocol.GONE_RESET, c);
            assertScene(c.next(), SceneId.PUSHED);
        }
        sendMash(b, 3); // 컷신 중 MASH 는 무시
        expectNothing(b, a);

        bothDone(SceneId.PUSHED, a, b);
        for (TestClient c : new TestClient[] {a, b}) {
            c.waitFor(Protocol.SCENE_PROGRESS, m -> m.intArg(1) == 2);
            expectNext("RESPAWN|0", c); // 둘 다 맨 처음으로
            expectNext(Protocol.CLIMB_START, c);
        }

        // 위치는 새로 받아야 안다 (지난 위치로 판정하지 않음): 망치는 내밀 수 있어도 잡기 판정은 안 된다
        a.send(Protocol.helpRequest());
        expectNext(Protocol.helpState(a.id, b.id, Protocol.HELP_OFFER, ""), a, b);
        b.send(Protocol.helpAccept());
        b.waitForError(Protocol.ERR_HELP_INVALID);
        a.send(Protocol.helpRequest());
        expectNext(Protocol.helpState(a.id, b.id, Protocol.HELP_NONE, "거둠"), a, b);
        room().tick(caught + 100 * DollTest.IDLE_MS);
        expectNothing(a, b);

        // 도착 기록은 0 으로 돌아가서 다시 도착하면 다시 알린다. 이미 본 스토리 1 은 다시 틀지 않는다.
        a.send(Protocol.checkpoint(1));
        expectNext("CHECKPOINT|" + a.id + "|1", a, b);
        b.send(Protocol.checkpoint(1));
        expectNext("CHECKPOINT|" + b.id + "|1", a, b);
        expectNothing(b, a);
        a.send(Protocol.checkpoint(2));
        expectNext("CHECKPOINT|" + a.id + "|2", a, b);
    }

    @Test
    void storyIsDeferredUntilMashSucceeds() throws Exception {
        climbWithPositions();
        int required = GameRules.mashRequired(0);
        dollCatchesB(required);

        // 연타 중에 둘 다 체크포인트 1 에 닿음 → 기록·알림만, 스토리는 연타가 끝난 뒤
        a.send(Protocol.checkpoint(1));
        expectNext("CHECKPOINT|" + a.id + "|1", a, b);
        b.send(Protocol.checkpoint(1));
        expectNext("CHECKPOINT|" + b.id + "|1", a, b);
        assertTrue(b.sync().stream().noneMatch(m -> m.is(Protocol.SCENE_PLAY)), "연타 중에 스토리가 시작됨");
        expectNothing(a);

        mashTogether(required);
        for (TestClient c : new TestClient[] {a, b}) {
            progressUntilResult(c);
            expectNext("DOLL_GONE|1|" + Protocol.GONE_PUSHED, c);
            assertScene(c.next(), SceneId.STORY_1);
        }
    }

    @Test
    void mashOutsideMashIsIgnored() throws Exception {
        climbWithPositions();
        sendMash(a, 3); // 인형이 없음
        expectNothing(a, b);
    }

    @Test
    void leavingDuringMashEndsGameCleanly() throws Exception {
        climbWithPositions();
        long caught = dollCatchesB(GameRules.mashRequired(0));
        sendMash(b, 3);
        a.waitFor(Protocol.MASH_PROGRESS, m -> m.intArg(0) == 3);
        b.waitFor(Protocol.MASH_PROGRESS, m -> m.intArg(0) == 3);

        a.send(Protocol.leave()); // 붙잡지 않은 사람이 나감
        expectNext("DOLL_GONE|1|" + Protocol.GONE_RESET, b); // 남은 사람 화면에서 인형·게이지를 치우게
        assertEquals("LEAVE|" + a.id + "|" + a.nickname, b.next().raw());
        RoomState rs = Protocol.parseRoomState(b.next());
        assertEquals(1, rs.players().size());

        // 대기실: 타이머·MASH 가 아무것도 만들지 않는다
        room().tick(caught + GameConfig.MASH_DURATION_MS + 10);
        sendMash(b, 3);
        expectNothing(b);

        // 새 사람이 들어와서 다시 시작할 수 있다
        TestClient c = login("구경꾼");
        c.send(Protocol.roomJoin(roomId));
        c.waitFor(Protocol.ROOM_STATE);
        c.send(Protocol.role(Role.MOM)); // b 는 아빠 그대로
        c.waitFor(Protocol.ROOM_STATE, m -> m.raw().contains("|MOM|"));
        b.send(Protocol.ready(true));
        c.send(Protocol.ready(true));
        c.waitFor(Protocol.START);
        assertScene(c.waitFor(Protocol.SCENE_PLAY), SceneId.PROLOGUE);
    }
}
