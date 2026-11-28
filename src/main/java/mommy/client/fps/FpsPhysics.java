package mommy.client.fps;

import java.util.ArrayList;
import java.util.List;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;

/**
 * 1인칭 몸 움직임: 벽·소품 충돌(축별 AABB)과 계단 오르내리기.
 *
 * 몸은 반 너비 BODY_RADIUS 인 정사각형 기둥(높이 BODY_HEIGHT)이다.
 *   1. x 로 먼저 움직이고, 겹치는 벽 칸·소품 상자가 있으면 그 면에 딱 붙인다.
 *   2. 그다음 z 로 같은 일을 한다. (따로 하니까 벽에 비스듬히 부딪쳐도 벽을 따라 미끄러진다)
 *   3. 발 높이 y 는 그 자리 바닥 높이로 맞춘다. 계단 칸은 비탈이라 걸어가면 저절로 오르내린다.
 * 어느 층 격자로 볼지는 지금 y 로 정한다 (LEVEL_SPLIT_Y 위면 1층). 계단 칸과 그 옆 벽은 두 층에 똑같이 있어서
 * 비탈 한가운데서 격자가 바뀌어도 걸리는 데가 없다.
 *
 * 프레임 하나에 움직이는 거리는 몸 반지름보다 훨씬 작아서(달리기 5.2 m/s × 1/60 s ≈ 0.09 m) 벽을 뚫지 않는다.
 * 그래도 렉으로 dt 가 크면 잘게 나눠 움직인다.
 *
 * 담당: 허윤(조작)
 */
public final class FpsPhysics {

    private FpsPhysics() {
    }

    static final double EPS = 1e-4;
    /** 이보다 낮은 소품은 걸리지 않는다 (문턱·쓰러진 의자 등은 넘어감) — 지금 맵에서는 거의 없음 */
    static final double STEP_OVER = 0.12;

    /** 움직이는 몸 (x, y = 발바닥, z) */
    public static final class Body {
        public double x, y, z;

        public Body(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /**
     * 몸을 (dx, dz) 만큼 움직인다 (벽·소품에 막히면 거기까지). 그 뒤 y 를 바닥 높이로.
     * @param doorOpen 출구 문이 열렸는지 (닫혔으면 문 칸은 벽)
     */
    public static void move(EscapeMap map, Body b, double dx, double dz, boolean doorOpen) {
        double max = EscapeRules.BODY_RADIUS * 0.5;
        int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dz)) / max));
        for (int i = 0; i < steps; i++) {
            moveAxis(map, b, dx / steps, true, doorOpen);
            moveAxis(map, b, dz / steps, false, doorOpen);
            b.y = map.floorAt(EscapeMap.levelOf(b.y), b.x, b.z);
        }
    }

    private static void moveAxis(EscapeMap map, Body b, double d, boolean xAxis, boolean doorOpen) {
        if (Math.abs(d) < 1e-9) return;
        double r = EscapeRules.BODY_RADIUS;
        double nx = xAxis ? b.x + d : b.x, nz = xAxis ? b.z : b.z + d;
        for (double[] box : obstacles(map, b.y, nx, nz, doorOpen)) {
            // box = {x0, z0, x1, z1}
            boolean overlap = nx + r > box[0] && nx - r < box[2] && nz + r > box[1] && nz - r < box[3];
            if (!overlap) continue;
            if (xAxis) {
                nx = d > 0 ? Math.min(nx, box[0] - r - EPS) : Math.max(nx, box[2] + r + EPS);
            } else {
                nz = d > 0 ? Math.min(nz, box[1] - r - EPS) : Math.max(nz, box[3] + r + EPS);
            }
        }
        // 밀려서 거꾸로 가는 일은 막는다 (처음부터 겹쳐 있던 경우)
        if (xAxis) {
            if ((d > 0 && nx < b.x) || (d < 0 && nx > b.x)) nx = b.x;
            b.x = nx;
        } else {
            if ((d > 0 && nz < b.z) || (d < 0 && nz > b.z)) nz = b.z;
            b.z = nz;
        }
    }

    /** (x, z) 둘레에서 몸과 부딪칠 수 있는 것: 막힌 칸 + 몸 높이에 걸리는 소품 상자 ({x0, z0, x1, z1}) */
    static List<double[]> obstacles(EscapeMap map, double y, double x, double z, boolean doorOpen) {
        List<double[]> out = new ArrayList<>();
        int level = EscapeMap.levelOf(y);
        double r = EscapeRules.BODY_RADIUS + 0.05;
        int cx0 = (int) Math.floor(x - r) - 1, cx1 = (int) Math.floor(x + r) + 1;
        int cz0 = (int) Math.floor(z - r) - 1, cz1 = (int) Math.floor(z + r) + 1;
        for (int cz = cz0; cz <= cz1; cz++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                if (!map.walkable(level, cx, cz, doorOpen)) out.add(new double[]{cx, cz, cx + 1, cz + 1});
            }
        }
        double feet = y + STEP_OVER, head = y + EscapeRules.BODY_HEIGHT;
        for (EscapeMap.Box s : map.solids()) {
            if (s.y1() <= feet || s.y0() >= head) continue;
            if (s.x1() < x - 2 || s.x0() > x + 2 || s.z1() < z - 2 || s.z0() > z + 2) continue;
            out.add(new double[]{s.x0(), s.z0(), s.x1(), s.z1()});
        }
        return out;
    }

    /** 이 자리에 몸이 겹치는 것이 있는지 (시작 자리 확인·테스트) */
    public static boolean blocked(EscapeMap map, double x, double y, double z, boolean doorOpen) {
        double r = EscapeRules.BODY_RADIUS;
        for (double[] box : obstacles(map, y, x, z, doorOpen)) {
            if (x + r > box[0] && x - r < box[2] && z + r > box[1] && z - r < box[3]) return true;
        }
        return false;
    }
}
