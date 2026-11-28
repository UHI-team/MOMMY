package mommy.client.fps;

import java.util.ArrayList;
import java.util.List;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;

/**
 * 1인칭 몸 움직임: 벽·소품 충돌(축별 AABB), 계단 오르내리기, 점프(중력·착지·천장).
 *
 * 몸은 반 너비 BODY_RADIUS 인 정사각형 기둥(높이 BODY_HEIGHT)이다.
 *   1. x 로 먼저 움직이고, 겹치는 벽 칸·소품 상자가 있으면 그 면에 딱 붙인다.
 *   2. 그다음 z 로 같은 일을 한다. (따로 하니까 벽에 비스듬히 부딪쳐도 벽을 따라 미끄러진다)
 *   3. 땅에 서 있으면 발 높이를 그 자리 바닥(계단 비탈, 올라선 상자 윗면)에 맞춘다.
 *      발밑이 STEP_DOWN 보다 깊게 꺼지면(상자에서 걸어 내려옴) 떨어지기 시작한다.
 *   4. 공중에서는 fall 이 중력으로 내리고, 머리가 천장·문틀에 닿으면 멈추고, 바닥·상자 윗면에 닿으면 착지한다.
 *
 * 올라설 수 있는 것 = 지금 발보다 STEP_OVER 안쪽으로 높은 소품 윗면 중 층 바닥에서 MAX_STAND 이하인 것.
 *   점프하면 발이 JUMP_HEIGHT 만큼 올라가므로 약 0.67 m 보다 낮은 상자에 올라선다.
 *   MAX_STAND 보다 높은 소품(선반·칸막이·상자 더미)과 벽 칸·잠긴 출구 문 칸은 발이 아무리 높아도 늘 막는다.
 *   → 점프로 넘을 수 있는 경계가 없다 (벽은 격자 칸이라 높이와 상관없이 막힘).
 *   MAX_STAND(1.2) + 점프(0.55) = 1.75 m 라서 지하에서 가장 높이 떠도 발이 층 경계(-1.8)를 넘지 않는다.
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
    /** 이보다 낮게 솟은 것은 걸리지 않고 그냥 올라선다 (문턱) */
    static final double STEP_OVER = 0.12;
    /** 땅에 붙어 걷다가 발밑이 이보다 깊게 꺼지면 떨어지기 시작 (계단 비탈은 한 프레임에 몇 cm 라 붙어서 내려간다) */
    static final double STEP_DOWN = 0.25;
    /** 층 바닥에서 이 높이까지의 소품 윗면에만 올라설 수 있다 (m) */
    static final double MAX_STAND = 1.2;
    /** 머리가 천장에 닿았다고 보는 여유 (m) */
    static final double HEAD_SLACK = 0.02;

    /** 움직이는 몸 (x, y = 발바닥, z) */
    public static final class Body {
        public double x, y, z;
        /** 위아래 빠르기 (m/s, + 위) */
        public double vy;
        /** 땅(바닥·소품 윗면)에 서 있는지 */
        public boolean onGround = true;

        public Body(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /** fall 의 결과: 착지했으면 떨어지던 빠르기 (m/s, 양수), 아니면 0. 머리를 부딪쳤으면 bumped */
    public record Fall(double landSpeed, boolean bumped) {
        static final Fall NONE = new Fall(0, false);

        public boolean landed() {
            return landSpeed > 0;
        }
    }

    /** 점프 처음 빠르기 (m/s): 높이 JUMP_HEIGHT 까지 올라간다 */
    public static double jumpSpeed() {
        return Math.sqrt(2 * EscapeRules.GRAVITY * EscapeRules.JUMP_HEIGHT);
    }

    /** 땅에 있으면 뛰어오른다. 뛰었으면 true */
    public static boolean jump(Body b) {
        if (!b.onGround) return false;
        b.vy = jumpSpeed();
        b.onGround = false;
        return true;
    }

    /**
     * 몸을 (dx, dz) 만큼 움직인다 (벽·소품에 막히면 거기까지). 땅에 서 있으면 y 를 발밑 높이로.
     * @param doorOpen 출구 문이 열렸는지 (닫혔으면 문 칸은 벽)
     */
    public static void move(EscapeMap map, Body b, double dx, double dz, boolean doorOpen) {
        double max = EscapeRules.BODY_RADIUS * 0.5;
        int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dz)) / max));
        for (int i = 0; i < steps; i++) {
            moveAxis(map, b, dx / steps, true, doorOpen);
            moveAxis(map, b, dz / steps, false, doorOpen);
            if (b.onGround) followGround(map, b);
        }
    }

    /** 땅에 붙어 있을 때: 발밑 높이로 (조금 낮아지면 따라 내려가고, 많이 꺼지면 떨어지기 시작) */
    private static void followGround(EscapeMap map, Body b) {
        double g = groundAt(map, b.x, b.z, b.y);
        if (b.y - g > STEP_DOWN) {
            b.onGround = false;
            b.vy = 0;
        } else {
            b.y = g;
        }
    }

    /**
     * 위아래 한 프레임 (중력). 땅에 서 있으면 아무것도 안 한다.
     * 올라가다 머리가 천장·문틀에 닿으면 멈추고, 내려가다 바닥·소품 윗면에 닿으면 착지.
     */
    public static Fall fall(EscapeMap map, Body b, double dt) {
        if (b.onGround) return Fall.NONE;
        double ground = groundAt(map, b.x, b.z, b.y);
        b.vy -= EscapeRules.GRAVITY * dt;
        double ny = b.y + b.vy * dt;
        boolean bumped = false;
        if (b.vy > 0) {
            double ceil = ceilingOver(map, b.x, b.z, b.y);
            if (ny + EscapeRules.BODY_HEIGHT > ceil) {
                ny = Math.max(b.y, ceil - EscapeRules.BODY_HEIGHT);
                b.vy = 0;
                bumped = true;
            }
        }
        if (ny <= ground) {
            double speed = Math.max(0.01, -b.vy);
            b.y = ground;
            b.vy = 0;
            b.onGround = true;
            return new Fall(speed, bumped);
        }
        b.y = ny;
        return bumped ? new Fall(0, true) : Fall.NONE;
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

    /**
     * (x, z) 둘레에서 몸과 부딪칠 수 있는 것 ({x0, z0, x1, z1}):
     *   막힌 칸, 천장(문틀)이 머리보다 낮은 칸, 발보다 STEP_OVER 넘게 솟은 소품, 올라설 수 없을 만큼 높은 소품.
     */
    static List<double[]> obstacles(EscapeMap map, double y, double x, double z, boolean doorOpen) {
        List<double[]> out = new ArrayList<>();
        int level = EscapeMap.levelOf(y);
        double head = y + EscapeRules.BODY_HEIGHT;
        double r = EscapeRules.BODY_RADIUS + 0.05;
        int cx0 = (int) Math.floor(x - r) - 1, cx1 = (int) Math.floor(x + r) + 1;
        int cz0 = (int) Math.floor(z - r) - 1, cz1 = (int) Math.floor(z + r) + 1;
        for (int cz = cz0; cz <= cz1; cz++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                if (!map.walkable(level, cx, cz, doorOpen) || map.ceilingAt(level, cx, cz) < head - HEAD_SLACK) {
                    out.add(new double[]{cx, cz, cx + 1, cz + 1});
                }
            }
        }
        double feet = y + STEP_OVER, base = EscapeMap.floorOf(level);
        for (EscapeMap.Box s : map.solids()) {
            if (s.x1() < x - 2 || s.x0() > x + 2 || s.z1() < z - 2 || s.z0() > z + 2) continue;
            if (s.y0() >= head) continue;
            boolean tooHigh = s.y1() > feet;
            boolean unstandable = s.y1() - base > MAX_STAND + EPS;
            if (tooHigh || unstandable) out.add(new double[]{s.x0(), s.z0(), s.x1(), s.z1()});
        }
        return out;
    }

    /**
     * 발 높이 y 의 몸이 (x, z) 에서 설 수 있는 가장 높은 곳: 층 바닥(계단이면 비탈) 또는
     * 몸이 걸쳐 있고 윗면이 y + STEP_OVER 이하이며 층 바닥에서 MAX_STAND 이하인 소품 윗면.
     */
    public static double groundAt(EscapeMap map, double x, double z, double y) {
        int level = EscapeMap.levelOf(y);
        double g = map.floorAt(level, x, z);
        EscapeMap.Box top = standingBox(map, x, z, y);
        return top != null ? Math.max(g, top.y1()) : g;
    }

    /** 발밑에 올라서 있는(또는 올라설) 소품 상자. 없으면 null (방바닥) */
    public static EscapeMap.Box standingBox(EscapeMap map, double x, double z, double y) {
        int level = EscapeMap.levelOf(y);
        double base = EscapeMap.floorOf(level);
        double r = EscapeRules.BODY_RADIUS - EPS;
        EscapeMap.Box best = null;
        for (EscapeMap.Box s : map.solids()) {
            if (x + r <= s.x0() || x - r >= s.x1() || z + r <= s.z0() || z - r >= s.z1()) continue;
            if (s.y1() > y + STEP_OVER + EPS || s.y1() - base > MAX_STAND + EPS || s.y1() <= base + EPS) continue;
            if (best == null || s.y1() > best.y1()) best = s;
        }
        return best;
    }

    /** 머리 위 천장: 몸이 걸친 칸들의 천장(문틀 포함)과 머리 위에 떠 있는 소품 바닥 중 가장 낮은 것 */
    static double ceilingOver(EscapeMap map, double x, double z, double y) {
        int level = EscapeMap.levelOf(y);
        double r = EscapeRules.BODY_RADIUS - EPS;
        double c = Double.MAX_VALUE;
        for (int cz = (int) Math.floor(z - r); cz <= (int) Math.floor(z + r); cz++) {
            for (int cx = (int) Math.floor(x - r); cx <= (int) Math.floor(x + r); cx++) c = Math.min(c, map.ceilingAt(level, cx, cz));
        }
        double head = y + EscapeRules.BODY_HEIGHT;
        for (EscapeMap.Box s : map.solids()) {
            if (x + r <= s.x0() || x - r >= s.x1() || z + r <= s.z0() || z - r >= s.z1()) continue;
            if (s.y0() >= head - HEAD_SLACK) c = Math.min(c, s.y0());
        }
        return c;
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
