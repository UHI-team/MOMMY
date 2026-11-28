package mommy.client.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import mommy.client.game.map.BasementCliffMap.Move;
import mommy.client.game.map.BasementCliffMap.RouteStep;

/**
 * 등반 봇 (테스트 전용). 사람이 마우스를 움직이듯 원본 무대 마우스 좌표(망치 쥔 점 기준, ±240 x ±180 px)를
 * 프레임마다 조금씩 바꿔 넣어 ScratchClimber(원본 조작)를 움직인다. 순간이동·속도 조작은 하지 않는다.
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * <h3>원본 조작에서 봇이 쓰는 성질</h3>
 * <ul>
 *   <li><b>허공의 망치</b>: 마우스 = "쥔 점에서 본 망치 목표". 망치는 매 프레임 남은 거리의 40% 씩 간다.</li>
 *   <li><b>박힌 망치</b>: 지난 프레임에 망치가 거의 안 움직였고, 이번에 밀 방향으로 1 px 밀면 지형이면 망치 대신
 *       몸이 반대로 0.5 배 움직인다(move player next). 그래서 망치를 표면에 눌러 둔 채 마우스를 "몸이 갈 곳의 반대"로
 *       옮기면 몸이 따라온다: 몸 쥔 점 목표 G 에 대해 마우스 = 망치 − G. 표면을 누르는 방향(아래)이 남아 있어야
 *       망치가 안 빠지므로 몸은 늘 조금이라도 위로(표면 바깥쪽으로) 움직이게 길을 잡는다.</li>
 *   <li><b>momentum</b>: 그렇게 움직인 거리의 0.55 배가 속도로 남는다. 손이 빠르면(pushSpeed 가 크면) 몸이 튕겨 날아간다.</li>
 * </ul>
 *
 * <h3>걸음 종류별 동작</h3>
 * <ul>
 *   <li>HOOK·GAP: 망치를 턱(건너편) 윗면 걸 곳 위로 들어(몸 둘레 고리를 4 px 칸으로 나눈 너비 우선 탐색으로 지형을 피한 길),
 *       내려 눌러 박고, 몸을 "위로 먼저(가는 길의 가장 높은 것 위까지), 그다음 턱 위로" 끌어올린 뒤 망치를 들어 내려앉는다.
 *       몸이 막혀 안 움직이면 점점 세게 당긴다. 실패하면 걸 곳을 조금씩 옮겨 6 번까지 다시 건다.</li>
 *   <li>WALK: 앞쪽 0.45~1.4 m 땅에 망치를 박고 몸을 위로 먼저, 그다음 앞으로 밀어 넘기기를 되풀이한다(노 젓기).
 *       앞쪽 땅 높이를 보고 위로 밀 양을 정하므로 혹·관도 같은 동작으로 넘는다. 벽 앞에서는 덜 민다.</li>
 *   <li>CLIMB(30~40도 비탈): 원본 조작에서는 비탈에 서 있으면 ±1 px 비켜 보기로 미끄러지므로 멈춰 서지 않는다.
 *       비탈보다 가파르게 밀어 올리고, 미끄러지는 중이면 손을 1.6 배 빠르게 해서 바로 다음 자리를 찍는다.
 *       찍을 곳은 표면이 가장 평평한 곳(발판·돌 윗면)을 고른다. 꼭대기 둥근 모서리도 기울어 있어 0.5 m 더 간다.</li>
 * </ul>
 * 걸음을 마치면 정말 그 자리에 머무는지(10 프레임 동안 2 px 안) 서 보고 끝낸다.
 * 전체 등반에서 떨어지면 {@link #locate} 가 지금 선 곳에 맞는 걸음을 찾아 거기서부터 다시 간다.
 *
 * 손 빠르기({@link Style})와 마우스 떨림·실수(난수)를 바꿔 여러 사람을 흉내 낸다. 같은 씨앗이면 결과가 같다(결정적).
 * 프레임마다 몸·망치가 지형과 겹쳐 끝났는지 세어 끼임도 확인한다.
 *
 * 담당: 검증팀
 */
final class ClimbBot {

    /** 원본 px / m */
    static final double PX = ScratchClimber.PX_PER_M;

    /**
     * 손 빠르기.
     *
     * @param name      이름
     * @param handSpeed 망치를 휘두를 때 마우스가 한 프레임에 움직이는 최대 거리 (무대 px)
     * @param pushSpeed 망치를 박고 몸을 끌 때 몸 목표가 한 프레임에 나아가는 거리 (px). 크면 튕겨 날아간다
     * @param lead      몸 목표가 실제 몸보다 최대 얼마나 앞설 수 있는지 (px). 크면 세게 민다
     * @param tremor    손 떨림 (무대 px, 난수)
     * @param twitch    한 프레임에 손이 홱 미끄러질 확률 (실수. 마우스가 60 px 안팎 튐)
     */
    record Style(String name, double handSpeed, double pushSpeed, double lead, double tremor, double twitch) {
    }

    static final Style SLOW = new Style("느린 손", 10, 2.5, 18, 0.4, 0);
    static final Style NORMAL = new Style("보통 손", 18, 4.0, 26, 0.8, 0);
    static final Style FAST = new Style("빠른 손", 30, 6.5, 40, 1.2, 0);
    /** 서툰 사람: 보통보다 조금 빠르고 많이 떨며, 10 초에 한 번꼴로 손이 홱 미끄러진다 (떨어짐·다시 오르기 확인용) */
    static final Style CLUMSY = new Style("서툰 손", 22, 5.0, 32, 2.5, 1.0 / 300);
    static final List<Style> STYLES = List.of(SLOW, NORMAL, FAST);

