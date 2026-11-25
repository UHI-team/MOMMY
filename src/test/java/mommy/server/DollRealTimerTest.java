package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.Protocol;

/**
 * 실제 서버 타이머(0.1초 간격)로 박사의 인형이 나오고 다가오는지 확인한다.
 * 정체 시간을 1초로 줄인 서버(--threat-seconds 1 과 같음)를 쓰므로 등반 시작 뒤 1~2초 안에 나온다.
 *
 * 담당: 서버팀
 */
class DollRealTimerTest extends ServerTestBase {

    @Override
    protected int threatSeconds() {
        return 1;
    }

    @Test
    void dollAppearsAndApproachesWithRealTimer() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        startClimbing(a, b);
        moveTo(a, b, 2.0, 10.0);
        moveTo(b, a, 4.0, 3.0); // b 가 더 낮다

        double spawnY = 3.0 - GameConfig.DOLL_SPAWN_BELOW_M;
        for (TestClient c : List.of(a, b)) {
            Message first = c.waitFor(Protocol.DOLL, m -> true, 5000);
            DollTest.assertDoll(first, 1, "RABBIT", 4.0, spawnY, b.id);
        }
        // 0.1초마다 위치가 오고, b 쪽(위)으로 올라온다
        Message later = a.waitFor(Protocol.DOLL, m -> m.doubleArg(3) > spawnY + 0.05, 2000);
        assertEquals(4.0, later.doubleArg(2), 1e-3, "똑바로 위로만 다가옴");
    }
}
