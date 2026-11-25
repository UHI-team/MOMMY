package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 미치광이 "해피 박사"를 그린다. 디자인·색은 Grok 에셋 팀의 프롬프트 문서(grok-prompts.md 3-5절)를 기준으로 했고,
 * 그림은 그 설명을 보고 Java2D 도형으로 직접 그렸다(이미지 파일 없음).
 *  - 비정상적으로 길고 마른 몸(약 8등신), 앞으로 구부정한 상체, 무릎까지 내려오는 긴 팔과 앙상한 긴 손가락
 *  - 정수리는 대머리, 양옆으로 부스스 뻗친 가는 회색 머리(#9A9A9A), 창백한 피부(#D9C3A5)
 *  - 두꺼운 둥근 안경이 늘 흰 동그라미 두 개(#F4F1E6)로 빛나서 눈은 절대 안 보인다
 *  - 고정된 아주 넓은 웃음(작고 고른 이)
 *  - 얼룩진 흰 가운(#D8D2C4) 안에 빨강·크림 세로 줄무늬 앞치마(#A8423A / #E8DCC0)
 *  - 목에 건 노란 줄자(#E2B04A), 왼쪽 손목의 빨간 바늘꽂이, 가슴 주머니의 빨간 실패, 큰 재단 가위(#6C7179)
 * 직접 해치는 모습은 그리지 않는다(피·잔혹 표현 없음).
 *
 * 게임 안에서는 인형이 나타날 때 어둠 속 멀리서 안경 두 개만 번쩍인다(glasses). 전신은 컷신 그림(PushedArt)에서 쓴다.
 * 좌표는 화면 좌표(px, y 아래 +).
 *
 * 담당: 연출·UI팀(그래픽)
 */
public final class DoctorArt {

    private static final Color OUTLINE = new Color(0x1a1210);
    private static final Color DARK = new Color(0x060508);
    private static final Color SKIN = new Color(0xd9c3a5);
    private static final Color SKIN_SHADE = new Color(0xb09878);
    private static final Color HAIR = new Color(0x9a9a9a);
    private static final Color LENS = new Color(0xf4f1e6);
    private static final Color COAT = new Color(0xd8d2c4);
    private static final Color COAT_SHADE = new Color(0xa8a090);
    private static final Color STAIN = new Color(0x9c927a);
    private static final Color APRON_RED = new Color(0xa8423a);
    private static final Color APRON_CREAM = new Color(0xe8dcc0);
    private static final Color TAPE = new Color(0xe2b04a);
    private static final Color THREAD_RED = new Color(0xb0302a);
    private static final Color STEEL = new Color(0x6c7179);
    private static final Color TROUSERS = new Color(0x2e2a30);

    /** 상체가 앞(화면 오른쪽)으로 구부정하게 숙은 각도 (rad) */
    private static final double HUNCH = 0.07;

    private DoctorArt() {
    }

    /**
     * 박사 전신.
     *
     * @param cx          발 가운데 x
     * @param footY       발바닥 y
     * @param height      키 (px)
     * @param light       밝기 0(실루엣) ~ 1(환한 빛). 실루엣이어도 안경은 빛난다
     * @param glassesGlow 안경 빛 0 ~ 1
     * @param headTilt    고개 기울기 (rad, + 면 시계 방향)
     */
    public static void draw(Graphics2D g0, double cx, double footY, double height,
                            double light, double glassesGlow, double headTilt) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            g.translate(cx, footY);
            double H = height, line = Math.max(1, H * 0.004);

            // 다리 (가늘고 김) + 뾰족한 구두
            for (int s = -1; s <= 1; s += 2) {
                double lx = s * 0.028 * H;
                g.setColor(c(TROUSERS, light));
                g.fill(new RoundRectangle2D.Double(lx - 0.016 * H, -0.5 * H, 0.032 * H, 0.49 * H, 0.016 * H, 0.016 * H));
                Path2D shoe = new Path2D.Double();
                shoe.moveTo(lx - 0.02 * H, -0.012 * H);
                shoe.quadTo(lx + 0.06 * H, -0.02 * H, lx + 0.07 * H, 0);
                shoe.lineTo(lx - 0.02 * H, 0);
                shoe.closePath();
                g.setColor(c(new Color(0x141012), light));
                g.fill(shoe);
            }

            // 상체는 엉덩이를 축으로 앞으로 숙인다
            Graphics2D u = (Graphics2D) g.create();
            u.rotate(HUNCH, 0, -0.5 * H);

            // 뒤쪽 팔 (화면 오른쪽 = 박사의 왼팔): 손목에 빨간 바늘꽂이
            Point2D wristL = arm(u, H, 0.085 * H, light, 0.02);
            fingers(u, wristL.getX(), wristL.getY(), H, light, 1);
            pincushion(u, wristL.getX(), wristL.getY() - 0.035 * H, H, light, line);

            // 긴 가운 (좁은 어깨가 둥글게 솟음, 아래로 조금 퍼짐) + 얼룩
            Path2D coat = new Path2D.Double();
            coat.moveTo(-0.05 * H, -0.815 * H);
            coat.quadTo(-0.095 * H, -0.81 * H, -0.092 * H, -0.76 * H);
            coat.lineTo(-0.112 * H, -0.27 * H);
            coat.quadTo(0, -0.255 * H, 0.112 * H, -0.27 * H);
            coat.lineTo(0.092 * H, -0.76 * H);
            coat.quadTo(0.095 * H, -0.81 * H, 0.05 * H, -0.815 * H);
            coat.closePath();
            u.setPaint(new GradientPaint(0, (float) (-0.8 * H), c(COAT, light), 0, (float) (-0.27 * H), c(COAT_SHADE, light)));
            u.fill(coat);
            Graphics2D gc = (Graphics2D) u.create();
            gc.clip(coat);
            gc.setColor(UiStyle.alpha(c(STAIN, light), 0.45));
            gc.fill(new Ellipse2D.Double(-0.1 * H, -0.42 * H, 0.045 * H, 0.07 * H));
            gc.fill(new Ellipse2D.Double(0.06 * H, -0.35 * H, 0.04 * H, 0.045 * H));
            gc.fill(new Ellipse2D.Double(-0.085 * H, -0.62 * H, 0.025 * H, 0.035 * H));
            gc.dispose();

            // 앞치마 (빨강·크림 세로 줄무늬) - 열린 가운 사이로 보임
            Path2D apron = new Path2D.Double();
            apron.moveTo(-0.034 * H, -0.76 * H);
            apron.lineTo(0.034 * H, -0.76 * H);
            apron.lineTo(0.05 * H, -0.33 * H);
            apron.lineTo(-0.05 * H, -0.33 * H);
            apron.closePath();
            u.setColor(c(APRON_CREAM, light));
            u.fill(apron);
            Graphics2D ga = (Graphics2D) u.create();
            ga.clip(apron);
            ga.setColor(c(APRON_RED, light));
            for (int i = -4; i <= 4; i += 2) ga.fill(new Rectangle2D.Double(i * 0.011 * H - 0.0055 * H, -0.77 * H, 0.011 * H, 0.45 * H));
            ga.dispose();
            u.setColor(c(OUTLINE, light));
            u.setStroke(new BasicStroke((float) line));
            u.draw(apron);
            // 가운 앞섶 (옷깃이 앞치마 위로)
            for (int s = -1; s <= 1; s += 2) {
                Path2D lap = new Path2D.Double();
                lap.moveTo(s * 0.05 * H, -0.815 * H);
                lap.lineTo(s * 0.022 * H, -0.8 * H);
                lap.lineTo(s * 0.036 * H, -0.62 * H);
                lap.lineTo(s * 0.052 * H, -0.3 * H);
                lap.lineTo(s * 0.08 * H, -0.3 * H);
                lap.lineTo(s * 0.088 * H, -0.76 * H);
                lap.closePath();
                u.setColor(c(COAT, light));
                u.fill(lap);
                u.setColor(c(OUTLINE, light));
                u.draw(lap);
            }
            u.draw(coat);

            // 가슴 주머니 + 빨간 실패
            double px = -0.078 * H, py = -0.66 * H;
            for (int i = 0; i < 3; i++) {
                double sx = px + 0.003 * H + i * 0.01 * H;
                double top = py - 0.028 * H - (i % 2) * 0.006 * H;
                u.setColor(c(THREAD_RED, light));
                u.fill(new Rectangle2D.Double(sx, top + 0.003 * H, 0.008 * H, 0.024 * H));
                u.setColor(c(new Color(0xc8a070), light));
                u.fill(new Rectangle2D.Double(sx - 0.001 * H, top, 0.01 * H, 0.004 * H));
            }
            u.setColor(c(COAT_SHADE, light));
            u.fill(new Rectangle2D.Double(px, py - 0.004 * H, 0.034 * H, 0.036 * H));
            u.setColor(c(OUTLINE, light));
            u.draw(new Rectangle2D.Double(px, py - 0.004 * H, 0.034 * H, 0.036 * H));

            // 목에 건 노란 줄자 (양쪽으로 늘어짐, 눈금)
            u.setStroke(new BasicStroke((float) (0.011 * H), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
            u.setColor(c(TAPE, light));
            Path2D tapeL = new Path2D.Double();
            tapeL.moveTo(-0.022 * H, -0.82 * H);
            tapeL.quadTo(-0.034 * H, -0.72 * H, -0.03 * H, -0.55 * H);
            Path2D tapeR = new Path2D.Double();
            tapeR.moveTo(0.022 * H, -0.82 * H);
            tapeR.quadTo(0.034 * H, -0.74 * H, 0.03 * H, -0.6 * H);
            u.draw(tapeL);
            u.draw(tapeR);
            u.setColor(c(new Color(0x5a4216), light));
            u.setStroke(new BasicStroke((float) (line * 0.6)));
            for (double y = -0.8 * H; y < -0.56 * H; y += 0.012 * H) {
                u.draw(new Line2D.Double(-0.035 * H, y, -0.028 * H, y));
                if (y < -0.61 * H) u.draw(new Line2D.Double(0.027 * H, y, 0.034 * H, y));
            }

            // 앞쪽 팔 (화면 왼쪽 = 박사의 오른팔): 큰 재단 가위를 늘어뜨려 쥠
            Point2D wristR = arm(u, H, -0.085 * H, light, -0.02);
            scissors(u, wristR.getX(), wristR.getY() + 0.012 * H, H, light, line);
            fingers(u, wristR.getX(), wristR.getY(), H, light, -1);

            // 목 (가늘고 길게 앞으로 빠짐)
            u.setColor(c(SKIN_SHADE, light));
            u.setStroke(new BasicStroke((float) (0.026 * H), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            u.draw(new Line2D.Double(0, -0.8 * H, 0.016 * H, -0.87 * H));

            // 머리 (고개를 기울임)
            double hx = 0.022 * H, hy = -0.91 * H, hr = 0.056 * H;
            Graphics2D gh = (Graphics2D) u.create();
            gh.rotate(headTilt, hx, hy + hr);
            // 양옆으로 부스스 뻗친 가는 회색 머리 (뭉치마다 휘어진 가닥 몇 개)
            gh.setColor(c(HAIR, light));
            for (int s = -1; s <= 1; s += 2) {
                for (int k = 0; k < 4; k++) {
                    double bx = hx + s * hr * 0.8, by = hy - hr * 0.35 + k * hr * 0.28;
                    double len = hr * (0.55 + 0.25 * ((k * 7 + (s > 0 ? 3 : 0)) % 3));
                    double ang = -0.5 + k * 0.32;
                    for (int j = -1; j <= 1; j++) {
                        gh.setStroke(new BasicStroke((float) (line * (1.6 - Math.abs(j) * 0.5)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        double ex = bx + s * len * Math.cos(ang + j * 0.25), ey = by + len * Math.sin(ang + j * 0.25);
                        gh.draw(new QuadCurve2D.Double(bx, by, (bx + ex) / 2 + s * hr * 0.05, (by + ey) / 2 - hr * 0.15 * (j + 1) * 0.5, ex, ey));
                    }
                }
            }
            // 얼굴 (길쭉한 머리, 대머리 정수리)
            Shape head = new Ellipse2D.Double(hx - hr * 0.88, hy - hr * 1.15, hr * 1.76, hr * 2.25);
            gh.setPaint(new RadialGradientPaint(new Point2D.Double(hx - hr * 0.3, hy - hr * 0.6), (float) (hr * 2),
                    new float[]{0f, 1f}, new Color[]{c(SKIN, light), c(SKIN_SHADE, light)}));
            gh.fill(head);
            gh.setColor(c(OUTLINE, light));
            gh.setStroke(new BasicStroke((float) line));
            gh.draw(head);
            // 정수리 반짝임
            gh.setColor(UiStyle.alpha(c(Color.WHITE, light), 0.35));
            gh.fill(new Ellipse2D.Double(hx - hr * 0.4, hy - hr * 1.05, hr * 0.5, hr * 0.25));
            // 아주 넓은 고정된 웃음 + 작고 고른 이
            double my = hy + hr * 0.55, mw = hr * 0.78;
            Path2D grin = new Path2D.Double();
            grin.moveTo(hx - mw, my - hr * 0.14);
            grin.quadTo(hx, my + hr * 0.12, hx + mw, my - hr * 0.14);
            grin.quadTo(hx, my + hr * 0.5, hx - mw, my - hr * 0.14);
            grin.closePath();
            gh.setColor(c(new Color(0x1a0c0c), Math.max(light, 0.35)));
            gh.fill(grin);
            Graphics2D gt = (Graphics2D) gh.create();
            gt.clip(grin);
            gt.setColor(c(new Color(0xece6d4), Math.max(light, 0.3)));
            for (int i = 0; i < 10; i++) {
                double x = hx - mw + 2 * mw * (i + 0.12) / 10;
                gt.fill(new Rectangle2D.Double(x, my - hr * 0.12, 2 * mw / 10 * 0.75, hr * 0.18));
            }
            gt.dispose();
            gh.setColor(c(OUTLINE, light));
            gh.draw(grin);
            // 코 그늘
            gh.setColor(c(SKIN_SHADE.darker(), light));
            gh.draw(new QuadCurve2D.Double(hx + hr * 0.05, hy - hr * 0.05, hx + hr * 0.15, hy + hr * 0.3, hx, hy + hr * 0.32));
            gh.dispose();
            // 안경 (늘 흰 동그라미 두 개). 머리와 같이 (hx, hy + hr) 를 축으로 돈 자리에 그린다
            double arm = hr * 1.22; // 회전 축에서 안경까지 거리 (위쪽)
            double gx = hx + arm * Math.sin(headTilt), gy = hy + hr - arm * Math.cos(headTilt);
            frames(u, gx, gy, hr * 0.36, headTilt, light);
            glasses(u, gx, gy, hr * 0.36, Math.max(0.55, glassesGlow), headTilt);
            u.dispose();
        } finally {
            g.dispose();
        }
    }

    /** 긴 팔 한쪽 (어깨 → 팔꿈치 → 무릎 높이의 손목). 손목 위치를 돌려준다 */
    private static Point2D arm(Graphics2D g, double H, double shoulderX, double light, double sway) {
        double s = Math.signum(shoulderX);
        double sx = shoulderX, sy = -0.79 * H;
        double ex = sx + s * 0.022 * H + sway * H, ey = -0.58 * H;
        double wx = sx + s * 0.012 * H + sway * H * 1.5, wy = -0.36 * H;
        Path2D a = new Path2D.Double();
        a.moveTo(sx, sy);
        a.lineTo(ex, ey);
        a.lineTo(wx, wy);
        g.setColor(c(COAT_SHADE, light));
        g.setStroke(new BasicStroke((float) (0.03 * H), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(a);
        g.setColor(c(COAT, light));
        g.setStroke(new BasicStroke((float) (0.021 * H), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(a);
        return new Point2D.Double(wx, wy);
    }

    /** 앙상하게 긴 손가락 네 개 */
    private static void fingers(Graphics2D g, double x, double y, double H, double light, int side) {
        g.setColor(c(SKIN, light));
        g.fill(new Ellipse2D.Double(x - 0.013 * H, y - 0.004 * H, 0.026 * H, 0.03 * H));
        g.setStroke(new BasicStroke((float) (0.0055 * H), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 4; i++) {
            double fx = x - 0.01 * H + i * 0.0068 * H;
            double len = 0.055 * H + (i == 1 || i == 2 ? 0.014 * H : 0);
            g.setColor(c(i % 2 == 0 ? SKIN : SKIN_SHADE, light));
            g.draw(new QuadCurve2D.Double(fx, y + 0.02 * H, fx + side * 0.008 * H, y + 0.02 * H + len * 0.6,
                    fx - side * 0.004 * H, y + 0.02 * H + len));
        }
    }

    /** 왼쪽 손목의 빨간 바늘꽂이 (바늘 몇 개) */
    private static void pincushion(Graphics2D g, double x, double y, double H, double light, double line) {
        g.setColor(c(new Color(0x5a3a20), light));
        g.fill(new Rectangle2D.Double(x - 0.016 * H, y + 0.004 * H, 0.032 * H, 0.01 * H));
        Shape cushion = new Ellipse2D.Double(x - 0.022 * H, y - 0.02 * H, 0.044 * H, 0.03 * H);
        g.setColor(c(new Color(0xb53a33), light));
        g.fill(cushion);
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(cushion);
        g.setStroke(new BasicStroke((float) (line * 0.6)));
        double[][] pins = {{-0.012, -0.5}, {0.0, -0.1}, {0.012, 0.4}, {0.006, -0.8}};
        for (double[] p : pins) {
            double px = x + p[0] * H, py = y - 0.014 * H;
            double ex = px + Math.sin(p[1]) * 0.02 * H, ey = py - Math.cos(p[1]) * 0.02 * H;
            g.setColor(c(new Color(0xc8ccd2), light));
            g.draw(new Line2D.Double(px, py, ex, ey));
            g.setColor(c(new Color(0xe8d070), light));
            g.fill(new Ellipse2D.Double(ex - 0.0035 * H, ey - 0.0035 * H, 0.007 * H, 0.007 * H));
        }
    }

    /** 큰 재단 가위 (손잡이 고리 두 개는 손 안, 긴 날은 아래로) */
    private static void scissors(Graphics2D g, double x, double y, double H, double light, double line) {
        Color steel = c(STEEL, light), shine = c(new Color(0xb8bec6), light);
        double len = 0.27 * H, w = 0.016 * H;
        // 날 두 개 (살짝 벌어짐)
        Path2D b1 = new Path2D.Double();
        b1.moveTo(x - w, y + 0.04 * H);
        b1.quadTo(x - w * 1.3, y + len * 0.6, x - w * 1.6, y + len);
        b1.lineTo(x + w * 0.1, y + 0.05 * H);
        b1.closePath();
        Path2D b2 = new Path2D.Double();
        b2.moveTo(x - w * 0.1, y + 0.05 * H);
        b2.quadTo(x + w * 0.9, y + len * 0.6, x + w * 0.6, y + len * 0.97);
        b2.lineTo(x + w, y + 0.04 * H);
        b2.closePath();
        g.setColor(steel);
        g.fill(b1);
        g.fill(b2);
        g.setColor(shine);
        g.setStroke(new BasicStroke((float) (line * 0.9), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(x - w * 0.6, y + 0.06 * H, x - w * 0.9, y + len * 0.55, x - w * 1.3, y + len * 0.9));
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(b1);
        g.draw(b2);
        // 나사 + 손잡이 고리 (어두운 쇠)
        g.setColor(c(new Color(0x2a2c30), light));
        g.setStroke(new BasicStroke((float) (0.008 * H)));
        g.draw(new Ellipse2D.Double(x - 0.03 * H, y - 0.012 * H, 0.028 * H, 0.04 * H));
        g.draw(new Ellipse2D.Double(x + 0.004 * H, y - 0.006 * H, 0.024 * H, 0.034 * H));
        g.setColor(shine);
        g.fill(new Ellipse2D.Double(x - 0.006 * H, y + 0.038 * H, 0.011 * H, 0.011 * H));
    }

    /** 두꺼운 안경테 (알 둘레 + 코다리) */
    private static void frames(Graphics2D g, double cx, double cy, double r, double rot, double light) {
        Graphics2D f = (Graphics2D) g.create();
        f.rotate(rot, cx, cy);
        f.setColor(c(new Color(0x2a2420), Math.max(light, 0.2)));
        f.setStroke(new BasicStroke((float) Math.max(1.2, r * 0.3)));
        double d = r * 1.3;
        f.draw(new Ellipse2D.Double(cx - d - r, cy - r, r * 2, r * 2));
        f.draw(new Ellipse2D.Double(cx + d - r, cy - r, r * 2, r * 2));
        f.draw(new Line2D.Double(cx - d + r, cy, cx + d - r, cy));
        f.dispose();
    }

    /**
     * 안경 두 알 (빛 반사로 하얗게 빛나는 동그라미 두 개). 어둠 속에서는 이것만 그린다.
     *
     * @param cx       두 알 사이 가운데 x
     * @param cy       알 가운데 y
     * @param lensR    알 반지름 (px)
     * @param strength 0 ~ 1 (투명도·빛 번짐)
     */
    public static void glasses(Graphics2D g, double cx, double cy, double lensR, double strength) {
        glasses(g, cx, cy, lensR, strength, 0);
    }

    private static void glasses(Graphics2D g0, double cx, double cy, double lensR, double strength, double rot) {
        double s = Math.max(0, Math.min(1, strength));
        if (s <= 0.01) return;
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            g.rotate(rot, cx, cy);
            double d = lensR * 1.3;
            for (double x : new double[]{cx - d, cx + d}) {
                double gr = lensR * 3.2;
                g.setPaint(new RadialGradientPaint(new Point2D.Double(x, cy), (float) gr, new float[]{0f, 0.35f, 1f},
                        new Color[]{new Color(255, 252, 235, (int) (150 * s)), new Color(255, 250, 225, (int) (45 * s)),
                                new Color(255, 250, 225, 0)}));
                g.fill(new Ellipse2D.Double(x - gr, cy - gr, gr * 2, gr * 2));
                g.setColor(UiStyle.alpha(LENS, s));
                g.fill(new Ellipse2D.Double(x - lensR, cy - lensR, lensR * 2, lensR * 2));
                g.setColor(new Color(255, 255, 255, (int) (230 * s)));
                g.fill(new Ellipse2D.Double(x - lensR * 0.55, cy - lensR * 0.6, lensR * 0.5, lensR * 0.4));
            }
        } finally {
            g.dispose();
        }
    }

    /** 밝기에 따라 원래 색과 실루엣 사이를 섞는다 */
    private static Color c(Color base, double light) {
        return UiStyle.mix(DARK, base, Math.max(0, Math.min(1, light)));
    }
}