    /** 봇이 조종하는 대상 (ScratchClimber 직접 또는 PotClimbGame 루프) */
    interface Rig {
        ScratchClimber climber();

        /** 원본 프레임 하나 (마우스 = 무대 좌표) */
        void frame(double mx, double my);

        /** 더 움직일 수 없게 끝났는지 (PotClimbGame 이 정상에서 멈춘 경우) */
        default boolean finished() {
            return false;
        }
    }

    /** ScratchClimber 를 직접 돌린다 */
    static Rig rig(ScratchClimber c) {
        return new Rig() {
            @Override
            public ScratchClimber climber() {
                return c;
            }

            @Override
            public void frame(double mx, double my) {
                c.frame(mx, my);
            }
        };
    }

    /** 걸음 하나의 결과 */
    enum Outcome {
        /** 목표 자리 근처에 섰다 */
        OK,
        /** 시작보다 아래로 떨어졌다 */
        FELL,
        /** 시간 안에 못 갔다 */
        TIMEOUT
    }

    private final Rig rig;
    private final Style style;
    private final Random rnd;
    private final TerrainCollider col;
    private double mx = 60, my = -40;
    private long frames;
    /** 지나간 자리 {몸 x, 몸 y, 망치 x, 망치 y} (px). null 이면 기록 안 함 */
    private final List<double[]> trail;
    /** 프레임 예산이 끝나는 프레임 번호 */
    private long deadline;
    /** 단계 기록 (디버그용, null 이면 안 씀) */
    StringBuilder log;
    /** true 면 끌기 중 프레임마다 log 에 적는다 (디버그용) */
    boolean verbose;

    private void log(String fmt, Object... args) {
        if (log != null) {
            log.append(String.format("[%5d] (%6.1f,%6.1f) ", frames, px(), py())).append(String.format(fmt, args))
               .append('\n');
        }
    }

    ClimbBot(Rig rig, Style style, long seed, boolean keepTrail) {
        this.rig = rig;
        this.style = style;
        this.rnd = new Random(seed);
        this.col = rig.climber().collider();
        this.trail = keepTrail ? new ArrayList<>() : null;
    }

    long frames() {
        return frames;
    }

    List<double[]> trail() {
        return trail;
    }

    Style style() {
        return style;
    }

    // =====================================================================
    // 상태 읽기
    // =====================================================================

    private ScratchClimber c() {
        return rig.climber();
    }

    double px() {
        return c().playerX();
    }

    double py() {
        return c().playerY();
    }

    double hx() {
        return c().hammerX();
    }

    double hy() {
        return c().hammerY();
    }

    private static double r(double v) {
        return Math.floor(v + 0.5);
    }

    /** 몸 바로 밑(1 px)이 땅인지 */
    boolean onGround() {
        return col.bodyTouches(r(px()), r(py()) - 1);
    }

    /** 땅에 서서 거의 멈춰 있는지 */
    boolean standing() {
        return onGround() && Math.abs(c().speedX()) < 0.6 && Math.abs(c().speedY()) < 1.6;
    }

    private boolean hammerFree(double x, double y) {
        return !col.hammerTouches(r(x), r(y));
    }

    /** 망치 머리가 (x, y) 에 지형과 여유(margin px)를 두고 들어가는지 */
    private boolean hammerClear(double x, double y, double m) {
        return hammerFree(x, y) && hammerFree(x + m, y) && hammerFree(x - m, y) && hammerFree(x, y + m)
                && hammerFree(x, y - m);
    }

    /**
     * x 에서 fromY 부터 아래로 내려가며 망치 머리를 내려놓을 수 있는 가장 낮은 자리 y (그 아래 1 px 이 지형).
     * fromY 가 지형 안이면 위로 올라가 빈 곳부터 찾는다. 못 찾으면 NaN.
     */
    double hammerRestY(double x, double fromY, int maxDown) {
        double y = r(fromY);
        int up = 0;
        while (!hammerFree(x, y)) {
            if (++up > 60) return Double.NaN;
            y += 1;
        }
        for (int i = 0; i < maxDown; i++) {
            if (!hammerFree(x, y - 1)) return y;
            y -= 1;
        }
        return Double.NaN;
    }

    // =====================================================================
    // 마우스 한 프레임
    // =====================================================================

