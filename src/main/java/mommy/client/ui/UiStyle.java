package mommy.client.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;

import mommy.common.Role;

/**
 * 화면 공통 색·글꼴·부품 모양.
 * 모든 화면이 같은 어두운 공포 분위기를 내도록 색을 한곳에 모아 두었다.
 * 맥·윈도우에서 똑같이 보이도록 Swing 기본 룩앤필(Metal)에 어두운 색 테마를 입혀 쓴다.
 *
 * 담당: 연출·UI팀
 */
public final class UiStyle {

    // ---------------- 색 ----------------
    public static final Color BG = new Color(0x0d0b10);
    public static final Color PANEL = new Color(0x18141d);
    public static final Color PANEL_LIGHT = new Color(0x241f2b);
    public static final Color FIELD = new Color(0x1f1a25);
    public static final Color BORDER = new Color(0x3d3546);
    public static final Color TEXT = new Color(0xe8e2ea);
    public static final Color TEXT_DIM = new Color(0x938a9c);
    public static final Color ACCENT = new Color(0xb3343f);      // 핏빛 빨강
    public static final Color ACCENT_LIGHT = new Color(0xe0525d);
    public static final Color GOLD = new Color(0xe8c170);
    public static final Color OK = new Color(0x74c27a);
    public static final Color WARN = new Color(0xe3a64f);
    public static final Color MOM = new Color(0xd76c89);         // 엄마: 장밋빛
    public static final Color DAD = new Color(0x5f92da);         // 아빠: 푸른빛

    private static boolean installed;

    private UiStyle() {
    }

    /** 역할 색 (null 이면 회색) */
    public static Color roleColor(Role role) {
        if (role == Role.MOM) return MOM;
        if (role == Role.DAD) return DAD;
        return TEXT_DIM;
    }

    /** 색을 섞는다 (t=0 이면 a, t=1 이면 b) */
    public static Color mix(Color a, Color b, double t) {
        t = Math.max(0, Math.min(1, t));
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                (int) Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    /** 같은 색에 투명도만 바꾼 색 (alpha 0~1) */
    public static Color alpha(Color c, double alpha) {
        int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }

    /** 부드러운 선·글자 */
    public static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    /**
     * 룩앤필과 기본 글꼴을 설정한다. 창을 만들기 전에 한 번 부른다(여러 번 불러도 됨).
     * 미리보기·테스트도 같은 모양이 나오도록 이걸 부른다.
     */
    public static synchronized void installDefaults() {
        if (installed) return;
        installed = true;
        try {
            UIManager.put("swing.boldMetal", Boolean.FALSE);
            MetalLookAndFeel.setCurrentTheme(new DarkTheme());
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Exception e) {
            System.err.println("[UI] 룩앤필 설정 실패 (기본값 사용): " + e.getMessage());
        }
        UIManager.put("Table.background", new ColorUIResource(FIELD));
        UIManager.put("Table.foreground", new ColorUIResource(TEXT));
        UIManager.put("Table.selectionBackground", new ColorUIResource(new Color(0x4a2430)));
        UIManager.put("Table.selectionForeground", new ColorUIResource(TEXT));
        UIManager.put("Table.gridColor", new ColorUIResource(BORDER));
        UIManager.put("TableHeader.background", new ColorUIResource(PANEL_LIGHT));
        UIManager.put("TableHeader.foreground", new ColorUIResource(TEXT_DIM));
        UIManager.put("ScrollPane.background", new ColorUIResource(FIELD));
        UIManager.put("Viewport.background", new ColorUIResource(FIELD));
        UIManager.put("TextField.caretForeground", new ColorUIResource(TEXT));
    }

    // ---------------- 부품 만들기 ----------------

    /** 일반 글자 */
    public static JLabel label(String text, float size) {
        JLabel l = new JLabel(text);
        l.setFont(UiFonts.plain(size));
        l.setForeground(TEXT);
        return l;
    }

    /** 흐린 안내 글자 */
    public static JLabel hint(String text) {
        JLabel l = label(text, 13);
        l.setForeground(TEXT_DIM);
        return l;
    }

    /** 제목 글자 */
    public static JLabel title(String text, float size) {
        JLabel l = new JLabel(text);
        l.setFont(UiFonts.bold(size));
        l.setForeground(TEXT);
        return l;
    }

    /** 어두운 입력칸 */
    public static JTextField field(String text, int columns) {
        JTextField f = new JTextField(text, columns);
        f.setFont(UiFonts.plain(16));
        f.setBackground(FIELD);
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setSelectionColor(new Color(0x5a2a36));
        f.setSelectedTextColor(TEXT);
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        return f;
    }

    /**
     * Metal 룩앤필의 어두운 색 테마. Metal 은 "검정=글자, 흰색=입력칸 배경" 으로 쓰므로
     * 둘을 뒤집으면 전체가 어두운 화면이 된다.
     */
    private static final class DarkTheme extends DefaultMetalTheme {
        private final FontUIResource font = new FontUIResource(UiFonts.plain(14));
        private final FontUIResource small = new FontUIResource(UiFonts.plain(12));

        @Override
        public String getName() {
            return "MOMMY Dark";
        }

        @Override
        protected ColorUIResource getPrimary1() {
            return new ColorUIResource(ACCENT);
        }

        @Override
        protected ColorUIResource getPrimary2() {
            return new ColorUIResource(new Color(0x6b2a34));
        }

        @Override
        protected ColorUIResource getPrimary3() {
            return new ColorUIResource(new Color(0x4a2430));
        }

        @Override
        protected ColorUIResource getSecondary1() {
            return new ColorUIResource(BORDER);
        }

        @Override
        protected ColorUIResource getSecondary2() {
            return new ColorUIResource(PANEL_LIGHT);
        }

        @Override
        protected ColorUIResource getSecondary3() {
            return new ColorUIResource(PANEL);
        }

        @Override
        protected ColorUIResource getBlack() {
            return new ColorUIResource(TEXT);
        }

        @Override
        protected ColorUIResource getWhite() {
            return new ColorUIResource(FIELD);
        }

        @Override
        public FontUIResource getControlTextFont() {
            return font;
        }

        @Override
        public FontUIResource getSystemTextFont() {
            return font;
        }

        @Override
        public FontUIResource getUserTextFont() {
            return font;
        }

        @Override
        public FontUIResource getMenuTextFont() {
            return font;
        }

        @Override
        public FontUIResource getWindowTitleFont() {
            return font;
        }

        @Override
        public FontUIResource getSubTextFont() {
            return small;
        }
    }
}
