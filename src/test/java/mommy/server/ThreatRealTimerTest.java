package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.Protocol;

/**
 * 실제 서버 타이머(1초 간격)로 THREAT 가 오는지 확인한다.
 * 정체 시간을 1초로 줄인 서버(--threat-seconds 1 과 같음)를 쓰므로 등반 시작 뒤 1~2초 안에 온다.
 *
 * 담당: 서버팀
 */
class ThreatRealTimerTest extends ServerTestBase {

    @Override
    protected int threatSeconds() {
        return 1;
    }

    @Test
    void dollAppearsWithShortIdleTime() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);
        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 4.0, 3.0); // b 가 더 낮다

        for (TestClient c : List.of(a, b)) {
            Message t = c.waitFor(Protocol.THREAT, m -> true, 5000);
            assertEquals(Protocol.THREAT_DOLL, t.arg(0));
            assertEquals(4.0 + GameRules.DOLL_OFFSET_X, t.doubleArg(1), 1e-3);
            assertEquals(3.0 + GameRules.DOLL_OFFSET_Y, t.doubleArg(2), 1e-3);
            assertEquals(GameConfig.THREAT_DURATION_MS, t.intArg(3));
        }
    }
}
