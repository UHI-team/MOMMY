package mommy.common;

/**
 * 경쟁 모드(RACE)에서 고를 수 있는 맵.
 * 서버는 맵 모양을 모르지만, 정상 도착(RACE_FINISH)을 받을 때 마지막 STATE 높이가 정상 근처인지만 본다(finishY).
 * 실제 지형은 클라이언트 쪽 mommy.client.game.RaceMaps 가 만든다.
 *
 * 담당: 서버팀(경쟁 모드)
 */
public enum RaceMap {
    /** 스토리와 같은 피자가게 지하 낭떠러지 (높이 92 m). 협동 장치는 모두 열린 채로, 인형·게임오버 없음 */
    CLIFF("지하 낭떠러지", 92.93),
    /** 짧은 연습 코스 (높이 54 m): 계단과 굴뚝을 번갈아 오른다 */
    PIZZERIA("피자가게 계단", 54.68);

    private final String label;
    private final double finishY;

    RaceMap(String label, double finishY) {
        this.label = label;
        this.finishY = finishY;
    }

    /** 화면에 보일 이름 */
    public String label() {
        return label;
    }

    /** 정상 체크포인트 높이 (m, 몸 기준점). 서버가 RACE_FINISH 를 믿을지 볼 때 쓴다 */
    public double finishY() {
        return finishY;
    }

    public String toWire() {
        return name();
    }

    /** 메시지 값 → 맵. 모르는 값이면 null */
    public static RaceMap parse(String wire) {
        if (wire == null) return null;
        try {
            return valueOf(wire.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
