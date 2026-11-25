package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.dyn4j.geometry.Vector2;
import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 망치 붙잡기(grip) 확인: 망치를 앞쪽 땅에 짚고 마우스를 몸 쪽으로 끌면
 * 망치 머리는 거의 제자리에 있고, 그 반작용으로 몸통이 앞으로 끌려와야 한다.
 * (11주차에 직접 해 보니 망치가 땅을 따라 미끄러지기만 하고 몸이 잘 안 끌려왔다)
 *
 * 담당: 게임플레이팀
 */
class GripTest {

    @Test
    void plantedHammerHoldsAndPullsBody() {
        MapData map = PizzeriaMap.create();
        double x0 = map.spawnX(Role.MOM), y0 = map.spawnY();
        ClimbWorld w = new ClimbWorld(map.terrain(), x0, y0);
        double floor = PizzeriaMap.FLOOR_TOP;

        run(w, x0 + 0.4, y0 + 1.0, 1.0);              // 자리 잡기 (망치를 앞쪽 위로)
        run(w, x0 + 1.9, floor + 0.6, 0.5);           // 앞으로 뻗기
        run(w, x0 + 1.9, floor - 0.3, 0.7);           // 땅에 짚어 누르기

        PlayerState before = w.snapshot();
        double headX0 = before.hammerHeadX();
        // 1초 동안 마우스를 몸 쪽으로 (땅을 계속 누르는 높이로) 끌기
        int n = (int) Math.round(1.0 / ClimbWorld.DT);
        for (int i = 1; i <= n; i++) {
            double t = (double) i / n;
            double aimX = x0 + 1.9 - 1.4 * t;
            Vector2 c = w.potCenter();
            // 목표는 몸통 기준이라 몸이 끌려오면 목표도 따라 움직인다 → 사람 손처럼 "몸 쪽으로 계속 당김"
            w.step(c.x + (aimX - x0) * 0.6 + 0.5, floor - 0.3);
        }
        run(w, w.potCenter().x, floor - 0.3, 0.3);    // 잠깐 멈춤

        PlayerState after = w.snapshot();
        double headSlide = Math.abs(after.hammerHeadX() - headX0);
        double bodyMove = after.x() - before.x();
        System.out.printf("[GripTest] 망치 머리 미끄러짐 %.2f m, 몸통 이동 %.2f m%n", headSlide, bodyMove);

        assertTrue(bodyMove > 0.3, "몸통이 앞으로 끌려와야 함: " + bodyMove);
        assertTrue(headSlide < bodyMove, "망치가 몸보다 더 미끄러지면 안 됨: 머리 " + headSlide + ", 몸 " + bodyMove);
    }

    /**
     * 턱 위에 망치를 "살짝" 얹고(거의 누르지 않음) 마우스를 몸 아래쪽으로 끌어내릴 때.
     * 망치가 턱 위에서 버티면 그 반작용으로 몸통이 위로 끌려 올라가야 한다.
     * (옆으로만 당기면 몸통이 턱 벽에 눌릴 뿐 올라가지 않는다. 실제로 오를 때는 아래로 당긴다)
     */
    @Test
    void lightlyHookedLedgeDoesNotSlideAway() {
        MapData map = PizzeriaMap.create();
        double stairFront = PizzeriaMap.STAIR_FRONT_X[0];
        double stairTop = PizzeriaMap.FLOOR_TOP + PizzeriaMap.STAIR_RISES[0];
        double x0 = stairFront - 0.8, y0 = map.spawnY();
        ClimbWorld w = new ClimbWorld(map.terrain(), x0, y0);
        double rest = stairTop + 0.18 - 0.03; // 머리 반지름만큼 위, 아주 살짝 누름

        run(w, x0 + 0.2, y0 + 1.6, 1.0);           // 망치를 머리 위로
        run(w, stairFront + 0.9, stairTop + 0.7, 0.6); // 턱 너머로 뻗기
        run(w, stairFront + 0.9, rest, 0.6);       // 턱 윗면에 살짝 얹기

        PlayerState before = w.snapshot();
        double headX0 = before.hammerHeadX();
        int n = (int) Math.round(0.8 / ClimbWorld.DT);
        for (int i = 1; i <= n; i++) {
            double t = (double) i / n;
            // 몸 쪽(왼쪽)으로 0.9 m, 아래로 1.9 m 당김 (마우스를 몸 아래쪽으로 끌어내리는 동작)
            w.step(stairFront + 0.9 - 0.9 * t, rest - 1.9 * t);
        }
        PlayerState after = w.snapshot();
        double headSlide = Math.abs(after.hammerHeadX() - headX0);
        double bodyRise = after.y() - before.y();
        System.out.printf("[GripTest 턱] 망치 머리 미끄러짐 %.2f m, 몸통이 올라간 높이 %.2f m%n", headSlide, bodyRise);
        assertTrue(headSlide < 0.6, "살짝 얹은 망치가 턱에서 너무 많이 미끄러짐: " + headSlide);
        assertTrue(bodyRise > 0.3, "턱에 건 망치를 끌어내리면 몸통이 올라가야 함: " + bodyRise);
    }

    private static void run(ClimbWorld w, double aimX, double aimY, double seconds) {
        int n = (int) Math.round(seconds / ClimbWorld.DT);
        for (int i = 0; i < n; i++) w.step(aimX, aimY);
    }
}
