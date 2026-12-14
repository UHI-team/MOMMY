package mommy.client.game;

import java.util.ArrayList;
import java.util.List;

import mommy.client.game.map.BasementCliffMap;
import mommy.client.game.map.TowerMap;
import mommy.common.RaceMap;

/**
 * 경쟁 모드 스테이지마다 있는 재미 요소(장애물). 서버를 거치지 않는다:
 * 위치는 "스테이지 시계(ms)" 하나로만 정해지는 식이라, 같은 시계를 쓰는 모든 클라이언트가 같은 장애물을 본다.
 * (시계 = RACE_PHASE 의 남은 시간으로 센 값, 몇십 ms 정도만 다를 수 있다)
 *
 *   - 지하 낭떠러지: 오르는 길 위로 벽돌이 떨어진다. 떨어지기 1.1초 전에 바닥에 붉은 "!" 경고.
 *   - 피자가게 계단: 계단 꼭대기에서 나무통이 계단을 통통 튀며 굴러 내려온다.
 *   - 인형 공장 탑: 계단 위를 쇠공 진자가 오간다.
 *
 * 맞으면 PotClimbGame 이 그 방향으로 세게 민다(pushOf). 지형과는 부딪히지 않는다(보이기만 하는 길).
 *
 * 담당: 팀장(경쟁 모드)
 */
public final class RaceHazards {

    public enum Kind {
        /** 떨어지는 벽돌 (warning 이면 아직 안 떨어짐 = 바닥 경고만) */
        BRICK,
        /** 굴러 내려오는 나무통 */
        BARREL,
        /** 쇠공 진자 (ax, ay = 매단 곳) */
        BALL
    }

    /**
     * 장애물 하나 (모두 m, y 는 위가 +). angle = 그릴 때 돌릴 각(라디안).
     * warning = 아직 부딪히지 않는 경고 표시(벽돌이 떨어질 자리, x·y 는 바닥).
     */
    public record Hazard(Kind kind, double x, double y, double r, double angle, double vx, double vy, double ax,
                         double ay, boolean warning) {
    }

    static final double G = 9.8;
    // ---- 벽돌 ----
    static final long BRICK_WARN_MS = 1100;
    static final double BRICK_DROP = 7.0;
    static final double BRICK_R = 0.28;
    // ---- 나무통 ----
    static final double BARREL_R = 0.4;
    static final double BARREL_SPEED = 3.0;
    // ---- 쇠공 ----
    static final double BALL_R = 0.55;

    private static volatile double[][] cliffSpots;

    private RaceHazards() {
    }

    /** 그 맵에서 시계 t(ms)일 때 있는 장애물들 */
    public static List<Hazard> at(RaceMap map, long t) {
        List<Hazard> out = new ArrayList<>();
        if (map == null) return out;
        switch (map) {
            case CLIFF -> bricks(t, out);
            case PIZZERIA -> barrels(t, out);
            case TOWER -> balls(t, out);
        }
        return out;
    }

    /** 장애물 이름 (스테이지 안내에 씀) */
    public static String describe(RaceMap map) {
        if (map == null) return "";
        return switch (map) {
            case CLIFF -> "떨어지는 벽돌 조심! (바닥의 ! 표시)";
            case PIZZERIA -> "굴러오는 나무통 조심!";
            case TOWER -> "흔들리는 쇠공 진자 조심!";
        };
    }

    /**
     * 장애물이 내 몸(판정 타원 중심 cx, cy, 반지름 rx, ry)에 닿았으면 밀 방향과 세기 (m/원본 프레임), 아니면 null
     */
    public static double[] pushOf(Hazard h, double cx, double cy, double rx, double ry) {
        if (h.warning()) return null;
        double ex = (cx - h.x()) / (rx + h.r()), ey = (cy - h.y()) / (ry + h.r());
        if (ex * ex + ey * ey >= 1) return null;
        return switch (h.kind()) {
            // 벽돌: 아래로 + 맞은 쪽 반대로 조금
            case BRICK -> new double[] {Math.signum(cx - h.x() + 1e-9) * 0.12, -0.32};
            // 나무통: 굴러가는 쪽으로 세게, 살짝 위로 튕김
            case BARREL -> new double[] {Math.signum(h.vx()) * 0.42, 0.16};
            // 쇠공: 흔들리는 쪽으로 (빠를수록 세게)
            case BALL -> {
                double sp = Math.hypot(h.vx(), h.vy());
                double s = 0.18 + Math.min(0.32, sp * 0.06);
                double dx = h.vx() != 0 ? Math.signum(h.vx()) : Math.signum(cx - h.x());
                yield new double[] {dx * s, 0.1};
            }
        };
    }

    // ==================================================================
    // 지하 낭떠러지: 벽돌
    // ==================================================================

