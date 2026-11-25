package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 박사가 만든 무서운 인형 4종을 그린다. 디자인·색은 Grok 에셋 팀의 프롬프트 문서(grok-prompts.md 3-6절)를
 * 기준으로 했고, 그림은 그 설명을 보고 Java2D 도형으로 직접 그렸다(이미지 파일 없음).
 *
 *   RABBIT    귀 찢어진 토끼   : 먼지 낀 회분홍 펠트(#9C8F93), 연분홍 귀 안쪽·배(#C98C96). 한쪽 귀는 실 몇 가닥에 매달려
 *                               늘어짐, 눈은 X 자로 꿰맴, 긴 바느질 웃음, 배의 터진 솔기로 흰 솜, 색 바랜 작은 분홍 조끼
 *   PORCELAIN 금 간 도자기 아기 : 분필 같은 흰 얼굴·손(#EDE6DA), 왼쪽 눈구멍은 비어 있고 거기서 거미줄 같은 금이 퍼짐,
 *                               오른쪽은 속눈썹 긴 파란 유리 눈(#7FA6C9), 작은 빨간 입술, 누렇게 바랜 레이스 보닛·드레스(#E9DFC6)
 *   SLICE     마스코트 "슬라이스": 황금빛 크러스트 색 삼각형 머리몸통(#E2B04A) + 위쪽 말린 크러스트, 페퍼로니 셋(#B8432F)
 *                               (둘은 눈인데 하나는 덜렁 매달림), 녹은 치즈 방울(#F2D27A), 커다란 고정된 웃음,
 *                               빨강·크림 줄무늬 스타킹(#A8423A / #E8DCC0), 더러운 흰 장갑(#E6E1D6). 동물이 아님
 *   ROLYPOLY  깨진 오뚝이     : 빨간 둥근 몸(#C8342B), 크림색 배(#F2E8D5), 바랜 금색 무늬, 웃는 얼굴인데 눈은 긁혀서 하얗게
 *                               벗겨짐, 머리에서 배까지 긴 금, 늘 한쪽으로 기울어 있음
 *
 * 실루엣이 서로 확 달라서(늘어진 귀 / 보닛 / 삼각형 / 빨간 공) 작게 보여도 구분된다. 피·잔혹 표현은 없다.
 * 원작 게임(FNAF 등)의 캐릭터 특징(갈색 곰, 중절모, 나비넥타이)은 쓰지 않았다.
 *
 * 좌표: 화면 좌표(px, y 아래 +). (cx, cy) = 몸 전체의 가운데, height = 머리(귀) 꼭대기 ~ 발끝.
 * 등반 화면의 추격 인형(DollChase), 연타 화면(MashOverlay), 컷신 그림(PushedArt)이 같이 쓴다.
 * 어둠 속에서도 보이도록 눈만 따로 그리는 drawEyes 가 있다(어둠을 덮은 뒤 한 번 더 그림).
 *
 * 담당: 연출·UI팀(그래픽)
 */
public final class CreepyDollArt {

    /** 인형 종류. 이름은 GameConfig.DOLL_KINDS 와 같다 (구간 1~4 순서) */
    public enum Kind {
        RABBIT(1.15), PORCELAIN(0.95), SLICE(1.6), ROLYPOLY(0.9);

        /** 등반 화면에서의 키 (m). 슬라이스는 사람 크기 탈이라 가장 크다 */
        public final double heightM;

        Kind(double heightM) {
            this.heightM = heightM;
        }

        /** DOLL 메시지의 종류 이름 → Kind. 모르는 이름이면 RABBIT */
        public static Kind of(String name) {
            if (name != null) {
                for (Kind k : values()) {
                    if (k.name().equalsIgnoreCase(name.trim())) return k;
                }
            }
            return RABBIT;
        }
    }

    /**
     * 자세 한 순간. 팔다리 각도는 "아래로 늘어뜨린 상태 = 0", 화면에서 + 면 끝이 왼쪽(-x)으로 간다.
     * (왼팔은 + 로 바깥·위로, 오른팔은 - 로 바깥·위로)
     *
     * @param armL  왼팔 각도 (rad)
     * @param armR  오른팔 각도 (rad)
     * @param legL  왼다리 각도 (rad)
     * @param legR  오른다리 각도 (rad)
     * @param bob   몸 전체 위아래 흔들림 (키에 대한 비율, - 면 위로)
     * @param tilt  몸 전체 기울기 (rad, + 면 시계 방향)
     * @param mouth 입 벌림 0(닫힘) ~ 1("우왁")
     */
    public record Pose(double armL, double armR, double legL, double legR, double bob, double tilt, double mouth) {

        /** 가만히 선 자세 (팔이 살짝 벌어져 축 늘어짐) */
        public static Pose stand() {
            return new Pose(0.35, -0.35, 0.06, -0.06, 0, 0, 0);
        }

        /** 기어오르는 자세. phase(rad)가 늘어나면 두 팔이 번갈아 위로 뻗고 다리가 번갈아 찬다 */
        public static Pose climb(double phase) {
            double s = Math.sin(phase);
            return new Pose(2.0 + 0.75 * s, -(2.0 - 0.75 * s), 0.30 - 0.45 * s, -(0.30 + 0.45 * s),
                    -0.025 * Math.abs(Math.cos(phase)), 0.07 * s, 0);
        }

        /** "우왁" 달려드는 자세. k = 0(시작) ~ 1(팔을 활짝 벌리고 입을 크게 벌림) */
        public static Pose lunge(double k) {
            double t = Math.max(0, Math.min(1, k));
            return new Pose(0.5 + 1.75 * t, -(0.5 + 1.75 * t), 0.15 + 0.3 * t, -(0.15 + 0.3 * t), -0.02 * t, 0, t);
        }
    }

    private static final Color OUTLINE = new Color(0x1a1210);
    private static final Color DARK = new Color(0x08070a);
    private static final Color STUFFING = new Color(0xeeeae0);

    // 토끼
    private static final Color FELT = new Color(0x9c8f93);
    private static final Color FELT_SHADE = new Color(0x7a6e72);
    private static final Color FELT_PINK = new Color(0xc98c96);
    private static final Color VEST = new Color(0xb47c87);
    private static final Color THREAD = new Color(0x1d1a1c);
    // 도자기 아기
    private static final Color PORCELAIN = new Color(0xede6da);
    private static final Color PORCELAIN_SHADE = new Color(0xc9c0b0);
    private static final Color LACE = new Color(0xe9dfc6);
    private static final Color LACE_SHADE = new Color(0xc8b994);
    private static final Color GLASS_BLUE = new Color(0x7fa6c9);
    private static final Color LIPS = new Color(0xb23a3a);
    private static final Color CRACK = new Color(0x2a2422);
    // 슬라이스
    private static final Color CRUST = new Color(0xe2b04a);
    private static final Color CRUST_DARK = new Color(0xb5823a);
    private static final Color CHEESE = new Color(0xf2d27a);
    private static final Color PEPPERONI = new Color(0xb8432f);
    private static final Color STRIPE_RED = new Color(0xa8423a);
    private static final Color STRIPE_CREAM = new Color(0xe8dcc0);
    private static final Color GLOVE = new Color(0xe6e1d6);
    // 오뚝이
    private static final Color ROLY_RED = new Color(0xc8342b);
    private static final Color ROLY_RED_DARK = new Color(0x8a2019);
    private static final Color ROLY_CREAM = new Color(0xf2e8d5);
    private static final Color ROLY_GOLD = new Color(0xb89a4e);

    /** 오뚝이는 늘 이만큼 기울어 있다 (rad) */
    private static final double ROLY_LEAN = 0.26;

    private CreepyDollArt() {
    }

    /**
     * 인형 전체를 그린다.
     *
     * @param kind    종류
     * @param cx      몸 전체 가운데 x (px)
     * @param cy      몸 전체 가운데 y (px)
     * @param height  꼭대기 ~ 발끝 높이 (px)
     * @param light   밝기 0(실루엣) ~ 1(환한 빛)
     * @param eyeGlow 눈 빛 0 ~ 1
     * @param pose    자세
     */
    public static void draw(Graphics2D g0, Kind kind, double cx, double cy, double height,
                            double light, double eyeGlow, Pose pose) {
        Graphics2D g = frame(g0, kind, cx, cy, height, pose);
        try {
            double H = height;
            switch (kind) {
                case RABBIT -> rabbit(g, H, light, pose);
                case PORCELAIN -> porcelain(g, H, light, pose);
                case SLICE -> slice(g, H, light, pose);
                case ROLYPOLY -> rolyPoly(g, H, light, pose);
            }
            eyes(g, kind, H, eyeGlow, light, pose);
        } finally {
            g.dispose();
        }
    }

    /**
     * 눈만 그린다 (어둠을 덮은 뒤 한 번 더 그려서 어둠 속에서도 빛나는 눈이 보이게). 위치·자세는 draw 와 같게 맞춘다.
     */
    public static void drawEyes(Graphics2D g0, Kind kind, double cx, double cy, double height, double eyeGlow, Pose pose) {
        if (eyeGlow <= 0.01) return;
        Graphics2D g = frame(g0, kind, cx, cy, height, pose);
        try {
            eyes(g, kind, height, eyeGlow, -1, pose);
        } finally {
            g.dispose();
        }
    }

    /** 몸 가운데로 옮기고 흔들림·기울기를 건 그리기 도구 (가운데 원점, y 아래 +) */
    private static Graphics2D frame(Graphics2D g0, Kind kind, double cx, double cy, double height, Pose pose) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        g.translate(cx, cy + pose.bob() * height);
        double tilt = pose.tilt() + (kind == Kind.ROLYPOLY ? ROLY_LEAN : 0);
        // 오뚝이는 바닥을 축으로 기운다 (둥근 바닥이 땅에 닿은 채 흔들리는 느낌)
        if (kind == Kind.ROLYPOLY) g.rotate(tilt, 0, height * 0.42);
        else g.rotate(tilt);
        return g;
    }

    // ==================================================================
    // ① 귀 찢어진 토끼
    // ==================================================================

    private static void rabbit(Graphics2D g, double H, double light, Pose p) {
        double line = Math.max(1, H * 0.009);
        double headY = -0.09 * H, headRx = 0.17 * H, headRy = 0.15 * H;
        double bodyTop = 0.03 * H, bodyH = 0.31 * H, bodyW = 0.34 * H;

        // 다리 (뒤)
        double legLen = 0.5 * H - (bodyTop + bodyH) + 0.05 * H;
        Point2D fl = limb(g, -0.085 * H, bodyTop + bodyH - 0.06 * H, legLen, 0.11 * H, p.legL(), c(FELT_SHADE, light), line);
        Point2D fr = limb(g, 0.085 * H, bodyTop + bodyH - 0.06 * H, legLen, 0.11 * H, p.legR(), c(FELT_SHADE, light), line);
        paw(g, fl, 0.075 * H, c(FELT, light), c(FELT_PINK, light), line);
        paw(g, fr, 0.075 * H, c(FELT, light), c(FELT_PINK, light), line);

        // 팔 (몸 뒤에서 나옴)
        Point2D hl = limb(g, -0.15 * H, bodyTop + 0.05 * H, 0.25 * H, 0.085 * H, p.armL(), c(FELT, light), line);
        Point2D hr = limb(g, 0.15 * H, bodyTop + 0.05 * H, 0.25 * H, 0.085 * H, p.armR(), c(FELT, light), line);
        paw(g, hl, 0.055 * H, c(FELT, light), null, line);
        paw(g, hr, 0.055 * H, c(FELT, light), null, line);

        // 몸통 (펠트) + 연분홍 배 + 터진 솔기
        Shape body = new RoundRectangle2D.Double(-bodyW / 2, bodyTop, bodyW, bodyH, bodyW * 0.7, bodyW * 0.7);
        g.setColor(c(FELT, light));
        g.fill(body);
        Graphics2D gb = (Graphics2D) g.create();
        gb.clip(body);
        gb.setColor(c(FELT_PINK, light));
        gb.fill(new Ellipse2D.Double(-bodyW * 0.3, bodyTop + bodyH * 0.3, bodyW * 0.6, bodyH * 0.75));
        // 작은 분홍 조끼 (색 바램, 가운데가 벌어져 배가 보임)
        gb.setColor(c(VEST, light * 0.9));
        Path2D vestL = new Path2D.Double();
        vestL.moveTo(-bodyW / 2, bodyTop);
        vestL.lineTo(-bodyW * 0.08, bodyTop);
        vestL.lineTo(-bodyW * 0.16, bodyTop + bodyH * 0.55);
        vestL.lineTo(-bodyW / 2, bodyTop + bodyH * 0.62);
        vestL.closePath();
        gb.fill(vestL);
        gb.fill(AffineTransform.getScaleInstance(-1, 1).createTransformedShape(vestL));
        gb.setColor(c(OUTLINE, light));
        gb.setStroke(new BasicStroke((float) (line * 0.8)));
        gb.draw(vestL);
        gb.draw(AffineTransform.getScaleInstance(-1, 1).createTransformedShape(vestL));
        // 조끼 단추
        gb.setColor(c(new Color(0x5a4048), light));
        gb.fill(new Ellipse2D.Double(-bodyW * 0.2, bodyTop + bodyH * 0.18, H * 0.022, H * 0.022));
        gb.fill(new Ellipse2D.Double(-bodyW * 0.22, bodyTop + bodyH * 0.36, H * 0.022, H * 0.022));
        gb.dispose();
        // 배의 터진 솔기 + 비어져 나온 솜
        double sx = bodyW * 0.04, sy0 = bodyTop + bodyH * 0.42, sy1 = bodyTop + bodyH * 0.9;
        g.setColor(c(STUFFING, light));
        for (int i = 0; i < 4; i++) {
            double yy = sy0 + (sy1 - sy0) * (0.15 + i * 0.22);
            double rr = H * (0.028 + (i % 2) * 0.012);
            g.fill(new Ellipse2D.Double(sx - rr + (i % 2 == 0 ? H * 0.01 : -H * 0.012), yy - rr, rr * 2, rr * 1.8));
        }
        g.setColor(c(THREAD, light));
        g.setStroke(new BasicStroke((float) line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D seam = new Path2D.Double();
        seam.moveTo(sx - H * 0.03, sy0);
        seam.lineTo(sx - H * 0.045, (sy0 + sy1) / 2);
        seam.lineTo(sx - H * 0.03, sy1);
        g.draw(seam);
        Path2D seam2 = new Path2D.Double();
        seam2.moveTo(sx + H * 0.035, sy0);
        seam2.lineTo(sx + H * 0.05, (sy0 + sy1) / 2);
        seam2.lineTo(sx + H * 0.035, sy1);
        g.draw(seam2);
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.2f));
        g.draw(body);

        // 귀: 서 있는 귀(화면 오른쪽) + 찢어져 실에 매달린 귀(화면 왼쪽)
        Graphics2D ge = (Graphics2D) g.create();
        ge.rotate(0.12, 0.07 * H, headY - headRy * 0.8);
        Shape ear = new Ellipse2D.Double(0.07 * H - 0.05 * H, -0.5 * H, 0.10 * H, 0.34 * H);
        ge.setColor(c(FELT, light));
        ge.fill(ear);
        ge.setColor(c(FELT_PINK, light));
        ge.fill(new Ellipse2D.Double(0.07 * H - 0.025 * H, -0.47 * H, 0.05 * H, 0.26 * H));
        ge.setColor(c(OUTLINE, light));
        ge.setStroke(new BasicStroke((float) line));
        ge.draw(ear);
        ge.dispose();
        // 찢어진 귀 뿌리 (톱니 모양)
        double rx = -0.075 * H, ry = headY - headRy * 0.85;
        Path2D stub = new Path2D.Double();
        stub.moveTo(rx - 0.045 * H, ry + 0.03 * H);
        stub.lineTo(rx - 0.05 * H, ry - 0.07 * H);
        stub.lineTo(rx - 0.025 * H, ry - 0.05 * H);
        stub.lineTo(rx - 0.008 * H, ry - 0.09 * H);
        stub.lineTo(rx + 0.012 * H, ry - 0.055 * H);
        stub.lineTo(rx + 0.04 * H, ry - 0.075 * H);
        stub.lineTo(rx + 0.04 * H, ry + 0.03 * H);
        stub.closePath();
        g.setColor(c(FELT, light));
        g.fill(stub);
        g.setColor(c(OUTLINE, light));
        g.draw(stub);
        // 늘어진 귀 조각 (팔 흔들림에 맞춰 살짝 흔들림)
        double sway = 0.12 * Math.sin(p.armL() * 2.3);
        double ex = -0.22 * H, ey = headY + 0.02 * H;
        Graphics2D gh = (Graphics2D) g.create();
        gh.rotate(-0.28 + sway, ex, ey - 0.12 * H);
        Shape hang = new Ellipse2D.Double(ex - 0.045 * H, ey - 0.12 * H, 0.09 * H, 0.28 * H);
        gh.setColor(c(FELT_SHADE, light));
        gh.fill(hang);
        gh.setColor(c(FELT_PINK, light * 0.85));
        gh.fill(new Ellipse2D.Double(ex - 0.02 * H, ey - 0.08 * H, 0.04 * H, 0.2 * H));
        gh.setColor(c(OUTLINE, light));
        gh.setStroke(new BasicStroke((float) line));
        gh.draw(hang);
        gh.dispose();
        // 매달린 실 몇 가닥 (뿌리 → 늘어진 조각의 윗끝. 윗끝은 돌리는 축과 거의 같은 자리)
        double topX = ex, topY = ey - 0.115 * H;
        g.setColor(c(new Color(0x4a4044), light));
        g.setStroke(new BasicStroke((float) (line * 0.7)));
        for (int i = 0; i < 3; i++) {
            double ox = rx - 0.035 * H + i * 0.02 * H;
            g.draw(new QuadCurve2D.Double(ox, ry - 0.03 * H, ox - 0.05 * H, (ry + topY) / 2,
                    topX + (i - 1) * 0.012 * H, topY));
        }

        // 머리 (살짝 납작한 펠트 공)
        Shape head = new Ellipse2D.Double(-headRx, headY - headRy, headRx * 2, headRy * 2);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-headRx * 0.3, headY - headRy * 0.4), (float) (headRx * 1.5),
                new float[]{0f, 1f}, new Color[]{c(FELT, light), c(FELT_SHADE, light)}));
        g.fill(head);
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.2f));
        g.draw(head);
        // 코 (연분홍 세모)
        Path2D nose = new Path2D.Double();
        nose.moveTo(-0.018 * H, headY + 0.005 * H);
        nose.lineTo(0.018 * H, headY + 0.005 * H);
        nose.lineTo(0, headY + 0.03 * H);
        nose.closePath();
        g.setColor(c(FELT_PINK, light));
        g.fill(nose);
        // 긴 바느질 웃음 (입 벌림이면 실이 뜯어져 검게 벌어짐)
        double my = headY + 0.06 * H;
        if (p.mouth() > 0.05) {
            Path2D gap = new Path2D.Double();
            gap.moveTo(-0.13 * H, my - 0.02 * H);
            gap.quadTo(0, my + 0.03 * H, 0.13 * H, my - 0.025 * H);
            gap.quadTo(0, my + 0.03 * H + 0.09 * H * p.mouth(), -0.13 * H, my - 0.02 * H);
            gap.closePath();
            g.setColor(c(new Color(0x120808), Math.max(light, 0.6)));
            g.fill(gap);
        }
        g.setColor(c(THREAD, light));
        g.setStroke(new BasicStroke((float) (line * 1.1), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(-0.13 * H, my - 0.02 * H, 0, my + 0.03 * H, 0.13 * H, my - 0.025 * H));
        for (int i = 0; i < 7; i++) {
            double t = (i + 0.5) / 7.0;
            double x = -0.13 * H + 0.26 * H * t;
            double y = (1 - t) * (1 - t) * (my - 0.02 * H) + 2 * (1 - t) * t * (my + 0.03 * H) + t * t * (my - 0.025 * H);
            g.draw(new Line2D.Double(x - 0.008 * H, y - 0.018 * H, x + 0.008 * H, y + 0.018 * H));
        }
    }

    // ==================================================================
    // ② 금 간 도자기 아기
    // ==================================================================

    private static void porcelain(Graphics2D g, double H, double light, Pose p) {
        double line = Math.max(1, H * 0.009);
        double faceY = -0.23 * H, faceR = 0.165 * H;
        double shoulderY = -0.05 * H, hemY = 0.42 * H;

        // 발 (드레스 아래로 살짝, 다리 흔들림에 맞춰 앞뒤로)
        for (int s = -1; s <= 1; s += 2) {
            double ang = s < 0 ? p.legL() : p.legR();
            double fx = s * 0.07 * H - Math.sin(ang) * 0.06 * H, fy = 0.465 * H - Math.abs(Math.sin(ang)) * 0.02 * H;
            g.setColor(c(PORCELAIN_SHADE, light));
            g.fill(new Ellipse2D.Double(fx - 0.04 * H, fy - 0.03 * H, 0.08 * H, 0.06 * H));
            g.setColor(c(OUTLINE, light));
            g.setStroke(new BasicStroke((float) line * 0.8f));
            g.draw(new Ellipse2D.Double(fx - 0.04 * H, fy - 0.03 * H, 0.08 * H, 0.06 * H));
        }

        // 팔: 부푼 소매 + 도자기 손
        Point2D hl = limb(g, -0.1 * H, shoulderY + 0.02 * H, 0.22 * H, 0.08 * H, p.armL(), c(LACE_SHADE, light), line);
        Point2D hr = limb(g, 0.1 * H, shoulderY + 0.02 * H, 0.22 * H, 0.08 * H, p.armR(), c(LACE_SHADE, light), line);
        for (Point2D h : new Point2D[]{hl, hr}) {
            g.setColor(c(PORCELAIN, light));
            g.fill(new Ellipse2D.Double(h.getX() - 0.035 * H, h.getY() - 0.035 * H, 0.07 * H, 0.07 * H));
            g.setColor(c(OUTLINE, light));
            g.setStroke(new BasicStroke((float) line * 0.8f));
            g.draw(new Ellipse2D.Double(h.getX() - 0.035 * H, h.getY() - 0.035 * H, 0.07 * H, 0.07 * H));
        }

        // 긴 레이스 드레스 (아래로 퍼짐, 세로 주름, 물결 밑단)
        Path2D gown = new Path2D.Double();
        gown.moveTo(-0.11 * H, shoulderY);
        gown.quadTo(-0.13 * H, 0.15 * H, -0.23 * H, hemY);
        int sc = 7;
        for (int i = 0; i < sc; i++) {
            double x0 = -0.23 * H + 0.46 * H * i / sc, x1 = -0.23 * H + 0.46 * H * (i + 1) / sc;
            gown.quadTo((x0 + x1) / 2, hemY + 0.04 * H, x1, hemY);
        }
        gown.quadTo(0.13 * H, 0.15 * H, 0.11 * H, shoulderY);
        gown.closePath();
        g.setColor(c(LACE, light));
        g.fill(gown);
        Graphics2D gg = (Graphics2D) g.create();
        gg.clip(gown);
        gg.setColor(c(LACE_SHADE, light));
        gg.setStroke(new BasicStroke((float) line * 0.8f));
        for (int i = -3; i <= 3; i++) {
            gg.draw(new Line2D.Double(i * 0.018 * H, shoulderY + 0.08 * H, i * 0.06 * H, hemY + 0.02 * H));
        }
        // 누렇게 바랜 얼룩
        gg.setColor(UiStyle.alpha(c(new Color(0xa8946a), light), 0.35));
        gg.fill(new Ellipse2D.Double(-0.15 * H, 0.25 * H, 0.12 * H, 0.08 * H));
        gg.fill(new Ellipse2D.Double(0.06 * H, 0.1 * H, 0.07 * H, 0.1 * H));
        // 밑단 레이스 구멍 줄
        gg.setColor(c(LACE_SHADE, light));
        for (int i = 0; i < 12; i++) {
            double x = -0.21 * H + 0.42 * H * i / 11;
            gg.fill(new Ellipse2D.Double(x - 0.008 * H, hemY - 0.035 * H, 0.016 * H, 0.016 * H));
        }
        gg.dispose();
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.1f));
        g.draw(gown);

        // 보닛 (머리 뒤 큰 원 + 주름 테두리)
        double bonR = 0.215 * H, bonY = faceY - 0.015 * H;
        Path2D frill = new Path2D.Double();
        int n = 16;
        for (int i = 0; i <= n; i++) {
            double a = Math.PI * 2 * i / n;
            double rr = bonR * (i % 2 == 0 ? 1.0 : 0.9);
            double x = Math.cos(a) * rr, y = bonY + Math.sin(a) * rr;
            if (i == 0) frill.moveTo(x, y);
            else frill.lineTo(x, y);
        }
        frill.closePath();
        g.setColor(c(LACE, light));
        g.fill(frill);
        g.setColor(c(LACE_SHADE, light));
        g.fill(new Ellipse2D.Double(-bonR * 0.82, bonY - bonR * 0.82, bonR * 1.64, bonR * 1.64));
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(frill);
        // 턱 밑 리본 끈
        g.setColor(c(LACE_SHADE, light));
        g.setStroke(new BasicStroke((float) (line * 2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(-0.1 * H, faceY + 0.12 * H, -0.06 * H, faceY + 0.2 * H, -0.03 * H, faceY + 0.17 * H));
        g.draw(new QuadCurve2D.Double(0.1 * H, faceY + 0.12 * H, 0.06 * H, faceY + 0.2 * H, 0.03 * H, faceY + 0.17 * H));

        // 얼굴 (분필 같은 흰 도자기)
        Shape face = new Ellipse2D.Double(-faceR, faceY - faceR, faceR * 2, faceR * 2.02);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-faceR * 0.3, faceY - faceR * 0.35), (float) (faceR * 1.5),
                new float[]{0f, 1f}, new Color[]{c(PORCELAIN, light), c(PORCELAIN_SHADE, light)}));
        g.fill(face);
        // 볼 홍조 (색 바램)
        g.setColor(UiStyle.alpha(c(new Color(0xd99a9a), light), 0.45));
        g.fill(new Ellipse2D.Double(-0.13 * H, faceY + 0.03 * H, 0.06 * H, 0.035 * H));
        g.fill(new Ellipse2D.Double(0.07 * H, faceY + 0.03 * H, 0.06 * H, 0.035 * H));
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.1f));
        g.draw(face);

        // 빈 왼쪽 눈구멍(화면 오른쪽) + 거기서 퍼진 거미줄 금
        double sx = 0.065 * H, sy = faceY - 0.015 * H;
        g.setColor(c(CRACK, light));
        g.setStroke(new BasicStroke((float) (line * 0.75), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double[][] cracks = {{0.3, 0.11, 0.05}, {-0.5, 0.1, -0.04}, {1.2, 0.13, 0.04}, {2.2, 0.08, -0.03}, {-1.4, 0.12, 0.03}, {0.8, 0.09, -0.05}};
        for (double[] cr : cracks) {
            double a = cr[0], len = cr[1] * H;
            double mx = sx + Math.cos(a) * len * 0.5 + cr[2] * H * 0.3, myy = sy + Math.sin(a) * len * 0.5;
            Path2D crk = new Path2D.Double();
            crk.moveTo(sx + Math.cos(a) * 0.025 * H, sy + Math.sin(a) * 0.02 * H);
            crk.lineTo(mx, myy);
            crk.lineTo(sx + Math.cos(a + 0.25) * len, sy + Math.sin(a + 0.25) * len);
            g.draw(crk);
            g.draw(new Line2D.Double(mx, myy, mx + Math.cos(a - 0.9) * len * 0.35, myy + Math.sin(a - 0.9) * len * 0.35));
        }
        g.setColor(c(new Color(0x050404), Math.max(0.4, light)));
        g.fill(new Ellipse2D.Double(sx - 0.03 * H, sy - 0.024 * H, 0.06 * H, 0.05 * H));

        // 입술: 작은 빨간 칠 (입 벌림이면 검은 동그라미)
        double ly = faceY + 0.085 * H;
        if (p.mouth() > 0.05) {
            double r = 0.025 * H + 0.03 * H * p.mouth();
            g.setColor(c(LIPS, light));
            g.fill(new Ellipse2D.Double(-r * 1.1, ly - r * 0.8, r * 2.2, r * 2));
            g.setColor(c(new Color(0x100606), Math.max(light, 0.6)));
            g.fill(new Ellipse2D.Double(-r * 0.8, ly - r * 0.5, r * 1.6, r * 1.5));
        } else {
            Path2D lips = new Path2D.Double();
            lips.moveTo(-0.025 * H, ly);
            lips.quadTo(-0.012 * H, ly - 0.014 * H, 0, ly - 0.004 * H);
            lips.quadTo(0.012 * H, ly - 0.014 * H, 0.025 * H, ly);
            lips.quadTo(0, ly + 0.02 * H, -0.025 * H, ly);
            lips.closePath();
            g.setColor(c(LIPS, light));
            g.fill(lips);
        }
    }

    // ==================================================================
    // ③ 피자 조각 마스코트 "슬라이스"
    // ==================================================================

    private static void slice(Graphics2D g, double H, double light, Pose p) {
        double line = Math.max(1, H * 0.007);
        double top = -0.43 * H, halfW = 0.30 * H, tipY = 0.30 * H;

        // 다리: 빨강·크림 줄무늬 스타킹 + 짧은 신발
        for (int s = -1; s <= 1; s += 2) {
            double ang = s < 0 ? p.legL() : p.legR();
            double lx = s * 0.065 * H, ly = 0.2 * H, len = 0.27 * H, wid = 0.075 * H;
            Graphics2D gl = (Graphics2D) g.create();
            gl.rotate(ang, lx, ly);
            Shape leg = new RoundRectangle2D.Double(lx - wid / 2, ly, wid, len, wid, wid);
            gl.setColor(c(STRIPE_CREAM, light));
            gl.fill(leg);
            gl.clip(leg);
            gl.setColor(c(STRIPE_RED, light));
            for (double y = ly; y < ly + len; y += 0.05 * H) gl.fill(new Rectangle2D.Double(lx - wid, y, wid * 2, 0.025 * H));
            gl.setClip(null);
            gl.setColor(c(OUTLINE, light));
            gl.setStroke(new BasicStroke((float) line));
            gl.draw(leg);
            gl.setColor(c(new Color(0x3a2418), light));
            Shape shoe = new Ellipse2D.Double(lx - wid * 0.9 + s * wid * 0.3, ly + len - wid * 0.4, wid * 1.8, wid * 0.9);
            gl.fill(shoe);
            gl.setColor(c(OUTLINE, light));
            gl.draw(shoe);
            gl.dispose();
        }

        // 팔 + 더러운 흰 만화 장갑
        Point2D hl = limb(g, -0.2 * H, top + 0.18 * H, 0.24 * H, 0.07 * H, p.armL(), c(CRUST_DARK, light), line);
        Point2D hr = limb(g, 0.2 * H, top + 0.18 * H, 0.24 * H, 0.07 * H, p.armR(), c(CRUST_DARK, light), line);
        glove(g, hl, 0.06 * H, light, line);
        glove(g, hr, 0.06 * H, light, line);

        // 삼각형 머리몸통 (크러스트 색)
        Path2D tri = new Path2D.Double();
        tri.moveTo(-halfW, top + 0.04 * H);
        tri.lineTo(halfW, top + 0.04 * H);
        tri.quadTo(halfW * 0.5, (top + tipY) / 2 + 0.06 * H, 0.012 * H, tipY);
        tri.quadTo(-0.012 * H, tipY + 0.01 * H, -0.012 * H, tipY);
        tri.quadTo(-halfW * 0.5, (top + tipY) / 2 + 0.06 * H, -halfW, top + 0.04 * H);
        tri.closePath();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-0.06 * H, top + 0.12 * H), (float) (0.5 * H),
                new float[]{0f, 1f}, new Color[]{c(CRUST, light), c(CRUST_DARK, light)}));
        g.fill(tri);
        // 녹은 치즈: 위쪽 띠 + 옆으로 흘러내린 방울
        Graphics2D gc = (Graphics2D) g.create();
        gc.clip(tri);
        Path2D cheese = new Path2D.Double();
        cheese.moveTo(-halfW * 1.1, top);
        cheese.lineTo(halfW * 1.1, top);
        double[][] drips = {{0.92, 0.2}, {0.72, 0.07}, {0.5, 0.13}, {0.22, 0.05}, {-0.08, 0.1}, {-0.38, 0.06}, {-0.62, 0.17}, {-0.88, 0.09}};
        cheese.lineTo(halfW * 1.1, top + 0.08 * H);
        for (double[] d : drips) {
            double x = d[0] * halfW, len = d[1] * H;
            cheese.lineTo(x + 0.03 * H, top + 0.08 * H);
            cheese.quadTo(x + 0.03 * H, top + 0.08 * H + len, x, top + 0.09 * H + len);
            cheese.quadTo(x - 0.03 * H, top + 0.08 * H + len, x - 0.03 * H, top + 0.08 * H);
        }
        cheese.lineTo(-halfW * 1.1, top + 0.08 * H);
        cheese.closePath();
        gc.setColor(c(CHEESE, light));
        gc.fill(cheese);
        // 얼룩·탄 자국
        gc.setColor(UiStyle.alpha(c(new Color(0x6a4a20), light), 0.35));
        gc.fill(new Ellipse2D.Double(0.06 * H, 0.0, 0.08 * H, 0.05 * H));
        gc.fill(new Ellipse2D.Double(-0.17 * H, -0.05 * H, 0.05 * H, 0.04 * H));
        gc.dispose();
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.3f));
        g.draw(tri);

        // 위쪽 말린 크러스트
        Shape crust = new RoundRectangle2D.Double(-halfW * 1.04, top - 0.05 * H, halfW * 2.08, 0.11 * H, 0.1 * H, 0.1 * H);
        g.setPaint(new java.awt.GradientPaint(0, (float) (top - 0.05 * H), c(new Color(0xd8a04c), light),
                0, (float) (top + 0.06 * H), c(new Color(0x8e5e26), light)));
        g.fill(crust);
        g.setColor(c(new Color(0xf0c878), light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(new Line2D.Double(-halfW * 0.9, top - 0.025 * H, halfW * 0.9, top - 0.025 * H));
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.3f));
        g.draw(crust);

        // 페퍼로니: 왼쪽 눈 / 덜렁 매달린 오른쪽 눈 / 아래 하나
        double eyeY = top + 0.17 * H, er = 0.06 * H;
        pepperoni(g, -0.11 * H, eyeY, er, light, line);
        // 오른쪽 눈이 있던 자리 (빈 자국) + 치즈 실에 매달린 눈
        g.setColor(c(new Color(0xc89640), light));
        g.fill(new Ellipse2D.Double(0.11 * H - er * 0.9, eyeY - er * 0.9, er * 1.8, er * 1.8));
        double hx = 0.2 * H + Math.sin(p.armR() * 3) * 0.012 * H, hy = eyeY + 0.15 * H;
        g.setColor(c(CHEESE, light));
        g.setStroke(new BasicStroke((float) (line * 1.6), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(0.11 * H, eyeY, 0.2 * H, eyeY + 0.03 * H, hx, hy - er * 0.8));
        pepperoni(g, hx, hy, er * 0.95, light, line);
        pepperoni(g, 0.0, 0.11 * H, 0.045 * H, light, line);

        // 커다란 고정된 웃음 (그려 넣은 입, 벌리면 더 크게)
        double my = top + 0.31 * H, mw = 0.16 * H;
        double open = 0.05 * H + 0.06 * H * p.mouth();
        Path2D grin = new Path2D.Double();
        grin.moveTo(-mw, my - 0.02 * H);
        grin.quadTo(0, my + 0.02 * H, mw, my - 0.025 * H);
        grin.quadTo(mw * 0.6, my + open + 0.03 * H, 0, my + open + 0.035 * H);
        grin.quadTo(-mw * 0.6, my + open + 0.03 * H, -mw, my - 0.02 * H);
        grin.closePath();
        g.setColor(c(new Color(0x1a0b08), Math.max(0.5, light)));
        g.fill(grin);
        Graphics2D gt = (Graphics2D) g.create();
        gt.clip(grin);
        gt.setColor(c(new Color(0xf2ead8), light));
        for (int i = 0; i < 8; i++) {
            double x = -mw + 2 * mw * (i + 0.15) / 8;
            gt.fill(new Rectangle2D.Double(x, my - 0.04 * H, 2 * mw / 8 * 0.75, 0.05 * H));
        }
        gt.dispose();
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(grin);
    }

    private static void pepperoni(Graphics2D g, double x, double y, double r, double light, double line) {
        g.setColor(c(PEPPERONI, light));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        g.setColor(c(new Color(0x8a2c1e), light));
        g.fill(new Ellipse2D.Double(x - r * 0.55, y + r * 0.1, r * 0.3, r * 0.3));
        g.fill(new Ellipse2D.Double(x + r * 0.3, y - r * 0.5, r * 0.25, r * 0.25));
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    /** 더러운 흰 만화 장갑 (손가락 셋 + 부푼 손목) */
    private static void glove(Graphics2D g, Point2D at, double r, double light, double line) {
        double x = at.getX(), y = at.getY();
        g.setColor(c(GLOVE, light));
        for (int i = -1; i <= 1; i++) {
            Shape f = new Ellipse2D.Double(x + i * r * 0.55 - r * 0.32, y + r * 0.35, r * 0.64, r * 0.95);
            g.fill(f);
            g.setColor(c(OUTLINE, light));
            g.setStroke(new BasicStroke((float) (line * 0.8)));
            g.draw(f);
            g.setColor(c(GLOVE, light));
        }
        Shape palm = new Ellipse2D.Double(x - r, y - r * 0.6, r * 2, r * 1.5);
        g.fill(palm);
        g.setColor(UiStyle.alpha(c(new Color(0x8a8070), light), 0.5));
        g.fill(new Ellipse2D.Double(x - r * 0.4, y, r * 0.6, r * 0.4));
        g.setColor(c(OUTLINE, light));
        g.draw(palm);
    }

    // ==================================================================
    // ④ 깨진 오뚝이
    // ==================================================================

    private static void rolyPoly(Graphics2D g, double H, double light, Pose p) {
        double line = Math.max(1, H * 0.009);
        double bodyY = 0.2 * H, bodyR = 0.3 * H;
        double headY = -0.27 * H, headR = 0.19 * H;

        // 몸에 그려진 작은 팔 (흔들림)
        for (int s = -1; s <= 1; s += 2) {
            double ang = (s < 0 ? p.armL() : p.armR()) * 0.45;
            double ax = s * bodyR * 0.86, ay = bodyY - bodyR * 0.25;
            Graphics2D ga = (Graphics2D) g.create();
            ga.rotate(ang, ax, ay);
            Shape arm = new Ellipse2D.Double(ax - 0.04 * H, ay - 0.01 * H, 0.08 * H, 0.15 * H);
            ga.setColor(c(ROLY_RED_DARK, light));
            ga.fill(arm);
            ga.setColor(c(OUTLINE, light));
            ga.setStroke(new BasicStroke((float) line));
            ga.draw(arm);
            ga.dispose();
        }

        // 둥근 몸 (무거운 바닥 쪽이 더 진함)
        Shape body = new Ellipse2D.Double(-bodyR, bodyY - bodyR, bodyR * 2, bodyR * 2);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-bodyR * 0.35, bodyY - bodyR * 0.4), (float) (bodyR * 1.6),
                new float[]{0f, 0.7f, 1f}, new Color[]{c(ROLY_RED, light), c(ROLY_RED_DARK, light), c(new Color(0x4a100c), light)}));
        g.fill(body);
        Graphics2D gb = (Graphics2D) g.create();
        gb.clip(body);
        // 크림색 배
        gb.setColor(c(ROLY_CREAM, light));
        gb.fill(new Ellipse2D.Double(-bodyR * 0.58, bodyY - bodyR * 0.45, bodyR * 1.16, bodyR * 1.25));
        // 바랜 금색 구름 무늬 (옆구리)
        gb.setColor(UiStyle.alpha(c(ROLY_GOLD, light), 0.75));
        gb.setStroke(new BasicStroke((float) (line * 1.6), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int s = -1; s <= 1; s += 2) {
            for (int k = 0; k < 2; k++) {
                double ox = s * bodyR * 0.8, oy = bodyY - bodyR * 0.1 + k * bodyR * 0.42;
                Path2D swirl = new Path2D.Double();
                swirl.moveTo(ox - s * bodyR * 0.12, oy);
                swirl.quadTo(ox - s * bodyR * 0.12, oy - bodyR * 0.14, ox, oy - bodyR * 0.12);
                swirl.quadTo(ox + s * bodyR * 0.1, oy - bodyR * 0.08, ox + s * bodyR * 0.02, oy + bodyR * 0.02);
                gb.draw(swirl);
            }
        }
        // 배에 그려진 바랜 금색 매화 (꽃잎 다섯 장, 한쪽으로 치우침)
        double fx = -bodyR * 0.2, fy = bodyY + bodyR * 0.28, pr = bodyR * 0.13;
        gb.setColor(UiStyle.alpha(c(ROLY_GOLD, light), 0.55));
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
            gb.fill(new Ellipse2D.Double(fx + Math.cos(a) * pr - pr * 0.6, fy + Math.sin(a) * pr - pr * 0.6, pr * 1.2, pr * 1.2));
        }
        gb.setColor(UiStyle.alpha(c(ROLY_RED, light), 0.6));
        gb.fill(new Ellipse2D.Double(fx - pr * 0.35, fy - pr * 0.35, pr * 0.7, pr * 0.7));
        // 배 테두리 금선 (군데군데 벗겨짐)
        gb.setColor(UiStyle.alpha(c(ROLY_GOLD, light), 0.75));
        gb.setStroke(new BasicStroke((float) (line * 1.6), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f,
                new float[]{(float) (H * 0.09), (float) (H * 0.025)}, 0f));
        gb.draw(new Ellipse2D.Double(-bodyR * 0.62, bodyY - bodyR * 0.49, bodyR * 1.24, bodyR * 1.33));
        gb.dispose();
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.2f));
        g.draw(body);

        // 머리: 빨간 두건 + 크림색 얼굴
        Shape hood = new Ellipse2D.Double(-headR, headY - headR, headR * 2, headR * 2);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-headR * 0.35, headY - headR * 0.45), (float) (headR * 1.5),
                new float[]{0f, 1f}, new Color[]{c(ROLY_RED, light), c(ROLY_RED_DARK, light)}));
        g.fill(hood);
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line * 1.1f));
        g.draw(hood);
        // 목의 금색 띠
        g.setColor(c(ROLY_GOLD, light));
        g.fill(new RoundRectangle2D.Double(-headR * 0.85, headY + headR * 0.78, headR * 1.7, 0.045 * H, 0.04 * H, 0.04 * H));
        g.setColor(c(OUTLINE, light));
        g.draw(new RoundRectangle2D.Double(-headR * 0.85, headY + headR * 0.78, headR * 1.7, 0.045 * H, 0.04 * H, 0.04 * H));
        double faceRx = headR * 0.72, faceRy = headR * 0.66, faceY = headY + headR * 0.06;
        Shape face = new Ellipse2D.Double(-faceRx, faceY - faceRy, faceRx * 2, faceRy * 2);
        g.setColor(c(ROLY_CREAM, light));
        g.fill(face);
        // 볼 연지
        g.setColor(UiStyle.alpha(c(new Color(0xe07070), light), 0.55));
        g.fill(new Ellipse2D.Double(-faceRx * 0.85, faceY + faceRy * 0.1, faceRx * 0.45, faceRy * 0.3));
        g.fill(new Ellipse2D.Double(faceRx * 0.4, faceY + faceRy * 0.1, faceRx * 0.45, faceRy * 0.3));
        // 그려 넣은 웃는 입 (벌림이면 금이 벌어진 검은 틈)
        g.setColor(c(new Color(0x7a1a14), light));
        g.setStroke(new BasicStroke((float) (line * 1.4), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (p.mouth() > 0.05) {
            Path2D m = new Path2D.Double();
            m.moveTo(-faceRx * 0.45, faceY + faceRy * 0.35);
            m.quadTo(0, faceY + faceRy * (0.6 + 0.5 * p.mouth()), faceRx * 0.45, faceY + faceRy * 0.35);
            m.quadTo(0, faceY + faceRy * 0.45, -faceRx * 0.45, faceY + faceRy * 0.35);
            m.closePath();
            g.setColor(c(new Color(0x120606), Math.max(light, 0.6)));
            g.fill(m);
        } else {
            g.draw(new QuadCurve2D.Double(-faceRx * 0.45, faceY + faceRy * 0.35, 0, faceY + faceRy * 0.75, faceRx * 0.45, faceY + faceRy * 0.35));
        }
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line));
        g.draw(face);

        // 머리 꼭대기에서 배까지 내려가는 긴 금 (잘게 지그재그, 가운데를 비켜 오른쪽 아래로 흘러감)
        double[][] pts = {{0.07, -0.46}, {0.05, -0.42}, {0.075, -0.38}, {0.05, -0.34}, {0.085, -0.3}, {0.06, -0.25},
                {0.095, -0.2}, {0.075, -0.15}, {0.11, -0.1}, {0.09, -0.04}, {0.125, 0.01}, {0.105, 0.06}, {0.14, 0.11},
                {0.125, 0.16}, {0.16, 0.2}};
        Path2D crack = new Path2D.Double();
        crack.moveTo(pts[0][0] * H, pts[0][1] * H);
        for (int i = 1; i < pts.length; i++) crack.lineTo(pts[i][0] * H, pts[i][1] * H);
        g.setColor(c(new Color(0x140c0a), Math.max(0.3, light)));
        g.setStroke(new BasicStroke((float) (line * 1.5), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(crack);
        g.setStroke(new BasicStroke((float) (line * 0.7), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(0.085 * H, -0.3 * H, 0.12 * H, -0.32 * H));
        g.draw(new Line2D.Double(0.075 * H, -0.15 * H, 0.04 * H, -0.12 * H));
        g.draw(new Line2D.Double(0.125 * H, 0.01 * H, 0.165 * H, 0.0));
        g.draw(new Line2D.Double(0.14 * H, 0.11 * H, 0.11 * H, 0.14 * H));
    }

    // ==================================================================
    // 눈 (몸과 같은 좌표계)
    // ==================================================================

    /** 종류별 눈. light < 0 이면 "어둠 위에 다시 그리기"(빛나는 부분만) */
    private static void eyes(Graphics2D g, Kind kind, double H, double glow, double light, Pose p) {
        boolean overlay = light < 0;
        double li = overlay ? 1 : light;
        double line = Math.max(1, H * 0.012);
        switch (kind) {
            case RABBIT -> {
                double ey = -0.105 * H, s = 0.03 * H;
                for (double ex : new double[]{-0.065 * H, 0.065 * H}) {
                    if (glow > 0) glowDot(g, ex, ey, s * (3.2 + glow), new Color(255, 120, 120), glow * 0.8);
                    Color x = glow > 0 ? UiStyle.mix(c(THREAD, li), new Color(0xffd0c8), glow) : c(THREAD, li);
                    if (!overlay || glow > 0) {
                        g.setColor(x);
                        g.setStroke(new BasicStroke((float) line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.draw(new Line2D.Double(ex - s, ey - s, ex + s, ey + s));
                        g.draw(new Line2D.Double(ex - s, ey + s, ex + s, ey - s));
                    }
                }
            }
            case PORCELAIN -> {
                double ex = -0.065 * H, ey = -0.245 * H;
                double sx = 0.065 * H, sy = -0.245 * H;
                if (glow > 0) {
                    glowDot(g, ex, ey, 0.09 * H * (1 + glow * 0.6), new Color(150, 200, 255), glow * 0.9);
                    glowDot(g, sx, sy, 0.035 * H, new Color(255, 70, 50), glow * 0.6);
                }
                if (!overlay) {
                    g.setColor(c(new Color(0xf6f2ea), li));
                    g.fill(new Ellipse2D.Double(ex - 0.035 * H, ey - 0.025 * H, 0.07 * H, 0.05 * H));
                }
                Color iris = UiStyle.mix(c(GLASS_BLUE, li), new Color(0xd8ecff), glow * 0.7);
                g.setColor(iris);
                g.fill(new Ellipse2D.Double(ex - 0.022 * H, ey - 0.022 * H, 0.044 * H, 0.044 * H));
                g.setColor(glow > 0.5 ? new Color(0x223a55) : c(new Color(0x0c0e14), li));
                g.fill(new Ellipse2D.Double(ex - 0.009 * H, ey - 0.009 * H, 0.018 * H, 0.018 * H));
                if (!overlay) {
                    // 긴 속눈썹
                    g.setColor(c(OUTLINE, li));
                    g.setStroke(new BasicStroke((float) (line * 0.6), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (int i = 0; i < 5; i++) {
                        double a = Math.PI + 0.35 + i * 0.6;
                        double x0 = ex + Math.cos(a) * 0.035 * H, y0 = ey + Math.sin(a) * 0.026 * H;
                        g.draw(new Line2D.Double(x0, y0, x0 + Math.cos(a) * 0.022 * H, y0 + Math.sin(a) * 0.026 * H));
                    }
                    g.setColor(c(OUTLINE, li));
                    g.draw(new Ellipse2D.Double(ex - 0.035 * H, ey - 0.025 * H, 0.07 * H, 0.05 * H));
                } else if (glow > 0) {
                    g.setColor(new Color(255, 80, 60, (int) (200 * glow)));
                    g.fill(new Ellipse2D.Double(sx - 0.006 * H, sy - 0.004 * H, 0.012 * H, 0.012 * H));
                }
            }
            case SLICE -> {
                double eyeY = -0.43 * H + 0.17 * H;
                double hx = 0.2 * H + Math.sin(p.armR() * 3) * 0.012 * H, hy = eyeY + 0.15 * H;
                double[][] pts = {{-0.11 * H, eyeY}, {hx, hy}};
                for (double[] e : pts) {
                    if (glow > 0) glowDot(g, e[0], e[1], 0.1 * H * (0.8 + glow * 0.5), new Color(255, 190, 90), glow * 0.85);
                    Color pupil = UiStyle.mix(c(new Color(0x14080a), li), new Color(0xfff0b0), glow);
                    if (overlay && glow <= 0) continue;
                    g.setColor(pupil);
                    g.fill(new Ellipse2D.Double(e[0] - 0.016 * H, e[1] - 0.016 * H, 0.032 * H, 0.032 * H));
                }
            }
            case ROLYPOLY -> {
                double faceY = -0.27 * H + 0.19 * H * 0.06, ey = faceY - 0.19 * H * 0.66 * 0.25;
                for (double ex : new double[]{-0.055 * H, 0.055 * H}) {
                    if (glow > 0) glowDot(g, ex, ey, 0.07 * H * (1 + glow * 0.5), new Color(235, 240, 255), glow * 0.8);
                    if (overlay && glow <= 0) continue;
                    // 긁혀 벗겨진 하얀 자국 (짧은 사선 여러 개)
                    g.setColor(UiStyle.mix(new Color(0xf4f1ea), Color.WHITE, glow));
                    g.setStroke(new BasicStroke((float) (line * 0.9), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (int i = 0; i < 4; i++) {
                        double ox = ex - 0.026 * H + i * 0.016 * H;
                        g.draw(new Line2D.Double(ox, ey - 0.02 * H + (i % 2) * 0.006 * H, ox + 0.014 * H, ey + 0.018 * H));
                    }
                }
            }
        }
    }

    /** 눈 주변에 번지는 빛 */
    private static void glowDot(Graphics2D g, double x, double y, double r, Color c, double strength) {
        int a = (int) Math.round(Math.max(0, Math.min(1, strength)) * 190);
        if (a <= 0 || r <= 0.5) return;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) r, new float[]{0f, 0.3f, 1f},
                new Color[]{new Color(c.getRed(), c.getGreen(), c.getBlue(), a),
                        new Color(c.getRed(), c.getGreen(), c.getBlue(), a / 3),
                        new Color(c.getRed(), c.getGreen(), c.getBlue(), 0)}));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    // ==================================================================
    // 도구
    // ==================================================================

    /** (x, y) 에서 아래로 len 만큼 뻗은 둥근 막대(팔·다리)를 angle 만큼 돌려 그리고, 끝점을 돌려준다 */
    private static Point2D limb(Graphics2D g, double x, double y, double len, double wid, double angle, Color color, double line) {
        Shape s = new RoundRectangle2D.Double(x - wid / 2, y - wid * 0.3, wid, len + wid * 0.3, wid, wid);
        Shape r = AffineTransform.getRotateInstance(angle, x, y).createTransformedShape(s);
        g.setColor(color);
        g.fill(r);
        g.setColor(UiStyle.mix(OUTLINE, color, 0.15));
        g.setStroke(new BasicStroke((float) line));
        g.draw(r);
        return new Point2D.Double(x - Math.sin(angle) * len, y + Math.cos(angle) * len);
    }

    /** 펠트 발·손 끝 (둥근 끝 + 분홍 발바닥) */
    private static void paw(Graphics2D g, Point2D at, double r, Color fill, Color pad, double line) {
        Shape s = new Ellipse2D.Double(at.getX() - r, at.getY() - r * 0.8, r * 2, r * 1.6);
        g.setColor(fill);
        g.fill(s);
        if (pad != null) {
            g.setColor(pad);
            g.fill(new Ellipse2D.Double(at.getX() - r * 0.5, at.getY() - r * 0.3, r, r * 0.8));
        }
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke((float) line));
        g.draw(s);
    }

    /** 밝기에 따라 원래 색과 실루엣(거의 검정) 사이를 섞는다 */
    private static Color c(Color base, double light) {
        return UiStyle.mix(DARK, base, Math.max(0, Math.min(1, light)));
    }
}
