package mommy.common;

/**
 * 게임을 어디서부터 시작할지 (방장이 대기실에서 고름, ROOM_START_AT).
 *   - BEGIN      : 처음부터 (프롤로그 → 피자가게 → 추락 → 등반 → 정상 → 3D 탈출)
 *   - LAST_CLIMB : 마지막 등반 구간부터 (컷신 없이 마지막 체크포인트에서 정상까지 → 정상 → 3D 탈출)
 *   - ESCAPE     : 3D 탈출부터 (컷신·등반·정상 없이 바로 1인칭 탈출)
 * 연습하거나 친구와 뒷부분만 해 볼 때 쓴다. 끝나고 대기실로 돌아와도 고른 값은 그대로 남는다.
 *
 * 담당: 팀장(공통 코드)
 */
public enum StartPoint {
    BEGIN("처음부터"),
    LAST_CLIMB("마지막 등반"),
    ESCAPE("3D 탈출");

    private final String label;

    StartPoint(String label) {
        this.label = label;
    }

    /** 화면에 보이는 이름 */
    public String label() {
        return label;
    }

    /** 메시지에 싣는 이름 (enum 이름 그대로) */
    public String toWire() {
        return name();
    }

    /** 메시지 값 해석. 모르는 값·빈 값은 null (예전 서버가 보낸 ROOM_STATE 처럼 값이 없으면 BEGIN 으로 보면 된다) */
    public static StartPoint parse(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return valueOf(s.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
