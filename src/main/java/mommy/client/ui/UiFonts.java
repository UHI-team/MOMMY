package mommy.client.ui;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 한글 글꼴 고르기.
 * 맥(Apple SD Gothic Neo)·윈도우(맑은 고딕) 어느 쪽에서도 한글이 깨지지 않도록
 * 이 PC에 실제로 있는 글꼴을 후보 순서대로 찾아 쓰고, 하나도 없으면 자바 기본 "Dialog" 를 쓴다.
 *
 * 담당: 연출·UI팀
 */
public final class UiFonts {

    /** 찾아볼 글꼴 이름 (앞에 있을수록 먼저) */
    private static final String[] CANDIDATES = {
            "Apple SD Gothic Neo", // 맥
            "Malgun Gothic",       // 윈도우 (영문 이름)
            "맑은 고딕",            // 윈도우 (한글 이름으로 보이는 경우)
            "AppleGothic",         // 오래된 맥
            "NanumGothic", "나눔고딕",
            "Noto Sans CJK KR", "Noto Sans KR"
    };

    private static String family;
    private static Font base;

    private UiFonts() {
    }

    /** 고른 글꼴 이름 */
    public static synchronized String family() {
        if (family == null) {
            family = pick();
            base = new Font(family, Font.PLAIN, 14);
        }
        return family;
    }

    /** 보통 굵기 글꼴 */
    public static Font plain(float size) {
        family();
        return base.deriveFont(Font.PLAIN, size);
    }

    /** 굵은 글꼴 */
    public static Font bold(float size) {
        family();
        return base.deriveFont(Font.BOLD, size);
    }

    /** 후보 중 이 PC에 있고 한글을 그릴 수 있는 첫 글꼴. 없으면 Dialog */
    static String pick() {
        Set<String> installed = new HashSet<>();
        try {
            GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
            installed.addAll(Arrays.asList(ge.getAvailableFontFamilyNames()));
            installed.addAll(Arrays.asList(ge.getAvailableFontFamilyNames(Locale.ROOT)));
        } catch (Throwable e) {
            return Font.DIALOG; // 글꼴 목록을 못 읽는 환경
        }
        for (String name : CANDIDATES) {
            if (!installed.contains(name)) continue;
            Font f = new Font(name, Font.PLAIN, 14);
            if (f.canDisplayUpTo("마미 엄마 아빠") == -1) return name;
        }
        return Font.DIALOG;
    }
}