    /** 마우스를 (tx, ty) 쪽으로 rate 만큼만 옮기고(사람 손 속도) 원본 프레임 하나를 돌린다 */
    private void tick(double tx, double ty, double rate) {
        double dx = tx - mx, dy = ty - my;
        double d = Math.hypot(dx, dy);
        if (d > rate) {
            dx *= rate / d;
            dy *= rate / d;
        }
        mx = clamp(mx + dx + rnd.nextGaussian() * style.tremor, ScratchClimber.STAGE_HALF_W);
        my = clamp(my + dy + rnd.nextGaussian() * style.tremor, ScratchClimber.STAGE_HALF_H);
        if (style.twitch > 0 && rnd.nextDouble() < style.twitch) {
            twitches++;
            mx = clamp(mx + rnd.nextGaussian() * 60, ScratchClimber.STAGE_HALF_W);
            my = clamp(my + rnd.nextGaussian() * 60, ScratchClimber.STAGE_HALF_H);
        }
        boolean bodyWas = col.bodyTouches(r(px()), r(py()));
        boolean hammerWas = col.hammerTouches(r(hx()), r(hy()));
        rig.frame(mx, my);
        frames++;
        if (trail != null) trail.add(new double[] {px(), py(), hx(), hy()});
        // 끼임 검사. 원본 hammer tick 의 착지(clunk) 갈래는 옆으로 움직인 x 를 되돌리지 않고 y 만 올린 채 끝나서
        // 비스듬히 착지하면 몸이 지형에 1 px 겹친 채 프레임이 끝날 수 있다(다음 프레임 fix player 가 빼냄, 원본과 같음).
        // 그래서 "프레임 끝에 겹침"은 세기만 하고, 두 프레임 넘게 이어지는 겹침(fix 로도 못 빠짐)을 끼임으로 본다.
        if (col.bodyTouches(r(px()), r(py()))) {
            bodyOverlapFrames++;
            if (bodyWas) {
                stuckBody++;
                if (stuckAt.size() < 50) stuckAt.add(new double[] {px(), py(), 0});
            }
        }
        if (col.hammerTouches(r(hx()), r(hy()))) {
            hammerOverlapFrames++;
            if (hammerWas) {
                stuckHammer++;
                if (stuckAt.size() < 50) stuckAt.add(new double[] {hx(), hy(), 1});
            }
        }
    }

    /** 손이 홱 미끄러진(실수) 횟수 */
    int twitches;
    /** 프레임 끝에 몸이 지형과 1 프레임 겹쳤던 횟수 (원본 착지 갈래, 다음 프레임에 빠짐) */
    int bodyOverlapFrames;
    /** 프레임 끝에 망치가 지형과 겹쳤던 횟수 */
    int hammerOverlapFrames;
    /** 몸이 두 프레임 넘게 이어서 지형과 겹친 횟수 (끼임: fix 로도 못 빠짐) */
    int stuckBody;
    /** 망치 머리가 두 프레임 넘게 이어서 지형과 겹친 횟수 */
    int stuckHammer;
    /** 겹쳤던 자리 {x, y, 0 = 몸 / 1 = 망치} (px, 앞 50 개) */
    final List<double[]> stuckAt = new ArrayList<>();

    /** 망치 머리를 월드 (wx, wy) px 쪽으로 (쥔 점 기준 마우스로 바꿔서) */
    private void aimHammer(double wx, double wy, double rate) {
        tick(wx - (px() + ScratchClimber.COX), wy - (py() + ScratchClimber.COY), rate);
    }

    private static double clamp(double v, double lim) {
        return Math.max(-lim, Math.min(lim, v));
    }

    private boolean outOfTime() {
        return frames >= deadline || rig.finished();
    }

    // =====================================================================
    // 걸음 하나
    // =====================================================================

    /**
     * 길 걸음 하나를 간다. prev = 앞 걸음(지금 서 있을 곳), step = 이번 걸음.
     *
     * @param maxFrames 이 걸음에 쓸 원본 프레임 최대 수
     */
    Outcome runStep(RouteStep prev, RouteStep step, int maxFrames) {
        return runStepFrom(prev.x() * PX, prev.y() * PX, step, maxFrames);
    }

    /**
     * 지금 자리((fromX, fromY) px 근처)에서 길 걸음 step 을 간다. 전체 등반에서 떨어진 뒤 다시 갈 때도 쓴다.
     * 떨어짐 기준: 출발점~목표 사이 길에서 가장 낮은 발밑보다 1 m 넘게 아래.
     */
    Outcome runStepFrom(double fromX, double fromY, RouteStep step, int maxFrames) {
        deadline = frames + maxFrames;
        double tx = step.x() * PX, ty = step.y() * PX;
        double floorY = lowestGroundOnWay(fromX, fromY, tx, ty) + 37.2 - 40;
        switch (step.move()) {
            case START -> settle(60);
            case WALK -> walkTo(tx, ty, floorY, false);
            case CRAWL -> {
                // 대개편: 낮은 통로(천장 1.5 m) 기어가기. 앞쪽 땅은 천장 밑에서 찾고, 위로는 천장 밑까지만 민다
                lowCeiling = true;
                try {
                    walkTo(tx, ty, floorY, false);
                } finally {
                    lowCeiling = false;
                }
            }
            // 비탈 꼭대기 둥근 모서리는 아직 기울어 있어 서 있으면 미끄러진다 → 0.5 m 더 가서 평지에 선다
            case CLIMB -> walkTo(tx + step.dir() * 20, ty, floorY, true);
            case HOOK, GAP -> hookTo(step.hookX() * PX, step.hookY() * PX, tx, ty, floorY);
        }
        if (!rig.finished()) settle(40);
        if (py() < floorY) return Outcome.FELL;
        return arrived(tx, ty, step.dir()) ? Outcome.OK : Outcome.TIMEOUT;
    }

