package mommy.client.game;

import mommy.common.GameConfig;

/**
 * 큰 쇠망치로 내 항아리를 "세게 내려쳤는지" 판정 (대개편, 클라이언트 쪽). 원본 프레임(1/30 초)마다 한 번 부른다.
 *
 * <pre>
 *        망치 머리 ●  (이전 프레임)
 *                  ╲  빠르게 아래로 (한 프레임에 MIN_DROP_M 이상)
 *     ┌───────────╲──┐  ← 맞는 구역: 항아리 둘레 (몸 기준점 기준 x ±ZONE_HALF_W, y ZONE_BOTTOM ~ ZONE_TOP)
 *     │    (항아리) ● │     망치 머리가 이 구역 "밖에서 안으로" 들어오는 순간만 한 번 센다
 *     └──────────────┘     (구역 안에서 흔들기만 해서는 안 셈, 같은 판정 사이 POT_HIT_INTERVAL_MS 이상)
 * </pre>
 * 망치는 마우스 목표에 가까워질수록 느려진다(남은 거리의 40% 씩). 그래서 구역에 막 들어오는 프레임에는 이미 속도가 줄어 있을 수 있어,
 * "세기"는 이번 프레임과 바로 앞 프레임 중 더 많이 내려간 쪽으로 본다 (실제 정상 평지에서 휘둘러 본 궤적으로 맞춤).
 *
 * 망치는 자기 몸과 부딪히지 않으므로(원본 조작 그대로) 망치 머리가 항아리 그림을 지나간다. 그 지나가는 순간을 "때림"으로 본다.
 * 망치 머리는 몸 기준점에서 HAMMER_MIN_LEN(0.65 m) 안으로 못 들어오고 땅 아래로 못 가서, 실제로 닿는 곳은
 * 항아리 아랫부분과 바로 옆이다. 그래서 구역을 항아리보다 조금 넓게 잡았다.
 * 맞았는지(든 사람인지, 간격, 횟수)는 서버가 다시 판정한다.
 *
 * 담당: 클라이언트팀(허윤) — 대개편 흐름 팀
 */
final class PotSmash {

    /** 한 프레임에 망치 머리가 이만큼(m) 이상 내려가야 "세게" (30 fps 에서 약 6 m/s) */
    static final double MIN_DROP_M = 0.2;
    /** 이만큼(m) 내려가면 세기 1 */
    static final double FULL_DROP_M = 0.8;
    /** 맞는 구역: 항아리 가운데에서 좌우 반 너비 (m) */
    static final double ZONE_HALF_W = 0.65;
    /** 맞는 구역 위·아래 (몸 기준점 기준 y, m). 위는 항아리 입구보다 조금 아래, 아래는 항아리 바닥 */
    static final double ZONE_TOP = -0.2, ZONE_BOTTOM = GameConfig.BODY_BOTTOM - 0.05;
    /** 항아리 가운데 x (몸 기준점 기준, 몸 충돌 상자의 가운데) */
    static final double POT_CX = (GameConfig.BODY_LEFT + GameConfig.BODY_RIGHT) / 2;

    private boolean wasInside;
    private long lastAt = Long.MIN_VALUE / 4;
    /** 바로 앞 프레임에 망치 머리가 내려간 거리 (m, 올라갔으면 음수) */
    private double lastDrop;

    /** 처음 상태로 (망치를 새로 들었을 때) */
    void reset() {
        wasInside = false;
        lastAt = Long.MIN_VALUE / 4;
        lastDrop = 0;
    }

    /**
     * 한 프레임 판정. 좌표는 모두 m.
     *
     * @param bx    몸 기준점 x (이번 프레임)
     * @param by    몸 기준점 y (이번 프레임)
     * @param hx0   망치 머리 x (이전 프레임)
     * @param hy0   망치 머리 y (이전 프레임)
     * @param hx1   망치 머리 x (이번 프레임)
     * @param hy1   망치 머리 y (이번 프레임)
     * @param nowMs 지금 시각 (ms)
     * @return 세게 내려쳤으면 세기(0.3~1), 아니면 -1
     */
    double frame(double bx, double by, double hx0, double hy0, double hx1, double hy1, long nowMs) {
        boolean inside = inZone(bx, by, hx1, hy1);
        boolean entered = !wasInside && crossesZone(bx, by, hx0, hy0, hx1, hy1);
        wasInside = inside;
        double now = hy0 - hy1;
        double drop = Math.max(now, lastDrop); // 막 들어오며 느려졌어도 바로 앞 프레임이 빨랐으면 세게 친 것
        lastDrop = now;
        if (!entered || now <= 0 || drop < MIN_DROP_M || nowMs - lastAt < GameConfig.POT_HIT_INTERVAL_MS) {
            return -1;
        }
        lastAt = nowMs;
        double k = (drop - MIN_DROP_M) / (FULL_DROP_M - MIN_DROP_M);
        return Math.max(0.3, Math.min(1, 0.3 + 0.7 * k));
    }

    /** (hx, hy) 가 몸 기준점 (bx, by) 의 항아리 구역 안인지 */
    static boolean inZone(double bx, double by, double hx, double hy) {
        double rx = hx - bx - POT_CX, ry = hy - by;
        return Math.abs(rx) <= ZONE_HALF_W && ry <= ZONE_TOP && ry >= ZONE_BOTTOM;
    }

    /** 이전 → 이번 망치 머리 선분이 구역을 지나는지 (빠르게 휘두르면 한 프레임에 구역을 건너뛸 수 있어서 선분 위 몇 점을 본다) */
    static boolean crossesZone(double bx, double by, double hx0, double hy0, double hx1, double hy1) {
        for (int i = 1; i <= 6; i++) {
            double t = i / 6.0;
            if (inZone(bx, by, hx0 + (hx1 - hx0) * t, hy0 + (hy1 - hy0) * t)) return true;
        }
        return false;
    }
}
