package mommy.client.fps;

import java.util.ArrayList;
import java.util.List;

import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/**
 * 3D 탈출에서 상대 FSTATE 보간기. 등반의 OpponentInterpolator 와 같은 생각이다.
 *
 * FSTATE 는 초당 30번 오고 화면은 초당 60번 그린다. 받은 상태를 (받은 시각, 상태)로 1초 모아 두고
 * "지금보다 INTERPOLATION_DELAY_MS(100ms) 전" 시점을 앞뒤 두 샘플 사이에서 보간해 그린다.
 *   - 그릴 시점이 가장 오래된 샘플보다 앞이면 그 샘플 그대로.
 *   - 두 샘플 사이면 FpsState.lerp (yaw 는 짧은 쪽으로 돈다). 3 m 넘게 떨어졌으면 순간이동(잡혀서 처음 자리로)이라 보간하지 않는다.
 *   - 최신 샘플보다 미래면 마지막 두 샘플의 속도로 최대 100ms 까지만 앞질러 그린다. 1초 넘게 안 오면 마지막 값 그대로.
 *
 * 수신 스레드가 add, JavaFX 스레드가 sample 을 부르므로 synchronized.
 *
 * 담당: 허윤(동기화)
 */
public class FpsInterpolator {

    static final long KEEP_NANOS = 1_000_000_000L;
    static final long MAX_EXTRAPOLATE_NANOS = 100_000_000L;
    static final long STALE_NANOS = 1_000_000_000L;
    static final double TELEPORT_DISTANCE = 3.0;
    private static final int MAX_SAMPLES = 120;

    private record Sample(long time, FpsState state) {
    }

    private final long delayNanos;
    private final List<Sample> samples = new ArrayList<>();

    public FpsInterpolator() {
        this(EscapeRules.INTERPOLATION_DELAY_MS);
    }

    public FpsInterpolator(long delayMs) {
        this.delayNanos = delayMs * 1_000_000L;
    }

    public synchronized void add(long receivedNanos, FpsState state) {
        if (state == null || !state.isFinite()) return;
        if (!samples.isEmpty()) {
            Sample last = samples.get(samples.size() - 1);
            if (receivedNanos < last.time) return;
            if (receivedNanos == last.time) samples.remove(samples.size() - 1);
        }
        samples.add(new Sample(receivedNanos, state));
        while (samples.size() > 1 && (receivedNanos - samples.get(0).time > KEEP_NANOS || samples.size() > MAX_SAMPLES)) {
            samples.remove(0);
        }
    }

    public synchronized FpsState sample(long nowNanos) {
        if (samples.isEmpty()) return null;
        long target = nowNanos - delayNanos;
        Sample first = samples.get(0), last = samples.get(samples.size() - 1);
        if (target <= first.time) return first.state;
        if (target >= last.time) {
            if (nowNanos - last.time > STALE_NANOS || samples.size() < 2) return last.state;
            Sample prev = samples.get(samples.size() - 2);
            if (distance(prev.state, last.state) >= TELEPORT_DISTANCE || last.time == prev.time) return last.state;
            long ahead = Math.min(target - last.time, MAX_EXTRAPOLATE_NANOS);
            double t = 1 + (double) ahead / (last.time - prev.time);
            FpsState p = FpsState.lerp(prev.state, last.state, t);
            return new FpsState(p.x(), last.state.y() + (p.y() - last.state.y()), p.z(), last.state.yaw(), last.state.pitch());
        }
        for (int i = samples.size() - 1; i > 0; i--) {
            Sample a = samples.get(i - 1);
            if (a.time <= target) {
                Sample b = samples.get(i);
                if (distance(a.state, b.state) >= TELEPORT_DISTANCE) return b.state;
                double t = (double) (target - a.time) / (b.time - a.time);
                return FpsState.lerp(a.state, b.state, t);
            }
        }
        return last.state;
    }

    public synchronized void clear() {
        samples.clear();
    }

    private static double distance(FpsState a, FpsState b) {
        return Math.sqrt((a.x() - b.x()) * (a.x() - b.x()) + (a.y() - b.y()) * (a.y() - b.y()) + (a.z() - b.z()) * (a.z() - b.z()));
    }
}
