package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Random;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 컷신 그림에서 여러 번 쓰는 그리기 도구 모음 (하늘, 별, 빛 번짐, 비, 사람 실루엣, 필름 잡티 등).
 * 모든 컷신 그림은 1280×720 기준 좌표로 그린다(SceneArt 가 실제 크기에 맞게 늘리거나 줄인다).
 *
 * 담당: 연출·UI팀
 */
final class ArtKit {

    static final int W = SceneArt.BASE_W;
    static final int H = SceneArt.BASE_H;

    private ArtKit() {
    }

    /** 위→아래 색이 변하는 배경 */
    static void sky(Graphics2D g, Color top, Color bottom) {
        g.setPaint(new GradientPaint(0, 0, top, 0, H, bottom));
        g.fill(new Rectangle2D.Double(0, 0, W, H));
    }

    /** 위→아래 여러 색 배경 (stops: 0~1 위치, colors: 그 위치의 색) */
    static void sky(Graphics2D g, float[] stops, Color[] colors) {
        g.setPaint(new java.awt.LinearGradientPaint(0, 0, 0, H, stops, colors));
        g.fill(new Rectangle2D.Double(0, 0, W, H));
    }

    /** 반짝이는 별 */
    static void stars(Graphics2D g, long seed, int count, double maxY) {
        Random rnd = new Random(seed);
        for (int i = 0; i < count; i++) {
            double x = rnd.nextDouble() * W, y = rnd.nextDouble() * maxY;
            double r = rnd.nextDouble() < 0.1 ? 1.8 : 1.0;
            g.setColor(new Color(220, 225, 255, 60 + rnd.nextInt(150)));
            g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        }
    }

