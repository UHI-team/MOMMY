package mommy.server;

import java.util.ArrayDeque;

/**
 * 연타 속도 제한 (12주차). 한 사람의 MASH 를 "최근 1초 안에 최대 maxPerSecond 번"까지만 센다.
 * 매크로나 키 자동 반복으로 너무 빨리 들어오는 MASH 는 버린다.
 *
 * 방법: 센 MASH 의 시각을 큐에 넣는다. 새 MASH 가 오면 1초보다 오래된 시각을 앞에서 빼고,
 *       남은 개수가 이미 maxPerSecond 면 이번 것은 세지 않는다("최근 1초" 창이 시간을 따라 미끄러진다).
 *
 * 사람마다 하나씩(RoomPlayer.mashLimiter) 있고 Room 의 락 안에서만 쓴다.
 *
 * 담당: 서버팀
 */
final class MashLimiter {

    /** 창 길이 (ms) */
    private static final long WINDOW_MS = 1000;

    private final int maxPerSecond;
    /** 최근 1초 안에 센 MASH 의 시각 (오래된 것이 앞) */
    private final ArrayDeque<Long> recent = new ArrayDeque<>();

    MashLimiter(int maxPerSecond) {
        this.maxPerSecond = maxPerSecond;
    }

    /**
     * nowMs 에 들어온 MASH 를 셀지 정한다.
     * @return 세면 true, 1초 안에 이미 maxPerSecond 번을 셌으면 false (버림)
     */
    boolean tryCount(long nowMs) {
        while (!recent.isEmpty() && nowMs - recent.peekFirst() >= WINDOW_MS) {
            recent.pollFirst(); // 1초 지난 기록은 버린다
        }
        if (recent.size() >= maxPerSecond) {
            return false;
        }
        recent.addLast(nowMs);
        return true;
    }

    /** 새 연타를 시작할 때 지난 기록을 지운다 */
    void reset() {
        recent.clear();
    }
}
