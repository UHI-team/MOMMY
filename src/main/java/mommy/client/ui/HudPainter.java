package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 등반 화면 HUD (화면초안 ②). 모두 화면 좌표로, 어둠 위에 그린다.
 *  - 위쪽 띠: "높이 32m | 아빠 41m | 정체 0:12"  (정체가 길어지면 노랑 → 빨강으로 경고)
 *  - 오른쪽 세로 막대: 바닥(시작)~정상 사이에 두 사람 위치 점, 체크포인트 눈금
 *  - 아래쪽 띠: 조작 안내 "[E] 망치 내밀기 [F] 잡기 [1] 여기! [2] 기다려! [Enter] 채팅 [M] 소리 … [Space] 연타"
 *    ([Space] 연타는 인형에게 붙잡혀 연타하는 동안에만 붉게 강조)
 *  - 링 커서: 시스템 커서 대신 마우스 자리에 그리는 작은 고리
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class HudPainter {

    static final int TOP_BAR_H = 36;
    static final int BOTTOM_BAR_H = 34;

    private HudPainter() {
    }

    /**
     * 위쪽 띠.
     *
     * @param myHeight  내 높이 (m), 모르면 NaN
     * @param oppLabel  상대 역할 이름 ("아빠")
     * @param oppHeight 상대 높이 (m), 모르면 NaN
     * @param stallMs   정체 시간 (ms)
     * @param muted     음소거 여부
     */
    static void paintTopBar(Graphics2D g, int w, double myHeight, String oppLabel, double oppHeight,
                            long stallMs, boolean muted) {
        g.setColor(new Color(10, 8, 14, 215));
        g.fillRect(0, 0, w, TOP_BAR_H);
        g.setColor(new Color(255, 255, 255, 25));
        g.drawLine(0, TOP_BAR_H, w, TOP_BAR_H);
        g.setFont(UiFonts.bold(16));
        FontMetrics fm = g.getFontMetrics();
        int y = (TOP_BAR_H - fm.getHeight()) / 2 + fm.getAscent();
        int x = 16;
        String sep = "   |   ";
        x = draw(g, "높이 " + meters(myHeight), x, y, UiStyle.TEXT);
        x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
        x = draw(g, oppLabel + " " + meters(oppHeight), x, y, UiStyle.TEXT);
        x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
        Color stallColor = stallMs >= 35_000 ? UiStyle.ACCENT_LIGHT : stallMs >= 20_000 ? UiStyle.WARN : UiStyle.TEXT;
        draw(g, "정체 " + clock(stallMs), x, y, stallColor);
        if (muted) {
            String m = "소리 꺼짐";
            g.setFont(UiFonts.plain(14));
            g.setColor(UiStyle.TEXT_DIM);
            g.drawString(m, w - g.getFontMetrics().stringWidth(m) - 50, y);
        }
    }

    private static int draw(Graphics2D g, String s, int x, int y, Color c) {
        g.setColor(c);
        g.drawString(s, x, y);
        return x + g.getFontMetrics().stringWidth(s);
    }

    /** 높이 글자 ("32m", 모르면 "?m") */
    static String meters(double m) {
        if (Double.isNaN(m)) return "?m";
        return Math.round(Math.max(0, m)) + "m";
    }

    /** ms → "m:ss" */
    static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    /**
     * 오른쪽 세로 진행 막대.
     *
     * @param myFrac  내 위치 0(시작)~1(정상)
     * @param oppFrac 상대 위치, 모르면 NaN
     * @param cpFracs 체크포인트 위치들 (0~1)
     * @param reached 내가 도착한 체크포인트 개수
     */
    static void paintProgressBar(Graphics2D g, int w, int h, double myFrac, Color myColor,
                                 double oppFrac, Color oppColor, double[] cpFracs, int reached) {
        int x = w - 26, top = TOP_BAR_H + 28, bottom = h - BOTTOM_BAR_H - 28;
        if (bottom - top < 60) return;
        g.setColor(new Color(10, 8, 14, 170));
        g.fill(new RoundRectangle2D.Double(x - 9, top - 10, 18, bottom - top + 20, 12, 12));
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(255, 255, 255, 70));
        g.draw(new Line2D.Double(x, top, x, bottom));
        for (int i = 0; i < cpFracs.length; i++) {
            double y = bottom - (bottom - top) * clamp(cpFracs[i]);
            g.setColor(i < reached ? UiStyle.GOLD : new Color(255, 255, 255, 90));
            g.draw(new Line2D.Double(x - 6, y, x + 6, y));
        }
        if (!Double.isNaN(oppFrac)) dot(g, x, bottom - (bottom - top) * clamp(oppFrac), 5, oppColor, false);
        dot(g, x, bottom - (bottom - top) * clamp(myFrac), 6.5, myColor, true);
    }

    private static void dot(Graphics2D g, double x, double y, double r, Color c, boolean me) {
        g.setColor(c);
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        g.setColor(me ? Color.WHITE : new Color(0, 0, 0, 160));
        g.setStroke(new BasicStroke(me ? 2f : 1.2f));
        g.draw(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    private static double clamp(double v) {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }

    /** 아래쪽 조작 안내 띠 (연타 없이 — 예전 호출용) */
    static void paintKeyGuide(Graphics2D g, int w, int h, boolean muted) {
        paintKeyGuide(g, w, h, muted, false, 0);
    }

    /**
     * 아래쪽 조작 안내 띠.
     * "[Space] 연타" 는 늘 맨 끝에 있지만 평소에는 흐리게, 인형 연타 중(mashing)에는 붉은 상자 속에서 박동하듯 밝게 강조한다.
     */
    static void paintKeyGuide(Graphics2D g, int w, int h, boolean muted, boolean mashing, long now) {
        int y0 = h - BOTTOM_BAR_H;
        g.setColor(new Color(10, 8, 14, 215));
        g.fillRect(0, y0, w, BOTTOM_BAR_H);
        g.setColor(new Color(255, 255, 255, 25));
        g.drawLine(0, y0, w, y0);
        String[][] keys = {{"[E]", "망치 내밀기"}, {"[F]", "잡기"}, {"[1]", "여기!"}, {"[2]", "기다려!"}, {"[Enter]", "채팅"}, {"[Tab]", "상대 화면"},
                {"[M]", muted ? "소리 켜기" : "소리 끄기"}, {"마우스", "망치"}, {"[Space]", "연타"}};
        g.setFont(UiFonts.plain(14));
        FontMetrics fm = g.getFontMetrics();
        int y = y0 + (BOTTOM_BAR_H - fm.getHeight()) / 2 + fm.getAscent();
        int x = 16;
        for (int i = 0; i < keys.length; i++) {
            String[] k = keys[i];
            boolean mashKey = i == keys.length - 1;
            g.setFont(UiFonts.bold(14));
            int kw = g.getFontMetrics().stringWidth(k[0]) + 5;
            g.setFont(UiFonts.plain(14));
            int lw = g.getFontMetrics().stringWidth(k[1]);
            Color keyColor = UiStyle.GOLD, labelColor = UiStyle.TEXT;
            if (mashKey && mashing) {
                double pulse = 0.5 + 0.5 * Math.sin(now / 90.0);
                g.setColor(new Color(179, 52, 63, (int) (150 + 80 * pulse)));
                g.fillRoundRect(x - 8, y0 + 4, kw + lw + 16, BOTTOM_BAR_H - 8, 10, 10);
                g.setColor(UiStyle.mix(UiStyle.ACCENT_LIGHT, Color.WHITE, pulse * 0.5));
                g.drawRoundRect(x - 8, y0 + 4, kw + lw + 16, BOTTOM_BAR_H - 8, 10, 10);
                keyColor = Color.WHITE;
                labelColor = Color.WHITE;
            } else if (mashKey) {
                keyColor = UiStyle.alpha(UiStyle.GOLD, 0.4);
                labelColor = UiStyle.TEXT_DIM;
            }
            g.setFont(UiFonts.bold(14));
            g.setColor(keyColor);
            g.drawString(k[0], x, y);
            x += kw;
            g.setFont(UiFonts.plain(14));
            g.setColor(labelColor);
            g.drawString(k[1], x, y);
            x += lw + 22;
        }
    }

    /** 링 커서 반지름 (px) */
    static final double AIM_RING_R = 9;

    /**
     * 링 커서: 마우스 자리에 작은 고리 + 가운데 점. 어두운 테두리 위에 밝은 고리를 겹쳐서
     * 밝은 곳·어두운 곳 어디서나 보인다. 아주 천천히 숨 쉬듯 크기가 바뀐다.
     * (새 조작은 화면 가운데 기준 마우스 위치가 망치 목표라, 망치 머리와 커서가 딱 겹치지 않는다)
     */
    static void paintAimRing(Graphics2D g, double x, double y, long now) {
        Graphics2D g2 = (Graphics2D) g.create();
        UiStyle.smooth(g2);
        double r = AIM_RING_R * (1 + 0.06 * Math.sin(now / 420.0));
        Ellipse2D ring = new Ellipse2D.Double(x - r, y - r, r * 2, r * 2);
        g2.setStroke(new BasicStroke(4.2f));
        g2.setColor(new Color(0, 0, 0, 150));
        g2.draw(ring);
        g2.setStroke(new BasicStroke(1.8f));
        g2.setColor(new Color(255, 236, 205, 235));
        g2.draw(ring);
        g2.setColor(new Color(0, 0, 0, 150));
        g2.fill(new Ellipse2D.Double(x - 2.6, y - 2.6, 5.2, 5.2));
        g2.setColor(new Color(255, 236, 205, 235));
        g2.fill(new Ellipse2D.Double(x - 1.5, y - 1.5, 3, 3));
        g2.dispose();
    }
}
