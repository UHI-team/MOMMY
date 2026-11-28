package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;

/**
 * 대개편 테스트 도우미: 정상 단계(큰 망치로 항아리 깨기)를 메시지로 진행한다.
 * GameFlowTest·FallOutTest·SummitTest 가 같이 쓴다. 두 클라이언트 a, b 는 이미 등반 중이어야 한다.
 *
 * POT_HIT 는 서버가 실제 시각(Room.now)으로 0.3초 간격을 보므로, 항아리를 깰 때는 사이에 HIT_GAP_MS 만큼 잔다.
 *
 * 담당: 서버팀
 */
final class SummitSteps {

    /** POT_HIT 사이에 기다리는 시간 (서버 간격 POT_HIT_INTERVAL_MS 보다 조금 길게) */
    static final long HIT_GAP_MS = GameConfig.POT_HIT_INTERVAL_MS + 30;

    private SummitSteps() {
    }

    /** 바닥의 큰 망치 바로 옆에 선 몸 기준점 y (항아리 바닥이 망치 높이에 닿음) */
    static double standY() {
        return GameConfig.SUMMIT_HAMMER_Y - GameConfig.BODY_BOTTOM;
    }

    /** 둘 다 CHECKPOINT|정상 → 둘 다 SUMMIT_START|망치x|망치y 를 받을 때까지 */
    static void reachSummit(TestClient a, TestClient b) throws IOException, InterruptedException {
        a.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        b.send(Protocol.checkpoint(GameConfig.SUMMIT_INDEX));
        for (TestClient c : new TestClient[]{a, b}) {
            Message m = c.waitFor(Protocol.SUMMIT_START);
            assertEquals(Protocol.summitStart(GameConfig.SUMMIT_HAMMER_X, GameConfig.SUMMIT_HAMMER_Y), m.raw());
        }
    }

    /** from 이 (x, y) 로 STATE 를 보내고 상대(to)가 중계를 받을 때까지 (= 서버가 위치를 기록함) */
    static void moveTo(TestClient from, TestClient to, double x, double y) throws IOException, InterruptedException {
        from.send(Protocol.state(new PlayerState(x, y, 0, 0, 1.0, 0, 0)));
        to.waitFor(Protocol.STATE, m -> m.intArg(0) == from.id
                && Math.abs(m.doubleArg(1) - x) < 1e-3 && Math.abs(m.doubleArg(2) - y) < 1e-3);
    }

    /** p 가 망치(hx, hy) 옆으로 가서 줍는다 → 둘 다 HAMMER_STATE|p|hx|hy */
    static void pick(TestClient p, TestClient other, double hx, double hy) throws IOException, InterruptedException {
        moveTo(p, other, hx + 0.3, hy - GameConfig.BODY_BOTTOM);
        p.send(Protocol.hammerPick());
        String expect = Protocol.hammerState(p.id, hx, hy);
        for (TestClient c : new TestClient[]{p, other}) {
            c.waitFor(Protocol.HAMMER_STATE, m -> m.raw().equals(expect));
        }
    }

    /** 든 p 가 POT_HITS_TO_BREAK 번 내려쳐 항아리를 깬다 (사이에 HIT_GAP_MS). 마지막 POT_STATE|p|5|1 까지 둘 다 받음 */
    static void smash(TestClient p, TestClient other) throws IOException, InterruptedException {
        for (int i = 1; i <= GameConfig.POT_HITS_TO_BREAK; i++) {
            if (i > 1) Thread.sleep(HIT_GAP_MS);
            p.send(Protocol.potHit());
            String expect = Protocol.potState(p.id, i, i == GameConfig.POT_HITS_TO_BREAK);
            for (TestClient c : new TestClient[]{p, other}) {
                c.waitFor(Protocol.POT_STATE, m -> m.raw().equals(expect));
            }
        }
    }

    /** 든 p 가 (x, y) 에 내려놓는다 → 둘 다 HAMMER_STATE|0|x|y */
    static void drop(TestClient p, TestClient other, double x, double y) throws IOException, InterruptedException {
        p.send(Protocol.hammerDrop(x, y));
        String expect = Protocol.hammerState(0, x, y);
        for (TestClient c : new TestClient[]{p, other}) {
            c.waitFor(Protocol.HAMMER_STATE, m -> m.raw().equals(expect));
        }
    }

    /**
     * 정상 단계 전체: a 가 줍고 깨고 망치 옆(+0.5 m)에 내려놓음 → b 가 줍고 깸. 끝나면 둘 다 깨진 상태
     * (DOOR 는 SUMMIT_DOOR_DELAY_MS 뒤 서버 타이머가 보낸다).
     */
    static void breakBoth(TestClient a, TestClient b) throws IOException, InterruptedException {
        double hx = GameConfig.SUMMIT_HAMMER_X, hy = GameConfig.SUMMIT_HAMMER_Y;
        pick(a, b, hx, hy);
        smash(a, b);
        drop(a, b, hx + 0.5, hy);
        pick(b, a, hx + 0.5, hy);
        smash(b, a);
    }
}