    /** 벽돌이 떨어지는 자리 (오르는 길 걸음마다, x·바닥 높이·주기·위상) */
    static double[][] cliffSpots() {
        double[][] s = cliffSpots;
        if (s != null) return s;
        List<BasementCliffMap.RouteStep> route = BasementCliffMap.route();
        List<double[]> list = new ArrayList<>();
        for (BasementCliffMap.RouteStep st : route) {
            if (st.index() == 0 || st.checkpoint() != 0) continue; // 출발·세이브 자리는 쉬는 곳
            long h = mix(st.index() * 7919L + 17);
            double period = 6500 + Math.floorMod(h, 4500);
            double phase = Math.floorMod(h >>> 20, (long) period);
            double dx = (Math.floorMod(h >>> 40, 61) - 30) / 100.0;
            list.add(new double[] {st.x() + dx, st.groundY(), period, phase});
        }
        s = list.toArray(new double[0][]);
        cliffSpots = s;
        return s;
    }

    private static void bricks(long t, List<Hazard> out) {
        long fallMs = (long) (Math.sqrt(2 * (BRICK_DROP + 1.5) / G) * 1000);
        for (double[] sp : cliffSpots()) {
            long period = (long) sp[2];
            long tc = Math.floorMod(t + (long) sp[3], period);
            if (tc < BRICK_WARN_MS) {
                out.add(new Hazard(Kind.BRICK, sp[0], sp[1], BRICK_R, 0, 0, 0, 0, 0, true));
            } else if (tc < BRICK_WARN_MS + fallMs) {
                double s = (tc - BRICK_WARN_MS) / 1000.0;
                double y = sp[1] + BRICK_DROP - 0.5 * G * s * s;
                out.add(new Hazard(Kind.BRICK, sp[0], y, BRICK_R, s * 4.0, 0, -G * s / 30, 0, 0, false));
            }
        }
    }

    // ==================================================================
    // 피자가게 계단: 나무통
    // ==================================================================

    private static void barrels(long t, List<Hazard> out) {
        double base = PizzeriaMap.FLOOR_TOP;
        for (int s = 0; s < 4; s++) {
            boolean right = s % 2 == 0; // 오른쪽으로 오르는 구간 → 통은 왼쪽으로 굴러 내려온다
            long period = 8000 + 900L * s;
            long tc = Math.floorMod(t + 2300L * s, period);
            double startX = PizzeriaMap.STAIR_FRONT_X[PizzeriaMap.STAIR_FRONT_X.length - 1] + 1.6;
            double endX = PizzeriaMap.STAIR_FRONT_X[0] - 2.0;
            double d = tc / 1000.0 * BARREL_SPEED; // 굴러온 거리
            double xr = startX - d; // 오른쪽 구간 기준 x
            if (xr < endX) {
                base += PizzeriaMap.SECTION_RISE;
                continue;
            }
            double y = stairSurface(xr, base);
            for (int i = 0; i < PizzeriaMap.STAIR_FRONT_X.length; i++) {
                double f = PizzeriaMap.STAIR_FRONT_X[i];
                if (xr < f) { // 이 칸 앞면을 지나 떨어지는 중
                    double top = stairSurface(f + 1e-6, base);
                    double tt = (f - xr) / BARREL_SPEED;
                    y = Math.max(y, top - 0.5 * G * tt * tt);
                }
            }
            double x = right ? xr : PizzeriaMap.WIDTH - xr;
            double vx = right ? -BARREL_SPEED / 30 : BARREL_SPEED / 30;
            double angle = (right ? -1 : 1) * d / BARREL_R;
            out.add(new Hazard(Kind.BARREL, x, y + BARREL_R, BARREL_R, angle, vx, 0, 0, 0, false));
            base += PizzeriaMap.SECTION_RISE;
        }
    }

    /** 오른쪽으로 오르는 계단 구간의 윗면 높이 (구간 바닥 base) */
    static double stairSurface(double x, double base) {
        double y = base;
        for (int i = 0; i < PizzeriaMap.STAIR_FRONT_X.length; i++) {
            if (x >= PizzeriaMap.STAIR_FRONT_X[i]) y += PizzeriaMap.STAIR_RISES[i];
        }
        return y;
    }

    // ==================================================================
    // 인형 공장 탑: 쇠공 진자
    // ==================================================================

    private static void balls(long t, List<Hazard> out) {
        for (TowerMap.Pendulum p : TowerMap.pendulums()) {
            double w = 2 * Math.PI / p.periodMs();
            double th = p.amplitude() * Math.sin(w * t + p.phase());
            double om = p.amplitude() * w * Math.cos(w * t + p.phase()) * (1000.0 / 30); // 라디안/원본 프레임
            double x = p.px() + p.length() * Math.sin(th);
            double y = p.py() - p.length() * Math.cos(th);
            double vx = p.length() * Math.cos(th) * om, vy = p.length() * Math.sin(th) * om;
            out.add(new Hazard(Kind.BALL, x, y, BALL_R, th, vx, vy, p.px(), p.py(), false));
        }
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }
}
