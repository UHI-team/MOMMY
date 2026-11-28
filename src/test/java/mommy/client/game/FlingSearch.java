package mommy.client.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 혼자 오르기 탐색 (테스트 전용, 대개편 맵·난이도 팀). "혼자 망치로는 못 오른다"를 보이려고, 사람이 낼 수 있는 마우스 움직임을
 * 마구잡이로 만들어 원본 조작(ScratchClimber)에 넣고 가장 높이 간 것을 조금씩 바꿔 보는 언덕 오르기 탐색을 한다.
 *
 * 마우스 움직임 = 토막 12개. 토막마다 목표 자리(무대 ±240 × ±180), 손 빠르기(5~75 px/프레임), 길이(1~25 프레임).
 * 사람 손으로는 어려운 빠른 휘두르기까지 넣어서, 원작처럼 망치로 몸을 세게 튕겨 날리는 동작도 찾는다.
 * (열린 바닥에서는 이 탐색으로 7 m 넘게 튕겨 오르는 동작을 찾는다 — 그래서 잡기 구간은 높이가 아니라 천장·처마로 막았다.)
 *
 * 담당: 맵·난이도 팀 (검증)
 */
final class FlingSearch {

    /** 마우스 토막 하나 */
    record Seg(double mx, double my, double speed, int frames) {
    }

    /** 성공 판정·점수 */
    interface Goal {
        /** 이 자리(몸 기준점, px)에 서면 성공 */
        boolean reached(ScratchClimber c);

        /** 탐색 점수 (클수록 목표에 가까움) */
        double score(ScratchClimber c);
    }

    /** 결과: 성공했는지, 가장 좋은 점수, 그때까지 돌린 시도 수 */
    record Result(boolean success, double bestScore, int tries) {
    }

    /** 마지막으로 성공한 마우스 토막들 (디버그·그림용) */
    List<Seg> lastWin;
    /** true 면 run 이 프레임마다 자리를 trace 에 적는다 */
    List<double[]> trace;

    private final TerrainCollider col;
    private final double widthPx;

    FlingSearch(TerrainCollider col, double widthPx) {
        this.col = col;
        this.widthPx = widthPx;
    }

    /** 무작위 다시 시작 restarts 번 × 바꿔 보기 iters 번 */
    Result search(double sx, double sy, Goal goal, int restarts, int iters, long seed) {
        Random r = new Random(seed);
        double best = -1e18;
        int tries = 0;
        for (int restart = 0; restart < restarts; restart++) {
            List<Seg> cur = new ArrayList<>();
            for (int i = 0; i < 12; i++) cur.add(randomSeg(r));
            double cs = run(sx, sy, cur, goal);
            tries++;
            if (cs == Double.POSITIVE_INFINITY) {
                lastWin = cur;
                return new Result(true, cs, tries);
            }
            for (int it = 0; it < iters; it++) {
                List<Seg> cand = new ArrayList<>(cur);
                int k = r.nextInt(cand.size());
                if (r.nextBoolean()) {
                    cand.set(k, randomSeg(r));
                } else {
                    Seg s = cand.get(k);
                    cand.set(k, new Seg(s.mx() + r.nextGaussian() * 30, s.my() + r.nextGaussian() * 30,
                            Math.max(2, s.speed() + r.nextGaussian() * 8), Math.max(1, s.frames() + r.nextInt(5) - 2)));
                }
                double sc = run(sx, sy, cand, goal);
                tries++;
                if (sc == Double.POSITIVE_INFINITY) {
                    lastWin = cand;
                    return new Result(true, sc, tries);
                }
                if (sc >= cs) {
                    cur = cand;
                    cs = sc;
                }
            }
            best = Math.max(best, cs);
        }
        return new Result(false, best, tries);
    }

    private static Seg randomSeg(Random r) {
        return new Seg(-240 + 480 * r.nextDouble(), -180 + 360 * r.nextDouble(), 5 + 70 * r.nextDouble(),
                1 + r.nextInt(25));
    }

    /** 한 번 돌려 본다. 성공하면 +무한대, 아니면 지나간 자리 중 가장 좋은 점수 */
    double replay(double sx, double sy, List<Seg> segs, Goal goal) {
        return run(sx, sy, segs, goal);
    }

    private double run(double sx, double sy, List<Seg> segs, Goal goal) {
        ScratchClimber c = new ScratchClimber(col, new Tuning(), sx, sy, widthPx);
        double mx = 40, my = -10;
        for (int i = 0; i < 10; i++) c.frame(mx, my);
        double best = -1e18;
        for (Seg s : segs) {
            for (int f = 0; f < s.frames(); f++) {
                double dx = s.mx() - mx, dy = s.my() - my, d = Math.hypot(dx, dy);
                if (d > s.speed()) {
                    dx = dx / d * s.speed();
                    dy = dy / d * s.speed();
                }
                mx += dx;
                my += dy;
                c.frame(mx, my);
                if (trace != null) trace.add(new double[] {c.playerX() / 40, c.playerY() / 40, c.hammerX() / 40, c.hammerY() / 40});
                if (goal.reached(c)) return Double.POSITIVE_INFINITY;
                best = Math.max(best, goal.score(c));
            }
        }
        return best;
    }
}
