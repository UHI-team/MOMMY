package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 게임에 나오는 "인형"을 그린다. 직접 디자인한 원본 캐릭터다.
 *  - 실밥이 터진 낡은 천 봉제 인형 (색 바랜 크림색 천, 덧댄 천 조각)
 *  - 크기가 다른 단추 눈 두 개 (오른쪽 눈은 실 하나에 매달려 처져 있음)
 *  - 실로 꿰맨 입, 머리 위 터진 솔기로 솜이 삐져나옴, 털실 머리카락 몇 가닥
 *  - 줄무늬 옷은 색이 바래 있다
 * 어둠 속에서는 단추 눈만 희미하게 빛난다(eyeGlow).
 *
 * 화면 좌표(px, y 아래 +)로 그린다. 컷신 그림(SceneArt)과 등반 화면 위협(ThreatEffect)이 같이 쓴다.
 *
 * 담당: 연출·UI팀
 */
public final class DollArt {

    private static final Color DARK = new Color(0x08070a);
    private static final Color FABRIC = new Color(0xcbb99a);
    private static final Color FABRIC_SHADE = new Color(0x8f7d62);
    private static final Color SHIRT_A = new Color(0x6f87a0);
    private static final Color SHIRT_B = new Color(0xb9ae98);
    private static final Color PATCH = new Color(0xa85b56);
    private static final Color STITCH = new Color(0x3a2c22);
    private static final Color YARN = new Color(0x5a3a2a);
    private static final Color BUTTON = new Color(0x1d1b1f);
    private static final Color STUFFING = new Color(0xeeeae0);
    private static final Color GLOW = new Color(0xfff1b8);

    private DollArt() {
    }

    /**
     * 인형 전체를 그린다.
     *
     * @param cx      몸 전체의 가운데 x
     * @param cy      몸 전체의 가운데 y
     * @param height  머리 꼭대기 ~ 발끝 높이 (px)
     * @param light   밝기 0(실루엣) ~ 1(환한 빛)
     * @param eyeGlow 눈 빛 세기 0 ~ 1
     * @param sitting 앉은 자세(다리를 앞으로 뻗음)
     * @param scream  입이 찢어지듯 벌어짐 (점프스케어용)
     */
    public static void draw(Graphics2D g0, double cx, double cy, double height,
                            double light, double eyeGlow, boolean sitting, boolean scream) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        double H = height;
        double headR = H * 0.21;
        double hx = cx, hy = cy - H / 2 + headR;
        double bodyTop = hy + headR * 0.75;
        double bodyW = H * 0.36, bodyH = H * (sitting ? 0.34 : 0.36);
        double bodyBottom = bodyTop + bodyH;
        double line = Math.max(1, H * 0.006);

        // 다리
        g.setColor(c(FABRIC_SHADE, light));
        if (sitting) {
            // 앉으면 다리가 양옆 앞으로 벌어진다 (화면 좌표에서 + 각도 = 시계 방향 → 왼쪽 다리는 왼쪽으로)
            g.fill(rotated(cx - bodyW * 0.28, bodyBottom - H * 0.08, H * 0.13, H * 0.24, 1.05));
            g.fill(rotated(cx + bodyW * 0.28, bodyBottom - H * 0.08, H * 0.13, H * 0.24, -1.05));
            g.setColor(c(FABRIC, light));
            Point2D l = footOf(cx - bodyW * 0.28, bodyBottom - H * 0.08, H * 0.22, 1.05);
            Point2D r = footOf(cx + bodyW * 0.28, bodyBottom - H * 0.08, H * 0.22, -1.05);
            g.fill(new Ellipse2D.Double(l.getX() - H * 0.07, l.getY() - H * 0.06, H * 0.14, H * 0.12));
            g.fill(new Ellipse2D.Double(r.getX() - H * 0.07, r.getY() - H * 0.06, H * 0.14, H * 0.12));
            g.setColor(c(FABRIC_SHADE, light));
        } else {
            g.fill(new RoundRectangle2D.Double(cx - bodyW * 0.36, bodyBottom - H * 0.05, H * 0.11, cy + H / 2 - bodyBottom + H * 0.05, H * 0.08, H * 0.08));
            g.fill(new RoundRectangle2D.Double(cx + bodyW * 0.36 - H * 0.11, bodyBottom - H * 0.05, H * 0.11, cy + H / 2 - bodyBottom + H * 0.03, H * 0.08, H * 0.08));
        }