    /**
     * 지금 몸 자리(px)에서 이어서 갈 걸음 번호. 후보 둘 중 (가로 거리 + 3 × 세로 거리)가 가장 작은 것:
     * ① 길의 서는 자리 j 근처 → 다음 걸음 j + 1, ② 걷기·비탈 걸음 k 의 두 자리 사이(끝 0.6 m 앞까지) → 그 걸음 k.
     * 같으면 뒤쪽 걸음을 고른다. 떨어진 뒤에도 이것으로 "지금 선 곳에 맞는 걸음"을 찾는다.
     */
    static int locate(List<RouteStep> route, double xPx, double yPx) {
        double bx = xPx / PX, by = yPx / PX;
        int best = 1;
        double bestScore = Double.MAX_VALUE;
        for (int j = 0; j + 1 < route.size(); j++) {
            RouteStep p = route.get(j);
            double score = Math.abs(bx - p.x()) + 3 * Math.abs(by - p.y());
            if (score <= bestScore + 1e-9) {
                bestScore = score;
                best = j + 1;
            }
        }
        for (int k = 1; k < route.size(); k++) {
            RouteStep a = route.get(k - 1), b = route.get(k);
            if (b.move() == Move.HOOK || b.move() == Move.GAP || Math.abs(b.x() - a.x()) < 1e-9) continue;
            double dir = Math.signum(b.x() - a.x());
            if ((bx - a.x()) * dir <= 0 || (b.x() - bx) * dir <= 0.6) continue;
            double t = (bx - a.x()) / (b.x() - a.x());
            double score = 3 * Math.abs(by - (a.y() + t * (b.y() - a.y())));
            if (score < bestScore - 1e-9 || (Math.abs(score - bestScore) <= 1e-9 && k > best)) {
                bestScore = score;
                best = k;
            }
        }
        return best;
    }

    /** 목표 자리 근처에 섰나: 같은 높이(±0.3 m)에서 가로 0.6 m 안 */
    boolean arrived(double tx, double ty) {
        return onGround() && Math.abs(py() - ty) < 12 && Math.abs(px() - tx) < 24;
    }

    /** 목표 근처에 섰거나, 같은 높이에서 가는 방향(dir)으로 1.5 m 안쪽까지 지나쳐 섰나 */
    boolean arrived(double tx, double ty, int dir) {
        if (arrived(tx, ty)) return true;
        double over = (px() - tx) * dir;
        return onGround() && Math.abs(py() - ty) < 12 && over > 0 && over < 60;
    }

    /** 망치를 지형에 안 닿는 자리(몸 앞 아래가 먼저)에 늘어뜨리고 설 때까지 */
    void settle(int maxFrames) {
        int stable = 0;
        double dir = Math.signum(mx) == 0 ? 1 : Math.signum(mx);
        for (int i = 0; i < maxFrames && stable < 4 && !rig.finished(); i++) {
            double[] rest = restPose(dir);
            tick(rest[0], rest[1], style.handSpeed);
            stable = standing() ? stable + 1 : 0;
        }
    }

    /**
     * 쉬는 자세의 마우스 (쥔 점 기준). 망치가 벽·턱을 누르고 있으면 몸이 매달려 버리므로(박힌 망치)
     * 지형과 여유가 있는 자리를 고른다: 앞 아래 → 앞 → 앞 위 → 뒤 아래 → 위.
     */
    private double[] restPose(double dir) {
        double gx = px() + ScratchClimber.COX, gy = py() + ScratchClimber.COY;
        double[][] cand = {{dir * 55, -20}, {dir * 45, 5}, {dir * 30, 40}, {-dir * 55, -20}, {-dir * 40, 10},
                {0, 70}, {dir * 60, -45}, {-dir * 60, -45}};
        for (double[] o : cand) {
            if (hammerClear(gx + o[0], gy + o[1], 4)) return o;
        }
        return cand[0];
    }

    /** prev → step 사이 걸어가는 길에서 가장 낮은 발밑 땅 (px). 걷기 걸음의 "떨어짐" 기준을 잡을 때 */
    double lowestGroundOnWay(double x0, double y0, double x1, double y1) {
        double g = Math.min(y0, y1) - 37.2;
        double dir = Math.signum(x1 - x0);
        double cur = y0 - 37.2;
        for (double x = x0; dir != 0 && (x1 - x) * dir > 0; x += dir * 4) {
            double y = hammerRestY(x, cur + 34, 120);
            if (Double.isNaN(y)) continue;
            cur = y - 4;
            g = Math.min(g, cur);
        }
        return g;
    }

    // =====================================================================
    // HOOK · GAP: 턱 윗면에 걸고 끌어올리기
    // =====================================================================

    private void hookTo(double hx0, double hy0, double tx, double ty, double floorY) {
        double dir = Math.signum(tx - px());
        if (dir == 0) dir = 1;
        for (int attempt = 0; attempt < 6 && !outOfTime(); attempt++) {
            settle(30);
            if (py() < floorY || arrived(tx, ty)) return;
            // 시도마다 걸 곳을 조금씩 옮긴다 (안쪽으로 0, 6, -4, 12, 3, 18 px)
            double shift = new double[] {0, 6, -4, 12, 3, 18}[attempt] * dir;
            double ax = hx0 + shift;
            double ay = hammerRestY(ax, hy0 + 20, 60);
            if (Double.isNaN(ay)) continue;
            // 몸이 걸 곳에서 너무 멀면(앞 걸음 자리에서 밀려났으면) 걸 곳 쪽으로 조금 걸어간다
            double reach = Math.hypot(ax - px(), ay - py());
            if (reach > 96) {
                walkTo(ax - dir * 50, py(), floorY, false);
                continue;
            }
            if (!swingTo(ax, ay + 14, 70, false)) {
                log("hook: swing 실패 (%.1f, %.1f)", ax, ay);
                continue;
            }
            if (!plant(ax, ay, false)) {
                log("hook: plant 실패 (%.1f, %.1f) hammer (%.1f, %.1f)", ax, ay, hx(), hy());
                continue;
            }
            log("hook: 박음 (%.1f, %.1f) → 끌기", hx(), hy());
            pull(tx, ty + 12, dir);
            log("hook: 끌기 끝 speed (%.1f, %.1f) air %d", c().speedX(), c().speedY(), c().hammerAir());
            release(dir);
            if (arrived(tx, ty)) return;
            // 턱 위에 올라갔지만 목표보다 덜 갔으면 걸어서 마무리
            if (onGround() && Math.abs(py() - ty) < 12) {
                walkTo(tx, ty, floorY, false);
                return;
            }
        }
    }

