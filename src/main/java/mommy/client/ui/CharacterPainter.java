package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;

import mommy.client.api.CameraView;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 캐릭터 한 명 그리기: 옹기 항아리 + 상반신이 나온 사람(엄마/아빠) + 쇠망치.
 * 내 캐릭터와 상대 캐릭터를 같은 함수로 그린다(상대는 조금 투명하게).
 * 관절 위치·표정·흔들림은 CharacterAnimator(캐릭터마다 하나)가 계산해 두고, 여기서는 그 값대로 그리기만 한다.
 *
 * 좌표: Graphics2D 에 CameraView.worldToScreen 변환이 걸린 상태에서 월드 좌표(m, y 위쪽 +)로 그린다.
 *   부위마다 Pose 의 변환(body/upper/head)을 더 걸어서 "몸 좌표" 로 그린다 (CharacterRig 그림 참고).
 *   y 가 위쪽 + 라서 Arc2D·글자는 뒤집힌다 → 타원 둘레는 직접 점을 찍는 arc() 를 쓴다.
 *
 * 그리는 순서 (뒤 → 앞)
 *    1) 망치 손잡이 전체 (몸 뒤로 지나가는 부분이 사람 뒤에 보이게)
 *    2) 스카프 끝, 묶은 머리 (몸 뒤에서 휘날림)
 *    3) 항아리 입구 안쪽 + 입구 뒤쪽 테두리
 *    4) 몸통·목·목도리
 *    5) 항아리 몸 (입구 앞쪽 테두리 선을 따라 몸통 아래를 가림) + 무늬 + 금줄
 *    6) 머리 (귀·얼굴·눈·눈썹·입·머리카락, 아빠는 안경)
 *    7) 금줄 끝 (흔들림)
 *    8) 팔 (어깨 → 팔꿈치 → 손, 두 마디 IK)
 *    9) 망치 손잡이 앞부분 + 망치 머리
 *   10) 손 (손잡이를 감싼 손가락)
 *
 * 디자인: 원작 게임 캐릭터를 닮지 않게 새로 만들었다. 우리 이야기의 엄마·아빠가 장독대 옹기 항아리
 * (손가락으로 그은 물결 무늬, 고추·숯을 꿴 금줄)에 들어가 있다. 엄마는 장밋빛 카디건·길게 묶은 머리·
 * 크림색 스카프, 아빠는 남색 작업 점퍼·짧은 머리(한 가닥 뻗침)·안경·겨자색 긴 목도리.
 *
 * 담당: 연출·UI팀(그래픽)
 */
public final class CharacterPainter {

    // ---- 공통 색 ----
    private static final Color OUTLINE = new Color(0x1a1210);
    private static final Color SKIN = new Color(0xeac4a2);
    private static final Color SKIN_SHADE = new Color(0xc99878);
    private static final Color EYE = new Color(0x1c1414);
    private static final Color POT_LIGHT = new Color(0x8f5c39);
    private static final Color POT_MID = new Color(0x5a321e);
    private static final Color POT_DARK = new Color(0x26130a);
    private static final Color POT_RIM = new Color(0x84563a);
    private static final Color POT_PATTERN = new Color(0xb07d52);
    private static final Color POT_INSIDE = new Color(0x120a06);
    private static final Color ROPE = new Color(0xcdb27a);
    private static final Color ROPE_DARK = new Color(0x7c6438);
    private static final Color PEPPER = new Color(0xc22a1e);
    private static final Color CHARCOAL = new Color(0x1b1918);
    private static final Color WOOD = new Color(0x93623a);
    private static final Color WOOD_LIGHT = new Color(0xc08a58);
    private static final Color WRAP = new Color(0x3b2a20);
    private static final Color IRON = new Color(0x6c7179);
    private static final Color IRON_LIGHT = new Color(0xb9c0c8);
    private static final Color IRON_DARK = new Color(0x30343a);
    private static final Color RUST = new Color(0x8a4a24);

    /** 엄마·아빠 색 묶음 */
    private record Palette(Color cloth, Color clothDark, Color inner, Color hair, Color hairLight,
                           Color scarf, Color scarfStripe) {
    }

    private static final Palette MOM = new Palette(new Color(0xb54d69), new Color(0x7a2c45), new Color(0xf1e3cd),
            new Color(0x3b2318), new Color(0x6a4430), new Color(0xeee0c2), new Color(0xc0566f));
    private static final Palette DAD = new Palette(new Color(0x34507a), new Color(0x1f3252), new Color(0xcfd6dc),
            new Color(0x211915), new Color(0x4a3a30), new Color(0xd39a2c), new Color(0x7e5212));