        // 팔 (축 늘어진 천 팔)
        g.setColor(c(FABRIC, light));
        g.fill(rotated(cx - bodyW * 0.55, bodyTop + bodyH * 0.38, H * 0.10, H * 0.30, 0.45));
        g.fill(rotated(cx + bodyW * 0.55, bodyTop + bodyH * 0.40, H * 0.10, H * 0.30, -0.30));

        // 몸통 (색 바랜 줄무늬 옷)
        Shape body = new RoundRectangle2D.Double(cx - bodyW / 2, bodyTop, bodyW, bodyH, bodyW * 0.55, bodyW * 0.55);
        g.setColor(c(SHIRT_B, light));
        g.fill(body);
        Graphics2D gs = (Graphics2D) g.create();
        gs.clip(body);
        gs.setColor(c(SHIRT_A, light));
        for (double y = bodyTop + H * 0.02; y < bodyBottom; y += H * 0.06) {
            gs.fill(new java.awt.geom.Rectangle2D.Double(cx - bodyW, y, bodyW * 2, H * 0.028));
        }
        // 덧댄 천 조각 + 꿰맨 자국
        double px = cx + bodyW * 0.05, py = bodyTop + bodyH * 0.45, ps = bodyW * 0.32;
        gs.setColor(c(PATCH, light));
        gs.fill(new java.awt.geom.Rectangle2D.Double(px, py, ps, ps * 0.85));
        gs.setColor(c(STITCH, light));
        gs.setStroke(new BasicStroke((float) line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                new float[]{(float) (line * 3), (float) (line * 2.5)}, 0f));
        gs.draw(new java.awt.geom.Rectangle2D.Double(px + line * 2, py + line * 2, ps - line * 4, ps * 0.85 - line * 4));
        gs.dispose();
        g.setColor(c(STITCH, light));
        g.setStroke(new BasicStroke((float) line * 1.2f));
        g.draw(body);

        // 털실 머리카락 (머리 뒤쪽)
        g.setStroke(new BasicStroke((float) (line * 2.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c(YARN, light));
        double[][] strands = {{-0.7, -0.6, -1.25, 0.1}, {-0.45, -0.85, -0.95, -0.2}, {0.5, -0.82, 1.15, -0.1}, {0.75, -0.55, 1.3, 0.25}, {-0.1, -1.0, -0.45, -1.25}};
        for (double[] s : strands) {
            g.draw(new QuadCurve2D.Double(hx + s[0] * headR, hy + s[1] * headR,
                    hx + (s[0] + s[2]) * 0.5 * headR + headR * 0.2, hy + (s[1] + s[3]) * 0.5 * headR,
                    hx + s[2] * headR, hy + s[3] * headR));
        }

        // 머리 (살짝 찌그러진 천 공)
        Path2D head = new Path2D.Double();
        head.moveTo(hx - headR, hy);
        head.curveTo(hx - headR, hy - headR * 1.1, hx + headR * 0.9, hy - headR * 1.15, hx + headR * 1.02, hy - headR * 0.05);
        head.curveTo(hx + headR * 1.05, hy + headR * 0.95, hx - headR * 0.85, hy + headR * 1.05, hx - headR, hy);
        head.closePath();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(hx - headR * 0.3, hy - headR * 0.35), (float) (headR * 1.4),
                new float[]{0f, 1f}, new Color[]{c(FABRIC, light), c(FABRIC_SHADE, light)}));
        g.fill(head);
        g.setColor(c(STITCH, light));
        g.setStroke(new BasicStroke((float) line * 1.2f));
        g.draw(head);