    /**
     * 박힌 망치로 몸을 (gx, gy) (몸 기준점 목표) 까지 끈다. 길은 "먼저 위로, 그다음 옆으로" 두 토막.
     * 몸이 목표 높이에 못 미친 채 옆으로만 밀면 망치가 빠지므로, 옆으로 가는 토막도 조금씩 오르게 잡는다.
     */
    private void pull(double gx, double gy, double dir) {
        double sx = px(), sy = py();
        double rise = gy - sy;
        double run = gx - sx;
        // 꺾는 점: 높이의 대부분을 먼저 오르고(옆으로는 조금만), 나머지를 비스듬히.
        // 가는 길에 목표보다 높은 것(둥근 관·바위 꼭대기)이 있으면 그 위를 넘을 높이까지 먼저 오른다
        double top = sy - 37.2, from = Math.max(sy, gy) + 10;
        for (double t = 0.1; t <= 1.0; t += 0.1) {
            double x = sx + run * t;
            if (!hammerFree(x, from)) continue;   // 위 띠 속이면 건너뛴다 (천장을 땅으로 보지 않게)
            double y = hammerRestY(x, from, 140);
            if (!Double.isNaN(y)) top = Math.max(top, y - 4);
        }
        top = Math.min(top, gy - 37.2 + 60);   // 목표 땅보다 1.5 m 넘게는 안 올린다
        double kx = sx + run * 0.2;
        double ky = Math.max(sy + Math.max(rise, 0) * 0.9 + Math.abs(run) * 0.15, top + 37.2 + 10);
        double ex = gx, ey = Math.max(gy, ky + Math.abs(gx - kx) * 0.25);
        List<double[]> path = List.of(new double[] {sx, sy}, new double[] {kx, ky}, new double[] {ex, ey});
        followPath(path, 90);
    }

    /**
     * 망치가 박힌 동안 몸 목표를 길(path, 몸 기준점 px) 따라 pushSpeed 로 옮긴다. 마우스 = 망치 − 쥔 점 목표.
     * 망치가 빠져 3 프레임 넘게 허공에 있으면 끝낸다.
     */
    private void followPath(List<double[]> path, int maxFrames) {
        double[] cum = new double[path.size()];
        for (int i = 1; i < path.size(); i++) {
            cum[i] = cum[i - 1] + Math.hypot(path.get(i)[0] - path.get(i - 1)[0], path.get(i)[1] - path.get(i - 1)[1]);
        }
        double total = cum[cum.length - 1];
        double s = 0, lead = style.lead;
        int free = 0;
        double lastX = px(), lastY = py();
        for (int f = 0; f < maxFrames && !outOfTime(); f++) {
            // 몸이 막혀 거의 안 움직이면 사람처럼 점점 세게 당긴다 (최대 2.5 배), 움직이면 원래대로
            double moved = Math.hypot(px() - lastX, py() - lastY);
            lead = moved < 1 ? Math.min(lead + 2, style.lead * 2.5) : style.lead;
            lastX = px();
            lastY = py();
            double proj = project(path, cum, px(), py());
            s = Math.min(Math.min(s + style.pushSpeed, proj + lead), total);
            double[] g = at(path, cum, s);
            double ax = hx(), ay = hy();
            tick(ax - g[0], ay - (g[1] + ScratchClimber.COY), style.handSpeed);
            if (verbose) log("  follow g (%.1f, %.1f) mouse (%.1f, %.1f) hammer (%.1f, %.1f) speed (%.2f, %.2f) air %d",
                    g[0], g[1], mx, my, hx(), hy(), c().speedX(), c().speedY(), c().hammerAir());
            free = c().hammerAir() > 0 ? free + 1 : 0;
            if (free >= 3) return;
            if (s >= total && Math.hypot(px() - g[0], py() - g[1]) < 6) return;
        }
    }

    /** 망치를 들어 몸 앞 위로 (몸은 내려앉는다), 설 때까지 */
    private void release(double dir) {
        for (int i = 0; i < 8; i++) aimHammer(px() + dir * 40, py() + 60, style.handSpeed);
        settle(40);
    }

    // =====================================================================
    // WALK · CLIMB: 앞쪽 땅에 박고 밀어 넘기기
    // =====================================================================

