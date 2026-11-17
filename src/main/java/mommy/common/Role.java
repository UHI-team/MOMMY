package mommy.common;

/**
 * 플레이어 역할. 한 방에 엄마 1명, 아빠 1명.
 * 프로토콜에서는 name() 값(MOM, DAD)을 그대로 쓰고, 고르지 않았으면 "NONE".
 *
 * 담당: 팀장(공통 코드)
 */
public enum Role {
    MOM("엄마"),
    DAD("아빠");

    /** 프로토콜에서 "역할 없음"을 나타내는 값 */
    public static final String NONE = "NONE";

    private final String label;

    Role(String label) {
        this.label = label;
    }

    /** 화면에 보여 줄 한글 이름 */
    public String label() {
        return label;
    }

    /** 상대 역할 */
    public Role other() {
        return this == MOM ? DAD : MOM;
    }

    /** "MOM" / "DAD" / "NONE" 문자열을 Role 로 바꾼다. NONE 이나 모르는 값이면 null. */
    public static Role parse(String s) {
        if (s == null) return null;
        for (Role r : values()) {
            if (r.name().equalsIgnoreCase(s.trim())) return r;
        }
        return null;
    }

    /** Role(null 가능)을 프로토콜 문자열로 */
    public static String toWire(Role r) {
        return r == null ? NONE : r.name();
    }
}
