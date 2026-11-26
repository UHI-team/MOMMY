package mommy.server;

/**
 * 박사가 만든 인형 하나 (12주차). 위치는 서버가 가지고, 서버 타이머가 0.1초마다 움직인다.
 *
 * 서버는 맵(지형)을 모른다. 그래서 인형은 벽·바닥을 뚫고 목표에게 "똑바로" 다가간다(유령처럼).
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
}