    private void walkTo(double tx, double ty, double floorY, boolean steep) {
        double dir = Math.signum(tx - px());
        if (dir == 0) return;
        int strokes = 0;
        while (!outOfTime() && strokes < 40) {
            // 가파른 비탈(40도 안팎)은 원본 ±1 px 비켜 보기 때문에 서 있으면 미끄러져 내려간다.
            // 그래서 비탈에서는 멈춰 서지 않고, 몸이 떠 있는 동안 바로 다음 자리에 망치를 다시 박는다.
            boolean quick = false;
            if (steep && strokes > 0) {
                // 서 있을 수 있으면(발판 위) 보통처럼, 미끄러지는 중이면 서두른다
                for (int i = 0; i < 3 && !standing(); i++) {
                    double[] rest = restPose(dir);
                    tick(rest[0], rest[1], style.handSpeed);
                }
                quick = !standing();
                if (!quick) settle(25);
            } else {
                settle(25);
            }
            if (py() < floorY) return;
            double rem = tx - px();
            if (Math.abs(rem) < 12 && Math.abs(py() - ty) < 12) return;
            // 지나쳤으면 그만. 단 공중(비탈 위로 밀어 올린 꼭대기)이면 내려앉아 미끄러질 수 있으니 같은 높이에 설 때까지 민다
            if (rem * dir < -24) return;
            if (rem * dir < 12 && Math.abs(py() - ty) < 16) {
                // 정말 설 수 있는 자리인지 (둥근 모서리·비탈이면 미끄러진다): 설 때까지 기다린 뒤 10 프레임 더 그대로인지
                settle(30);
                double sx = px();
                settle(10);
                if (standing() && Math.abs(px() - sx) < 2 && Math.abs(py() - ty) < 16) return;
                rem = tx - px();
            }
            strokes++;
            double want = Math.max(16, Math.min(rem * dir + 4, 56));
            // 앞쪽 망치 박을 곳
            double[] a = steep ? chooseFoothold(dir) : chooseAnchor(dir);
            if (a == null) {
                // 앞이 막혔으면(벽·턱) 조금 뒤에 박아 본다
                a = chooseAnchorAt(dir, new double[] {-20, -34, 10});
                if (a == null) {
                    log("walk: 박을 곳 없음");
                    continue;
                }
            }
            // 비탈에서는 빨리(손을 1.6 배 빠르게, 덜 정확하게) 다시 잡는다: 몇 프레임만 늦어도 미끄러져 내려간다
            if (!swingTo(a[0], a[1] + 14, quick ? 25 : 60, quick)) {
                log("walk: swing 실패 anchor (%.1f, %.1f)", a[0], a[1]);
                continue;
            }
            if (!plant(a[0], a[1], quick)) {
                log("walk: plant 실패 anchor (%.1f, %.1f) hammer (%.1f, %.1f)", a[0], a[1], hx(), hy());
                continue;
            }
            // 앞으로 want, 위로는 앞쪽 땅 높이 + 여유
            double aheadGround = groundAhead(dir, want);
            double up = Math.max(16, aheadGround - (py() - 37.2) + (steep ? 26 : 20));
            // 낮은 통로: 천장에 머리를 박지 않게 위로는 천장 밑까지만
            if (lowCeiling) up = Math.min(up, Math.max(4, headroom() - 2));
            // 앞이 벽이면(그 높이에서 몸이 막히면) 벽 앞까지만
            double free = 0;
            while (free < want && !col.bodyTouches(r(px() + dir * (free + 2)), r(py() + up))) free += 2;
            if (free < want && free > 8) want = free - 2;
            double gx = px() + dir * want, gy = py() + up;
            // 망치 길이(102) 안에서 끝나게
            double dl = Math.hypot(gx - a[0], gy - a[1]);
            if (dl > 96) {
                double k = 96 / dl;
                gx = a[0] + (gx - a[0]) * k;
                gy = a[1] + (gy - a[1]) * k;
            }
            log("walk: anchor (%.1f, %.1f) hammer (%.1f, %.1f) → goal (%.1f, %.1f)", a[0], a[1], hx(), hy(), gx, gy);
            // 먼저 거의 위로(넘을 높이까지) 오르고, 그다음 앞으로. 몸이 혹·관 옆에 막혀 있어도 위로 밀린다
            // (가파른 비탈은 곧게: 비탈보다 가파른 직선이면 충분하고, 위로만 오르면 비탈에서 떨어져 미끄러진다)
            if (steep) {
                followPath(List.of(new double[] {px(), py()}, new double[] {gx, gy}), 40);
            } else {
                double kx = px() + (gx - px()) * 0.25, ky = py() + (gy - py()) * 0.85;
                followPath(List.of(new double[] {px(), py()}, new double[] {kx, ky}, new double[] {gx, gy}), 45);
            }
            log("walk: push 끝 speed (%.1f, %.1f) air %d", c().speedX(), c().speedY(), c().hammerAir());
            if (!steep) release(dir);
        }
    }

    /** 앞쪽(dir) 0.6~1.4 m 땅 위에서 망치 박을 자리 {x, y}. 없으면 null */
    private double[] chooseAnchor(double dir) {
        return chooseAnchorAt(dir, new double[] {40, 32, 48, 24, 56, 18});
    }

    private double[] chooseAnchorAt(double dir, double[] offsets) {
        for (double a : offsets) {
            double x = px() + dir * a;
            double y = hammerRestY(x, scanFrom(x), 110);
            if (Double.isNaN(y)) continue;
            double d = Math.hypot(x - px(), y - py());
            if (d < 30 || d > 92) continue;
            if (!hammerClear(x, y + 14, 2)) continue;
            return new double[] {x, y};
        }
        return null;
    }

