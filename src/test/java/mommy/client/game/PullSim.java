package mommy.client.game;

import java.util.ArrayList;
import java.util.List;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.PullSpot;
import mommy.common.GameConfig;

/**
 * 끌어올리기(망치 내밀어 잡기) 흉내 (테스트 전용, 대개편 맵·난이도 팀).
 * 실제 게임과 같은 조작 코드(ScratchClimber)를 두 개 돌린다: 위 사람 A 는 frame()(망치 내밀기 중 setReach 1.35배,
 * 잡힌 뒤에는 무거움), 아래 사람 B 는 잡기 전에는 frame(), 잡은 뒤에는 ClientController 와 똑같이
 * hang(A 망치 머리 − 손 높이)로 따라간다. 서버 판정 숫자(잡는 반경·놓치는 거리·최대 시간)도 GameConfig 그대로 확인한다.
 *
 * A 의 마우스는 사람이 하듯 경유점을 차례로 가리킨다:
 *   내밀기: 처마 끝 바깥 위 → 처마 끝 바깥 아래 → 처마 밑으로 B 손 쪽
 *   끌기:   처마 밑에서 바깥으로 → 위층보다 1.75 m 위로 → 위층 안쪽으로 → 놓기
 *
 * 담당: 맵·난이도 팀 (검증)
 */
final class PullSim {

    static final double PX = ScratchClimber.PX_PER_M;
    /** 원본 프레임 (초당 30) */
    static final double FPS = 30;

    /**
     * 결과.
     *
     * @param grabbed     B 손이 A 망치 머리에 잡는 반경(HELP_GRAB_RADIUS) 안으로 들어왔는지
     * @param grabDist    잡을 때 손-망치 머리 거리 (m)
     * @param holdSeconds 매달린 시간 (초)
     * @param maxHoldDist 매달린 동안 손-망치 머리 가장 먼 거리 (m, HELP_HOLD_BREAK_M 넘으면 놓침)
     * @param landed      B 가 위층에 섰는지
     * @param endX        B 가 끝에 선 자리 (m)
     * @param endY        B 몸 기준점 y (m)
     * @param trailA      A 망치 머리 자리 (m) 기록
     * @param trailB      B 몸 기준점 자리 (m) 기록
     */
    record Result(boolean grabbed, double grabDist, double holdSeconds, double maxHoldDist, boolean landed,
                  double endX, double endY, List<double[]> trailA, List<double[]> trailB) {
        boolean ok() {
            return grabbed && landed && maxHoldDist <= GameConfig.HELP_HOLD_BREAK_M
                    && holdSeconds * 1000 < GameConfig.HELP_HOLD_MAX_MS;
        }
    }

    private final ScratchClimber a, b;
    private final PullSpot spot;
    private final List<double[]> trailA = new ArrayList<>(), trailB = new ArrayList<>();
    private boolean hanging;

    /**
     * @param helperDx 위 사람이 기본 자리(처마 끝 안쪽 0.3 m)에서 안쪽으로 더 물러선 거리 (m)
     * @param lowerDx  아래 사람이 기본 자리(통로 끝 안쪽 0.05 m)에서 안쪽으로 더 물러선 거리 (m)
     */
    PullSim(MapData map, TerrainCollider col, PullSpot spot, double helperDx, double lowerDx) {
        this.spot = spot;
        double ax = (spot.helperX() - spot.dir() * helperDx) * PX, bx = (spot.lowerX() - spot.dir() * lowerDx) * PX;
        a = new ScratchClimber(col, new Tuning(), ax, spot.helperY() * PX + 2, map.width() * PX);
        b = new ScratchClimber(col, new Tuning(), bx, spot.lowerY() * PX + 2, map.width() * PX);
        a.standAt(ax, a.findStandY(ax, spot.helperY() * PX + 2, 20, 30));
        b.standAt(bx, b.findStandY(bx, spot.lowerY() * PX + 2, 20, 30));
    }

    /** A 의 쉬는 자세: 망치를 머리 위로 (아무 데도 안 닿게) */
    private void restA() {
        a.frame(0, 70);
    }

    /** B 의 쉬는 자세: 처마 쪽 앞으로 어깨 높이 (낮은 통로 바닥·천장에 안 닿게) */
    private void restB() {
        b.frame(spot.dir() * 50, -8);
    }

    private double headX() {
        return a.hammerX() / PX;
    }

    private double headY() {
        return a.hammerY() / PX;
    }

    /** B 손 (망치 쥔 점) 과 A 망치 머리 사이 (m) */
    double handToHead() {
        double hx = b.playerX() / PX, hy = b.playerY() / PX + GameConfig.HAMMER_PIVOT_DY;
        return Math.hypot(hx - headX(), hy - headY());
    }

    /** 사람이 하듯 "모자란 만큼 더" 가리키는 보정 (무대 px). 망치는 몸 속도(중력)만큼 처져서 목표보다 조금 아래에 머문다 */
    private double biasX, biasY;

