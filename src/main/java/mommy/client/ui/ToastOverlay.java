package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * 창 맨 위에 겹쳐 그리는 알림(토스트). 모달 대화상자 대신 쓴다
 * (대화상자는 확인을 누를 때까지 화면을 막아서 자동 테스트가 멈추기 때문).
 * JFrame 의 glassPane 으로 붙이고, 알림이 있을 때만 보이게 한다.
 * 마우스 리스너가 없으므로 아래 버튼 클릭을 막지 않는다.
 *
 * 등반 화면에서는 GamePanel 이 알림을 직접 그리므로 이 오버레이는 접속·로비·대기실·컷신 화면에서 쓴다.
 *
 * 담당: 연출·UI팀
 */
public class ToastOverlay extends JComponent {

    private final FadingMessages toasts = new FadingMessages(4, 4500);
    private final Timer timer = new Timer(40, e -> tick());
    private LongSupplier clock = System::currentTimeMillis;

    public ToastOverlay() {
        setOpaque(false);
        setVisible(false);
    }

    /** 알림 한 줄을 띄운다 */
    public void show(String text, boolean error) {
        if (text == null || text.isBlank()) return;
        toasts.add(text, error ? FadingMessages.Kind.ERROR : FadingMessages.Kind.INFO, clock.getAsLong());
        setVisible(true);
        if (!timer.isRunning()) timer.start();
        repaint();
    }

    /** 테스트용: 시계 바꾸기 */
    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    private void tick() {
        if (toasts.isEmpty(clock.getAsLong())) {
            timer.stop();
            setVisible(false);
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        paintToasts(g, toasts, getWidth(), 14, clock.getAsLong());
        g.dispose();
    }

    /**
     * 알림 상자들을 화면 위쪽 가운데에 위에서 아래로 쌓아 그린다.
     * GamePanel 도 같은 모양을 쓰려고 static 으로 열어 두었다.
     */
    static void paintToasts(Graphics2D g, FadingMessages list, int width, int top, long now) {
        List<FadingMessages.Entry> shown = list.visible(now);
        g.setFont(UiFonts.bold(16));
        FontMetrics fm = g.getFontMetrics();
        int y = top;
        for (FadingMessages.Entry e : shown) {
            float a = list.alpha(e, now);
            Rectangle2D r = box(fm, e.text(), width, y);
            int x = (int) r.getX(), bw = (int) r.getWidth(), bh = (int) r.getHeight();
            boolean error = e.kind() == FadingMessages.Kind.ERROR;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setComposite(AlphaComposite.SrcOver.derive(a));
            RoundRectangle2D box = new RoundRectangle2D.Double(x, y, bw, bh, 14, 14);
            g2.setColor(new Color(12, 10, 16, 225));
            g2.fill(box);
            g2.setStroke(new BasicStroke(1.6f));
            g2.setColor(error ? UiStyle.ACCENT_LIGHT : UiStyle.mix(UiStyle.BORDER, UiStyle.GOLD, 0.35));
            g2.draw(box);
            g2.setColor(error ? new Color(0xffb3b8) : UiStyle.TEXT);
            g2.drawString(e.text(), x + 20, y + 8 + fm.getAscent());
            g2.dispose();
            y += bh + 8;
        }
    }

    /**
     * 지금 보이는 알림 상자들의 자리 (그리지는 않음). 등반 화면에서 상대 화살표·인형 경고가
     * 알림에 가리지 않도록 이 상자들을 피해 그린다.
     */
    static List<Rectangle2D> toastRects(Graphics2D g, FadingMessages list, int width, int top, long now) {
        List<Rectangle2D> out = new ArrayList<>();
        FontMetrics fm = g.getFontMetrics(UiFonts.bold(16));
        int y = top;
        for (FadingMessages.Entry e : list.visible(now)) {
            Rectangle2D r = box(fm, e.text(), width, y);
            out.add(r);
            y += (int) r.getHeight() + 8;
        }
        return out;
    }

    /** 알림 한 줄의 상자 (가운데 정렬) */
    private static Rectangle2D box(FontMetrics fm, String text, int width, int y) {
        int bw = fm.stringWidth(text) + 40, bh = fm.getHeight() + 16;
        return new Rectangle2D.Double((width - bw) / 2, y, bw, bh);
    }
}
