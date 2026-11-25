package mommy.common;

/**
 * 한 캐릭터(항아리 + 망치)의 순간 상태. STATE 메시지로 오가는 값이다.
 *
 * 좌표계(모든 팀 공통):
 *   - 단위는 미터(m), 원점은 맵 왼쪽 아래, y 는 위쪽이 + (dyn4j 와 같은 방향).
 *   - 화면(Java2D)은 y 가 아래쪽이 + 이므로 그릴 때 카메라(CameraView)가 뒤집어 준다.
 *
 * @param x           몸 기준점 x (m). 몸 충돌 상자는 GameConfig.BODY_* 만큼 이 점에서 떨어져 있다(원본 PLAYER X / 40)
 * @param y           몸 기준점 y (m). 상자 위쪽(가슴쯤)이고 아래로 항아리가 이어진다
 * @param bodyAngle   몸 회전각 (라디안). 12주차 원본 조작 이식 뒤로는 몸이 돌지 않아서 항상 0
 * @param hammerAngle 몸 기준점에서 망치 머리 쪽을 향하는 월드 기준 각도 (라디안, 0 = +x 방향, 반시계 +)
 * @param hammerLen   몸 기준점에서 망치 머리까지 거리 (m). 보통 HAMMER_MIN_LEN~MAX_LEN, 빨리 떨어질 때 한 프레임 넘을 수 있음
 * @param vx          x 속도 (m/s)
 * @param vy          y 속도 (m/s)
 *
 * 담당: 팀장(공통 코드)
 */
public record PlayerState(double x, double y, double bodyAngle,
                          double hammerAngle, double hammerLen,
                          double vx, double vy) {

    /** 망치 머리 x 좌표 (m) */
    public double hammerHeadX() {
        return x + Math.cos(hammerAngle) * hammerLen;
    }

    /** 망치 머리 y 좌표 (m) */
    public double hammerHeadY() {
        return y + Math.sin(hammerAngle) * hammerLen;
    }

    /** 위치만 바꾼 복사본 (순간이동용, 속도 0) */
    public PlayerState movedTo(double nx, double ny) {
        return new PlayerState(nx, ny, bodyAngle, hammerAngle, hammerLen, 0, 0);
    }

    /** 두 상태 사이를 t(0~1)로 보간한다. 각도는 짧은 쪽으로 돈다. */
    public static PlayerState lerp(PlayerState a, PlayerState b, double t) {
        if (t <= 0) return a;
        if (t >= 1) return b;
        return new PlayerState(
                a.x + (b.x - a.x) * t,
                a.y + (b.y - a.y) * t,
                lerpAngle(a.bodyAngle, b.bodyAngle, t),
                lerpAngle(a.hammerAngle, b.hammerAngle, t),
                a.hammerLen + (b.hammerLen - a.hammerLen) * t,
                a.vx + (b.vx - a.vx) * t,
                a.vy + (b.vy - a.vy) * t);
    }

    /** 각도 보간: -π~π 로 차이를 줄여서 짧은 방향으로 돈다. */
    public static double lerpAngle(double a, double b, double t) {
        double d = b - a;
        while (d > Math.PI) d -= 2 * Math.PI;
        while (d < -Math.PI) d += 2 * Math.PI;
        return a + d * t;
    }
}