    /**
     * 가파른 비탈에서 망치 박을 곳: 앞쪽 24~72 px 중 표면이 가장 평평한 곳(발판·돌 윗면).
     * 사람이 비탈의 턱진 곳을 골라 찍는 것처럼. 평평한 곳이 없으면 56 px 앞 근처.
     */
    private double[] chooseFoothold(double dir) {
        double[] best = null;
        double bestScore = Double.MAX_VALUE;
        for (double a = 24; a <= 72; a += 2) {
            double x = px() + dir * a;
            double y = hammerRestY(x, scanFrom(x), 110);
            if (Double.isNaN(y)) continue;
            double d = Math.hypot(x - px(), y - py());
            if (d < 30 || d > 92 || !hammerClear(x, y + 14, 2)) continue;
            double yl = hammerRestY(x - 3, y + 6, 20), yr = hammerRestY(x + 3, y + 6, 20);
            if (Double.isNaN(yl) || Double.isNaN(yr)) continue;
            double tilt = Math.abs(yl - yr) / 6;              // 0 = 평평, 0.84 = 40도
            double score = tilt * 100 + Math.abs(a - 54) * 0.4;
            if (score < bestScore) {
                bestScore = score;
                best = new double[] {x, y};
            }
        }
        return best;
    }

    /**
     * 앞쪽 땅을 찾기 시작할 높이 (몸 기준점 + 0.75 m). 대개편(낮은 통로 기어가기 CRAWL 걸음): 천장 밑에서 시작한다.
     * 그러지 않으면 hammerRestY 가 천장 위로 올라가 위층 바닥을 "앞쪽 땅"으로 잘못 고른다.
     * 다른 걸음은 예전 그대로(앞의 상자·턱 속이면 그 윗면을 찾는다).
     */
    private double scanFrom(double x) {
        double from = py() + 30;
        return lowCeiling ? underCeiling(x, from) : from;
    }

    /** 대개편: 지금 낮은 통로를 기어가는 걸음인지 (CRAWL 동안만 true) */
    private boolean lowCeiling;

    /** fromY 가 지형 속이면 빈 곳이 나올 때까지 내린다 (몸 기준점 − 0.75 m 까지) */
    private double underCeiling(double x, double fromY) {
        double y = fromY;
        while (!hammerFree(x, r(y)) && y > py() - 30) y -= 2;
        return y;
    }

    /** 몸 위로 더 올라갈 수 있는 높이 (px, 최대 60). 낮은 통로에서는 천장까지 0.26 m 쯤 */
    private double headroom() {
        double head = 0;
        while (head < 60 && !col.bodyTouches(r(px()), r(py() + head + 2))) head += 2;
        return head;
    }

    /** 몸 앞 dist px 의 몸 발밑 땅 높이 (못 찾으면 지금 발밑) */
    private double groundAhead(double dir, double dist) {
        double best = py() - 37.2;
        for (double d = 8; d <= dist; d += 8) {
            double x = px() + dir * d;
            double y = hammerRestY(x, scanFrom(x), 110);
            if (!Double.isNaN(y)) best = Math.max(best, y - 4);
        }
        return best;
    }

    // =====================================================================
    // 망치 휘두르기 · 박기
    // =====================================================================

    /** 허공의 망치를 지형을 피해 (qx, qy) 로. quick 이면 손을 빠르게, 8 px 안이면 됨. 성공하면 true */
    private boolean swingTo(double qx, double qy, int maxFrames, boolean quick) {
        double rate = quick ? style.handSpeed * 1.6 : style.handSpeed;
        double tol = quick ? 8 : 4;
        List<double[]> path = planHammerPath(qx, qy);
        if (path == null) return false;
        double bx = px(), by = py();
        int wi = 0;
        for (int f = 0; f < maxFrames && !outOfTime(); f++) {
            if (Math.hypot(px() - bx, py() - by) > 14) {
                path = planHammerPath(qx, qy);
                if (path == null) return false;
                bx = px();
                by = py();
                wi = 0;
            }
            double[] wp = path.get(wi);
            boolean last = wi == path.size() - 1;
            double d = Math.hypot(hx() - wp[0], hy() - wp[1]);
            if (!last && d < 9) {
                wi++;
                wp = path.get(wi);
                last = wi == path.size() - 1;
            }
            if (last && Math.hypot(hx() - qx, hy() - qy) < tol) return true;
            aimHammer(wp[0], wp[1], rate);
        }
        boolean ok = Math.hypot(hx() - qx, hy() - qy) < 10;
        if (!ok) log("swing: 시간 끝, 망치 (%.1f, %.1f) 목표 (%.1f, %.1f)", hx(), hy(), qx, qy);
        return ok;
    }

    /** 망치를 (ax, ay) 로 내려 눌러 박는다 (아래가 지형). quick 이면 세게. 박혔으면 true */
    private boolean plant(double ax, double ay, boolean quick) {
        int touching = 0;
        for (int f = 0; f < 30 && !outOfTime(); f++) {
            aimHammer(ax, ay - (quick ? 16 : 10), style.handSpeed * (quick ? 1.2 : 0.6));
            boolean contact = !hammerFree(r(hx()), r(hy()) - 2);
            touching = contact ? touching + 1 : 0;
            if (touching >= 2) return Math.abs(hx() - ax) < 14;
        }
        return false;
    }