        // 이마의 덧댄 천 + 바느질
        double fx = hx - headR * 0.75, fy = hy - headR * 0.78;
        g.setColor(c(PATCH, light * 0.9));
        g.fill(new java.awt.geom.Rectangle2D.Double(fx, fy, headR * 0.42, headR * 0.34));
        g.setColor(c(STITCH, light));
        for (int i = 0; i < 4; i++) {
            double sx = fx + headR * 0.05 + i * headR * 0.11;
            g.draw(new Line2D.Double(sx, fy - headR * 0.04, sx + headR * 0.04, fy + headR * 0.04));
        }

        // 머리 위 터진 솔기 + 삐져나온 솜
        double tx = hx + headR * 0.45, ty = hy - headR * 0.92;
        g.setColor(c(STUFFING, light));
        g.fill(new Ellipse2D.Double(tx - headR * 0.14, ty - headR * 0.16, headR * 0.26, headR * 0.22));
        g.fill(new Ellipse2D.Double(tx + headR * 0.02, ty - headR * 0.24, headR * 0.22, headR * 0.2));
        g.fill(new Ellipse2D.Double(tx + headR * 0.14, ty - headR * 0.08, headR * 0.2, headR * 0.18));
        g.setColor(c(STITCH, light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(new Line2D.Double(tx - headR * 0.25, ty + headR * 0.05, tx - headR * 0.12, ty - headR * 0.02));
        g.draw(new Line2D.Double(tx + headR * 0.32, ty + headR * 0.08, tx + headR * 0.44, ty + headR * 0.16));

        // 눈: 왼쪽은 큰 단추, 오른쪽은 실에 매달려 처진 작은 단추
        double e1x = hx - headR * 0.38, e1y = hy - headR * 0.08, e1r = headR * 0.21;
        double socketX = hx + headR * 0.38, socketY = hy - headR * 0.10;
        double e2x = hx + headR * 0.42, e2y = hy + headR * 0.16, e2r = headR * 0.15;
        // 원래 눈이 있던 자리의 X 실밥과 매달린 실
        g.setColor(c(STITCH, light));
        g.draw(new Line2D.Double(socketX - e2r * 0.6, socketY - e2r * 0.6, socketX + e2r * 0.6, socketY + e2r * 0.6));
        g.draw(new Line2D.Double(socketX - e2r * 0.6, socketY + e2r * 0.6, socketX + e2r * 0.6, socketY - e2r * 0.6));
        g.draw(new QuadCurve2D.Double(socketX, socketY, socketX + e2r * 0.9, (socketY + e2y) / 2, e2x, e2y - e2r));
        if (eyeGlow > 0) {
            glow(g, e1x, e1y, e1r * (2.6 + eyeGlow * 1.4), eyeGlow);
            glow(g, e2x, e2y, e2r * (2.6 + eyeGlow * 1.4), eyeGlow);
        }
        button(g, e1x, e1y, e1r, light, eyeGlow);
        button(g, e2x, e2y, e2r, light, eyeGlow);

        // 입: 꿰맨 선 (점프스케어 때는 찢어져 벌어짐)
        double mx0 = hx - headR * 0.45, mx1 = hx + headR * 0.4, my = hy + headR * 0.5;
        if (scream) {
            Path2D mouth = new Path2D.Double();
            mouth.moveTo(mx0, my - headR * 0.05);
            mouth.curveTo(mx0 + headR * 0.2, my - headR * 0.25, mx1 - headR * 0.2, my - headR * 0.22, mx1, my - headR * 0.08);
            mouth.curveTo(mx1 - headR * 0.1, my + headR * 0.42, mx0 + headR * 0.1, my + headR * 0.45, mx0, my - headR * 0.05);
            mouth.closePath();
            g.setColor(c(new Color(0x14060a), Math.max(light, 0.6)));
            g.fill(mouth);
            g.setColor(c(STUFFING, light));
            for (int i = 0; i < 5; i++) {
                double sx = mx0 + (mx1 - mx0) * (0.1 + i * 0.2);
                g.fill(new Ellipse2D.Double(sx - headR * 0.05, my - headR * 0.2, headR * 0.1, headR * 0.12));
            }
            g.setColor(c(STITCH, light));
            for (int i = 0; i < 6; i++) {
                double sx = mx0 + (mx1 - mx0) * (i / 5.0);
                g.draw(new Line2D.Double(sx, my - headR * 0.22, sx + headR * 0.03, my + headR * 0.3));
            }
        } else {
            g.setStroke(new BasicStroke((float) (line * 1.4), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(c(STITCH, light));
            g.draw(new QuadCurve2D.Double(mx0, my, (mx0 + mx1) / 2, my + headR * 0.08, mx1, my - headR * 0.05));
            for (int i = 0; i < 5; i++) {
                double sx = mx0 + (mx1 - mx0) * (0.1 + i * 0.2);
                double sy = my + headR * 0.03 - i * headR * 0.012;
                g.draw(new Line2D.Double(sx - headR * 0.04, sy - headR * 0.07, sx + headR * 0.04, sy + headR * 0.07));
            }
        }
        g.dispose();
    }

    /** 단추 하나: 둥근 단추 + 구멍 네 개. 빛날 때는 가운데가 밝아진다 */
    private static void button(Graphics2D g, double x, double y, double r, double light, double glow) {
        Color face = UiStyle.mix(c(BUTTON, Math.max(light, 0.3)), GLOW, glow * 0.85);
        g.setColor(face);
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        g.setColor(UiStyle.mix(new Color(0x050405), GLOW.darker(), glow * 0.5));
        g.setStroke(new BasicStroke((float) Math.max(1, r * 0.12)));
        g.draw(new Ellipse2D.Double(x - r * 0.72, y - r * 0.72, r * 1.44, r * 1.44));
        double hr = r * 0.16, d = r * 0.3;
        g.setColor(glow > 0.3 ? new Color(0x3a2a10) : new Color(0x55504e));
        g.fill(new Ellipse2D.Double(x - d - hr, y - d - hr, hr * 2, hr * 2));
        g.fill(new Ellipse2D.Double(x + d - hr, y - d - hr, hr * 2, hr * 2));
        g.fill(new Ellipse2D.Double(x - d - hr, y + d - hr, hr * 2, hr * 2));
        g.fill(new Ellipse2D.Double(x + d - hr, y + d - hr, hr * 2, hr * 2));
    }

    /** 눈 주변 번지는 빛 */
    private static void glow(Graphics2D g, double x, double y, double r, double strength) {
        int a = (int) Math.round(Math.min(1, strength) * 170);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) r,
                new float[]{0f, 0.35f, 1f},
                new Color[]{new Color(255, 241, 184, a), new Color(255, 220, 140, a / 3), new Color(255, 200, 120, 0)}));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    /** rotated() 로 그린 막대의 끝(발) 위치 */
    private static Point2D footOf(double x, double y, double len, double angle) {
        return new Point2D.Double(x - Math.sin(angle) * len, y + Math.cos(angle) * len);
    }

    /** 가운데 (x, y) 를 기준으로 angle 만큼 기울인 둥근 막대 (팔·다리) */
    private static Shape rotated(double x, double y, double w, double h, double angle) {
        Shape s = new RoundRectangle2D.Double(x - w / 2, y, w, h, w, w);
        return java.awt.geom.AffineTransform.getRotateInstance(angle, x, y).createTransformedShape(s);
    }

    /** 밝기에 따라 원래 색과 실루엣(거의 검정) 사이를 섞는다 */
    private static Color c(Color base, double light) {
        return UiStyle.mix(DARK, base, light);
    }
}
