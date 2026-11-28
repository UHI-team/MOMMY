package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;

/**
 * 큰 쇠망치로 항아리를 "세게 내려쳤는지" 판정 (PotSmash, 대개편). 몸 기준점은 (0, 0), 좌표는 m.
 *
 * 담당: 클라이언트팀(허윤) — 대개편 흐름 팀
 */
class PotSmashTest {

    /** 항아리 옆 구역 안의 한 점 (몸 기준점 기준) */
    private static final double IN_X = PotSmash.POT_CX + 0.45, IN_Y = -0.6;

    @Test
    void fastDownwardEntryCountsOnce() {
        PotSmash s = new PotSmash();
        // 위(구역 밖)에서 한 프레임에 0.9 m 내려와 구역 안으로 → 셈
        double k = s.frame(0, 0, IN_X, IN_Y + 0.9, IN_X, IN_Y, 1000);
        assertTrue(k >= 0.3 && k <= 1, "세기 " + k);
        // 구역 안에서 계속 흔들기만 → 안 셈 (시간이 지나도)
        assertEquals(-1, s.frame(0, 0, IN_X, IN_Y, IN_X, IN_Y - 0.25, 2000));
        assertEquals(-1, s.frame(0, 0, IN_X, IN_Y - 0.25, IN_X, IN_Y, 3000));
        // 밖으로 나갔다가 다시 세게 → 또 셈
        assertEquals(-1, s.frame(0, 0, IN_X, IN_Y, IN_X, IN_Y + 1.0, 4000));
        assertTrue(s.frame(0, 0, IN_X, IN_Y + 1.0, IN_X, IN_Y, 4100) > 0);
    }

    @Test
    void slowOrUpwardOrFarSwingDoesNotCount() {
        PotSmash s = new PotSmash();
        // 천천히 (한 프레임 0.1 m) 들어옴 → 안 셈
        assertEquals(-1, s.frame(0, 0, IN_X, -0.15, IN_X, -0.25, 1000));
        // 아래에서 위로 → 안 셈 (밖으로 나감)
        s.reset();
        assertEquals(-1, s.frame(0, 0, IN_X, -1.4, IN_X, -0.5, 2000));
        // 항아리에서 먼 곳(옆 1.5 m)을 세게 → 안 셈
        s.reset();
        assertEquals(-1, s.frame(0, 0, 1.5, 0.5, 1.5, -0.6, 3000));
    }

    @Test
    void sameSmashNeedsIntervalAndFastSwingCanSkipTheZone() {
        PotSmash s = new PotSmash();
        assertTrue(s.frame(0, 0, IN_X, 0.4, IN_X, IN_Y, 1000) > 0);
        assertEquals(-1, s.frame(0, 0, IN_X, IN_Y, IN_X, 0.4, 1100)); // 밖으로
        // 0.3초 안에 또 → 안 셈 (서버도 같은 간격)
        assertEquals(-1, s.frame(0, 0, IN_X, 0.4, IN_X, IN_Y, 1000 + GameConfig.POT_HIT_INTERVAL_MS - 1));
        // 아주 빠르게 휘둘러 한 프레임에 구역을 건너뛰어도(위 → 땅 아래) 지나간 것으로 셈
        s.reset();
        assertTrue(s.frame(0, 0, IN_X, 0.5, IN_X, -1.4, 5000) > 0);
    }

    @Test
    void zoneIsAroundThePot() {
        assertTrue(PotSmash.inZone(0, 0, PotSmash.POT_CX, -0.5));
        assertTrue(PotSmash.inZone(10, 20, 10 + PotSmash.POT_CX - 0.55, 20 - 0.8), "몸이 어디 있든 몸 기준");
        assertTrue(!PotSmash.inZone(0, 0, PotSmash.POT_CX, 0.1), "가슴 위는 아님");
        assertTrue(!PotSmash.inZone(0, 0, PotSmash.POT_CX, GameConfig.BODY_BOTTOM - 0.2), "땅 아래는 아님");
    }
}
