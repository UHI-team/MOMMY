package mommy.common;

/**
 * 경쟁 모드(RACE) 스테이지 맵. 한 판(5·10·15분)은 5분짜리 스테이지마다 서로 다른 맵을 쓴다(섞은 순서).
 * 서버는 맵 모양을 모르고, 스테이지가 끝나는 순간 각자의 마지막 STATE 높이로 점수만 낸다:
 *   점수 = (높이 − baseY) × RACE_POINTS_PER_M, 0 ~ (finishY − baseY) 로 자름.
 * 실제 지형은 클라이언트 쪽 mommy.client.game.GameMaps.race 가 만든다 (높이 값은 RaceMapsTest 가 맞는지 본다).
 *
 * 담당: 서버팀(경쟁 모드)
 */
public enum RaceMap {
    /** 스토리와 같은 피자가게 지하 낭떠러지 (높이 92 m). 협동 장치는 모두 열린 채로, 인형·게임오버 없음 */
    CLIFF("지하 낭떠러지", 4.96, 92.93),
    /** 계단과 굴뚝을 번갈아 오르는 피자가게 계단 (높이 54 m) */
    PIZZERIA("피자가게 계단", 1.93, 54.68),
    /** 떠 있는 철판·나무판을 지그재그로 오르는 인형 공장 탑 */
    TOWER("인형 공장 탑", 1.95, 67.38);

    private final String label;
    private final double baseY;
    private final double finishY;

    RaceMap(String label, double baseY, double finishY) {
        this.label = label;
        this.baseY = baseY;
        this.finishY = finishY;
    }

    /** 화면에 보일 이름 */
    public String label() {
        return label;
    }

    /** 출발 바닥에 섰을 때 몸 기준점 높이 (m) — 점수 0 */
    public double baseY() {
        return baseY;
    }

    /** 정상 체크포인트 높이 (m, 몸 기준점) — 점수는 여기까지 */
    public double finishY() {
        return finishY;
    }

    /** 몸 기준점 높이 y 일 때 점수 */
    public int points(double y) {
        if (Double.isNaN(y)) return 0;
        double m = Math.max(0, Math.min(finishY - baseY, y - baseY));
        return (int) Math.round(m * GameConfig.RACE_POINTS_PER_M);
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
