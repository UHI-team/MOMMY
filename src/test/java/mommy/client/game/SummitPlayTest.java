package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 대개편: 정상 단계의 PotClimbGame (진짜 맵 BasementCliffMap 의 정상 평지).
 *   정상 도착 → 고정 → setSummitPlay(true) 면 다시 움직임 → 평지 아래로 떨어지면 정상으로 되돌림
 *   setBigHammer(true) → 망치를 세게 항아리 쪽으로 내려치면 onPotSmash → setPotBroken(true) 면 멈춤
 * 루프 스레드 없이 stepFrames 로 결정적으로 돌린다 (항아리 내려치기 간격만 실제 시각).
 *
 * 담당: 클라이언트팀(허윤) — 대개편 흐름 팀
 */
class SummitPlayTest {

    private final List<Integer> reached = new CopyOnWriteArrayList<>();
    private final List<Double> smashes = new CopyOnWriteArrayList<>();

    private PotClimbGame summitGame() {
        MapData map = BasementCliffMap.create();
        PotClimbGame g = new PotClimbGame(new Tuning(), () -> map);
        g.setListener(new ClimbListener() {
            @Override
            public void onCheckpointReached(int index) {
                reached.add(index);
            }

            @Override
            public void onPotSmash(double strength) {
                smashes.add(strength);
            }
        });
        g.setViewportSize(960, 720);
        g.setup(Role.MOM);
        // 정상 평지 위로 순간이동 → 체크포인트 1~4 를 차례로 지나 정상 도착
        g.teleport(GameConfig.SUMMIT_HAMMER_X - 4, BasementCliffMap.SUMMIT_TOP + BasementCliffMap.STAND + 0.5);
        g.setStageMouse(60, -40);
        g.stepFrames(10);
        assertTrue(g.isAtSummit(), "정상 도착");
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached);
        return g;
    }

    /** 망치 머리 (m) */
    private static double[] head(PotClimbGame g) {
        PlayerState s = g.getLocalState();
        return new double[]{s.hammerHeadX(), s.hammerHeadY()};
    }

    @Test
    void youKeepMovingOnTheSummitWhileWaitingForYourPartner() {
        // 예전에는 정상에 먼저 닿으면 상대가 올 때까지 몸이 굳었다 (사용자: "정상쪽에 가면 멈춰버립니다")
        PotClimbGame g = summitGame();
        double[] h0 = head(g);
        g.setStageMouse(-120, 120); // 아직 SUMMIT_START 전
        g.stepFrames(20);
        assertTrue(Math.abs(head(g)[0] - h0[0]) > 0.3, "상대를 기다리는 동안에도 망치가 움직인다");

        // 기다리는 동안 정상 평지 아래로 떨어져도 정상 평지 위로 돌아온다 (다시 오를 일 없게)
        g.teleport(5.0, 86.0);
        g.stepFrames(4);
        PlayerState s = g.getLocalState();
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        assertTrue(s.y() > top.y() - 0.5, "정상 높이로 돌아옴: y=" + s.y());
        assertTrue(g.isAtSummit());
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached, "정상 도착은 한 번만 알림");
        g.shutdown();
    }

    @Test
    void summitPlayKeepsYouMovingAndOnTheSummit() {
        PotClimbGame g = summitGame();
        double[] h0 = head(g);
        g.setSummitPlay(true);
        g.setStageMouse(-120, 120);
        g.stepFrames(20);
        assertTrue(Math.abs(head(g)[0] - h0[0]) > 0.3, "정상 단계에서도 움직인다");

        // 정상 평지 아래(왼쪽 낭떠러지 쪽)로 떨어뜨림 → 정상으로 되돌아온다 (다시 오를 일 없게)
        g.teleport(5.0, 86.0);
        g.stepFrames(4);
        PlayerState s = g.getLocalState();
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        assertTrue(s.y() > top.y() - 0.5, "정상 높이로 돌아옴: y=" + s.y());
        assertEquals(GameConfig.SUMMIT_INDEX, g.getReachedCheckpoint());
        g.shutdown();
    }

    @Test
    void fallingOntoTheLedgeUnderTheSummitEdgeDoesNotTrapYou() {
        // 정상 왼쪽 끝 바로 아래 받침 G (x 7.4~9, 윗면 90.3) 위로 떨어지면 예전에는 그 받침에 매 프레임 다시 세워져 꼼짝 못 했다
        PotClimbGame g = summitGame();
        g.setSummitPlay(true);
        g.stepFrames(4);
        g.teleport(8.2, 90.3 + BasementCliffMap.STAND + 0.05);
        g.stepFrames(6);
        PlayerState s = g.getLocalState();
        MapData.Checkpoint top = g.getMap().checkpoint(GameConfig.SUMMIT_INDEX);
        assertTrue(s.y() > top.y() - 0.5, "받침이 아니라 정상 평지 위로: y=" + s.y());
        assertTrue(s.x() >= GameConfig.SUMMIT_FLOOR_X0, "정상 평지 안쪽: x=" + s.x());

        // 다시 세운 뒤에는 마우스로 움직일 수 있다 (매 프레임 묶이지 않음)
        double[] h0 = head(g);
        g.setStageMouse(-120, 120);
        g.stepFrames(20);
        assertTrue(Math.abs(head(g)[0] - h0[0]) > 0.3, "망치가 다시 움직인다");
        g.shutdown();
    }

    @Test
    void bigHammerSmashOnlyWhenHeldAndHardDownOnThePot() throws Exception {
        PotClimbGame g = summitGame();
        g.setSummitPlay(true);

        // 큰 망치 없이 내려치면 → 아무 일 없음
        swingDown(g);
        assertTrue(smashes.isEmpty(), "큰 망치를 안 들었으면 POT_HIT 없음");

        g.setBigHammer(true);
        assertTrue(g.isBigHammer());
        swingDown(g);
        assertEquals(1, smashes.size(), "세게 내려치면 한 번");
        assertTrue(smashes.get(0) >= 0.3);

        // 망치를 항아리 구역 안에 둔 채로 기다리면 → 더 안 셈
        g.stepFrames(20);
        assertEquals(1, smashes.size());

        // 0.3초 지나서 다시 들어 올렸다가 내려침 → 또 셈
        Thread.sleep(GameConfig.POT_HIT_INTERVAL_MS + 20);
        swingDown(g);
        assertEquals(2, smashes.size());
        g.shutdown();
    }

    @Test
    void brokenPotFreezesTheCharacter() {
        PotClimbGame g = summitGame();
        g.setSummitPlay(true);
        g.setBigHammer(true);
        g.stepFrames(5);
        g.setPotBroken(true);
        PlayerState before = g.getLocalState();
        g.setStageMouse(-150, 150);
        g.stepFrames(30);
        PlayerState after = g.getLocalState();
        assertEquals(before.x(), after.x(), 1e-9);
        assertEquals(before.hammerHeadY(), after.hammerHeadY(), 1e-9, "깨지면 그 자리에 서서 멈춤");
        g.setPotBroken(false);
        g.stepFrames(10);
        assertFalse(Math.abs(g.getLocalState().hammerHeadY() - before.hammerHeadY()) < 1e-6, "다시 풀면 움직임");
        g.shutdown();
    }

    /** 서버는 맵을 모르고 GameConfig 의 망치 자리를 보낸다 → 그 자리가 진짜 맵의 정상 평지 위여야 한다 */
    @Test
    void hammerSpotAndDropRangeAreOnTheSummitFloor() {
        MapData map = BasementCliffMap.create();
        for (double x : new double[]{GameConfig.SUMMIT_HAMMER_X, GameConfig.SUMMIT_FLOOR_X0, GameConfig.SUMMIT_FLOOR_X1}) {
            double y = GameConfig.SUMMIT_HAMMER_Y;
            assertTrue(solid(map, x, y - 0.05), "x=" + x + " 바로 아래는 땅");
            assertFalse(solid(map, x, y + 0.05), "x=" + x + " 바로 위는 빈 곳");
        }
        assertEquals(BasementCliffMap.SUMMIT_TOP, GameConfig.SUMMIT_HAMMER_Y, 1e-9);
    }

    private static boolean solid(MapData map, double x, double y) {
        for (java.awt.Shape t : map.terrain()) {
            if (t.contains(x, y)) return true;
        }
        return false;
    }

    /** 망치를 높이 들었다가 항아리를 향해 홱 내려친다 (무대 마우스 좌표: 망치 쥔 점 기준 px, 항아리는 쥔 점 아래 약 40 px) */
    private static void swingDown(PotClimbGame g) {
        g.setStageMouse(12, 120);
        g.stepFrames(25);
        g.setStageMouse(10, -60);
        g.stepFrames(12);
    }
}
