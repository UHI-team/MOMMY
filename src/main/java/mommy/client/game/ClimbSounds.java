package mommy.client.game;

/**
 * 소리 사건 이름. 원본에서 sound_play / broadcast 하던 자리를 버리지 않고 이 이름으로 알린다.
 * (출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0 —
 *  어느 자리에서 소리가 났는지만 옮겼다. 원본 소리 파일은 쓰지 않는다)
 *
 * PotClimbGame.setSoundHook((name, strength) -> ...) 로 받는다. strength 는 대략 0~1 세기.
 * 한 원본 프레임(1/30 초)에 같은 이름은 한 번만(가장 센 값으로) 알린다.
 *
 * | 이름     | 원본 소리                 | 원본 블록 / 조건                                                  |
 * |----------|---------------------------|-------------------------------------------------------------------|
 * | hit      | hit_fabricb_1~5           | hammer tick: 망치가 지형에 막힘, effort > 2 (5프레임 간격)        |
 * | hardhit  | hardhit_fabricb_1~4       | hammer tick: 망치가 지형에 막힘, effort > 10 (5프레임 간격)       |
 * | clunk    | newclunk1~5               | hammer tick: 몸이 거의 수직으로 빠르게 떨어져 착지 (SY < -4)       |
 * | scrape   | newscrape1~5              | hammer tick: 몸이 지형에 비비며 미끄러짐 (속도 > 6 px/프레임)      |
 * | impact   | scrape_plastic_1~4        | Hammer Impact: 빨리 떨어지다 망치가 모서리에 걸려 옆으로 튕김      |
 * | whoosh   | whu1~6                    | hammer wall?: 멀리 뻗은 망치(|HX-PX| > 40)로 세게 밂 (effort > 17)  |
 * | jump     | jump1~5                   | hammer wall?: 가까운 망치로 세게 밂 (effort > 17)                   |
 * | fall     | (broadcast Fall → 나레이터) | last contact: 마지막으로 닿은 곳보다 650 px(16.25 m) 넘게 아래     |
 * | splash   | Small_Splash_Audio        | move hammer: 몸 기준점이 맵 바닥 아래 43 px 선을 처음 넘음          |
 *
 * 담당: 게임플레이팀(조작)
 */
public final class ClimbSounds {

    private ClimbSounds() {
    }

    public static final String HIT = "hit";
    public static final String HARDHIT = "hardhit";
    public static final String CLUNK = "clunk";
    public static final String SCRAPE = "scrape";
    public static final String IMPACT = "impact";
    public static final String WHOOSH = "whoosh";
    public static final String JUMP = "jump";
    public static final String FALL = "fall";
    public static final String SPLASH = "splash";

    /** 모든 이름 (문서·테스트용) */
    public static final java.util.List<String> ALL =
            java.util.List.of(HIT, HARDHIT, CLUNK, SCRAPE, IMPACT, WHOOSH, JUMP, FALL, SPLASH);
}
