package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.ButtonModel;
import javax.swing.Icon;
import javax.swing.JButton;

/**
 * 어두운 화면에 맞춘 버튼. 운영체제 룩앤필과 상관없이 직접 그려서 맥·윈도우에서 똑같이 보인다.
 * - accent  : 테두리·강조 색
 * - highlighted : 켜진 상태(예: 내가 고른 역할)면 accent 색으로 채운다
 * - subText : 두 번째 줄 작은 글자 (예: "(나)", "(이성수)")
 * - icon    : 글자 왼쪽 그림 (예: 역할 캐릭터)
 * - baseFill : 평소 바탕색 (표지·대기실의 장밋빛/양피지/핏빛 버튼처럼 색이 찬 버튼)
 *
 * 담당: 연출·UI팀
 */
public class DarkButton extends JButton {

    private Color accent = UiStyle.ACCENT;
    private boolean highlighted;
    private String subText;
    private float fontSize = 16f;
    private Color baseFill;

    public DarkButton(String text) {
        super(text);
        setContentAreaFilled(false);
        setFocusPainted(false);
        setBorderPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setForeground(UiStyle.TEXT);
        setFont(UiFonts.bold(fontSize));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public DarkButton(String text, float fontSize) {
        this(text);
        setFontSize(fontSize);
    }

    public void setFontSize(float size) {
        this.fontSize = size;
        setFont(UiFonts.bold(size));
        revalidate();
        repaint();
    }

    public void setAccent(Color accent) {
        this.accent = accent;
        repaint();
    }

    public void setHighlighted(boolean highlighted) {
        this.highlighted = highlighted;
        repaint();
    }

    public boolean isHighlighted() {
        return highlighted;
    }

    /** 평소 바탕색을 정한다 (null 이면 기본 어두운 바탕) */
    public void setBaseFill(Color baseFill) {
        this.baseFill = baseFill;
        repaint();
    }

    public void setSubText(String subText) {
        this.subText = subText;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        int w = fm.stringWidth(getText()) + 36;
        int h = fm.getHeight() + 18;
        if (subText != null) h += 18;
        Icon icon = getIcon();
        if (icon != null) {
            w += icon.getIconWidth() + 12;
            h = Math.max(h, icon.getIconHeight() + 16);
        }
        return new Dimension(Math.max(w, 90), h);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        int w = getWidth(), h = getHeight();
        ButtonModel m = getModel();
        boolean enabled = isEnabled();

        // 바탕
        Color base = baseFill != null ? baseFill : UiStyle.PANEL_LIGHT;
        Color fill;
        if (!enabled) fill = baseFill != null ? UiStyle.mix(new Color(0x15121a), baseFill, 0.25) : new Color(0x15121a);
        else if (highlighted) fill = UiStyle.mix(base, accent, m.isPressed() ? 0.75 : 0.55);
        else if (m.isPressed()) fill = UiStyle.mix(base, accent, 0.35);
        else if (m.isRollover()) fill = baseFill != null ? UiStyle.mix(base, Color.WHITE, 0.10) : UiStyle.mix(base, accent, 0.18);
        else fill = base;
        RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, w - 3, h - 3, 10, 10);
        g.setColor(fill);
        g.fill(box);

        // 테두리
        Color border = !enabled ? new Color(0x2a2430)
                : highlighted ? UiStyle.mix(accent, Color.WHITE, 0.25)
                : baseFill != null ? UiStyle.mix(baseFill, Color.WHITE, m.isRollover() ? 0.45 : 0.28)
                : m.isRollover() ? accent : UiStyle.BORDER;
        g.setStroke(new BasicStroke(highlighted ? 2.4f : 1.4f));
        g.setColor(border);
        g.draw(box);

        // 그림 + 글자
        Color fg = enabled ? getForeground() : new Color(0x5c5463);
        FontMetrics fm = g.getFontMetrics(getFont());
        Icon icon = getIcon();
        int iconW = icon != null ? icon.getIconWidth() + 12 : 0;
        int textW = fm.stringWidth(getText());
        int subW = 0;
        if (subText != null) {
            subW = g.getFontMetrics(UiFonts.plain(13)).stringWidth(subText);
        }
        int blockW = iconW + Math.max(textW, subW);
        int x = (w - blockW) / 2;
        if (icon != null) {
            icon.paintIcon(this, g, x, (h - icon.getIconHeight()) / 2);
            x += iconW;
        }
        int textBlockH = fm.getHeight() + (subText != null ? 18 : 0);
        int y = (h - textBlockH) / 2 + fm.getAscent();
        int contentW = Math.max(textW, subW);
        g.setFont(getFont());
        g.setColor(fg);
        g.drawString(getText(), x + (contentW - textW) / 2, y);
        if (subText != null) {
            g.setFont(UiFonts.plain(13));
            g.setColor(enabled ? UiStyle.mix(fg, UiStyle.TEXT_DIM, 0.4) : new Color(0x5c5463));
            g.drawString(subText, x + (contentW - subW) / 2, y + 20);
        }
        g.dispose();
    }
}
