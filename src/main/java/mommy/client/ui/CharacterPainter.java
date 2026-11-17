package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

import mommy.client.api.CameraView;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 캐릭터 한 명 그리기: 항아리 + 상반신이 나온 사람(엄마/아빠) + 망치.
 * 내 캐릭터와 상대 캐릭터를 이 함수 하나로 똑같이 그린다(상대는 조금 투명하게).
 *
 * 좌표: Graphics2D 에 CameraView.worldToScreen 변환이 걸린 상태에서 "월드 좌표(m, y 위쪽 +)" 로 그린다.
 *   그래서 숫자가 모두 미터 단위다. 예) 항아리 반지름 = GameConfig.POT_RADIUS = 0.5m
 *
 * 그리는 순서 (뒤 → 앞)
 *   1) 망치 손잡이 (항아리 뒤로 들어가 보이게 먼저)
 *   2) 항아리 입구 안쪽 그림자
 *   3) 사람 몸통·머리·머리카락  ← bodyAngle 만큼 함께 회전
 *   4) 항아리 몸통 (입구 아래만 → 사람이 항아리 안에 들어간 것처럼 보임)
 *   5) 팔 (어깨 → 손잡이를 잡은 손)
 *   6) 망치 머리 (반지름 HAMMER_HEAD_RADIUS 원)
 *
 * 담당: 연출·UI팀
 */
public final class CharacterPainter {

    private static final double R = GameConfig.POT_RADIUS;
    private static final double RIM_Y = R * 0.58;                         // 항아리 입구 높이 (몸 기준)
    private static final double RIM_HALF = Math.sqrt(R * R - RIM_Y * RIM_Y); // 입구 반폭

    // 주의: Arc2D 의 각도는 "화면(y 아래 +)" 기준이라, y 가 위로 + 인 월드 좌표에서는 위아래가 바뀐다.
    //       0°→180° 로 그리면 월드에서는 아래쪽 반원, 180°→360° 로 그리면 위쪽 반원이 된다.
    private static final double LOWER_HALF = 0;
    private static final double UPPER_HALF = 180;

    // 색
    private static final Color POT = new Color(0xa8643c);
    private static final Color POT_DARK = new Color(0x5e3019);
    private static final Color POT_LIGHT = new Color(0xd58a5a);
    private static final Color SKIN = new Color(0xe6c09f);
    private static final Color HANDLE = new Color(0x7a4b25);
    private static final Color METAL = new Color(0x8f969f);
    private static final Color MOM_CLOTH = new Color(0xb3445f);
    private static final Color MOM_HAIR = new Color(0x3a2216);
    private static final Color DAD_CLOTH = new Color(0x3c5f99);
    private static final Color DAD_HAIR = new Color(0x1c1714);

    private CharacterPainter() {
    }