    /**
     * 망치 머리 길 찾기: 몸 기준점 둘레 26~100 px 고리를 4 px 칸으로 나누고 지형과 여유 3 px 가 있는 칸만으로
     * 지금 망치 자리에서 (qx, qy) 까지 너비 우선 탐색. 보이는 점끼리 이어 줄인 경유점(월드 px) 목록, 못 찾으면 null.
     */
    List<double[]> planHammerPath(double qx, double qy) {
        final int cell = 4, n = 26, size = 2 * n + 1;
        double bx = px(), by = py();
        boolean[] ok = new boolean[size * size];
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                double ox = (i - n) * cell, oy = (j - n) * cell;
                double len = Math.hypot(ox, oy);
                ok[j * size + i] = len >= 28 && len <= 100 && hammerClear(bx + ox, by + oy, 3);
            }
        }
        int start = nearestCell(ok, size, n, cell, hx() - bx, hy() - by, 6);
        int goal = nearestCell(ok, size, n, cell, qx - bx, qy - by, 2);
        if (start < 0 || goal < 0) {
            log("plan: 칸 없음 start %d goal %d (망치 %.1f,%.1f → %.1f,%.1f)", start, goal, hx(), hy(), qx, qy);
            return null;
        }
        int[] prev = new int[size * size];
        java.util.Arrays.fill(prev, -2);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(start);
        prev[start] = -1;
        while (!q.isEmpty() && prev[goal] == -2) {
            int k = q.poll();
            int i = k % size, j = k / size;
            for (int dj = -1; dj <= 1; dj++) {
                for (int di = -1; di <= 1; di++) {
                    int ni = i + di, nj = j + dj;
                    if ((di == 0 && dj == 0) || ni < 0 || nj < 0 || ni >= size || nj >= size) continue;
                    int nk = nj * size + ni;
                    if (!ok[nk] || prev[nk] != -2) continue;
                    prev[nk] = k;
                    q.add(nk);
                }
            }
        }
        if (prev[goal] == -2) {
            log("plan: 길 없음 (망치 %.1f,%.1f → %.1f,%.1f)", hx(), hy(), qx, qy);
            return null;
        }
        List<double[]> cells = new ArrayList<>();
        for (int k = goal; k != -1; k = prev[k]) {
            cells.add(0, new double[] {bx + (k % size - n) * cell, by + (k / size - n) * cell});
        }
        cells.add(new double[] {qx, qy});
        // 보이는 점끼리 잇기
        List<double[]> out = new ArrayList<>();
        double[] from = new double[] {hx(), hy()};
        int idx = 0;
        while (idx < cells.size() - 1) {
            int far = idx + 1;
            for (int k = cells.size() - 1; k > idx + 1; k--) {
                if (segmentClear(from, cells.get(k), bx, by)) {
                    far = k;
                    break;
                }
            }
            out.add(cells.get(far));
            from = cells.get(far);
            idx = far;
        }
        if (out.isEmpty()) out.add(new double[] {qx, qy});
        return out;
    }

    private int nearestCell(boolean[] ok, int size, int n, int cell, double ox, double oy, int maxR) {
        int ci = (int) Math.round(ox / cell) + n, cj = (int) Math.round(oy / cell) + n;
        for (int rr = 0; rr <= maxR; rr++) {
            int best = -1;
            double bd = Double.MAX_VALUE;
            for (int j = cj - rr; j <= cj + rr; j++) {
                for (int i = ci - rr; i <= ci + rr; i++) {
                    if (i < 0 || j < 0 || i >= size || j >= size || !ok[j * size + i]) continue;
                    double d = Math.hypot((i - n) * cell - ox, (j - n) * cell - oy);
                    if (d < bd) {
                        bd = d;
                        best = j * size + i;
                    }
                }
            }
            if (best >= 0) return best;
        }
        return -1;
    }

    /** a → b 선분 위(2 px 마다)에 망치가 지형과 여유 2 px 로 들어가고 고리(28~100 px) 안인지 */
    private boolean segmentClear(double[] a, double[] b, double bx, double by) {
        double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
        int steps = Math.max(1, (int) Math.ceil(len / 2));
        for (int k = 0; k <= steps; k++) {
            double x = a[0] + (b[0] - a[0]) * k / steps, y = a[1] + (b[1] - a[1]) * k / steps;
            double l = Math.hypot(x - bx, y - by);
            if (l < 27 || l > 101) return false;
            if (!hammerClear(x, y, 2)) return false;
        }
        return true;
    }

    // ---- 길 따라가기 도구 ----

    private static double project(List<double[]> path, double[] cum, double x, double y) {
        double best = 0, bd = Double.MAX_VALUE;
        for (int i = 1; i < path.size(); i++) {
            double[] a = path.get(i - 1), b = path.get(i);
            double vx = b[0] - a[0], vy = b[1] - a[1];
            double l2 = vx * vx + vy * vy;
            double t = l2 < 1e-9 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * vx + (y - a[1]) * vy) / l2));
            double qx = a[0] + vx * t, qy = a[1] + vy * t;
            double d = Math.hypot(x - qx, y - qy);
            if (d < bd) {
                bd = d;
                best = cum[i - 1] + t * Math.sqrt(l2);
            }
        }
        return best;
    }

    private static double[] at(List<double[]> path, double[] cum, double s) {
        for (int i = 1; i < path.size(); i++) {
            if (s <= cum[i] || i == path.size() - 1) {
                double seg = cum[i] - cum[i - 1];
                double t = seg < 1e-9 ? 1 : Math.max(0, Math.min(1, (s - cum[i - 1]) / seg));
                double[] a = path.get(i - 1), b = path.get(i);
                return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
            }
        }
        return path.get(path.size() - 1);
    }
}
