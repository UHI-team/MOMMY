package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

import mommy.client.api.CameraView;

/**
 * 인형 위협 연출 한 번 (THREAT). 서버가 정한 월드 위치 근처에 인형이 나타나
 * 흔들리고·깜빡이고, 화면 가장자리가 심장 박동에 맞춰 붉게 조여 오다가 durationMs 뒤 사라진다.
 *
 * 시간 흐름 (p = 지난 시간 / 전체 시간)
 *   처음 0.35초 : 하얗게 번쩍 + 인형이 커지며 등장, "마미~" 자막
 *   중간        : 좌우로 덜덜 흔들림, 가끔 깜빡임, 붉은 테두리 박동
 *   마지막 0.6초: 서서히 사라짐
 * 인형이 화면 밖 위치면 화면 가장자리로 당겨서 보이게 한다(두 사람 모두 보도록).
 *
 * 담당: 연출·UI팀
 */
class ThreatEffect {

    final String kind;
    final double worldX;
    final double worldY;
    final long startMs;
    final int durationMs;

    ThreatEffect(String kind, double worldX, double worldY, long startMs, int durationMs) {
        this.kind = kind;
        this.worldX = worldX;
        this.worldY = worldY;
        this.startMs = startMs;
        this.durationMs = Math.max(500, durationMs);
    }

    boolean isActive(long now) {
        return now >= startMs && now < startMs + durationMs;
    }

    /** 화면 좌표로 그린다 (어둠 위에) */
    void paint(Graphics2D g0, CameraView cam, int w, int h, long now) {
        if (!isActive(now)) return;
        long age = now - startMs;
        long left = startMs + durationMs - now;
        float fade = Math.min(1f, Math.min(age / 250f, left / 600f));
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);

        // 1) 화면 가장자리 붉은 박동 (약 1.1초 주기)
        double beat = Math.pow(Math.max(0, Math.sin(age / 1100.0 * Math.PI * 2)), 6);
        int edgeA = (int) Math.round((90 + 110 * beat) * fade);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h / 2.0), (float) (Math.max(w, h) * 0.72),
                new float[]{0f, 0.6f, 1f},
                new Color[]{new Color(120, 0, 0, 0), new Color(120, 0, 0, edgeA / 3), new Color(150, 0, 10, edgeA)}));
        g.fill(new Rectangle2D.Double(0, 0, w, h));

        // 2) 인형 위치 (화면 밖이면 가장자리로)
        double ppm = cam != null ? cam.pixelsPerMeter() : 50;
        double sx = w / 2.0, sy = h / 2.0;
        if (cam != null) {
            Point2D.Double p = cam.toScreen(worldX, worldY, w, h);
            sx = p.x;
            sy = p.y;
        }
        double size = Math.max(170, Math.min(h * 0.5, 3.4 * ppm));
        double grow = Math.min(1, age / 350.0);
        size *= 0.6 + 0.4 * grow;
        sx = Math.max(size * 0.45, Math.min(w - size * 0.45 - 30, sx));
        sy = Math.max(HudPainter.TOP_BAR_H + size * 0.5, Math.min(h - HudPainter.BOTTOM_BAR_H - size * 0.5, sy));
        // 덜덜 떨림
        double shake = 4 + 6 * beat;
        sx += Math.sin(age * 0.09) * shake + Math.sin(age * 0.23) * shake * 0.5;
        sy += Math.cos(age * 0.11) * shake * 0.5;
        // 깜빡임 (가끔 잠깐 꺼짐)
        boolean blink = ((age / 90) % 17) == 3 || ((age / 90) % 23) == 11;
        if (!blink) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(sx, sy), (float) (size * 0.9),
                    new float[]{0f, 1f}, new Color[]{new Color(90, 0, 10, Math.round(150 * fade)), new Color(90, 0, 10, 0)}));
            g.fill(new Ellipse2D.Double(sx - size * 0.9, sy - size * 0.9, size * 1.8, size * 1.8));
            Graphics2D gd = (Graphics2D) g.create();
            gd.setComposite(AlphaComposite.SrcOver.derive(fade));
            gd.rotate(Math.sin(age * 0.013) * 0.12, sx, sy);
            DollArt.draw(gd, sx, sy, size, 0.5 + 0.2 * beat, 0.8 + 0.2 * beat, false, age < 1200);
            gd.dispose();
        }

        // 3) 처음 등장할 때 하얀 번쩍임
        if (age < 350) {
            g.setComposite(AlphaComposite.SrcOver.derive((float) (0.85 * (1 - age / 350.0))));
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.setComposite(AlphaComposite.SrcOver);
        }

        // 4) "마미~" 자막
        if (age < 2200) {
            float a = (float) Math.min(1, Math.min(age / 200.0, (2200 - age) / 400.0)) * fade;
            g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, a)));
            g.setFont(UiFonts.bold(30));
            FontMetrics fm = g.getFontMetrics();
            String s = "\"마미~\"";
            int tx = (int) (sx - fm.stringWidth(s) / 2.0);
            int ty = (int) (sy - size * 0.55);
            if (ty < HudPainter.TOP_BAR_H + 30) ty = (int) (sy + size * 0.6);
            g.setColor(new Color(0, 0, 0, 200));
            g.drawString(s, tx + 2, ty + 2);
            g.setColor(new Color(0xf3e3a6));
            g.drawString(s, tx, ty);
        }
        g.dispose();
    }
}