    /** 둥글게 번지는 빛 (가운데 alpha → 바깥 0) */
    static void glow(Graphics2D g, double x, double y, double r, Color c, int alpha) {
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) r,
                new float[]{0f, 0.4f, 1f},
                new Color[]{UiStyle.alpha(c, alpha / 255.0), UiStyle.alpha(c, alpha / 255.0 * 0.35), UiStyle.alpha(c, 0)}));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    /** 가장자리를 어둡게 (영화 같은 느낌) */
    static void vignette(Graphics2D g, double strength) {
        int a = (int) Math.round(255 * Math.min(1, strength));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), (float) (W * 0.75),
                new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, a / 3), new Color(0, 0, 0, a)}));
        g.fill(new Rectangle2D.Double(0, 0, W, H));
    }

    /** 필름 잡티 (오래된 영상 느낌) */
    static void grain(Graphics2D g, long seed, int count, int alpha) {
        Random rnd = new Random(seed);
        for (int i = 0; i < count; i++) {
            int v = rnd.nextBoolean() ? 255 : 0;
            g.setColor(new Color(v, v, v, rnd.nextInt(alpha + 1)));
            g.fill(new Rectangle2D.Double(rnd.nextDouble() * W, rnd.nextDouble() * H, 1.6, 1.6));
        }
    }

    /** 비스듬히 내리는 비 */
    static void rain(Graphics2D g, long seed, int count, Color c) {
        Random rnd = new Random(seed);
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < count; i++) {
            double x = rnd.nextDouble() * (W + 200) - 100, y = rnd.nextDouble() * H;
            double len = 14 + rnd.nextDouble() * 22;
            g.setColor(UiStyle.alpha(c, 0.15 + rnd.nextDouble() * 0.35));
            g.draw(new Line2D.Double(x, y, x - len * 0.25, y + len));
        }
    }

    /**
     * 사람 실루엣 (앞 또는 뒤에서 본 모습).
     * 엄마: 긴 머리 + 치마, 아빠: 넓은 어깨 + 바지. 컷신마다 엄마·아빠를 같은 모양으로 그린다.
     *
     * @param x      몸 가운데 x
     * @param footY  발바닥 y
     * @param height 키 (px)
     */
    static void person(Graphics2D g, double x, double footY, double height, boolean mom, Color color) {
        double h = height, top = footY - h;
        double headR = h * 0.085, headCY = top + headR;
        g.setColor(color);
        if (mom) {
            // 긴 머리 (머리 뒤로 어깨까지)
            g.fill(new RoundRectangle2D.Double(x - headR * 1.25, top + headR * 0.2, headR * 2.5, headR * 3.0, headR * 1.6, headR * 1.6));
            Path2D dress = new Path2D.Double();
            dress.moveTo(x - h * 0.05, top + h * 0.17);
            dress.lineTo(x - h * 0.12, top + h * 0.22);
            dress.lineTo(x - h * 0.085, top + h * 0.45);
            dress.lineTo(x - h * 0.17, top + h * 0.72);
            dress.lineTo(x + h * 0.17, top + h * 0.72);
            dress.lineTo(x + h * 0.085, top + h * 0.45);
            dress.lineTo(x + h * 0.12, top + h * 0.22);
            dress.lineTo(x + h * 0.05, top + h * 0.17);
            dress.closePath();
            g.fill(dress);
            g.fill(new Rectangle2D.Double(x - h * 0.065, top + h * 0.70, h * 0.04, h * 0.30));
            g.fill(new Rectangle2D.Double(x + h * 0.025, top + h * 0.70, h * 0.04, h * 0.30));
            g.fill(new RoundRectangle2D.Double(x - h * 0.165, top + h * 0.22, h * 0.05, h * 0.30, h * 0.05, h * 0.05));
            g.fill(new RoundRectangle2D.Double(x + h * 0.115, top + h * 0.22, h * 0.05, h * 0.30, h * 0.05, h * 0.05));
        } else {
            Path2D body = new Path2D.Double();
            body.moveTo(x - h * 0.05, top + h * 0.17);
            body.lineTo(x - h * 0.16, top + h * 0.21);
            body.lineTo(x - h * 0.12, top + h * 0.56);
            body.lineTo(x + h * 0.12, top + h * 0.56);
            body.lineTo(x + h * 0.16, top + h * 0.21);
            body.lineTo(x + h * 0.05, top + h * 0.17);
            body.closePath();
            g.fill(body);
            g.fill(new Rectangle2D.Double(x - h * 0.115, top + h * 0.54, h * 0.10, h * 0.46));
            g.fill(new Rectangle2D.Double(x + h * 0.015, top + h * 0.54, h * 0.10, h * 0.46));
            g.fill(new RoundRectangle2D.Double(x - h * 0.205, top + h * 0.21, h * 0.06, h * 0.33, h * 0.06, h * 0.06));
            g.fill(new RoundRectangle2D.Double(x + h * 0.145, top + h * 0.21, h * 0.06, h * 0.33, h * 0.06, h * 0.06));
        }
        g.fill(new Rectangle2D.Double(x - headR * 0.4, headCY + headR * 0.7, headR * 0.8, headR * 0.8)); // 목
        g.fill(new Ellipse2D.Double(x - headR, headCY - headR, headR * 2, headR * 2));
    }

    /**
     * 등반 화면과 같은 캐릭터(항아리+사람+망치)를 컷신 그림 안에 그린다.
     * (groundX, groundY) 가 월드 원점이 되고 1m 를 ppm 픽셀로 그린다.
     */
    static void potCharacter(Graphics2D g, double groundX, double groundY, double ppm,
                             double xm, double bodyAngle, double hammerAngle, double hammerLen, Role role) {
        Graphics2D g2 = (Graphics2D) g.create();
        AffineTransform t = new AffineTransform();
        t.translate(groundX, groundY);
        t.scale(ppm, -ppm);
        g2.transform(t);
        // 몸 기준점은 땅에서 -BODY_BOTTOM(약 0.93 m) 위 (항아리 바닥이 땅에 닿게)
        CharacterPainter.paint(g2, new PlayerState(xm, -GameConfig.BODY_BOTTOM, bodyAngle, hammerAngle, hammerLen, 0, 0), role, 1f);
        g2.dispose();
    }

    /** 바위 하나 (울퉁불퉁한 다각형) */
    static Path2D rock(double cx, double cy, double rx, double ry, long seed) {
        Random rnd = new Random(seed);
        Path2D p = new Path2D.Double();
        int n = 9;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            double k = 0.8 + rnd.nextDouble() * 0.3;
            double x = cx + Math.cos(a) * rx * k, y = cy + Math.sin(a) * ry * k;
            if (i == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.closePath();
        return p;
    }
}