    /**
     * A 의 망치 머리를 (wx, wy) m 로 가리키며 한 프레임. 마우스 = 목표 − 쥔 점 (무대 px).
     * 매달린 무게로 처지는 만큼(HEAVY_SAG) 더 올려 가리키고, 그래도 모자라면 조금씩 더 올린다(사람 손 보정).
     */
    private void aimA(double wx, double wy) {
        double ex = wx * PX - a.hammerX(), ey = wy * PX - a.hammerY();
        biasX = Math.max(-40, Math.min(40, biasX + 0.15 * ex));
        biasY = Math.max(-40, Math.min(60, biasY + 0.15 * ey));
        double mx = wx * PX - (a.playerX() + ScratchClimber.COX) + biasX;
        double my = wy * PX - (a.playerY() + ScratchClimber.COY) + biasY;
        if (hanging) my += ScratchClimber.HEAVY_SAG;
        a.frame(mx, my);
    }

    /** B 한 프레임: 매달려 있으면 ClientController.hangAnchor 와 같은 자리로 따라감, 아니면 쉬는 자세 */
    private void stepB() {
        if (hanging) {
            b.hang(a.hammerX(), a.hammerY() - (GameConfig.HAMMER_PIVOT_DY + 0.05) * PX);
        } else {
            restB();
        }
        trailA.add(new double[] {headX(), headY(), a.playerX() / PX, a.playerY() / PX});
        trailB.add(new double[] {b.playerX() / PX, b.playerY() / PX});
    }

    /** 경유점으로 망치 머리를 옮긴다 (0.08 m 안이면 다음). 다 갔으면 true */
    private boolean moveHead(double[][] path, int maxFramesEach, Runnable perFrame) {
        for (double[] w : path) {
            int f = 0;
            while (Math.hypot(headX() - w[0], headY() - w[1]) > 0.08) {
                if (++f > maxFramesEach) return false;
                aimA(w[0], w[1]);
                stepB();
                if (perFrame != null) perFrame.run();
            }
        }
        return true;
    }

    Result run() {
        for (int i = 0; i < 20; i++) {
            restA();
            stepB();
        }
        double e = spot.edgeX(), d = spot.dir();
        double under = spot.ceilingY() - 0.18;                 // 처마 밑 (망치 머리 반지름 0.1 + 여유)
        double reachX = spot.floorEndX() - d * 0.6;             // 처마 밑에서 B 손 쪽으로
        // 1) 내밀기 (E): 망치가 1.35배 길어진다
        a.setReach(GameConfig.HELP_REACH_SCALE, false);
        double[][] offer = {{e + d * 0.45, spot.topY() + 0.6}, {e + d * 0.45, under}, {reachX, under}};
        boolean[] grabbedAt = {false};
        double[] grab = {Double.NaN};
        moveHead(offer, 120, () -> {
            if (!grabbedAt[0] && handToHead() <= GameConfig.HELP_GRAB_RADIUS) {
                grabbedAt[0] = true;
                grab[0] = handToHead();
            }
        });
        // 망치를 멈추고 잠깐 기다리며 잡기(F) 판정 (사람이 원을 보고 F 를 누르는 시간)
        for (int i = 0; i < 15 && !grabbedAt[0]; i++) {
            aimA(headX(), headY());
            stepB();
            if (handToHead() <= GameConfig.HELP_GRAB_RADIUS) {
                grabbedAt[0] = true;
                grab[0] = handToHead();
            }
        }
        if (!grabbedAt[0]) {
            grab[0] = handToHead();
            return new Result(false, grab[0], 0, 0, false, b.playerX() / PX, b.playerY() / PX, trailA, trailB);
        }
        // 2) 잡기 (F): B 가 매달리고 A 망치는 무거워진다 → 처마 밖으로, 위로, 위층 안쪽으로
        hanging = true;
        biasX = biasY = 0;
        a.setReach(GameConfig.HELP_REACH_SCALE, true);
        double[] maxHold = {0};
        int f0 = trailB.size();
        double high = spot.topY() + 1.75;
        double[][] pull = {{e + d * 0.55, under}, {e + d * 0.55, high}, {spot.landX(), high}};
        boolean moved = moveHead(pull, 240, () -> maxHold[0] = Math.max(maxHold[0], handToHead()));
        double hold = (trailB.size() - f0) / FPS;
        // 3) 놓기 (F 다시): 보통 조작으로 돌아와 내려앉는다
        hanging = false;
        a.setReach(1, false);
        for (int i = 0; i < 60; i++) {
            restA();
            stepB();
        }
        double ex = b.playerX() / PX, ey = b.playerY() / PX;
        boolean landed = moved && b.bodyOnGround() && Math.abs(ey - spot.helperY()) < 0.1
                && (ex - e) * d < 0;
        return new Result(true, grab[0], hold, maxHold[0], landed, ex, ey, trailA, trailB);
    }
}
