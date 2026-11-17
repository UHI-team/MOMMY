package mommy.client.game;

import java.util.ArrayList;
import java.util.List;

import org.dyn4j.geometry.Vector2;

import mommy.common.PlayerState;

/**
 * 테스트용 "손": 사람이 마우스를 움직이는 것처럼 망치 목표를 스크립트로 움직인다.
 * 목표는 항아리 중심 기준 오프셋(화면에서 항아리와 마우스의 차이)으로 준다.
 *
 * 턱 오르기 동작 (dir = +1 이면 오른쪽 턱, -1 이면 왼쪽 턱)
 *   ① 망치를 머리 위로 든다      ② 턱 너머로 뻗는다     ③ 턱 윗면에 내려 건다
 *   ④ 아래로 당긴다(몸이 올라감) ⑤ 뒤로 밀어 몸을 턱 위로 넘긴다
 *   ⑥ 망치를 머리 위로 들어 앞쪽 위로 가져온다(밑으로 쓸거나 벽을 밀면 몸이 밀려 떨어짐)
 *
 * 담당: 게임플레이팀
 */
final class ClimbBot {

    /** 동작 사이 기본 자세: 망치를 앞쪽 위로 든다 (벽이나 땅을 밀지 않게) */
    static final double READY_X = 0.4, READY_Y = 1.0;

    private ClimbBot() {
    }

    /** 키프레임 {시각(s), 오프셋 x, 오프셋 y} 를 선형 보간해서 n 틱 돌린다. 지나간 상태를 돌려준다 */
    static List<PlayerState> play(ClimbWorld w, double[][] keys, double seconds) {
        List<PlayerState> trail = new ArrayList<>();
        int n = (int) Math.round(seconds / ClimbWorld.DT);
        for (int i = 0; i < n; i++) {
            double[] o = offsetAt(keys, i * ClimbWorld.DT);
            Vector2 c = w.potCenter();
            w.step(c.x + o[0], c.y + o[1]);
            trail.add(w.snapshot());
        }
        return trail;
    }

    /** 위 ①~⑥ 턱 오르기 키프레임. rise = 턱 높이 차, gap = 몸통 중심에서 턱 앞면까지 거리 */
    static double[][] ledgeClimb(int dir, double rise, double gap) {
        double over = rise - 0.5 + 0.5;   // 머리 중심이 턱 윗면보다 0.5 m 위 (모서리를 0.3 m 넘게 비켜 감)
        double reachX = Math.min(gap + 0.35, Math.sqrt(2.35 * 2.35 - over * over)); // 망치 최대 길이 안에서
        double land = rise - 0.5 - 0.05;  // 턱 윗면을 살짝 누르는 높이
        return new double[][] {
                {0.0, READY_X * dir, READY_Y},
                {0.5, 0.0, 2.3},
                {1.0, reachX * dir, over},
                {1.3, reachX * dir, land},
                {2.1, 0.5 * dir, -1.4},
                {2.7, -0.7 * dir, -1.1},
                {3.3, -0.7 * dir, -0.9},
                {3.8, -0.2 * dir, 1.2},
                {4.3, READY_X * dir, READY_Y},
        };
    }

    static final double LEDGE_CLIMB_SECONDS = 6.0;

    /**
     * 평지에서 한 걸음 (dir 쪽으로). 망치를 앞쪽 땅(reach m 앞)에 짚어 누른 채 몸 쪽으로 pull m 당기면
     * 땅이 마찰로 망치를 붙잡고 있어서 반작용으로 몸이 앞으로 끌려간다(약 pull × 1.2 m).
     * 등 뒤가 낭떠러지여도 쓸 수 있다.
     */
    static double[][] pullStride(int dir, double reach, double pull) {
        double end = Math.max(0.65, reach - pull);
        return new double[][] {
                {0.0, READY_X * dir, READY_Y},
                {0.3, reach * dir, 0.6},
                {0.6, reach * dir, -0.2},
                {0.8, reach * dir, -0.6},
                {1.3, end * dir, -0.6},
                {1.5, end * dir, 0.6},
                {1.8, READY_X * dir, READY_Y},
        };
    }

    /** 걸음 시간: 동작 1.8 초 + 미끄러짐이 멎을 때까지 0.5 초 */
    static final double WALK_STRIDE_SECONDS = 2.3;

    /** 같은 동작을 factor 배 느리게 (2 이면 두 배 천천히) */
    static double[][] slowed(double[][] keys, double factor) {
        double[][] out = new double[keys.length][];
        for (int i = 0; i < keys.length; i++) {
            out[i] = new double[] {keys[i][0] * factor, keys[i][1], keys[i][2]};
        }
        return out;
    }

    static double[] offsetAt(double[][] keys, double t) {
        for (int k = 0; k < keys.length - 1; k++) {
            if (t >= keys[k][0] && t < keys[k + 1][0]) {
                double a = (t - keys[k][0]) / (keys[k + 1][0] - keys[k][0]);
                return new double[] {
                        keys[k][1] + (keys[k + 1][1] - keys[k][1]) * a,
                        keys[k][2] + (keys[k + 1][2] - keys[k][2]) * a};
            }
        }
        double[] last = keys[keys.length - 1];
        return new double[] {last[1], last[2]};
    }
}
