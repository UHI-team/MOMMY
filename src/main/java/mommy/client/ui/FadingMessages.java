package mommy.client.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * 잠깐 보였다가 서서히 사라지는 글 목록 (알림 토스트, 채팅 기록에 같이 쓴다).
 * 시간은 밖에서 넘겨받아(now, ms) 테스트에서 원하는 순간을 그릴 수 있게 했다.
 * EDT 에서만 쓴다.
 *
 * 담당: 연출·UI팀
 */
public class FadingMessages {

    /** 글 한 줄. kind 는 색을 고를 때 쓴다 */
    public record Entry(String text, Kind kind, long createdMs) {
    }

    public enum Kind { INFO, ERROR, CHAT_ME, CHAT_OTHER }

    private static final int FADE_IN_MS = 150;
    private static final int FADE_OUT_MS = 700;

    private final int maxCount;
    private final int lifeMs;
    private final List<Entry> entries = new ArrayList<>();

    /**
     * @param maxCount 한 번에 보여 줄 최대 줄 수 (넘으면 오래된 것부터 지움)
     * @param lifeMs   한 줄이 보이는 시간
     */
    public FadingMessages(int maxCount, int lifeMs) {
        this.maxCount = maxCount;
        this.lifeMs = lifeMs;
    }

    public void add(String text, Kind kind, long now) {
        entries.add(new Entry(text, kind, now));
        while (entries.size() > maxCount) entries.remove(0);
    }

    /** 아직 보이는 줄 (오래된 것 먼저). 다 사라진 줄은 여기서 지운다 */
    public List<Entry> visible(long now) {
        entries.removeIf(e -> now - e.createdMs() > lifeMs);
        return new ArrayList<>(entries);
    }

    /** 이 줄의 투명도 (0~1): 처음엔 빠르게 나타나고 끝에서 서서히 사라진다 */
    public float alpha(Entry e, long now) {
        long age = now - e.createdMs();
        if (age < 0) return 0f;
        if (age < FADE_IN_MS) return age / (float) FADE_IN_MS;
        long left = lifeMs - age;
        if (left <= 0) return 0f;
        if (left < FADE_OUT_MS) return left / (float) FADE_OUT_MS;
        return 1f;
    }

    public boolean isEmpty(long now) {
        return visible(now).isEmpty();
    }

    public void clear() {
        entries.clear();
    }
}
