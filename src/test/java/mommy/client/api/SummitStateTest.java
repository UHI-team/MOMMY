package mommy.client.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.client.api.SummitState.Holder;
import mommy.client.api.SummitState.KeyAction;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 정상 단계 화면 상태(SummitState, 대개편): 서버 메시지 반영, [F] 판단, 내려놓을 자리, 안내 글.
 *
 * 담당: 클라이언트팀(허윤) — 대개편 흐름 팀
 */
class SummitStateTest {

    private static final int ME = 7, OPP = 9;
    private static final double HX = GameConfig.SUMMIT_HAMMER_X, HY = GameConfig.SUMMIT_HAMMER_Y;

    /** 항아리 바닥이 망치에서 dx 만큼 떨어진 자리에 선 나 (망치는 오른쪽을 향함) */
    private static PlayerState near(double dx) {
        return new PlayerState(HX + dx, HY - GameConfig.BODY_BOTTOM, 0, 0.2, 1.0, 0, 0);
    }

    @Test
    void keyActionFollowsHammerAndPot() {
        SummitState s = new SummitState(ME);
        assertEquals(KeyAction.NONE, s.keyAction(near(0)), "정상 단계 전");
        s.start(HX, HY, 0);
        assertEquals(KeyAction.PICK, s.keyAction(near(1.0)));
        assertEquals(KeyAction.FAR, s.keyAction(near(1.5)));
        assertEquals(KeyAction.FAR, s.keyAction(null), "내 위치를 모름");

        assertEquals(0, s.hammer(OPP, HX, HY, 10));
        assertEquals(Holder.OPPONENT, s.holder());
        assertEquals(KeyAction.BUSY, s.keyAction(near(0)));

        assertEquals(OPP, s.hammer(0, HX + 1, HY, 20), "바뀌기 전에 든 사람");
        assertEquals(KeyAction.FAR, s.keyAction(near(-0.5)), "망치가 1 m 옮겨짐");
        assertEquals(KeyAction.PICK, s.keyAction(near(0.5)));

        s.hammer(ME, HX + 1, HY, 30);
        assertEquals(KeyAction.DROP, s.keyAction(near(5)), "든 사람은 어디서든 내려놓기");
        s.pot(ME, GameConfig.POT_HITS_TO_BREAK, true, 40);
        assertEquals(KeyAction.DROP, s.keyAction(near(5)), "깨도 망치는 내려놔야 함");
        s.hammer(0, HX, HY, 50);
        assertEquals(KeyAction.BROKEN, s.keyAction(near(0)), "깬 사람은 다시 안 주움");

        s.end();
        assertFalse(s.active());
        assertEquals(KeyAction.NONE, s.keyAction(near(0)));
    }

    @Test
    void potStateIsKeptPerPlayer() {
        SummitState s = new SummitState(ME);
        s.start(HX, HY, 100);
        s.pot(OPP, 2, false, 200);
        s.pot(ME, 1, false, 300);
        assertEquals(1, s.myHits());
        assertEquals(2, s.oppHits());
        assertEquals(300, s.myHitAt());
        assertEquals(-1, s.myBrokenAt());
        s.pot(OPP, 5, true, 400);
        assertTrue(s.oppBroken());
        assertEquals(400, s.oppBrokenAt());
        s.pot(OPP, 5, true, 500); // 같은 알림이 또 와도 깨진 시각은 처음 그대로
        assertEquals(400, s.oppBrokenAt());

        s.start(HX, HY, 600); // 새 판
        assertEquals(0, s.oppHits());
        assertFalse(s.oppBroken());
        assertEquals(Holder.GROUND, s.holder());
    }

    @Test
    void dropPointIsBesideMyPotAndOnTheSummitFloor() {
        SummitState s = new SummitState(ME);
        s.start(HX, HY, 0);
        double[] p = s.dropPoint(near(0)); // 망치가 오른쪽(각 0.2) → 오른쪽 0.5 m
        assertEquals(HX + 0.5, p[0], 1e-9);
        assertEquals(HY, p[1], 1e-9);
        PlayerState left = new PlayerState(HX, HY - GameConfig.BODY_BOTTOM, 0, Math.PI, 1.0, 0, 0);
        assertEquals(HX - 0.5, s.dropPoint(left)[0], 1e-9);
        PlayerState edge = new PlayerState(GameConfig.SUMMIT_FLOOR_X0 + 0.1, 93, 0, Math.PI, 1.0, 0, 0);
        assertEquals(GameConfig.SUMMIT_FLOOR_X0, s.dropPoint(edge)[0], 1e-9, "정상 평지 밖으로는 안 놓음");
        PlayerState wall = new PlayerState(GameConfig.SUMMIT_FLOOR_X1, 93, 0, 0, 1.0, 0, 0);
        assertEquals(GameConfig.SUMMIT_FLOOR_X1, s.dropPoint(wall)[0], 1e-9);
    }

    @Test
    void promptTellsWhatToDo() {
        SummitState s = new SummitState(ME);
        assertNull(s.prompt(near(0)));
        s.start(HX, HY, 0);
        assertEquals("[F] 큰 망치 줍기", s.prompt(near(0.5)));
        assertTrue(s.prompt(near(4)).contains("큰 쇠망치로 가서 [F]"));
        s.hammer(OPP, HX, HY, 1);
        assertTrue(s.prompt(near(0)).startsWith("상대가 망치를 쓰는 중"));
        s.hammer(ME, HX, HY, 2);
        s.pot(ME, 2, false, 3);
        assertEquals("망치로 항아리를 세게 내려쳐!  2 / " + GameConfig.POT_HITS_TO_BREAK, s.prompt(near(0)));
        s.pot(ME, GameConfig.POT_HITS_TO_BREAK, true, 4);
        assertEquals("[F] 내려놓기 (상대도 써야 해요)", s.prompt(near(0)));
        s.hammer(0, HX, HY, 5);
        assertTrue(s.prompt(near(0)).contains("상대가 망치를 주워"));
        s.pot(OPP, GameConfig.POT_HITS_TO_BREAK, true, 6);
        assertEquals("문이 열린다…", s.prompt(near(0)));
    }
}
