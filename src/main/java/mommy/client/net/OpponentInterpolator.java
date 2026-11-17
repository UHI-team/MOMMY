package mommy.client.net;

import java.util.ArrayList;
import java.util.List;

import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 상대 캐릭터 보간기.
 *
 * 상대의 STATE 는 초당 30번(약 33ms 간격) 오는데 화면은 초당 60번 그린다. 받은 값을 그대로 그리면
 * 두 프레임에 한 번씩만 움직이고, 네트워크가 잠깐 늦으면 뚝 끊겨 보인다.
 * 그래서 받은 상태를 (받은 시각, 상태)로 1초 정도 모아 두고, 화면에는 "지금보다 100ms 전" 시점을
 * 그 앞뒤 두 샘플 사이에서 보간해서 그린다. 100ms 만큼 늦게 보여 주는 대신 부드럽다.
 *
 *   받은 샘플(예):  A(받은 시각 1000ms, x=2.0)      B(받은 시각 1040ms, x=2.4)
 *   지금 1120ms → 그릴 시점 1020ms → A 와 B 사이 50% 지점 → x = 2.2
 *
 * 규칙
 *  1. 그릴 시점이 가장 오래된 샘플보다 앞이면 가장 오래된 샘플을 그대로.
 *  2. 두 샘플 사이면 PlayerState.lerp 로 보간 (각도는 짧은 쪽으로).
 *     단, 두 샘플이 TELEPORT_DISTANCE(3m) 이상 떨어져 있으면 순간이동(끌어올리기 등)이므로
 *     미끄러지듯 그리지 않고 바로 뒤 샘플로 건너뛴다.
 *  3. 그릴 시점이 최신 샘플보다 미래면(상태가 늦게 옴) 속도(vx, vy)로 앞질러 그리되 최대 100ms 까지만.
 *     그 뒤로는 그 자리에 멈춘다. 1초 넘게 아무것도 안 오면 예측을 그만두고 마지막으로 받은 값을 그대로 쓴다.
 *
 * 시간은 모두 인자로 받는다(System.nanoTime 값). 그래서 테스트에서 시간을 직접 넣어 결과를 정확히 확인할 수 있다.
 * 수신 스레드가 add(), EDT 가 sample() 을 부르므로 모든 메서드를 synchronized 로 묶었다.
 *
 * 담당: 클라이언트 네트워크팀
 */
public class OpponentInterpolator {

    /** 받은 상태를 이 시간만큼 보관한다 (1초) */
    public static final long KEEP_NANOS = 1_000_000_000L;
    /** 최신 샘플보다 미래를 그릴 때 속도로 앞질러 그리는 최대 시간 (100ms). 그 뒤로는 멈춘다 */
    public static final long MAX_EXTRAPOLATE_NANOS = 100_000_000L;
    /** 이 시간 넘게 새 상태가 안 오면 예측을 그만두고 마지막으로 받은 값을 그대로 쓴다 (1초) */
    public static final long STALE_NANOS = 1_000_000_000L;
    /** 연속한 두 샘플이 이 거리(m) 이상 떨어져 있으면 순간이동으로 보고 보간하지 않는다 */
    public static final double TELEPORT_DISTANCE = 3.0;
    /** 버퍼 최대 개수 (한꺼번에 몰려 와도 메모리가 늘지 않게. 30Hz × 1초면 30개 정도) */
    private static final int MAX_SAMPLES = 120;

    /** 받은 시각(nanoTime)과 그때 받은 상태 */
    private record Sample(long time, PlayerState state) {
    }

    /** 이만큼 과거 시점을 그린다 (기본 GameConfig.INTERPOLATION_DELAY_MS = 100ms) */
    private final long delayNanos;
    /** 받은 순서(= 시각 순서)대로 쌓인 샘플. 맨 앞이 가장 오래된 것 */
    private final List<Sample> samples = new ArrayList<>();

    public OpponentInterpolator() {
        this(GameConfig.INTERPOLATION_DELAY_MS);
    }

