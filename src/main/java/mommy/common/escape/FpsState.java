package mommy.common.escape;

/**
 * 3D 탈출(ESCAPE) 단계에서 한 사람의 위치와 시선. FSTATE 메시지 한 개의 값이다.
 *
 * 좌표(m): x = 동쪽, y = 위쪽(발바닥 높이, 1층 바닥 0, 지하 바닥 -3.6), z = 남쪽.
 * yaw(도): 0 = 북쪽(-z)을 봄, 오른쪽으로 돌수록 커진다(90 = 동쪽). 보낼 때는 -180~180 으로 맞춘다.
 * pitch(도): 0 = 수평, + 가 위를 봄. EscapeRules.PITCH_LIMIT 까지.
 *
 * 담당: 허윤(클라이언트·동기화)
 */
public record FpsState(double x, double y, double z, double yaw, double pitch) {

    /** 다섯 값이 모두 유한한 실수인지 (NaN·Infinity 는 받지 않는다) */
    public boolean isFinite() {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && Double.isFinite(yaw) && Double.isFinite(pitch);
    }

    /** 바닥에서 본 수평 거리 (m) */
    public double horizontalDistance(double px, double pz) {
        return Math.hypot(x - px, z - pz);
    }

    /** 각도를 -180 이상 180 미만으로 맞춘다 */
    public static double wrapDegrees(double deg) {
        double d = deg % 360.0;
        if (d >= 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }

    /** a 에서 b 로 t 만큼 (각도는 짧은 쪽으로 돈다) */
    public static FpsState lerp(FpsState a, FpsState b, double t) {
        double dyaw = wrapDegrees(b.yaw - a.yaw);
        return new FpsState(
                a.x + (b.x - a.x) * t,
                a.y + (b.y - a.y) * t,
                a.z + (b.z - a.z) * t,
                wrapDegrees(a.yaw + dyaw * t),
                a.pitch + (b.pitch - a.pitch) * t);
    }
}