    private static final Stroke LINE = new BasicStroke(0.016f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke THIN = new BasicStroke(0.01f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private CharacterPainter() {
    }

    /**
     * 애니메이션 없이 한 장면만 그린다 (머리카락은 늘어진 채, 표정은 기본).
     *
     * @param g     worldToScreen 변환이 걸린 Graphics2D
     * @param s     캐릭터 상태
     * @param role  엄마/아빠 (null 이면 엄마)
     * @param alpha 투명도 (1 = 불투명)
     */
    public static void paint(Graphics2D g, PlayerState s, Role role, float alpha) {
        if (s == null) return;
        paint(g, CharacterAnimator.settled(s, role), alpha);
    }

    /**
     * 애니메이터가 마지막으로 update 한 상태 그대로 그린다.
     *
     * @param g     worldToScreen 변환이 걸린 Graphics2D
     * @param a     update 를 마친 애니메이터
     * @param alpha 투명도 (상대는 0.88 정도)
     */
    static void paint(Graphics2D g, CharacterAnimator a, float alpha) {
        PlayerState s = a.state();
        if (s == null) return;
        CharacterRig.Pose p = a.pose();
        boolean dad = a.role() == Role.DAD;
        Palette c = dad ? DAD : MOM;
        SummitArt.Look look = a.summitLook(); // 대개편: 큰 쇠망치·금 간 항아리·깨진 모습
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            if (alpha < 1f) g2.setComposite(AlphaComposite.SrcOver.derive(alpha));
            AffineTransform world = g2.getTransform();

            // 1) 망치 손잡이 전체 (매달려 있으면 자기 망치는 안 그린다: 두 손이 상대 망치 머리를 잡고 있음)
            if (!p.hanging && look.bigHammer()) SummitArt.paintBigHandle(g2, p.buttX, p.buttY, p.hammerX, p.hammerY);
            else if (!p.hanging) paintHandle(g2, p, p.buttX, p.buttY, p.hammerX, p.hammerY, true);

            // 2) 몸 뒤에서 휘날리는 것들
            paintScarfTail(g2, a.scarf(), c, dad);
            if (!dad) paintPonytail(g2, a.hair(), c);

            // 3) 항아리 입구 안쪽 (깨졌으면 대신 항아리 밖으로 나온 두 다리)
            g2.transform(p.body);
            if (look.broken()) SummitArt.paintLegs(g2, dad);
            else paintPotMouthBack(g2);
            g2.setTransform(world);

            // 4) 몸통
            g2.transform(p.upper);
            paintTorso(g2, c, dad);
            g2.setTransform(world);

            // 5) 항아리 몸 (금 간 자국, 깨졌으면 발목 높이 밑동만)
            g2.transform(p.body);
            if (look.broken()) {
                SummitArt.paintBrokenBase(g2);
            } else {
                paintPotBody(g2);
                SummitArt.paintCracks(g2, look.hits());
            }
            g2.setTransform(world);

            // 6) 머리
            g2.transform(p.head);
            paintHead(g2, a, c, dad);
            g2.setTransform(world);
            if (dad) paintTuft(g2, a.hair(), c);

            // 7) 금줄 끝
            paintRopeTail(g2, a.rope());

            // 8) 팔
            paintArm(g2, p.shoulderLX, p.shoulderLY, p.elbowLX, p.elbowLY, p.handLX, p.handLY, c);
            paintArm(g2, p.shoulderRX, p.shoulderRY, p.elbowRX, p.elbowRY, p.handRX, p.handRY, c);

            // 9) 손잡이 앞부분 + 망치 머리
            if (!p.hanging) {
                double from = Math.min(p.gripL, p.gripR) - 0.06;
                if (look.bigHammer()) {
                    SummitArt.paintBigHandle(g2, s.x() + p.dirX * from, s.y() + p.dirY * from, p.hammerX, p.hammerY);
                    SummitArt.paintBigHead(g2, p.hammerX, p.hammerY, Math.atan2(p.dirY, p.dirX));
                } else {
                    paintHandle(g2, p, s.x() + p.dirX * from, s.y() + p.dirY * from, p.hammerX, p.hammerY, false);
                    paintHammerHead(g2, p);
                }
            }

            // 10) 손
            paintHand(g2, p.handLX, p.handLY, p);
            paintHand(g2, p.handRX, p.handRY, p);
        } finally {
            g2.dispose();
        }
    }

    // ==================================================================
    // 망치
    // ==================================================================

    private static void paintHandle(Graphics2D g, CharacterRig.Pose p, double x0, double y0, double x1, double y1,
                                    boolean withWrap) {
        Line2D line = new Line2D.Double(x0, y0, x1, y1);
        g.setStroke(new BasicStroke(0.072f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE);
        g.draw(line);
        g.setStroke(new BasicStroke(0.048f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(WOOD);
        g.draw(line);
        // 나뭇결 하이라이트 (위쪽으로 살짝)
        double nx = -p.dirY, ny = p.dirX;
        if (ny < 0) {
            nx = -nx;
            ny = -ny;
        }
        g.setStroke(new BasicStroke(0.012f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(WOOD_LIGHT);
        g.draw(new Line2D.Double(x0 + nx * 0.011, y0 + ny * 0.011, x1 - p.dirX * 0.1 + nx * 0.011, y1 - p.dirY * 0.1 + ny * 0.011));
        if (withWrap) {
            // 손잡이 끝의 가죽 감개 (사선 무늬)
            double wl = 0.28;
            double ex = x0 + p.dirX * wl, ey = y0 + p.dirY * wl;
            g.setStroke(new BasicStroke(0.056f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(WRAP);
            g.draw(new Line2D.Double(x0, y0, ex, ey));
            g.setStroke(THIN);
            g.setColor(new Color(0x6a5040));
            for (int i = 1; i < 9; i++) {
                double t = i * wl / 9;
                double cx = x0 + p.dirX * t, cy = y0 + p.dirY * t;
                g.draw(new Line2D.Double(cx - nx * 0.026 - p.dirX * 0.012, cy - ny * 0.026 - p.dirY * 0.012,
                        cx + nx * 0.026 + p.dirX * 0.012, cy + ny * 0.026 + p.dirY * 0.012));
            }
        }
    }

    /** 쇠망치 머리: 손잡이에 수직인 쇳덩이 (가운데 = hammerHeadX/Y, 반 너비 ≈ HAMMER_HEAD_RADIUS) */
    private static void paintHammerHead(Graphics2D g, CharacterRig.Pose p) {
        Graphics2D h = (Graphics2D) g.create();
        h.translate(p.hammerX, p.hammerY);
        h.rotate(Math.atan2(p.dirY, p.dirX));
        // 몸 좌표: x = 손잡이 방향(앞), y = 망치 머리의 긴 쪽
        double hx = 0.072, hy = 0.112;
        RoundRectangle2D block = new RoundRectangle2D.Double(-hx, -hy, hx * 2, hy * 2, 0.035, 0.035);
        h.setPaint(new RadialGradientPaint(new Point2D.Double(-0.02, 0.03), 0.16f, new float[]{0f, 0.6f, 1f},
                new Color[]{IRON_LIGHT, IRON, IRON_DARK}));
        h.fill(block);
        // 양 끝 때리는 면 (조금 넓고 어두움)
        h.setColor(IRON_DARK);
        h.fill(new RoundRectangle2D.Double(-hx - 0.008, hy - 0.03, hx * 2 + 0.016, 0.04, 0.02, 0.02));
        h.fill(new RoundRectangle2D.Double(-hx - 0.008, -hy - 0.01, hx * 2 + 0.016, 0.04, 0.02, 0.02));
        // 녹 자국
        h.setColor(UiStyle.alpha(RUST, 0.7));
        h.fill(new Ellipse2D.Double(0.01, -0.06, 0.035, 0.025));
        h.fill(new Ellipse2D.Double(-0.05, 0.035, 0.02, 0.03));
        // 손잡이가 박힌 쐐기
        h.setColor(new Color(0x4a3020));
        h.fill(new Ellipse2D.Double(-0.03, -0.022, 0.03, 0.044));
        h.setStroke(LINE);
        h.setColor(OUTLINE);
        h.draw(block);
        h.dispose();
    }

    // ==================================================================
    // 몸 뒤 사슬 (스카프 끝, 묶은 머리, 아빠의 뻗친 머리)
    // ==================================================================

    private static void paintScarfTail(Graphics2D g, SpringChain ch, Palette c, boolean dad) {
        double[][] pts = smooth(ch, 3);
        double w0 = dad ? 0.062 : 0.05, w1 = dad ? 0.055 : 0.03;
        Path2D band = strip(pts[0], pts[1], w0, w1);
        g.setColor(c.scarf);
        g.fill(band);
        // 줄무늬 (아빠: 굵은 띠, 엄마: 가는 띠)
        g.setStroke(new BasicStroke(dad ? 0.022f : 0.012f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        g.setColor(c.scarfStripe);
        int n = pts[0].length;
        for (int i = 2; i < n - 1; i += dad ? 3 : 4) {
            double dx = pts[0][i + 1] - pts[0][i - 1], dy = pts[1][i + 1] - pts[1][i - 1];
            double l = Math.hypot(dx, dy);
            if (l < 1e-9) continue;
            double nx = -dy / l, ny = dx / l, w = (w0 + (w1 - w0) * i / (n - 1)) / 2;
            g.draw(new Line2D.Double(pts[0][i] - nx * w, pts[1][i] - ny * w, pts[0][i] + nx * w, pts[1][i] + ny * w));
        }
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(band);
        // 끝 술 (실 세 가닥)
        double tx = ch.tipX(), ty = ch.tipY();
        double dx = tx - ch.x[ch.count - 2], dy = ty - ch.y[ch.count - 2];
        double l = Math.max(1e-9, Math.hypot(dx, dy));
        dx /= l;
        dy /= l;
        g.setStroke(new BasicStroke(0.01f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c.scarfStripe);
        for (int k = -1; k <= 1; k++) {
            double ox = -dy * k * w1 * 0.35, oy = dx * k * w1 * 0.35;
            g.draw(new Line2D.Double(tx + ox, ty + oy, tx + ox + dx * 0.045, ty + oy + dy * 0.045));
        }
    }

    private static void paintPonytail(Graphics2D g, SpringChain ch, Palette c) {
        double[][] pts = smooth(ch, 3);
        Path2D tail = strip(pts[0], pts[1], 0.085, 0.02);
        g.setColor(c.hair);
        g.fill(tail);
        // 결 (밝은 선 하나)
        Path2D streak = new Path2D.Double();
        streak.moveTo(pts[0][1], pts[1][1]);
        for (int i = 2; i < pts[0].length - 2; i++) streak.lineTo(pts[0][i], pts[1][i]);
        g.setStroke(new BasicStroke(0.012f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c.hairLight);
        g.draw(streak);
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(tail);
        // 머리끈 (빨간 띠)
        double bx = ch.x[1] * 0.6 + ch.x[0] * 0.4, by = ch.y[1] * 0.6 + ch.y[0] * 0.4;
        g.setColor(new Color(0xd23c3c));
        g.fill(new Ellipse2D.Double(bx - 0.032, by - 0.032, 0.064, 0.064));
        g.setColor(OUTLINE);
        g.draw(new Ellipse2D.Double(bx - 0.032, by - 0.032, 0.064, 0.064));
    }

    private static void paintTuft(Graphics2D g, SpringChain ch, Palette c) {
        double[][] pts = smooth(ch, 3);
        Path2D tuft = strip(pts[0], pts[1], 0.03, 0.004);
        g.setColor(c.hair);
        g.fill(tuft);
        g.setStroke(THIN);
        g.setColor(OUTLINE);
        g.draw(tuft);
    }

    private static void paintRopeTail(Graphics2D g, SpringChain ch) {
        double[][] pts = smooth(ch, 3);
        Path2D rope = new Path2D.Double();
        rope.moveTo(pts[0][0], pts[1][0]);
        for (int i = 1; i < pts[0].length; i++) rope.lineTo(pts[0][i], pts[1][i]);
        g.setStroke(new BasicStroke(0.034f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE);
        g.draw(rope);
        g.setStroke(new BasicStroke(0.022f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(ROPE);
        g.draw(rope);
        // 꼰 자국
        g.setStroke(THIN);
        g.setColor(ROPE_DARK);
        for (int i = 1; i < pts[0].length; i += 2) {
            double dx = pts[0][i] - pts[0][i - 1], dy = pts[1][i] - pts[1][i - 1];
            double l = Math.max(1e-9, Math.hypot(dx, dy));
            double nx = -dy / l * 0.011, ny = dx / l * 0.011;
            g.draw(new Line2D.Double(pts[0][i] - nx - dx * 0.3, pts[1][i] - ny - dy * 0.3, pts[0][i] + nx, pts[1][i] + ny));
        }
        // 끝: 짚 술
        double tx = ch.tipX(), ty = ch.tipY();
        g.setStroke(new BasicStroke(0.008f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(ROPE);
        for (int k = -2; k <= 2; k++) {
            g.draw(new Line2D.Double(tx, ty, tx + k * 0.012, ty - 0.05 + Math.abs(k) * 0.006));
        }
        // 매달린 고추 하나
        int mid = ch.count / 2;
        paintPepper(g, ch.x[mid], ch.y[mid], 0.2);
    }

    // ==================================================================
    // 항아리 (몸 좌표)
    // ==================================================================

    /** 입구 안쪽(어둠)과 입구 뒤쪽 테두리 */
    private static void paintPotMouthBack(Graphics2D g) {
        double cx = CharacterRig.POT_CX, my = CharacterRig.POT_MOUTH_Y;
        double rx = CharacterRig.POT_MOUTH_HALF, ry = CharacterRig.POT_MOUTH_RY;
        g.setColor(POT_INSIDE);
        g.fill(new Ellipse2D.Double(cx - rx, my - ry, rx * 2, ry * 2));
        Path2D back = new Path2D.Double();
        arc(back, cx, my, rx, ry, Math.PI, 0, 14, true);
        g.setStroke(new BasicStroke(0.05f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE);
        g.draw(back);
        g.setStroke(new BasicStroke(0.032f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(POT_RIM.darker());
        g.draw(back);
    }

    /** 항아리 몸 모양: 윗변은 입구 타원의 앞쪽(아래) 반을 따라간다 → 몸통 아랫부분이 입구 안으로 들어간 것처럼 */
    static Path2D potShape() {
        double cx = CharacterRig.POT_CX, yb = CharacterRig.POT_BOTTOM, by = CharacterRig.POT_BELLY_Y;
        double my = CharacterRig.POT_MOUTH_Y, mw = CharacterRig.POT_MOUTH_HALF, bw = CharacterRig.POT_BELLY_HALF;
        double fb = CharacterRig.POT_FOOT_HALF;
        Path2D p = new Path2D.Double();
        arc(p, cx, my, mw, CharacterRig.POT_MOUTH_RY, 0, -Math.PI, 14, true); // 오른쪽 → 아래 → 왼쪽
        p.curveTo(cx - mw - 0.07, my - 0.07, cx - bw, by + 0.17, cx - bw, by);
        p.curveTo(cx - bw, by - 0.16, cx - fb - 0.09, yb + 0.02, cx - fb, yb);
        p.lineTo(cx + fb, yb);
        p.curveTo(cx + fb + 0.09, yb + 0.02, cx + bw, by - 0.16, cx + bw, by);
        p.curveTo(cx + bw, by + 0.17, cx + mw + 0.07, my - 0.07, cx + mw, my);
        p.closePath();
        return p;
    }

    private static void paintPotBody(Graphics2D g) {
        double cx = CharacterRig.POT_CX, my = CharacterRig.POT_MOUTH_Y, by = CharacterRig.POT_BELLY_Y;
        double yb = CharacterRig.POT_BOTTOM;
        Path2D pot = potShape();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - 0.1, by + 0.1), 0.42f,
                new float[]{0f, 0.55f, 1f}, new Color[]{POT_LIGHT, POT_MID, POT_DARK}));
        g.fill(pot);
        Shape oldClip = g.getClip();
        g.clip(pot);
        // 어깨 띠 (유약이 고인 밝은 줄) 와 아래 띠
        g.setStroke(new BasicStroke(0.014f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0xa87850));
        g.draw(arcPath(cx, my - 0.12, 0.235, 0.035, 0, -Math.PI, 16));
        g.setColor(new Color(0x2c170c));
        g.draw(arcPath(cx, yb + 0.1, 0.2, 0.03, 0, -Math.PI, 16));
        // 손가락으로 그은 물결 무늬 (옹기 무늬)
        Path2D wave = new Path2D.Double();
        for (int i = 0; i <= 24; i++) {
            double t = -Math.PI + Math.PI * i / 24.0;   // 왼쪽 → 오른쪽 (앞쪽 반)
            double x = cx + Math.cos(t) * 0.245;
            double y = by + 0.06 + Math.sin(t) * 0.03 + Math.sin(i * 1.3) * 0.022;
            if (i == 0) wave.moveTo(x, y);
            else wave.lineTo(x, y);
        }
        g.setStroke(new BasicStroke(0.013f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(POT_PATTERN);
        g.draw(wave);
        // 풀잎 무늬 세 줄기
        for (int k = -1; k <= 1; k++) {
            double x0 = cx + k * 0.1;
            Path2D leaf = new Path2D.Double();
            leaf.moveTo(x0 - 0.02, by - 0.17);
            leaf.curveTo(x0 - 0.03, by - 0.1, x0 + 0.04, by - 0.07, x0 + 0.05 * (k == 0 ? 1 : k), by - 0.01);
            g.draw(leaf);
        }
        // 빛 받는 면 (왼쪽 위)
        g.setColor(new Color(255, 236, 210, 46));
        g.fill(new Ellipse2D.Double(cx - 0.2, by - 0.1, 0.07, 0.24));
        g.setColor(new Color(255, 240, 220, 80));
        g.fill(new Ellipse2D.Double(cx - 0.175, by + 0.07, 0.025, 0.05));
        // 금 간 자국
        Path2D crack = new Path2D.Double();
        crack.moveTo(cx + 0.17, my - 0.16);
        crack.lineTo(cx + 0.2, my - 0.24);
        crack.lineTo(cx + 0.18, my - 0.3);
        crack.lineTo(cx + 0.22, my - 0.38);
        g.setStroke(new BasicStroke(0.009f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0x1c0e06));
        g.draw(crack);
        g.setClip(oldClip);
        // 윤곽
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(pot);
        // 입구 앞쪽 테두리 (두툼한 입술)
        Path2D front = arcPath(cx, my, CharacterRig.POT_MOUTH_HALF, CharacterRig.POT_MOUTH_RY, 0, -Math.PI, 14);
        g.setStroke(new BasicStroke(0.054f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE);
        g.draw(front);
        g.setStroke(new BasicStroke(0.036f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(POT_RIM);
        g.draw(front);
        g.setStroke(new BasicStroke(0.01f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0xc9976a));
        g.draw(arcPath(cx, my + 0.008, CharacterRig.POT_MOUTH_HALF - 0.01, CharacterRig.POT_MOUTH_RY, -0.35, -2.2, 10));
        // 목에 두른 금줄 (짚을 꼰 줄 + 고추·숯)
        double ry = my - 0.085, rrx = 0.205, rry = 0.035;
        Path2D rope = arcPath(cx, ry, rrx, rry, 0.15, -Math.PI - 0.15, 18);
        g.setStroke(new BasicStroke(0.04f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE);
        g.draw(rope);
        g.setStroke(new BasicStroke(0.028f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(ROPE);
        g.draw(rope);
        g.setStroke(THIN);
        g.setColor(ROPE_DARK);
        for (int i = 0; i <= 14; i++) {
            double t = 0.1 - (Math.PI + 0.2) * i / 14.0;
            double x = cx + Math.cos(t) * rrx, y = ry + Math.sin(t) * rry;
            g.draw(new Line2D.Double(x - 0.01, y - 0.012, x + 0.01, y + 0.012));
        }
        paintPepper(g, cx - 0.12, ry - 0.03, -0.25);
        paintPepper(g, cx + 0.03, ry - 0.036, 0.1);
        g.setColor(CHARCOAL);
        Path2D coal = new Path2D.Double();
        coal.moveTo(cx - 0.06, ry - 0.03);
        coal.lineTo(cx - 0.025, ry - 0.025);
        coal.lineTo(cx - 0.02, ry - 0.065);
        coal.lineTo(cx - 0.05, ry - 0.075);
        coal.lineTo(cx - 0.068, ry - 0.055);
        coal.closePath();
        g.fill(coal);
        // 매듭
        g.setColor(ROPE);
        g.fill(new Ellipse2D.Double(cx + 0.1, ry - 0.055, 0.045, 0.04));
        g.setStroke(THIN);
        g.setColor(OUTLINE);
        g.draw(new Ellipse2D.Double(cx + 0.1, ry - 0.055, 0.045, 0.04));
    }

    /** 말린 빨간 고추 (꼭지가 위, 끝이 아래) */
    private static void paintPepper(Graphics2D g, double x, double y, double tiltRad) {
        Graphics2D p = (Graphics2D) g.create();
        p.translate(x, y);
        p.rotate(tiltRad);
        Path2D body = new Path2D.Double();
        body.moveTo(-0.014, 0);
        body.curveTo(-0.018, -0.03, -0.008, -0.06, 0.004, -0.085);
        body.curveTo(0.012, -0.055, 0.018, -0.03, 0.014, 0);
        body.closePath();
        p.setColor(PEPPER);
        p.fill(body);
        p.setStroke(new BasicStroke(0.007f));
        p.setColor(new Color(0x4a0e0a));
        p.draw(body);
        p.setColor(new Color(0x3f6a2a));
        p.fill(new Ellipse2D.Double(-0.01, -0.006, 0.02, 0.014));
        p.dispose();
    }

    // ==================================================================
    // 몸통 (몸통 좌표)
    // ==================================================================

    private static void paintTorso(Graphics2D g, Palette c, boolean dad) {
        double sy = CharacterRig.SHOULDER_Y, ny = CharacterRig.NECK_Y, my = CharacterRig.POT_MOUTH_Y;
        Path2D torso = new Path2D.Double();
        torso.moveTo(-0.148, my - 0.07);
        torso.lineTo(-0.156, sy - 0.05);
        torso.quadTo(-0.175, sy + 0.035, -0.105, sy + 0.05);
        torso.lineTo(-0.045, ny - 0.004);
        torso.lineTo(0.045, ny - 0.004);
        torso.lineTo(0.105, sy + 0.05);
        torso.quadTo(0.175, sy + 0.035, 0.156, sy - 0.05);
        torso.lineTo(0.148, my - 0.07);
        torso.closePath();
        g.setColor(c.cloth);
        g.fill(torso);
        // 옆구리 그늘
        g.setColor(UiStyle.alpha(c.clothDark, 0.55));
        g.fill(new Ellipse2D.Double(0.07, my - 0.06, 0.1, 0.22));
        if (dad) {
            // 셔츠 깃 + 지퍼 + 가슴 주머니
            g.setColor(c.inner);
            Path2D collarL = new Path2D.Double();
            collarL.moveTo(-0.045, ny - 0.004);
            collarL.lineTo(-0.075, ny - 0.06);
            collarL.lineTo(-0.012, ny - 0.035);
            collarL.closePath();
            Path2D collarR = new Path2D.Double();
            collarR.moveTo(0.045, ny - 0.004);
            collarR.lineTo(0.075, ny - 0.06);
            collarR.lineTo(0.012, ny - 0.035);
            collarR.closePath();
            g.fill(collarL);
            g.fill(collarR);
            g.setStroke(THIN);
            g.setColor(c.clothDark);
            g.draw(new Line2D.Double(0, ny - 0.04, 0, my - 0.06));
            g.draw(new RoundRectangle2D.Double(-0.13, sy - 0.12, 0.07, 0.06, 0.015, 0.015));
            g.setColor(new Color(0xb0b6bc));
            g.fill(new Ellipse2D.Double(-0.008, sy - 0.03, 0.016, 0.016));
        } else {
            // 블라우스 V 자 + 카디건 단추
            Path2D v = new Path2D.Double();
            v.moveTo(-0.05, ny - 0.004);
            v.lineTo(0, my + 0.03);
            v.lineTo(0.05, ny - 0.004);
            v.closePath();
            g.setColor(c.inner);
            g.fill(v);
            g.setStroke(THIN);
            g.setColor(c.clothDark);
            g.draw(new Line2D.Double(-0.05, ny - 0.004, 0, my + 0.03));
            g.draw(new Line2D.Double(0.05, ny - 0.004, 0, my + 0.03));
            g.setColor(new Color(0xf3d9a8));
            g.fill(new Ellipse2D.Double(0.012, sy - 0.1, 0.018, 0.018));
            g.fill(new Ellipse2D.Double(0.006, sy - 0.17, 0.018, 0.018));
        }
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(torso);
        // 목
        g.setColor(SKIN_SHADE);
        g.fill(new RoundRectangle2D.Double(-0.034, ny - 0.02, 0.068, 0.1, 0.03, 0.03));
        // 목도리 감은 부분
        RoundRectangle2D wrap = new RoundRectangle2D.Double(-0.082, ny - 0.04, 0.164, 0.058, 0.05, 0.05);
        g.setColor(c.scarf);
        g.fill(wrap);
        g.setStroke(new BasicStroke(dad ? 0.018f : 0.01f));
        g.setColor(c.scarfStripe);
        g.draw(new Line2D.Double(-0.04, ny - 0.038, -0.03, ny + 0.016));
        g.draw(new Line2D.Double(0.03, ny - 0.038, 0.04, ny + 0.016));
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(wrap);
    }

    // ==================================================================
    // 머리 (머리 좌표)
    // ==================================================================

    private static void paintHead(Graphics2D g, CharacterAnimator a, Palette c, boolean dad) {
        double hy = CharacterRig.HEAD_Y, rx = CharacterRig.HEAD_RX, ry = CharacterRig.HEAD_RY;
        // 얼굴이 돌아간 각도: 머리를 공으로 보고, 얼굴 부위를 공 위의 "경도" 에 붙여 돌린다.
        // 화면 x = 반지름 · sin(경도 + yaw), 보이는 정도(깊이) = cos(경도 + yaw)
        double yaw = a.facing() * 1.0;
        double sinY = Math.sin(yaw), cosY = Math.cos(yaw);
        Ellipse2D headShape = new Ellipse2D.Double(-rx, hy - ry, rx * 2, ry * 2);
        double back = a.facing() >= 0 ? -1 : 1;

        // 엄마 뒷머리 덩어리 (머리 뒤로 내려오는 머리)
        if (!dad) {
            g.setColor(c.hair);
            g.fill(new Ellipse2D.Double(back * 0.025 - rx - 0.028, hy - ry * 1.02, rx * 2 + 0.056, ry * 1.95));
        }
        // 귀: 거의 정면이면 머리 양옆에 삐죽 (머리보다 먼저 그려 머리에 반쯤 가림)
        for (int s = -1; s <= 1; s += 2) {
            double lon = s * Math.PI / 2 + yaw;
            if (Math.cos(lon) < 0.25 && Math.cos(lon) > -0.3) paintEar(g, rx * Math.sin(lon), hy, c);
        }
        g.setColor(SKIN);
        g.fill(headShape);
        // 뒤통수 쪽 그늘 (머리 안에서만)
        Shape clip = g.getClip();
        g.clip(headShape);
        g.setColor(UiStyle.alpha(SKIN_SHADE, 0.5));
        g.fill(new Ellipse2D.Double(back * rx * 0.75 - 0.08, hy - ry - 0.02, 0.16, ry * 2 + 0.04));
        g.setClip(clip);

        // ---- 얼굴 ----
        double eyeLon = 0.33;
        double eyeY = hy + 0.005;
        boolean closed = a.eyesClosed();
        double fear = a.fear();
        for (int side = -1; side <= 1; side += 2) {
            double lon = side * eyeLon + yaw;
            double depth = Math.cos(lon);
            if (depth < 0.08) continue;
            double ex = rx * 0.97 * Math.sin(lon);
            double ew = 0.02 * (0.35 + 0.65 * depth), eh = 0.03 + 0.008 * fear;
            g.setColor(EYE);
            if (closed) {
                g.setStroke(new BasicStroke(0.011f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (a.wincing()) {
                    // 질끈 감은 눈: > < 모양
                    g.draw(new Line2D.Double(ex - side * ew, eyeY + 0.012, ex + side * ew * 0.6, eyeY));
                    g.draw(new Line2D.Double(ex + side * ew * 0.6, eyeY, ex - side * ew, eyeY - 0.012));
                } else {
                    Path2D lid = new Path2D.Double();
                    lid.moveTo(ex - ew, eyeY - 0.002);
                    lid.quadTo(ex, eyeY - 0.012, ex + ew, eyeY - 0.002);
                    g.draw(lid);
                }
            } else {
                g.fill(new Ellipse2D.Double(ex - ew / 2, eyeY - eh / 2, ew, eh));
                g.setColor(new Color(255, 255, 255, 210));
                g.fill(new Ellipse2D.Double(ex - ew * 0.05 + sinY * 0.003, eyeY + eh * 0.1, ew * 0.42, ew * 0.42));
            }
            // 눈썹: 안쪽 끝이 올라간 걱정스러운 눈썹 (무서우면 더 올라감)
            double inner = Math.sin(lon) > sinY ? -1 : 1; // 코(얼굴 가운데) 쪽 방향
            double by = eyeY + 0.04 + 0.012 * fear;
            g.setStroke(new BasicStroke(0.012f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(c.hair);
            g.draw(new Line2D.Double(ex - inner * 0.024 * depth, by - 0.002,
                    ex + inner * 0.018 * depth, by + 0.012 + 0.01 * fear));
            if (dad) {
                // 안경알
                double gr = 0.031;
                g.setStroke(new BasicStroke(0.009f));
                g.setColor(new Color(0x26221f));
                g.draw(new Ellipse2D.Double(ex - gr * depth, eyeY - gr * 0.9, gr * 2 * depth, gr * 1.8));
            } else if (depth > 0.4) {
                // 볼 홍조
                g.setColor(new Color(225, 120, 120, 55));
                g.fill(new Ellipse2D.Double(ex - 0.022, eyeY - 0.058, 0.044, 0.02));
            }
        }
        if (dad) {
            // 안경 다리(코 위) — 두 알이 다 보일 때만
            double la = -eyeLon + yaw, ra = eyeLon + yaw;
            if (Math.cos(la) > 0.08 && Math.cos(ra) > 0.08) {
                g.setStroke(new BasicStroke(0.008f));
                g.setColor(new Color(0x26221f));
                g.draw(new Line2D.Double(rx * 0.97 * Math.sin(la) + 0.031 * Math.cos(la), eyeY + 0.004,
                        rx * 0.97 * Math.sin(ra) - 0.031 * Math.cos(ra), eyeY + 0.004));
            }
            // 수염 자국 (턱, 머리 안에서만)
            clip = g.getClip();
            g.clip(headShape);
            g.setColor(new Color(70, 50, 45, 40));
            g.fill(new Ellipse2D.Double(sinY * 0.06 - 0.075, hy - ry - 0.03, 0.15, 0.085));
            g.setClip(clip);
        }
        // 코
        double nx = rx * 0.98 * sinY;
        g.setStroke(new BasicStroke(0.01f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(SKIN_SHADE.darker());
        double nd = Math.abs(sinY) > 0.25 ? Math.signum(sinY) : 0;
        if (nd != 0) {
            g.draw(new Line2D.Double(nx - nd * 0.004, eyeY - 0.012, nx + nd * 0.014, eyeY - 0.045));
            g.draw(new Line2D.Double(nx + nd * 0.014, eyeY - 0.045, nx - nd * 0.006, eyeY - 0.05));
        } else {
            g.draw(new Line2D.Double(nx - 0.008, eyeY - 0.048, nx + 0.008, eyeY - 0.048));
        }
        // 입: 평소엔 걱정스러운 굳은 입, 무서우면 벌어짐
        double mx = rx * 0.9 * sinY, mouthY = hy - 0.078;
        double mw = 0.022 * (0.45 + 0.55 * cosY);
        if (fear > 0.25) {
            double oh = 0.012 + 0.03 * fear;
            g.setColor(new Color(0x3a1010));
            g.fill(new Ellipse2D.Double(mx - mw * 0.8, mouthY - oh / 2, mw * 1.6, oh));
        } else {
            g.setStroke(new BasicStroke(0.01f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0x6a3a32));
            Path2D m = new Path2D.Double();
            m.moveTo(mx - mw, mouthY - 0.004);
            m.quadTo(mx, mouthY + 0.008, mx + mw, mouthY - 0.004);
            g.draw(m);
        }

        // ---- 머리카락 ----
        Area hair = hairArea(yaw, dad);
        g.setColor(c.hair);
        g.fill(hair);
        // 윤기 (정수리 쪽 밝은 곡선)
        clip = g.getClip();
        g.clip(hair);
        g.setStroke(new BasicStroke(0.014f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(UiStyle.alpha(c.hairLight, 0.95));
        g.draw(arcPath(-sinY * 0.03, hy + 0.01, rx * 0.78, ry * 0.88, 2.1, 1.2, 8));
        g.setClip(clip);
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(hair);
        // 짧은 머리(아빠)는 많이 돌아보면 귀가 머리카락 위로 보인다
        if (dad) {
            for (int s = -1; s <= 1; s += 2) {
                double lon = s * Math.PI / 2 + yaw;
                if (Math.cos(lon) >= 0.25) paintEar(g, rx * 0.9 * Math.sin(lon), hy, c);
            }
        }
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(headShape);
    }

    /**
     * 머리카락 모양 (머리 좌표). 머리를 공으로 보고 경도마다 "머리카락이 시작되는 높이(헤어라인)" 를 정한 뒤,
     * 보이는 반구(경도 + yaw 가 -90°~90°)만 화면에 옮겨 그 위쪽을 머리카락으로 칠한다.
     * 고개를 돌리면 헤어라인도 같이 돌아서 뒤통수가 머리카락으로 덮인다.
     */
    private static Area hairArea(double yaw, boolean dad) {
        double hy = CharacterRig.HEAD_Y, rx = CharacterRig.HEAD_RX, ry = CharacterRig.HEAD_RY;
        Path2D line = new Path2D.Double();
        int n = 28;
        for (int i = 0; i <= n; i++) {
            double v = -Math.PI / 2 + Math.PI * i / n;   // 화면에서 왼쪽 끝 → 오른쪽 끝
            double lon = v - yaw;                         // 그 자리의 얼굴 기준 경도
            double y = hairlineY(lon, dad, i);
            double x = (rx + 0.02) * Math.sin(v);
            if (i == 0) line.moveTo(x, y);
            else line.lineTo(x, y);
        }
        line.lineTo(rx + 0.05, hy + ry + 0.1);
        line.lineTo(-rx - 0.05, hy + ry + 0.1);
        line.closePath();
        Area hair = new Area(line);
        double grow = dad ? 0.014 : 0.024;
        hair.intersect(new Area(new Ellipse2D.Double(-rx - grow, hy - ry - 0.01, (rx + grow) * 2, ry * 2 + grow + 0.012)));
        return hair;
    }

    /** 경도 lon(0 = 얼굴 가운데, ±π = 뒤통수)에서 머리카락이 시작되는 높이 */
    private static double hairlineY(double lon, boolean dad, int i) {
        double hy = CharacterRig.HEAD_Y;
        double a = Math.abs(Math.IEEEremainder(lon, 2 * Math.PI));
        if (dad) {
            // 이마는 높게, 관자놀이에서 내려와 뒤통수는 목덜미까지. 앞머리는 삐죽삐죽
            double y = a < 1.1 ? hy + 0.075 - 0.03 * (a / 1.1)
                    : a < 1.9 ? hy + 0.045 - 0.075 * ((a - 1.1) / 0.8)
                    : hy - 0.03 - 0.05 * Math.min(1, (a - 1.9) / 0.8);
            if (a < 1.3) y += (i % 2 == 0 ? 0.012 : -0.008);
            return y;
        }
        // 엄마: 비스듬한 앞머리(이마 한쪽이 덮임), 양옆은 볼까지 덮는 긴 머리
        double s = Math.IEEEremainder(lon, 2 * Math.PI);
        if (a < 0.9) return hy + 0.06 - 0.045 * Math.max(-0.4, s);
        double edge = hy + 0.06 - 0.045 * Math.max(-0.4, Math.signum(s) * 0.9);
        if (a < 1.45) return edge + (hy - 0.09 - edge) * ((a - 0.9) / 0.55);
        return hy - 0.09 - 0.06 * Math.min(1, (a - 1.45) / 0.6);
    }

    private static void paintEar(Graphics2D g, double x, double hy, Palette c) {
        Ellipse2D ear = new Ellipse2D.Double(x - 0.022, hy - 0.04, 0.044, 0.06);
        g.setColor(SKIN);
        g.fill(ear);
        g.setStroke(THIN);
        g.setColor(OUTLINE);
        g.draw(ear);
    }

    // ==================================================================
    // 팔·손 (월드 좌표)
    // ==================================================================

    private static void paintArm(Graphics2D g, double sx, double sy, double ex, double ey, double hx, double hy, Palette c) {
        Path2D arm = new Path2D.Double();
        arm.moveTo(sx, sy);
        arm.lineTo(ex, ey);
        // 손목 바로 앞까지 (손이 덮는다)
        double fx = hx - (hx - ex) * 0.12, fy = hy - (hy - ey) * 0.12;
        arm.lineTo(fx, fy);
        g.setStroke(new BasicStroke(0.098f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE);
        g.draw(arm);
        g.setStroke(new BasicStroke(0.074f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c.cloth);
        g.draw(arm);
        // 소맷부리
        double cx = hx - (hx - ex) * 0.28, cy = hy - (hy - ey) * 0.28;
        g.setStroke(new BasicStroke(0.078f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        g.setColor(c.clothDark);
        g.draw(new Line2D.Double(cx, cy, fx, fy));
    }

    private static void paintHand(Graphics2D g, double x, double y, CharacterRig.Pose p) {
        double r = 0.044;
        Ellipse2D fist = new Ellipse2D.Double(x - r, y - r, r * 2, r * 2);
        g.setColor(SKIN);
        g.fill(fist);
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(fist);
        // 손가락 마디 (손잡이를 감싼 쪽)
        double nx = -p.dirY, ny = p.dirX;
        g.setStroke(THIN);
        g.setColor(SKIN_SHADE.darker());
        for (int k = -1; k <= 1; k++) {
            double ox = p.dirX * k * 0.016, oy = p.dirY * k * 0.016;
            g.draw(new Line2D.Double(x + ox + nx * 0.008, y + oy + ny * 0.008, x + ox + nx * 0.03, y + oy + ny * 0.03));
        }
    }

    // ==================================================================
    // 이름표 (화면 좌표)
    // ==================================================================

    /**
     * 이름표: 캐릭터 머리 위에 닉네임(역할)을 그린다. 화면 좌표로 그린다(변환 없는 Graphics2D).
     * 글자에 월드 변환을 걸면 뒤집히므로 CameraView.toScreen 으로 위치만 구한다.
     */
    public static void paintNameTag(Graphics2D g, CameraView cam, int w, int h, PlayerState s,
                                    String text, Color color, float alpha) {
        if (cam == null || s == null || text == null) return;
        Point2D.Double p = cam.toScreen(s.x(), s.y() + CharacterRig.HEAD_Y + CharacterRig.HEAD_RY + 0.32, w, h);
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

    // ==================================================================
    // 도형 도구
    // ==================================================================

    /**
     * 타원 둘레를 각도 a0 → a1 (라디안, 수학 방향: 0 = +x, 반시계 +, y 위쪽 +)로 점을 찍어 잇는다.
     * Arc2D 는 화면(y 아래 +) 기준이라 월드 좌표에서 위아래가 바뀌므로 이것을 쓴다.
     */
    static void arc(Path2D p, double cx, double cy, double rx, double ry, double a0, double a1, int steps, boolean move) {
        for (int i = 0; i <= steps; i++) {
            double t = a0 + (a1 - a0) * i / steps;
            double x = cx + Math.cos(t) * rx, y = cy + Math.sin(t) * ry;
            if (i == 0 && move) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
    }

    static Path2D arcPath(double cx, double cy, double rx, double ry, double a0, double a1, int steps) {
        Path2D p = new Path2D.Double();
        arc(p, cx, cy, rx, ry, a0, a1, steps, true);
        return p;
    }

    /** 사슬 점들을 Catmull-Rom 곡선으로 sub 배 촘촘하게 ([0]=x 배열, [1]=y 배열) */
    static double[][] smooth(SpringChain ch, int sub) {
        int n = ch.count;
        int m = (n - 1) * sub + 1;
        double[] xs = new double[m], ys = new double[m];
        int k = 0;
        for (int i = 0; i < n - 1; i++) {
            int i0 = Math.max(0, i - 1), i2 = i + 1, i3 = Math.min(n - 1, i + 2);
            for (int j = 0; j < sub; j++) {
                double t = j / (double) sub;
                xs[k] = catmull(ch.x[i0], ch.x[i], ch.x[i2], ch.x[i3], t);
                ys[k] = catmull(ch.y[i0], ch.y[i], ch.y[i2], ch.y[i3], t);
                k++;
            }
        }
        xs[k] = ch.x[n - 1];
        ys[k] = ch.y[n - 1];
        return new double[][]{xs, ys};
    }

    private static double catmull(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t, t3 = t2 * t;
        return 0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    /** 점들을 따라가는 띠 (폭이 w0 → w1 로 가늘어짐). 끝은 둥글게 */
    static Path2D strip(double[] xs, double[] ys, double w0, double w1) {
        int n = xs.length;
        double[] lx = new double[n], ly = new double[n], rx = new double[n], ry = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            double dx = xs[b] - xs[a], dy = ys[b] - ys[a];
            double l = Math.hypot(dx, dy);
            double nx = l > 1e-9 ? -dy / l : 0, ny = l > 1e-9 ? dx / l : 1;
            double w = (w0 + (w1 - w0) * i / Math.max(1, n - 1)) / 2;
            lx[i] = xs[i] + nx * w;
            ly[i] = ys[i] + ny * w;
            rx[i] = xs[i] - nx * w;
            ry[i] = ys[i] - ny * w;
        }
        Path2D p = new Path2D.Double();
        p.moveTo(lx[0], ly[0]);
        for (int i = 1; i < n; i++) p.lineTo(lx[i], ly[i]);
        // 끝을 둥글게
        double tx = xs[n - 1] + (xs[n - 1] - xs[Math.max(0, n - 2)]) * 0.5;
        double ty = ys[n - 1] + (ys[n - 1] - ys[Math.max(0, n - 2)]) * 0.5;
        p.quadTo(tx, ty, rx[n - 1], ry[n - 1]);
        for (int i = n - 2; i >= 0; i--) p.lineTo(rx[i], ry[i]);
        p.closePath();
        return p;
    }
}
