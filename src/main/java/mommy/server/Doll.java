package mommy.server;

/**
 * 박사가 만든 인형 하나 (12주차). 위치는 서버가 가지고, 서버 타이머가 0.1초마다 움직인다.
 *
 * 서버는 맵(지형)을 모른다. 그래서 인형은 벽·바닥을 뚫고 목표에게 "똑바로" 다가간다(유령처럼).
 * 가까이 오면 멈춰 떨다가 덤벼든다(Mode). 그때 몸을 크게 움직이면 피해진다.
 * 두 화면에는 서버가 보낸 DOLL|id|종류|x|y|목표 위치를 그대로 그리므로 둘이 보는 인형이 같다.
 *
 * 필드는 모두 Room 의 락 안에서만 읽고 쓴다(RoomPlayer 와 같은 규칙). 그래서 synchronized 가 없다.
 *
 * 담당: 서버팀
 */
final class Doll {

    /** 인형 번호 (방 안에서 1, 2, 3 … 차례로) */
    final int id;
    /** 구간 = 쫓는 사람이 도착한 체크포인트 수 (0~3). 종류·빠르기·필요 연타 수가 이걸로 정해진다 */
    final int section;
    /** 종류 (GameConfig.DOLL_KINDS 중 하나: RABBIT, PORCELAIN, SLICE, ROLYPOLY) */
    final String kind;
    /** 다가오는 빠르기 (m/s) */
    final double speed;
    /** 쫓는 사람 */
    final RoomPlayer target;

    /** 지금 위치 (m, 맵 좌표) */
    double x;
    double y;
    /** 마지막으로 움직인 시각 (ms). 다음에 움직일 때 "지난 시간 × 빠르기"만큼 간다 */
    long lastMovedAt;

    Doll(int id, int section, RoomPlayer target, double x, double y, long now) {
        this(id, section, GameRules.dollKind(section), target, x, y, now);
    }

    /** 종류를 직접 정해서 (Room 이 나올 때마다 무작위로 고름) */
    Doll(int id, int section, String kind, RoomPlayer target, double x, double y, long now) {
        this.id = id;
        this.section = section;
        this.kind = kind != null ? kind : GameRules.dollKind(section);
        this.speed = GameRules.dollSpeed(section);
        this.target = target;
        this.x = x;
        this.y = y;
        this.lastMovedAt = now;
    }

    /**
     * (tx, ty) 쪽으로 똑바로 다가간다. 지난 시간 동안 갈 수 있는 거리(빠르기 × 시간)만큼만 가고,
     * 목표를 지나치지는 않는다.
     *
     * @return 움직인 뒤 목표까지 남은 거리 (m)
     */
    double chase(double tx, double ty, long now) {
        double seconds = Math.max(0, now - lastMovedAt) / 1000.0;
        lastMovedAt = now;

        double dx = tx - x;
        double dy = ty - y;
        double distance = Math.hypot(dx, dy);
        double step = speed * seconds;
        if (step >= distance) { // 이번에 닿을 수 있으면 목표 위치에 딱 멈춘다
            x = tx;
            y = ty;
            return 0;
        }
        // 방향(dx/distance, dy/distance)으로 step 만큼
        x += dx / distance * step;
        y += dy / distance * step;
        return distance - step;
    }

    /** 붙잡은 뒤에는 목표에 붙어 다닌다 (연타 중) */
    void holdAt(double tx, double ty, long now) {
        x = tx;
        y = ty;
        lastMovedAt = now;
    }

    // ---------------- 덤벼들기 (인형 피하기) ----------------
    // CHASE ─가까워짐(DOLL_LUNGE_RANGE_M)─▶ WINDUP(멈춰 떪, 그 순간 쫓는 사람 자리를 노림)
    //       ─DOLL_WINDUP_MS─▶ LUNGE(노린 자리를 지나 DOLL_LUNGE_OVERSHOOT_M 까지 곧게) ─끝까지 못 잡음─▶ 빗나감(물러감)

    enum Mode { CHASE, WINDUP, LUNGE }

    /** 지금 움직임 상태 */
    Mode mode = Mode.CHASE;
    /** 덤벼들 끝 자리 (m). WINDUP 때는 노린 자리, LUNGE 때는 노린 자리를 지나 더 간 자리 */
    double aimX, aimY;
    /** 떨기가 끝나는 시각 (ms, WINDUP 일 때만) */
    long windupEndsAt;

    /** 멈춰서 떨며 (px, py) 를 노린다 */
    void startWindup(double px, double py, long now) {
        mode = Mode.WINDUP;
        aimX = px;
        aimY = py;
        windupEndsAt = now + mommy.common.GameConfig.DOLL_WINDUP_MS;
        lastMovedAt = now;
    }

    /** 노린 자리 쪽으로 덤벼든다. 끝 자리 = 노린 자리 + 같은 방향으로 DOLL_LUNGE_OVERSHOOT_M */
    void startLunge(long now) {
        double dx = aimX - x, dy = aimY - y;
        double d = Math.hypot(dx, dy);
        if (d < 1e-6) { // 이미 그 자리면 위로 덤벼든다
            dx = 0;
            dy = 1;
            d = 1;
        }
        double over = mommy.common.GameConfig.DOLL_LUNGE_OVERSHOOT_M;
        aimX += dx / d * over;
        aimY += dy / d * over;
        mode = Mode.LUNGE;
        lastMovedAt = now;
    }

    /**
     * 덤벼드는 한 걸음 (DOLL_LUNGE_SPEED × 지난 시간, 끝 자리를 지나치지 않음).
     *
     * @return 끝 자리에 닿았으면 true (= 끝까지 못 잡으면 빗나감)
     */
    boolean lungeStep(long now) {
        double seconds = Math.max(0, now - lastMovedAt) / 1000.0;
        lastMovedAt = now;
        double dx = aimX - x, dy = aimY - y;
        double d = Math.hypot(dx, dy);
        double step = mommy.common.GameConfig.DOLL_LUNGE_SPEED * seconds;
        if (step >= d) {
            x = aimX;
            y = aimY;
            return true;
        }
        x += dx / d * step;
        y += dy / d * step;
        return false;
    }

    /** 다시 쫓는 상태로 (연타가 끝나고 남은 인형) */
    void backToChase(long now) {
        mode = Mode.CHASE;
        lastMovedAt = now;
    }

    /** DOLL 메시지에 싣는 상태 값 */
    String modeWire() {
        return switch (mode) {
            case CHASE -> mommy.common.Protocol.DOLL_CHASE;
            case WINDUP -> mommy.common.Protocol.DOLL_WINDUP;
            case LUNGE -> mommy.common.Protocol.DOLL_LUNGE;
        };
    }

    /** 선분 (ax, ay)–(bx, by) 와 점 (px, py) 사이 가장 가까운 거리 (m). 0.1초 사이 덤벼든 길이 몸을 지났는지 볼 때 */
    static double segmentDistance(double ax, double ay, double bx, double by, double px, double py) {
        double vx = bx - ax, vy = by - ay;
        double len2 = vx * vx + vy * vy;
        double t = len2 < 1e-12 ? 0 : Math.max(0, Math.min(1, ((px - ax) * vx + (py - ay) * vy) / len2));
        return Math.hypot(ax + vx * t - px, ay + vy * t - py);
    }
}
