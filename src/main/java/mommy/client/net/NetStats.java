package mommy.client.net;

import java.util.Locale;

/**
 * 디버그용 STATE 통계. 몇 초마다 한 줄로 로그에 찍어서
 * "정말 초당 30번 나가고 들어오는지", "네트워크가 밀려서 버린 STATE 가 있는지"를 눈으로 확인한다.
 *
 * 예) [net] STATE 보냄 30.0/s (밀려서 버림 0), 받음 29.8/s, 평균 수신 간격 33.6ms
 *
 * 송신 스레드·STATE 타이머·수신 스레드가 동시에 숫자를 올리므로 메서드를 synchronized 로 묶었다.
 *
 * 담당: 클라이언트 네트워크팀
 */
class NetStats {

    private int sent;      // 실제로 writeUTF 한 STATE 수
    private int dropped;   // 송신 큐에서 밀려 버린(더 새 STATE 로 바뀐) 수
    private int received;  // 받은 STATE 수
    private long lastReceiveNanos = -1;
    private long intervalSumNanos;
    private int intervalCount;
    private long windowStartNanos;

    NetStats(long nowNanos) {
        reset(nowNanos);
    }

    synchronized void stateSent() {
        sent++;
    }

    synchronized void stateDropped() {
        dropped++;
    }

    synchronized void stateReceived(long nowNanos) {
        received++;
        if (lastReceiveNanos >= 0) {
            intervalSumNanos += nowNanos - lastReceiveNanos;
            intervalCount++;
        }
        lastReceiveNanos = nowNanos;
    }

    /** 지난번 보고 이후의 숫자를 한 줄로 만들고 0부터 다시 센다 */
    synchronized String report(long nowNanos) {
        double seconds = Math.max(1e-9, (nowNanos - windowStartNanos) / 1e9);
        double avgIntervalMs = intervalCount > 0 ? intervalSumNanos / 1e6 / intervalCount : 0;
        String line = String.format(Locale.ROOT,
                "STATE 보냄 %.1f/s (밀려서 버림 %d), 받음 %.1f/s, 평균 수신 간격 %.1fms",
                sent / seconds, dropped, received / seconds, avgIntervalMs);
        sent = 0;
        dropped = 0;
        received = 0;
        intervalSumNanos = 0;
        intervalCount = 0;
        windowStartNanos = nowNanos;
        return line;
    }

    /** 숫자를 모두 0으로 (STATE 송신을 새로 시작할 때) */
    synchronized void reset(long nowNanos) {
        sent = 0;
        dropped = 0;
        received = 0;
        lastReceiveNanos = -1;
        intervalSumNanos = 0;
        intervalCount = 0;
        windowStartNanos = nowNanos;
    }
}
