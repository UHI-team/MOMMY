package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.net.URL;
import java.util.function.LongSupplier;

import javax.swing.JComponent;

/**
 * 순수 Swing 으로 만든 컷신 그림 화면 (JavaFX 를 못 쓸 때의 대체품).
 * 앞 그림과 새 그림을 투명도로 겹쳐 그려서 페이드 전환을 흉내 낸다.
 * 애니메이션 진행은 CutscenePanel 의 타이머가 repaint 를 불러 주는 방식이다.
 *
 * 담당: 연출·UI팀
 */
class SwingSlideView extends JComponent implements SlideView {

    private BufferedImage current;
    private BufferedImage previous;
    private long fadeStart;
    private int fadeMs;
    private long flashStart = -1;
    private int flashMs;
    private String overlay;
    private LongSupplier clock = System::currentTimeMillis;

    SwingSlideView() {
        setOpaque(true);
        setBackground(Color.BLACK);
    }

    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    @Override
    public JComponent component() {
        return this;
    }

    @Override
    public void showImage(BufferedImage image, int fadeMs) {
        previous = current;
        current = image;
        this.fadeMs = fadeMs;
        fadeStart = clock.getAsLong();
        repaint();
    }

    @Override
    public void flash(int ms) {
        flashStart = clock.getAsLong();
        flashMs = ms;
        repaint();
    }

    @Override
    public void setOverlayText(String text) {
        overlay = text;
        repaint();
    }

    @Override
    public boolean canPlayVideo() {
        return false;
    }

    @Override
    public void playVideo(URL video, Runnable onEnd, Runnable onError) {
        onError.run();
    }

    @Override
    public void stopAll() {
        flashStart = -1;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        int w = getWidth(), h = getHeight();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, w, h);
        long now = clock.getAsLong();
        float t = fadeMs <= 0 ? 1f : Math.min(1f, (now - fadeStart) / (float) fadeMs);
        if (previous != null && t < 1f) drawFit(g, previous, w, h, 1f - t);
        if (current != null) drawFit(g, current, w, h, t);

        if (flashStart >= 0) {
            float f = 1f - (now - flashStart) / (float) Math.max(1, flashMs);
            if (f > 0) {
                g.setComposite(AlphaComposite.SrcOver.derive(f));
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, w, h);
                g.setComposite(AlphaComposite.SrcOver);
            }
        }
        if (overlay != null) paintOverlay(g, overlay, w, h);
        g.dispose();
    }

    /** 비율을 지키며 화면에 꽉 차게(남는 곳은 검정) 그린다 */
    private static void drawFit(Graphics2D g, BufferedImage img, int w, int h, float alpha) {
        Rectangle r = fitRect(img.getWidth(), img.getHeight(), w, h);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, alpha))));
        g2.drawImage(img, r.x, r.y, r.width, r.height, null);
        g2.dispose();
    }

    static Rectangle fitRect(int iw, int ih, int w, int h) {
        double s = Math.min(w / (double) iw, h / (double) ih);
        int dw = (int) Math.round(iw * s), dh = (int) Math.round(ih * s);
        return new Rectangle((w - dw) / 2, (h - dh) / 2, dw, dh);
    }

    /** 그림 위 가운데의 반투명 띠 + 글 */
    static void paintOverlay(Graphics2D g, String text, int w, int h) {
        g.setFont(UiFonts.bold(22));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(text);
        int bw = tw + 60, bh = fm.getHeight() + 24;
        int x = (w - bw) / 2, y = (h - bh) / 2;
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRoundRect(x, y, bw, bh, 16, 16);
        g.setColor(new Color(255, 255, 255, 60));
        g.drawRoundRect(x, y, bw, bh, 16, 16);
        g.setColor(UiStyle.TEXT);
        g.drawString(text, x + 30, y + 12 + fm.getAscent());
    }
}