    /**
     * 캐릭터를 월드 좌표로 그린다.
     *
     * @param g     worldToScreen 변환이 걸린 Graphics2D
     * @param s     캐릭터 상태
     * @param role  엄마/아빠 (모양·색 구분). null 이면 엄마 모양
     * @param alpha 투명도 (1 = 불투명). 상대는 0.85 정도
     */
    public static void paint(Graphics2D g, PlayerState s, Role role, float alpha) {
        if (s == null) return;
        Graphics2D g2 = (Graphics2D) g.create();
        if (alpha < 1f) g2.setComposite(AlphaComposite.SrcOver.derive(alpha));
        boolean dad = role == Role.DAD;

        double cx = s.x(), cy = s.y();
        double hx = s.hammerHeadX(), hy = s.hammerHeadY();
        double dirX = Math.cos(s.hammerAngle()), dirY = Math.sin(s.hammerAngle());

        // 1) 망치 손잡이: 항아리 중심 → 망치 머리
        g2.setStroke(new BasicStroke(0.07f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(HANDLE);
        g2.draw(new Line2D.Double(cx, cy, hx, hy));
        g2.setStroke(new BasicStroke(0.02f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(HANDLE.brighter());
        g2.draw(new Line2D.Double(cx + dirY * 0.015, cy - dirX * 0.015, hx + dirY * 0.015, hy - dirX * 0.015));

        // 2)~4) 몸통과 항아리는 bodyAngle 만큼 회전한 좌표계에서 그린다
        AffineTransform before = g2.getTransform();
        g2.translate(cx, cy);
        g2.rotate(s.bodyAngle());

        // 2) 입구 안쪽 (어두운 타원)
        g2.setColor(new Color(0x1a0d07));
        g2.fill(new Ellipse2D.Double(-RIM_HALF, RIM_Y - 0.07, RIM_HALF * 2, 0.14));

        // 3) 사람
        paintPerson(g2, dad);

        // 4) 항아리 몸통: 원에서 입구 위쪽을 잘라 낸 모양 + 앞쪽 입술(타원 아래 반)
        Area pot = new Area(new Ellipse2D.Double(-R, -R, R * 2, R * 2));
        pot.intersect(new Area(new Rectangle2D.Double(-R - 0.1, -R - 0.1, R * 2 + 0.2, RIM_Y + R + 0.1)));
        pot.add(new Area(new Arc2D.Double(-RIM_HALF, RIM_Y - 0.07, RIM_HALF * 2, 0.14, LOWER_HALF, 180, Arc2D.CHORD)));
        g2.setPaint(new RadialGradientPaint(new Point2D.Double(-0.16, 0.12), (float) (R * 1.35),
                new float[]{0f, 0.55f, 1f}, new Color[]{POT_LIGHT, POT, POT_DARK}));
        g2.fill(pot);
        // 가운데 띠 무늬
        Shape band = new Arc2D.Double(-R * 0.92, -0.16, R * 1.84, 0.22, LOWER_HALF, 180, Arc2D.OPEN);
        g2.setStroke(new BasicStroke(0.035f));
        g2.setColor(new Color(0x7a3f22));
        g2.draw(band);
        // 금 간 자국 (낡은 항아리)
        Path2D crack = new Path2D.Double();
        crack.moveTo(0.22, -0.40);
        crack.lineTo(0.28, -0.22);
        crack.lineTo(0.21, -0.12);
        crack.lineTo(0.30, 0.02);
        g2.setStroke(new BasicStroke(0.018f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(new Color(0x3b1e10));
        g2.draw(crack);
        // 윤곽선
        g2.setStroke(new BasicStroke(0.03f));
        g2.setColor(new Color(0x2b160b));
        g2.draw(pot);
        // 입구 테두리 (밝은 입술)
        g2.setStroke(new BasicStroke(0.05f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(POT_LIGHT);
        g2.draw(new Arc2D.Double(-RIM_HALF, RIM_Y - 0.07, RIM_HALF * 2, 0.14, LOWER_HALF, 180, Arc2D.OPEN));

        // 회전을 풀고, 어깨 위치(몸 기준 좌표)를 bodyAngle 만큼 돌려 월드 좌표로 바꾼다
        g2.setTransform(before);
        double cos = Math.cos(s.bodyAngle()), sin = Math.sin(s.bodyAngle());
        double[] lx = rotate(-0.15, 0.66, cos, sin);
        double[] rx = rotate(0.15, 0.66, cos, sin);

        // 5) 팔: 두 손이 손잡이를 잡는다 (항아리 바로 바깥쪽)
        double grip1 = Math.min(s.hammerLen() * 0.55, R + 0.12);
        double grip2 = Math.min(s.hammerLen() * 0.75, R + 0.32);
        double h1x = cx + dirX * grip1, h1y = cy + dirY * grip1;
        double h2x = cx + dirX * grip2, h2y = cy + dirY * grip2;
        Color sleeve = dad ? DAD_CLOTH : MOM_CLOTH;
        drawArm(g2, cx + lx[0], cy + lx[1], h1x, h1y, sleeve);
        drawArm(g2, cx + rx[0], cy + rx[1], h2x, h2y, sleeve);

        // 6) 망치 머리
        double hr = GameConfig.HAMMER_HEAD_RADIUS;
        g2.setPaint(new RadialGradientPaint(new Point2D.Double(hx - hr * 0.35, hy + hr * 0.35), (float) (hr * 1.3),
                new float[]{0f, 1f}, new Color[]{new Color(0xd7dde4), METAL.darker()}));
        g2.fill(new Ellipse2D.Double(hx - hr, hy - hr, hr * 2, hr * 2));
        g2.setStroke(new BasicStroke(0.025f));
        g2.setColor(new Color(0x2e3238));
        g2.draw(new Ellipse2D.Double(hx - hr, hy - hr, hr * 2, hr * 2));
        g2.dispose();
    }

    /** 사람 상반신 (회전된 항아리 좌표계, 입구 위로 나온 부분) */
    private static void paintPerson(Graphics2D g, boolean dad) {
        Color cloth = dad ? DAD_CLOTH : MOM_CLOTH;
        Color hair = dad ? DAD_HAIR : MOM_HAIR;
        double headY = 0.93, headR = 0.17;

        // 엄마: 등 뒤로 내려오는 긴 머리 (몸통보다 먼저 그려서 뒤에 보이게)
        if (!dad) {
            g.setColor(hair);
            g.fill(new RoundRectangle2D.Double(-0.21, 0.52, 0.42, 0.50, 0.16, 0.16));
        }
        // 몸통 (입구 안에서 어깨까지)
        g.setColor(cloth);
        g.fill(new RoundRectangle2D.Double(-0.19, RIM_Y - 0.12, 0.38, 0.86 - RIM_Y + 0.12, 0.14, 0.14));
        g.setColor(cloth.darker());
        g.setStroke(new BasicStroke(0.02f));
        g.draw(new Line2D.Double(0, RIM_Y, 0, 0.74)); // 옷 가운데 선
        // 목
        g.setColor(SKIN.darker());
        g.fill(new Rectangle2D.Double(-0.05, 0.74, 0.10, 0.08));
        // 머리
        g.setColor(SKIN);
        g.fill(new Ellipse2D.Double(-headR, headY - headR, headR * 2, headR * 2));
        // 머리카락
        g.setColor(hair);
        if (dad) {
            // 짧은 머리: 머리 위쪽만 덮는 반원
            g.fill(new Arc2D.Double(-headR - 0.01, headY - headR + 0.06, headR * 2 + 0.02, headR * 2, UPPER_HALF, 180, Arc2D.CHORD));
            // 안경
            g.setStroke(new BasicStroke(0.018f));
            g.setColor(new Color(0x222222));
            g.draw(new Ellipse2D.Double(-0.11, headY - 0.04, 0.09, 0.07));
            g.draw(new Ellipse2D.Double(0.02, headY - 0.04, 0.09, 0.07));
            g.draw(new Line2D.Double(-0.02, headY - 0.005, 0.02, headY - 0.005));
        } else {
            // 긴 머리: 정수리를 덮고 양옆으로 내려옴 + 묶은 머리
            g.fill(new Arc2D.Double(-headR - 0.03, headY - headR + 0.02, headR * 2 + 0.06, headR * 2 + 0.02, UPPER_HALF, 180, Arc2D.CHORD));
            g.fill(new RoundRectangle2D.Double(-headR - 0.03, headY - 0.16, 0.08, 0.26, 0.06, 0.06));
            g.fill(new RoundRectangle2D.Double(headR - 0.05, headY - 0.16, 0.08, 0.26, 0.06, 0.06));
            g.fill(new Ellipse2D.Double(-0.07, headY + headR - 0.02, 0.14, 0.10)); // 똥머리
        }
        // 눈 (작은 점 두 개)
        g.setColor(new Color(0x1a1a1a));
        g.fill(new Ellipse2D.Double(-0.075, headY - 0.01, 0.035, 0.035));
        g.fill(new Ellipse2D.Double(0.04, headY - 0.01, 0.035, 0.035));
    }

    /** 어깨 → 손 팔 하나 (소매 + 손) */
    private static void drawArm(Graphics2D g, double sx, double sy, double hx, double hy, Color sleeve) {
        g.setStroke(new BasicStroke(0.09f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(sleeve.darker());
        g.draw(new Line2D.Double(sx, sy, hx, hy));
        g.setColor(SKIN);
        g.fill(new Ellipse2D.Double(hx - 0.06, hy - 0.06, 0.12, 0.12));
    }

    private static double[] rotate(double x, double y, double cos, double sin) {
        return new double[]{x * cos - y * sin, x * sin + y * cos};
    }

    /**
     * 이름표: 캐릭터 머리 위에 닉네임(역할)을 그린다. 화면 좌표로 그린다(변환 없는 Graphics2D).
     * 글자에 월드 변환을 걸면 뒤집히므로 CameraView.toScreen 으로 위치만 구한다.
     */
    public static void paintNameTag(Graphics2D g, CameraView cam, int w, int h, PlayerState s,
                                    String text, Color color, float alpha) {
        if (cam == null || s == null || text == null) return;
        Point2D.Double p = cam.toScreen(s.x(), s.y() + 1.45, w, h);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setComposite(AlphaComposite.SrcOver.derive(alpha));
        g2.setFont(UiFonts.bold(14));
        FontMetrics fm = g2.getFontMetrics();
        int tw = fm.stringWidth(text);
        int bx = (int) Math.round(p.x - tw / 2.0 - 8), by = (int) Math.round(p.y - fm.getHeight());
        g2.setColor(new Color(0, 0, 0, 150));
        g2.fillRoundRect(bx, by, tw + 16, fm.getHeight() + 4, 10, 10);
        g2.setColor(color);
        g2.drawRoundRect(bx, by, tw + 16, fm.getHeight() + 4, 10, 10);
        g2.drawString(text, bx + 8, by + 2 + fm.getAscent());
        g2.dispose();
    }
}
