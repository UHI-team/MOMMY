package mommy.client.ui;

/**
 * 늦게 따라오는 사슬 하나 (머리카락·스카프·금줄 끝 같은 2차 움직임).
 *
 * 마디 점들을 월드 좌표(m)에 두고 "베를레(Verlet) 적분 + 길이 고정" 으로 움직인다.
 *   1) 각 점은 지난 위치와의 차이(= 속도)를 조금 줄여서(공기 저항) 그대로 이어 가고, 중력을 받는다.
 *   2) 뿌리(0번)는 캐릭터 몸의 정해진 자리에 붙인다.
 *   3) 이어진 두 점 사이 길이를 segment 로 되돌린다 (부모 쪽은 두고 자식만 옮김 → 튀지 않는다).
 *   4) stiffness 만큼 "쉬는 방향(rest)" 으로 당겨서 머리카락처럼 모양을 조금 유지한다.
 * 몸이 빨리 움직이면 점들이 관성으로 뒤에 남아서 저절로 휘날린다. 속도를 따로 넣을 필요가 없다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class SpringChain {

    final int count;
    final double segment;
    final double[] x;
    final double[] y;
    private final double[] ox;
    private final double[] oy;

    /** 중력 (m/s²). 가벼운 천은 조금 작게 */
    double gravity = 9.8;
    /** 공기 저항 (1/s). 클수록 빨리 멈추고, 날아갈 때 더 뒤로 휘날린다 */
    double damping = 2.5;
    /** 쉬는 방향으로 당기는 힘 (0~1, 한 번 계산할 때마다) */
    double stiffness = 0.02;
    /** 쉬는 방향 (단위 벡터, 월드) */
    double restX = 0;
    double restY = -1;

    private boolean ready;

    SpringChain(int count, double segment) {
        this.count = count;
        this.segment = segment;
        x = new double[count];
        y = new double[count];
        ox = new double[count];
        oy = new double[count];
    }

    boolean isReady() {
        return ready;
    }

    /** 뿌리를 (rx, ry) 에 두고 쉬는 방향으로 곧게 편다 (처음, 순간이동 뒤) */
    void reset(double rx, double ry) {
        for (int i = 0; i < count; i++) {
            x[i] = ox[i] = rx + restX * segment * i;
            y[i] = oy[i] = ry + restY * segment * i;
        }
        ready = true;
    }

    /** h 초만큼 진행. 뿌리는 (rx, ry) */
    void step(double rx, double ry, double h) {
        if (!ready) reset(rx, ry);
        x[0] = ox[0] = rx;
        y[0] = oy[0] = ry;
        double keep = Math.max(0, 1 - damping * h);
        double g = gravity * h * h;
        for (int i = 1; i < count; i++) {
            double vx = (x[i] - ox[i]) * keep, vy = (y[i] - oy[i]) * keep;
            ox[i] = x[i];
            oy[i] = y[i];
            x[i] += vx;
            y[i] += vy - g;
        }
        for (int iter = 0; iter < 2; iter++) {
            for (int i = 1; i < count; i++) {
                if (stiffness > 0) {
                    double tx = x[i - 1] + restX * segment, ty = y[i - 1] + restY * segment;
                    x[i] += (tx - x[i]) * stiffness;
                    y[i] += (ty - y[i]) * stiffness;
                }
                double dx = x[i] - x[i - 1], dy = y[i] - y[i - 1];
                double len = Math.sqrt(dx * dx + dy * dy);
                if (len > 1e-9) {
                    x[i] = x[i - 1] + dx / len * segment;
                    y[i] = y[i - 1] + dy / len * segment;
                } else {
                    x[i] = x[i - 1] + restX * segment;
                    y[i] = y[i - 1] + restY * segment;
                }
            }
        }
    }

    /** 끝점 x */
    double tipX() {
        return x[count - 1];
    }

    /** 끝점 y */
    double tipY() {
        return y[count - 1];
    }
}
