package mommy.client.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

import javax.swing.JComponent;

/**
 * 컷신 하단 자막 줄. 글자가 한 자씩 타자 치듯 나타난다(revealed 개수만큼).
 *  - "엄마:", "아빠:" 로 시작하는 줄은 말하는 사람 이름을 역할 색으로
 *  - 따옴표(")로 시작하는 줄(인형/아들 목소리)은 창백한 금빛으로
 *
 * 담당: 연출·UI팀
 */
class SubtitleBar extends JComponent {

    /** 한 글자가 나타나는 데 걸리는 시간 (ms) */
    static final int MS_PER_CHAR = 42;

    private static final Color VOICE = new Color(0xf3e3a6);

    private String text = "";
    private int revealed = Integer.MAX_VALUE;

    SubtitleBar() {
        setOpaque(true);
        setBackground(Color.BLACK);
        setFont(UiFonts.bold(22));
    }

    void setText(String text) {
        this.text = text == null ? "" : text;
        this.revealed = 0;
        repaint();
    }

    /** 처음부터 몇 ms 지났는지 → 보일 글자 수 */
    void setElapsed(long elapsedMs) {
        int n = (int) (elapsedMs / MS_PER_CHAR);
        if (n != revealed) {
            revealed = n;
            repaint();
        }
    }

    /** 모든 글자를 바로 보이게 */
    void revealAll() {
        revealed = Integer.MAX_VALUE;
        repaint();
    }

    String getText() {
        return text;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(600, 92);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        int w = getWidth(), h = getHeight();
        g.setColor(getBackground());
        g.fillRect(0, 0, w, h);
        if (text.isEmpty()) {
            g.dispose();
            return;
        }
        g.setFont(getFont());
        FontMetrics fm = g.getFontMetrics();
        String[] lines = text.split("\n");
        int lineH = fm.getHeight() + 4;
        int y = (h - lineH * lines.length) / 2 + fm.getAscent();
        int left = revealed;
        for (String line : lines) {
            if (left <= 0) break;
            String shown = line.substring(0, Math.min(line.length(), left));
            left -= line.length();
            int x = (w - fm.stringWidth(line)) / 2; // 다 보였을 때 기준으로 가운데 맞춤 (글자가 흔들리지 않게)
            drawLine(g, shown, x, y, fm);
            y += lineH;
        }
        g.dispose();
    }

    private static void drawLine(Graphics2D g, String s, int x, int y, FontMetrics fm) {
        Color body = s.startsWith("\"") ? VOICE : UiStyle.TEXT;
        String speaker = null;
        if (s.startsWith("엄마:") || s.startsWith("아빠:")) speaker = s.substring(0, 3);
        // 그림자
        g.setColor(new Color(0, 0, 0, 200));
        g.drawString(s, x + 2, y + 2);
        if (speaker != null) {
            g.setColor(speaker.startsWith("엄마") ? UiStyle.MOM : UiStyle.DAD);
            g.drawString(speaker, x, y);
            g.setColor(body);
            g.drawString(s.substring(3), x + fm.stringWidth(speaker), y);
        } else {
            g.setColor(body);
            g.drawString(s, x, y);
        }
    }
}