    /** @param delayMs 몇 ms 과거 시점을 그릴지 */
    public OpponentInterpolator(long delayMs) {
        this.delayNanos = delayMs * 1_000_000L;
    }

    /**
     * 받은 상태를 버퍼에 넣는다 (수신 스레드).
     * @param receivedNanos 받은 시각 (System.nanoTime)
     */
    public synchronized void add(long receivedNanos, PlayerState state) {
        if (state == null) return;
        if (!samples.isEmpty()) {
            Sample last = samples.get(samples.size() - 1);
            if (receivedNanos < last.time) return; // 시간이 거꾸로 가는 값은 무시
            if (receivedNanos == last.time) samples.remove(samples.size() - 1); // 같은 시각이면 새 값으로 바꿈
        }
        samples.add(new Sample(receivedNanos, state));

        // 1초보다 오래된 것과 개수를 넘친 것은 앞에서부터 버린다 (최신 1개는 항상 남김)
        while (samples.size() > 1
                && (receivedNanos - samples.get(0).time > KEEP_NANOS || samples.size() > MAX_SAMPLES)) {
            samples.remove(0);
        }
    }

    /**
     * 지금 화면에 그릴 상대 상태 (EDT, 초당 60번).
     * @param nowNanos 지금 시각 (System.nanoTime)
     * @return 보간한 상태. 아직 받은 값이 없으면 null
     */
    public synchronized PlayerState sample(long nowNanos) {
        if (samples.isEmpty()) return null;

        long target = nowNanos - delayNanos; // 실제로 그릴 시점 (100ms 전)
        Sample first = samples.get(0);
        Sample last = samples.get(samples.size() - 1);

        // 1) 그릴 시점이 가장 오래된 샘플보다도 앞: 그 샘플을 그대로
        if (target <= first.time) {
            return first.state;
        }

        // 3) 그릴 시점이 최신 샘플보다 뒤(미래): 속도로 앞질러 그리되 100ms 까지만
        if (target >= last.time) {
            if (nowNanos - last.time > STALE_NANOS) {
                return last.state; // 너무 오래 안 옴 → 추측하지 않고 마지막 값 유지
            }
            long ahead = Math.min(target - last.time, MAX_EXTRAPOLATE_NANOS);
            return extrapolate(last.state, ahead);
        }

        // 2) 앞뒤 두 샘플 a, b 사이: 보간. 그릴 시점은 보통 끝쪽에 있으므로 뒤에서부터 찾는다
        for (int i = samples.size() - 1; i > 0; i--) {
            Sample a = samples.get(i - 1);
            if (a.time <= target) {
                Sample b = samples.get(i);
                if (distance(a.state, b.state) >= TELEPORT_DISTANCE) {
                    return b.state; // 순간이동: 중간을 그리지 않고 바로 새 위치로
                }
                double t = (double) (target - a.time) / (b.time - a.time);
                return PlayerState.lerp(a.state, b.state, t);
            }
        }
        return last.state; // 여기까지 오지 않지만 혹시 몰라서
    }

    /** 버퍼 비우기 (새 게임 시작, 상대 나감, 연결 끊김) */
    public synchronized void clear() {
        samples.clear();
    }

    /** 지금 보관 중인 샘플 수 (테스트·디버그용) */
    public synchronized int size() {
        return samples.size();
    }

    /** s 에서 aheadNanos 만큼 속도대로 움직였다고 가정한 상태. 각도·망치 길이는 그대로 둔다. */
    private static PlayerState extrapolate(PlayerState s, long aheadNanos) {
        double dt = aheadNanos / 1e9; // 초
        return new PlayerState(s.x() + s.vx() * dt, s.y() + s.vy() * dt,
                s.bodyAngle(), s.hammerAngle(), s.hammerLen(), s.vx(), s.vy());
    }

    private static double distance(PlayerState a, PlayerState b) {
        return Math.hypot(b.x() - a.x(), b.y() - a.y());
    }
}
