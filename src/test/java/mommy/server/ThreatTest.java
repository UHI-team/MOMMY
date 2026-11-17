package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.SceneId;

/**
 * 인형 위협 판정 테스트 (정체 시간 기본 45초).
 *
 * 45초를 실제로 기다릴 수는 없으니 서버 타이머를 끄고, 방의 tick(now) 를 테스트가 직접 부르면서
 * now 에 미래 시각을 넣는다. 그래서 sleep 없이 바로 끝나고 결과도 항상 같다.
 * 실제 타이머로 THREAT 가 오는지는 ThreatRealTimerTest 에서 본다.
 *
 * 담당: 서버팀
 */
class ThreatTest extends ServerTestBase {

    private static final long IDLE_MS = GameConfig.THREAT_IDLE_SECONDS * 1000L;
    private static final long COOLDOWN_MS = GameConfig.THREAT_COOLDOWN_SECONDS * 1000L;

    private TestClient a;
    private TestClient b;
    private Room room;

    @Override
    protected boolean runTimer() {
        return false; // tick 은 테스트가 직접 부른다
    }

    /** 등반 시작, a 는 (2,10), b 는 (4,3) */
    private void climbWithPositions() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startClimbing(a, b);
        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 4.0, 3.0);
        room = server.findRoom(roomId);
    }

    /** 지금까지 a 에게 THREAT 가 왔는지 */
    private boolean threatArrived() throws Exception {
        return a.sync().stream().anyMatch(m -> m.is(Protocol.THREAT));
    }

    @Test
    void threatAfterIdleTimeThenCooldown() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t); // 기준 높이 잡기
        room.tick(t + IDLE_MS - 1000);
        assertFalse(threatArrived(), "정체 시간 전에는 없음");

        room.tick(t + IDLE_MS + 10);
        Message threat = a.waitFor(Protocol.THREAT);
        assertEquals(4.0 + GameRules.DOLL_OFFSET_X, threat.doubleArg(1), 1e-3, "더 낮은 b 근처");
        b.waitFor(Protocol.THREAT); // 두 사람 모두에게

        room.tick(t + IDLE_MS + 10 + COOLDOWN_MS - 1000);
        assertFalse(threatArrived(), "쿨다운 중에는 없음");
        room.tick(t + IDLE_MS + 10 + COOLDOWN_MS);
        a.waitFor(Protocol.THREAT);
    }

    @Test
    void climbingOneMeterResetsIdleTimer() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);

        moveTo(b, a, 4.0, 4.5); // b 가 1.5m 올라감
        room.tick(t + IDLE_MS + 10); // 오래 지났지만 방금 누군가 올라갔으니 정체 시간을 다시 잰다
        assertFalse(threatArrived());

        room.tick(t + 2 * IDLE_MS + 20); // 그 뒤로 다시 정체 시간이 지나면 나온다
        assertEquals(4.5 + GameRules.DOLL_OFFSET_Y, a.waitFor(Protocol.THREAT).doubleArg(2), 1e-3);
    }

    @Test
    void smallMovesDoNotCountAsClimbing() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);

        moveTo(b, a, 4.0, 3.8); // 0.8m 는 "올라갔다"로 치지 않는다
        room.tick(t + IDLE_MS + 10);
        a.waitFor(Protocol.THREAT);
    }

    @Test
    void summitPlayerIsLeftOut() throws Exception {
        climbWithPositions();
        long t = Room.now();
        room.tick(t);

        // 아래에 있던 b 가 정상 도착 처리 → 판정 대상에서 빠지고 a 근처에 나온다
        b.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        a.waitFor(Protocol.CHECKPOINT);
        room.tick(t + IDLE_MS + 10);
        Message threat = a.waitFor(Protocol.THREAT);
        assertEquals(2.0 + GameRules.DOLL_OFFSET_X, threat.doubleArg(1), 1e-3, "정상 안 간 a 근처");
    }

    @Test
    void timerStopsDuringCutsceneAndRestartsOnClimbStart() throws Exception {
        climbWithPositions();
        a.send(Protocol.checkpoint(1));
        b.send(Protocol.checkpoint(1));
        waitScene(SceneId.STORY_1, a, b);

        long t = Room.now();
        room.tick(t + 10 * IDLE_MS); // 컷신 중에는 아무리 지나도 없음
        assertFalse(threatArrived(), "컷신 중에 인형이 나옴");

        bothDone(SceneId.STORY_1, a, b);
        a.waitFor(Protocol.CLIMB_START);
        b.waitFor(Protocol.CLIMB_START);
        long resumed = Room.now();
        room.tick(resumed + IDLE_MS - 1000); // CLIMB_START 때 기준 시간을 다시 잡았으므로 아직
        assertFalse(threatArrived(), "재개 직후 바로 인형이 나옴");
        room.tick(resumed + IDLE_MS + 10);
        a.waitFor(Protocol.THREAT);
    }
}
