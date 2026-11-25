package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.util.Random;

/**
 * 박사가 만든 무서운 인형 4종을 그린다. 디자인·색은 Grok 에셋 팀의 프롬프트 문서(grok-prompts.md 3-6·3-7절,
 * "귀여우면 안 된다"는 다시 뽑은 디자인)와 최종 캐릭터 시트·점프스케어 그림을 기준으로 했고,
 * 그림은 그 설명을 보고 Java2D 도형으로 직접 그렸다(이미지 파일 없음).
 *
 *   RABBIT    찢어진 토끼     : 바싹 마른 몸이 앞으로 굽음, 발목까지 내려오는 긴 팔과 실로 꿰맨 가늘고 긴 손가락,
 *                               실에 매달린 찢어진 귀·꺾인 귀, 귀까지 찢어진 입에 바늘·핀 이빨이 가득,
 *                               한쪽 눈은 X 실밥, 한쪽은 빈 구멍 속 작은 흰 눈동자, 배가 터져 회색 솜이 나옴.
 *                               더러운 회보라 펠트(#7D6F73), 때(#4A3A33), 배(#B08A8E), 바늘(#C9CDD2)
 *   PORCELAIN 금 간 도자기 아기 : 얼굴 전체로 번진 거미줄 금, 이가 빠진 듯 떨어져 나간 이마, 검은 빈 눈구멍,
 *                               흰자가 다 보이게 노려보는 파란 유리 눈(#7FA6C9), "우왁"이면 입이 검게 크게 벌어짐,
 *                               누렇게 바래고 해진 레이스(#E9DFC6 → 때 묻음)
 *   SLICE     마스코트 "슬라이스": 바래고 더러운 크러스트(#C9A04A), 금 간 말린 테두리, 둔한 페퍼로니(#8E3A2C)에
 *                               뚫린 검은 눈구멍(속에 작은 눈동자), 실에 매달린 세 번째 페퍼로니, 너무 넓은 웃음과 누런 이,
 *                               이빨 사이로 살점처럼 늘어진 치즈(#D9C27A), 길고 가는 줄무늬 다리, 손가락이 너무 긴 회백색 장갑
 *   ROLYPOLY  깨진 오뚝이     : 칠이 벗겨져 회색 나무가 보이는 바랜 검붉은 몸(#8F2A22 / #6E6A64), 머리부터 배까지 갈라진 틈 속
 *                               어둠과 그 안에서 내다보는 작은 눈, 긁혀 파인 검은 눈구멍 속 희미한 흰 빛,
 *                               너무 넓게 다시 그린 금 간 일그러진 웃음, 늘 넘어질 듯 기울어 있음
 *
 * 무섭게 보이도록: 둥글고 통통한 비율·밝은 분홍·깨끗한 윤곽선을 피하고, 채도를 낮추고, 울퉁불퉁한 윤곽(blob),
 * 때·얼룩·그림자, 좌우 비대칭, 날카로운 것(바늘·금·이빨), 빈 눈구멍 속 작은 흰 눈동자를 넣었다. 피·잔혹 표현은 없다.
 * 원작 게임(FNAF 등)의 캐릭터 특징(갈색 곰, 중절모, 나비넥타이)은 쓰지 않았다.
 *
 * 좌표: 화면 좌표(px, y 아래 +). (cx, cy) = 몸 전체의 가운데, height = 꼭대기 ~ 발끝.
 * 등반 화면의 추격 인형(DollChase), 연타 화면(MashOverlay), 컷신 그림(PushedArt)이 같이 쓴다.
 * 어둠 속에서도 보이도록 눈만 따로 그리는 drawEyes 가 있다(어둠을 덮은 뒤 한 번 더 그림).
 *
 * 담당: 연출·UI팀(그래픽)
 */
public final class CreepyDollArt {

    /** 인형 종류. 이름은 GameConfig.DOLL_KINDS 와 같다 (구간 1~4 순서) */
    public enum Kind {
        RABBIT(1.35), PORCELAIN(0.95), SLICE(1.6), ROLYPOLY(0.95);

        /** 등반 화면에서의 키 (m). 슬라이스는 사람 크기 탈, 토끼는 바싹 마르고 길쭉하다 */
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

        /** 가만히 선 자세 (팔이 축 늘어짐) */
        public static Pose stand() {
            return new Pose(0.18, -0.12, 0.06, -0.06, 0, 0, 0);
        }

        /** 기어오르는 자세. phase(rad)가 늘어나면 두 팔이 번갈아 위로 뻗고 다리가 번갈아 찬다 */
        public static Pose climb(double phase) {
            double s = Math.sin(phase);
            return new Pose(2.0 + 0.75 * s, -(2.0 - 0.75 * s), 0.30 - 0.45 * s, -(0.30 + 0.45 * s),
                    -0.025 * Math.abs(Math.cos(phase)), 0.07 * s, 0.15);
        }

        /** "우왁" 달려드는 자세. k = 0(시작) ~ 1(팔을 앞으로 활짝 뻗고 입을 크게 벌림) */
        public static Pose lunge(double k) {
            double t = Math.max(0, Math.min(1, k));
            return new Pose(0.5 + 1.55 * t, -(0.45 + 1.6 * t), 0.15 + 0.3 * t, -(0.15 + 0.3 * t), -0.02 * t, 0, t);
        }
    }

    private static final Color OUTLINE = new Color(0x120c0b);
    private static final Color DARK = new Color(0x060506);
    private static final Color HOLE = new Color(0x050304);
    private static final Color GRIME = new Color(0x4a3a33);

    // 토끼
    private static final Color FELT = new Color(0x7d6f73);
    private static final Color FELT_DARK = new Color(0x52464a);
    private static final Color BELLY = new Color(0xb08a8e);
    private static final Color NEEDLE = new Color(0xc9cdd2);
    private static final Color PUPIL = new Color(0xf4f1e6);
    private static final Color STUFF = new Color(0x8e8a84);
    private static final Color THREAD = new Color(0x1c1517);
    // 도자기 아기
    private static final Color PORCELAIN = new Color(0xede6da);
    private static final Color PORCELAIN_SHADE = new Color(0x9c958a);
    private static final Color LACE = new Color(0xd9cdae);
    private static final Color LACE_SHADE = new Color(0x9e9070);
    private static final Color GLASS_BLUE = new Color(0x7fa6c9);
    private static final Color LIPS = new Color(0x8e3833);
    private static final Color CRACK = new Color(0x1e1816);
    // 슬라이스
    private static final Color CRUST = new Color(0xc9a04a);
    private static final Color CRUST_DARK = new Color(0x7e6030);
    private static final Color CHEESE = new Color(0xd9c27a);
    private static final Color CHEESE_DARK = new Color(0x9c8445);
    private static final Color PEPPERONI = new Color(0x8e3a2c);
    private static final Color STRIPE_RED = new Color(0x8e3e36);
    private static final Color STRIPE_CREAM = new Color(0xcfc4aa);
    private static final Color GLOVE = new Color(0xb9b3a8);
    private static final Color TOOTH = new Color(0xcdbf98);
    // 오뚝이
    private static final Color ROLY_RED = new Color(0x8f2a22);
    private static final Color ROLY_RED_LIGHT = new Color(0xa8463a);
    private static final Color ROLY_WOOD = new Color(0x6e6a64);
    private static final Color ROLY_CREAM = new Color(0xd9ccb0);
    private static final Color ROLY_GOLD = new Color(0x9a8448);

    /** 오뚝이는 늘 넘어질 듯 이만큼 기울어 있다 (rad) */
    private static final double ROLY_LEAN = 0.36;
    /** 토끼 머리는 늘 이만큼 꺾여 있다 (rad) */
    private static final double RABBIT_HEAD_TILT = -0.24;
    /** 도자기 아기 머리 기울기 (rad) */
    private static final double BABY_HEAD_TILT = 0.13;
    /** 슬라이스는 한쪽으로 처져 있다 (rad) */
    private static final double SLICE_SLUMP = 0.1;

    private CreepyDollArt() {
    }

    /**
     * 얼굴(눈·입) 가운데의 세로 자리 (몸 가운데 기준, 키에 대한 비율). 연타 화면이 얼굴을 화면 가운데에 크게 놓을 때 쓴다
     */
    static double faceY(Kind kind) {
        return switch (kind) {
            case RABBIT -> -0.22;
            case PORCELAIN -> -0.22;
            case SLICE -> -0.17;
            case ROLYPOLY -> -0.1;
        };
    }

    /** 얼굴(머리) 높이가 키의 몇 배인지. 연타 화면이 얼굴이 화면을 꽉 채우도록 크기를 정할 때 쓴다 */
    static double faceSize(Kind kind) {
        return switch (kind) {
            case RABBIT -> 0.3;
            case PORCELAIN -> 0.43;
            case SLICE -> 0.5;
            case ROLYPOLY -> 0.75;
        };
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
        if (kind == Kind.ROLYPOLY) {
            // 바닥을 축으로 넘어질 듯 기울고, 팔 박자에 맞춰 크게 뒤뚱거린다 (팔은 없음)
            double wobble = 0.18 * Math.sin(pose.armL() * 2.2);
            g.rotate(ROLY_LEAN + pose.tilt() + wobble, 0, height * 0.45);
        } else {
            g.rotate(pose.tilt() + (kind == Kind.SLICE ? SLICE_SLUMP : 0));
        }
        return g;
    }

    /** 머리 좌표계 (머리가 꺾인 인형은 목을 축으로 돌림) */
    private static AffineTransform headFrame(Kind kind, double H) {
        return switch (kind) {
            case RABBIT -> {
                // 꺾인 채로, 작게 보여도 얼굴이 읽히도록 1.28 배 크게 (목을 축으로)
                AffineTransform t = AffineTransform.getRotateInstance(RABBIT_HEAD_TILT, 0, -0.12 * H);
                t.translate(0, -0.12 * H);
                t.scale(1.28, 1.28);
                t.translate(0, 0.12 * H);
                yield t;
            }
            case PORCELAIN -> AffineTransform.getRotateInstance(BABY_HEAD_TILT, 0, -0.06 * H);
            default -> new AffineTransform();
        };
    }

    // ==================================================================
    // ① 찢어진 토끼
    // ==================================================================

    private static void rabbit(Graphics2D g, double H, double light, Pose p) {
        double line = lineWidth(H, 0.006);
        long seed = 101;

        // 다리 (가늘고 길게, 무릎이 바깥으로 굽음)
        for (int s = -1; s <= 1; s += 2) {
            double ang = s < 0 ? p.legL() : p.legR();
            double hipX = s * 0.045 * H, hipY = 0.15 * H;
            double kx = hipX + s * 0.05 * H - Math.sin(ang) * 0.17 * H, ky = hipY + Math.cos(ang) * 0.17 * H;
            double fx = kx - s * 0.012 * H - Math.sin(ang * 0.5) * 0.15 * H, fy = 0.47 * H;
            Shape leg = strip(new double[]{hipX, hipY, kx, ky, fx, fy}, new double[]{0.045 * H, 0.03 * H, 0.024 * H});
            fillRough(g, leg, FELT_DARK, light, seed + s, line);
            // 길고 납작한 발
            Path2D foot = blob(fx + s * 0.035 * H, fy + 0.012 * H, 0.05 * H, 0.016 * H, seed + 7 + s, 0.15, 10);
            fillRough(g, foot, FELT_DARK, light, seed + 9 + s, line);
        }

        // 몸통 (앞으로 굽은 좁은 가슴, 갈비뼈, 터진 배)
        Path2D torso = new Path2D.Double();
        torso.moveTo(-0.09 * H, -0.1 * H);
        torso.curveTo(-0.11 * H, -0.03 * H, -0.08 * H, 0.04 * H, -0.05 * H, 0.1 * H);
        torso.curveTo(-0.06 * H, 0.14 * H, -0.07 * H, 0.17 * H, -0.04 * H, 0.185 * H);
        torso.lineTo(0.05 * H, 0.18 * H);
        torso.curveTo(0.07 * H, 0.15 * H, 0.055 * H, 0.12 * H, 0.05 * H, 0.09 * H);
        torso.curveTo(0.085 * H, 0.03 * H, 0.1 * H, -0.04 * H, 0.08 * H, -0.105 * H);
        torso.quadTo(0, -0.125 * H, -0.09 * H, -0.1 * H);
        torso.closePath();
        fillRough(g, torso, FELT, light, seed + 20, line);
        Graphics2D gt = (Graphics2D) g.create();
        gt.clip(torso);
        // 더러운 배 + 갈비뼈
        gt.setColor(c(BELLY, light * 0.8));
        gt.fill(blob(0.005 * H, 0.09 * H, 0.05 * H, 0.08 * H, seed + 21, 0.25, 12));
        gt.setColor(c(FELT_DARK, light));
        gt.setStroke(new BasicStroke((float) (line * 1.1), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 4; i++) {
            double y = -0.075 * H + i * 0.022 * H;
            gt.draw(new QuadCurve2D.Double(-0.08 * H, y + 0.012 * H, -0.02 * H, y - 0.01 * H, -0.004 * H, y + 0.004 * H));
            gt.draw(new QuadCurve2D.Double(0.075 * H, y + 0.014 * H, 0.03 * H, y - 0.008 * H, 0.008 * H, y + 0.006 * H));
        }
        grime(gt, torso.getBounds2D(), seed + 22, 9, light);
        gt.dispose();
        // 터진 배: 검은 틈 + 흘러나온 회색 솜
        Path2D tear = new Path2D.Double();
        tear.moveTo(-0.004 * H, 0.03 * H);
        tear.lineTo(0.02 * H, 0.06 * H);
        tear.lineTo(0.008 * H, 0.09 * H);
        tear.lineTo(0.026 * H, 0.125 * H);
        tear.lineTo(-0.008 * H, 0.15 * H);
        tear.lineTo(-0.018 * H, 0.11 * H);
        tear.lineTo(-0.008 * H, 0.08 * H);
        tear.lineTo(-0.024 * H, 0.05 * H);
        tear.closePath();
        g.setColor(c(HOLE, Math.max(light, 0.5)));
        g.fill(tear);
        Random r = new Random(seed + 23);
        for (int i = 0; i < 6; i++) {
            double sy = 0.06 * H + i * 0.017 * H, sx = 0.002 * H + (r.nextDouble() - 0.5) * 0.03 * H;
            g.setColor(c(i % 2 == 0 ? STUFF : STUFF.darker(), light));
            g.fill(blob(sx, sy, 0.016 * H + r.nextDouble() * 0.01 * H, 0.012 * H, seed + 30 + i, 0.3, 8));
        }
        g.setColor(c(new Color(0x6a6660), light));
        g.fill(blob(0.03 * H, 0.17 * H, 0.012 * H, 0.009 * H, seed + 40, 0.3, 8)); // 바닥에 떨어진 솜
        stitchLine(g, new double[]{-0.03 * H, 0.03 * H, -0.035 * H, 0.15 * H}, line, light);
        stitchLine(g, new double[]{0.03 * H, 0.03 * H, 0.032 * H, 0.15 * H}, line, light);

        // 팔: 발목까지 내려오는 긴 두 마디 팔 + 실로 꿰맨 긴 손가락 (머리 뒤로 지나감)
        for (int s = -1; s <= 1; s += 2) {
            double ang0 = s < 0 ? p.armL() : p.armR();
            double m = p.mouth();
            double ang = ang0 * (1 - 0.45 * m); // 우왁: 위팔은 옆으로 벌리고
            double sx = s * 0.085 * H, sy = -0.095 * H;
            // 아래팔: 늘어뜨리면 몸 쪽으로 조금, 들어 올리면 더 위로 굽힘 (우왁이면 곧추세워 손톱이 얼굴 옆에 옴)
            double a2 = ang0 * (1 + 0.45 * m) + Math.signum(ang0) * (-0.13 + 0.33 * Math.min(1, Math.abs(ang0) / 2.4)) * (1 - m);
            double ex = sx - Math.sin(ang) * 0.25 * H, ey = sy + Math.cos(ang) * 0.25 * H;
            double wx = ex - Math.sin(a2) * 0.24 * H, wy = ey + Math.cos(a2) * 0.24 * H;
            Shape arm = strip(new double[]{sx, sy, ex, ey, wx, wy}, new double[]{0.034 * H, 0.026 * H, 0.02 * H});
            fillRough(g, arm, FELT, light, seed + 50 + s, line);
            Graphics2D ga = (Graphics2D) g.create();
            ga.clip(arm);
            grime(ga, arm.getBounds2D(), seed + 52 + s, 4, light);
            ga.dispose();
            // 솔기 한 줄 + 튀어나온 팔꿈치 뼈마디
            g.setColor(UiStyle.alpha(c(THREAD, light), 0.7));
            g.setStroke(new BasicStroke((float) (line * 0.7), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                    new float[]{(float) (line * 4), (float) (line * 2.5)}, 0f));
            Path2D seam = new Path2D.Double();
            seam.moveTo(sx, sy + 0.01 * H);
            seam.lineTo(ex, ey);
            seam.lineTo(wx, wy);
            g.draw(seam);
            fillRough(g, blob(ex, ey, 0.021 * H, 0.019 * H, seed + 55 + s, 0.2, 8), FELT_DARK, light, seed + 56 + s, line);
            claws(g, wx, wy, a2, 0.1 * H, 4, 0.75, line, light, FELT_DARK, s);
        }

        // 목 (가늘게)
        fillRough(g, new Rectangle2D.Double(-0.018 * H, -0.135 * H, 0.032 * H, 0.04 * H), FELT_DARK, light, seed + 41, line);

        // 머리 (목을 축으로 꺾임)
        Graphics2D gh = (Graphics2D) g.create();
        gh.transform(headFrame(Kind.RABBIT, H));
        rabbitHead(gh, H, light, p, line, seed);
        gh.dispose();
    }

    private static void rabbitHead(Graphics2D g, double H, double light, Pose p, double line, long seed) {
        double hx = 0.01 * H, hy = -0.2 * H;
        // 꺾인 귀 (화면 오른쪽): 위로 솟다가 옆으로 꺾여 늘어짐, 구멍 뚫림
        Shape earR = curveStrip(0.055 * H, -0.27 * H, 0.1 * H, -0.54 * H, 0.215 * H, -0.37 * H, 9, 0.052 * H, 0.046 * H, 0.012 * H);
        fillRough(g, earR, FELT, light, seed + 60, line);
        Graphics2D ge = (Graphics2D) g.create();
        ge.clip(earR);
        ge.setColor(c(BELLY, light * 0.55));
        ge.fill(curveStrip(0.062 * H, -0.29 * H, 0.1 * H, -0.5 * H, 0.18 * H, -0.41 * H, 7, 0.02 * H, 0.02 * H, 0.006 * H));
        ge.setColor(c(HOLE, Math.max(light, 0.5)));
        Path2D notch = new Path2D.Double(); // 귀 가장자리가 찢겨 나간 자리
        notch.moveTo(0.135 * H, -0.47 * H);
        notch.lineTo(0.15 * H, -0.43 * H);
        notch.lineTo(0.165 * H, -0.47 * H);
        notch.closePath();
        ge.fill(notch);
        grime(ge, earR.getBounds2D(), seed + 61, 4, light);
        ge.setColor(c(HOLE, Math.max(light, 0.5)));
        ge.fill(blob(0.075 * H, -0.36 * H, 0.008 * H, 0.012 * H, seed + 62, 0.3, 7));
        ge.dispose();
        // 찢어진 귀 (화면 왼쪽): 톱니 같은 뿌리 + 실 몇 가닥에 매달려 늘어진 조각
        Path2D stub = new Path2D.Double();
        stub.moveTo(-0.085 * H, -0.27 * H);
        stub.lineTo(-0.09 * H, -0.33 * H);
        stub.lineTo(-0.07 * H, -0.31 * H);
        stub.lineTo(-0.058 * H, -0.345 * H);
        stub.lineTo(-0.045 * H, -0.31 * H);
        stub.lineTo(-0.03 * H, -0.27 * H);
        stub.closePath();
        fillRough(g, stub, FELT, light, seed + 63, line);
        double sway = 0.15 * Math.sin(p.armL() * 2.3);
        Graphics2D gh = (Graphics2D) g.create();
        gh.rotate(0.35 + sway, -0.1 * H, -0.24 * H);
        Shape hang = curveStrip(-0.1 * H, -0.24 * H, -0.14 * H, -0.13 * H, -0.09 * H, -0.03 * H, 8, 0.034 * H, 0.05 * H, 0.012 * H);
        fillRough(gh, hang, FELT_DARK, light, seed + 64, line);
        gh.setColor(c(BELLY, light * 0.45));
        gh.fill(curveStrip(-0.102 * H, -0.22 * H, -0.135 * H, -0.13 * H, -0.093 * H, -0.06 * H, 6, 0.012 * H, 0.02 * H, 0.005 * H));
        gh.dispose();
        g.setColor(c(new Color(0x3a3034), light));
        g.setStroke(new BasicStroke((float) (line * 0.6)));
        for (int i = 0; i < 3; i++) {
            double ox = -0.08 * H + i * 0.014 * H;
            g.draw(new QuadCurve2D.Double(ox, -0.3 * H, ox - 0.03 * H, -0.27 * H, -0.1 * H + (i - 1) * 0.008 * H, -0.24 * H));
        }

        // 머리 (길쭉한 해골 같은 펠트, 울퉁불퉁) + 주둥이
        Path2D skull = blob(hx, hy - 0.01 * H, 0.105 * H, 0.085 * H, seed + 65, 0.07, 14);
        Path2D snout = blob(hx + 0.008 * H, hy + 0.045 * H, 0.085 * H, 0.05 * H, seed + 66, 0.08, 12);
        Area head = new Area(skull);
        head.add(new Area(snout));
        fillRough(g, head, FELT, light, seed + 67, line * 1.2);
        Graphics2D gf = (Graphics2D) g.create();
        gf.clip(head);
        // 움푹한 눈두덩 그늘
        gf.setColor(UiStyle.alpha(c(new Color(0x2a2024), light), 0.55));
        gf.fill(blob(hx - 0.05 * H, hy - 0.02 * H, 0.04 * H, 0.032 * H, seed + 68, 0.2, 9));
        gf.fill(blob(hx + 0.055 * H, hy - 0.025 * H, 0.042 * H, 0.036 * H, seed + 69, 0.2, 9));
        grime(gf, head.getBounds2D(), seed + 70, 7, light);
        gf.dispose();
        // 정수리 실밥 자국
        stitchLine(g, new double[]{hx - 0.07 * H, hy - 0.07 * H, hx - 0.01 * H, hy - 0.09 * H, hx + 0.05 * H, hy - 0.075 * H}, line * 0.8, light);

        // 귀까지 찢어진 입: 검은 틈 + 바늘·핀 이빨 + 끊어진 실
        double my = hy + 0.05 * H, x0 = hx - 0.115 * H, x1 = hx + 0.125 * H;
        double open = 0.022 * H + 0.1 * H * p.mouth();
        Random r = new Random(seed + 71);
        Path2D mouth = new Path2D.Double();
        mouth.moveTo(x0, my - 0.01 * H);
        int n = 12;
        for (int i = 1; i <= n; i++) { // 윗입술: 들쭉날쭉
            double t = i / (double) n;
            double x = x0 + (x1 - x0) * t;
            double y = my - 0.01 * H - Math.sin(Math.PI * t) * 0.012 * H + (i % 2 == 0 ? -0.006 * H : 0.004 * H);
            mouth.lineTo(x, y);
        }
        for (int i = n - 1; i >= 1; i--) { // 아랫입술: 아래로 처짐
            double t = i / (double) n;
            double x = x0 + (x1 - x0) * t;
            double y = my + Math.sin(Math.PI * t) * open + (i % 3 == 0 ? 0.006 * H : -0.002 * H);
            mouth.lineTo(x, y);
        }
        mouth.closePath();
        g.setColor(c(HOLE, Math.max(light, 0.6)));
        g.fill(mouth);
        // 이빨: 위는 긴 바늘, 아래는 짧은 핀 (삐뚤빼뚤)
        Graphics2D gm = (Graphics2D) g.create();
        gm.clip(mouth);
        for (int i = 0; i < 16; i++) {
            double t = (i + 0.5) / 16;
            double x = x0 + (x1 - x0) * t + (r.nextDouble() - 0.5) * 0.004 * H;
            double top = my - 0.02 * H - Math.sin(Math.PI * t) * 0.012 * H;
            double len = (0.022 + r.nextDouble() * 0.03) * H * (0.6 + 0.4 * Math.sin(Math.PI * t)) + open * 0.35;
            double lean = (r.nextDouble() - 0.5) * 0.5;
            needle(gm, x, top, x + Math.sin(lean) * len, top + Math.cos(lean) * len, H * 0.006, light);
            if (i % 2 == 0) {
                double bot = my + Math.sin(Math.PI * t) * open + 0.01 * H;
                double l2 = (0.012 + r.nextDouble() * 0.018) * H;
                needle(gm, x + 0.004 * H, bot, x + 0.004 * H + (r.nextDouble() - 0.5) * 0.01 * H, bot - l2, H * 0.005, light);
                gm.setColor(c(new Color(0x8a8e94), light));
                gm.fill(new Ellipse2D.Double(x + 0.002 * H, bot - 0.004 * H, 0.008 * H, 0.008 * H)); // 핀 머리
            }
        }
        gm.dispose();
        g.setColor(c(THREAD, light));
        g.setStroke(new BasicStroke((float) (line * 0.6)));
        g.draw(new Line2D.Double(hx - 0.06 * H, my - 0.012 * H, hx - 0.045 * H, my + open * 0.8));
        g.draw(new Line2D.Double(hx + 0.07 * H, my - 0.014 * H, hx + 0.085 * H, my + open * 0.7));
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) (line * 1.1), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(mouth);
        // 찢어진 입가의 실밥 (위아래로 엇갈림)
        for (int i = 0; i < 5; i++) {
            double x = x0 + 0.008 * H + i * 0.012 * H;
            g.draw(new Line2D.Double(x, my - 0.025 * H, x + 0.006 * H, my + 0.004 * H));
            double x2 = x1 - 0.008 * H - i * 0.012 * H;
            g.draw(new Line2D.Double(x2, my - 0.026 * H, x2 - 0.005 * H, my + 0.006 * H));
        }
    }

    // ==================================================================
    // ② 금 간 도자기 아기
    // ==================================================================

    private static void porcelain(Graphics2D g, double H, double light, Pose p) {
        double line = lineWidth(H, 0.007);
        long seed = 202;
        double shoulderY = -0.05 * H, hemY = 0.43 * H;

        // 발 (한쪽은 이가 빠짐)
        for (int s = -1; s <= 1; s += 2) {
            double ang = s < 0 ? p.legL() : p.legR();
            double fx = s * 0.065 * H - Math.sin(ang) * 0.06 * H, fy = 0.47 * H - Math.abs(Math.sin(ang)) * 0.02 * H;
            Path2D foot = blob(fx, fy, 0.038 * H, 0.026 * H, seed + s, 0.12, 9);
            fillRough(g, foot, PORCELAIN_SHADE, light, seed + 3 + s, line);
            if (s > 0) {
                g.setColor(c(HOLE, Math.max(light, 0.5)));
                g.fill(new Ellipse2D.Double(fx + 0.012 * H, fy - 0.018 * H, 0.02 * H, 0.016 * H));
            }
        }

        // 팔: 해진 천 소매 + 작은 도자기 손(손가락이 벌어짐)
        for (int s = -1; s <= 1; s += 2) {
            double ang = s < 0 ? p.armL() : p.armR();
            double sx = s * 0.09 * H, sy = shoulderY + 0.02 * H;
            double ex = sx - Math.sin(ang) * 0.11 * H, ey = sy + Math.cos(ang) * 0.11 * H;
            double a2 = ang * 0.92;
            double wx = ex - Math.sin(a2) * 0.1 * H, wy = ey + Math.cos(a2) * 0.1 * H;
            Shape sleeve = strip(new double[]{sx, sy, ex, ey, wx, wy}, new double[]{0.07 * H, 0.055 * H, 0.035 * H});
            fillRough(g, sleeve, LACE_SHADE, light, seed + 10 + s, line);
            claws(g, wx, wy, a2, 0.045 * H, 4, 0.9, line, light, PORCELAIN_SHADE, s);
            Path2D hand = blob(wx, wy, 0.024 * H, 0.022 * H, seed + 12 + s, 0.1, 8);
            fillRough(g, hand, PORCELAIN, light, seed + 13 + s, line * 0.8);
        }

        // 해진 레이스 드레스 (누렇게 바래고 얼룩, 밑단이 찢어짐)
        Random r = new Random(seed + 20);
        Path2D gown = new Path2D.Double();
        gown.moveTo(-0.1 * H, shoulderY);
        gown.quadTo(-0.13 * H, 0.15 * H, -0.22 * H, hemY);
        int sc = 11;
        for (int i = 1; i <= sc; i++) {
            double x = -0.22 * H + 0.45 * H * i / sc;
            double drop = (r.nextDouble() - 0.3) * 0.05 * H;
            gown.lineTo(x - 0.02 * H, hemY + drop + 0.02 * H);
            gown.lineTo(x, hemY - (i % 3 == 0 ? 0.03 * H : 0));
        }
        gown.quadTo(0.13 * H, 0.15 * H, 0.1 * H, shoulderY);
        gown.closePath();
        fillRough(g, gown, LACE, light, seed + 21, line);
        Graphics2D gg = (Graphics2D) g.create();
        gg.clip(gown);
        gg.setColor(c(LACE_SHADE, light));
        gg.setStroke(new BasicStroke((float) line * 0.8f));
        for (int i = -3; i <= 3; i++) {
            gg.draw(new Line2D.Double(i * 0.018 * H, shoulderY + 0.06 * H, i * 0.06 * H + (i % 2) * 0.01 * H, hemY + 0.03 * H));
        }
        grime(gg, gown.getBounds2D(), seed + 22, 7, light);
        // 해진 구멍
        gg.setColor(c(HOLE, Math.max(light, 0.4)));
        gg.fill(blob(-0.1 * H, 0.3 * H, 0.022 * H, 0.016 * H, seed + 23, 0.4, 8));
        gg.fill(blob(0.08 * H, 0.38 * H, 0.016 * H, 0.012 * H, seed + 24, 0.4, 8));
        gg.dispose();

        // 머리 (목을 축으로 기울어짐)
        Graphics2D gh = (Graphics2D) g.create();
        gh.transform(headFrame(Kind.PORCELAIN, H));
        porcelainHead(gh, H, light, p, line, seed);
        gh.dispose();
    }

    private static void porcelainHead(Graphics2D g, double H, double light, Pose p, double line, long seed) {
        double faceY = -0.23 * H, faceR = 0.16 * H;
        // 보닛 (해진 주름 테두리)
        Path2D frill = blob(0, faceY - 0.015 * H, 0.215 * H, 0.215 * H, seed + 30, 0.09, 22);
        fillRough(g, frill, LACE, light, seed + 31, line);
        Graphics2D gb = (Graphics2D) g.create();
        gb.clip(frill);
        gb.setColor(c(LACE_SHADE, light));
        gb.fill(new Ellipse2D.Double(-0.175 * H, faceY - 0.19 * H, 0.35 * H, 0.35 * H));
        grime(gb, frill.getBounds2D(), seed + 32, 8, light);
        gb.dispose();

        // 얼굴 (분필 같은 흰 도자기, 아래·오른쪽으로 짙은 그늘)
        Path2D face = blob(0, faceY, faceR, faceR * 1.04, seed + 33, 0.03, 18);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-faceR * 0.35, faceY - faceR * 0.4), (float) (faceR * 1.7),
                new float[]{0f, 0.6f, 1f}, new Color[]{c(PORCELAIN, light), c(new Color(0xc8c0b2), light), c(PORCELAIN_SHADE, light)}));
        g.fill(face);
        Graphics2D gf = (Graphics2D) g.create();
        gf.clip(face);
        // 퀭한 눈 그늘
        gf.setColor(UiStyle.alpha(c(new Color(0x5a5048), light), 0.5));
        gf.fill(blob(-0.065 * H, faceY - 0.01 * H, 0.05 * H, 0.04 * H, seed + 34, 0.2, 9));
        gf.fill(blob(0.065 * H, faceY - 0.012 * H, 0.055 * H, 0.046 * H, seed + 35, 0.2, 9));
        grime(gf, face.getBounds2D(), seed + 36, 6, light);
        // 떨어져 나간 이마 조각 (속이 검게 보임)
        Path2D chip = new Path2D.Double();
        chip.moveTo(0.04 * H, faceY - faceR * 1.05);
        chip.lineTo(0.12 * H, faceY - faceR * 0.85);
        chip.lineTo(0.095 * H, faceY - faceR * 0.62);
        chip.lineTo(0.07 * H, faceY - faceR * 0.7);
        chip.lineTo(0.045 * H, faceY - faceR * 0.6);
        chip.closePath();
        gf.setColor(c(HOLE, Math.max(light, 0.5)));
        gf.fill(chip);
        gf.setColor(c(new Color(0x8a8278), light));
        gf.setStroke(new BasicStroke((float) (line * 0.7)));
        gf.draw(chip);
        // 거미줄 금: 왼쪽 눈구멍(화면 오른쪽)에서 얼굴 전체로, 입가에서도 몇 줄
        gf.setColor(c(CRACK, light));
        Random r = new Random(seed + 37);
        double sx = 0.065 * H, sy = faceY - 0.012 * H;
        for (int i = 0; i < 11; i++) {
            double a = -Math.PI + i * (Math.PI * 2 / 11) + r.nextDouble() * 0.3;
            crack(gf, sx, sy, a, (0.09 + r.nextDouble() * 0.12) * H, line, r, 2);
        }
        double my = faceY + 0.085 * H;
        crack(gf, -0.03 * H, my, Math.PI * 0.75, 0.07 * H, line, r, 1);
        crack(gf, 0.03 * H, my, Math.PI * 0.2, 0.06 * H, line, r, 1);
        crack(gf, -0.08 * H, faceY - 0.1 * H, -Math.PI * 0.6, 0.06 * H, line, r, 1);
        gf.dispose();
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) (line * 1.1)));
        g.draw(face);

        // 빈 눈구멍 (검고 깊음, 가장자리가 깨짐)
        Path2D socket = blob(sx, sy, 0.036 * H, 0.04 * H, seed + 38, 0.22, 10);
        g.setColor(c(HOLE, Math.max(light, 0.6)));
        g.fill(socket);
        g.setColor(c(new Color(0x6a625a), light));
        g.setStroke(new BasicStroke((float) (line * 0.8)));
        g.draw(socket);

        // 입: 다물면 갈라진 작은 빨간 입술, "우왁"이면 검게 크게 벌어짐
        double m = p.mouth();
        if (m > 0.05) {
            double rx = 0.035 * H + 0.03 * H * m, ry = 0.025 * H + 0.075 * H * m;
            Path2D hole = blob(0, my + ry * 0.35, rx, ry, seed + 39, 0.1, 14);
            g.setColor(c(LIPS, light));
            g.fill(blob(0, my + ry * 0.35, rx * 1.18, ry * 1.12, seed + 40, 0.08, 14));
            g.setColor(c(HOLE, Math.max(light, 0.7)));
            g.fill(hole);
            g.setColor(c(CRACK, light));
            Random rc = new Random(seed + 41);
            crack(g, -rx, my + ry * 0.2, Math.PI * 0.85, 0.05 * H, line, rc, 1);
            crack(g, rx, my + ry * 0.2, Math.PI * 0.15, 0.05 * H, line, rc, 1);
            crack(g, 0, my + ry * 1.3, Math.PI * 0.5, 0.04 * H, line, rc, 1);
        } else {
            Path2D lips = new Path2D.Double();
            lips.moveTo(-0.024 * H, my);
            lips.quadTo(-0.012 * H, my - 0.013 * H, 0, my - 0.004 * H);
            lips.quadTo(0.012 * H, my - 0.013 * H, 0.024 * H, my);
            lips.quadTo(0, my + 0.02 * H, -0.024 * H, my);
            lips.closePath();
            g.setColor(c(LIPS, light));
            g.fill(lips);
            g.setColor(c(HOLE, light));
            g.setStroke(new BasicStroke((float) (line * 0.7)));
            g.draw(new Line2D.Double(-0.018 * H, my + 0.001 * H, 0.018 * H, my));
        }
    }

    // ==================================================================
    // ③ 피자 조각 마스코트 "슬라이스"
    // ==================================================================

    private static void slice(Graphics2D g, double H, double light, Pose p) {
        double line = lineWidth(H, 0.005);
        long seed = 303;
        double top = -0.43 * H, halfW = 0.3 * H, tipY = 0.28 * H;

        // 다리: 길고 가는 줄무늬 스타킹 + 납작한 신
        for (int s = -1; s <= 1; s += 2) {
            double ang = s < 0 ? p.legL() : p.legR();
            double lx = s * 0.05 * H, ly = 0.16 * H;
            double kx = lx + s * 0.02 * H - Math.sin(ang) * 0.16 * H, ky = ly + Math.cos(ang) * 0.16 * H;
            double fx = kx - Math.sin(ang * 0.4) * 0.16 * H, fy = 0.48 * H;
            Shape leg = strip(new double[]{lx, ly, kx, ky, fx, fy}, new double[]{0.04 * H, 0.03 * H, 0.026 * H});
            g.setColor(c(STRIPE_CREAM, light));
            g.fill(leg);
            Graphics2D gl = (Graphics2D) g.create();
            gl.clip(leg);
            gl.setColor(c(STRIPE_RED, light));
            for (double y = ly; y < 0.5 * H; y += 0.04 * H) gl.fill(new Rectangle2D.Double(-H, y, 2 * H, 0.02 * H));
            grime(gl, leg.getBounds2D(), seed + s, 3, light);
            gl.dispose();
            outline(g, leg, line, light);
            Path2D shoe = blob(fx + s * 0.02 * H, fy + 0.01 * H, 0.04 * H, 0.016 * H, seed + 4 + s, 0.12, 9);
            fillRough(g, shoe, new Color(0x2a1e18), light, seed + 6 + s, line);
        }

        // 팔 + 손가락이 너무 긴 회백색 장갑 (삼각형 뒤에서 나옴)
        for (int s = -1; s <= 1; s += 2) {
            double ang = s < 0 ? p.armL() : p.armR();
            double sx = s * 0.19 * H, sy = top + 0.17 * H;
            double ex = sx - Math.sin(ang) * 0.15 * H, ey = sy + Math.cos(ang) * 0.15 * H;
            double a2 = ang * 0.9;
            double wx = ex - Math.sin(a2) * 0.14 * H, wy = ey + Math.cos(a2) * 0.14 * H;
            Shape arm = strip(new double[]{sx, sy, ex, ey, wx, wy}, new double[]{0.045 * H, 0.032 * H, 0.03 * H});
            fillRough(g, arm, CRUST_DARK, light, seed + 10 + s, line);
            Path2D cuff = blob(wx, wy, 0.034 * H, 0.03 * H, seed + 12 + s, 0.15, 9);
            fillRough(g, cuff, GLOVE, light, seed + 13 + s, line);
            claws(g, wx, wy, a2, 0.1 * H, 4, 0.8, line * 1.6, light, GLOVE, s);
        }

        // 삼각형 머리몸통 (바래고 더러운 크러스트 색, 해진 펠트·실밥)
        Path2D tri = new Path2D.Double();
        tri.moveTo(-halfW, top + 0.03 * H);
        tri.lineTo(halfW, top + 0.02 * H);
        tri.quadTo(halfW * 0.45, (top + tipY) / 2 + 0.05 * H, 0.01 * H, tipY);
        tri.lineTo(-0.015 * H, tipY - 0.01 * H);
        tri.quadTo(-halfW * 0.55, (top + tipY) / 2 + 0.06 * H, -halfW, top + 0.03 * H);
        tri.closePath();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-0.08 * H, top + 0.1 * H), (float) (0.55 * H),
                new float[]{0f, 1f}, new Color[]{c(CRUST, light), c(CRUST_DARK, light)}));
        g.fill(tri);
        Graphics2D gc = (Graphics2D) g.create();
        gc.clip(tri);
        // 말라서 갈라진 치즈 띠 + 옆으로 흘러내린 방울
        Random r = new Random(seed + 20);
        Path2D cheese = new Path2D.Double();
        cheese.moveTo(-halfW * 1.1, top);
        cheese.lineTo(halfW * 1.1, top);
        cheese.lineTo(halfW * 1.1, top + 0.07 * H);
        for (int i = 0; i < 9; i++) {
            double x = halfW * (0.95 - i * 0.22), len = (0.03 + r.nextDouble() * 0.12) * H;
            cheese.lineTo(x + 0.025 * H, top + 0.07 * H);
            cheese.quadTo(x + 0.028 * H, top + 0.07 * H + len, x, top + 0.08 * H + len);
            cheese.quadTo(x - 0.028 * H, top + 0.07 * H + len, x - 0.025 * H, top + 0.07 * H);
        }
        cheese.lineTo(-halfW * 1.1, top + 0.07 * H);
        cheese.closePath();
        gc.setColor(c(CHEESE, light * 0.9));
        gc.fill(cheese);
        gc.setColor(c(CHEESE_DARK, light));
        gc.setStroke(new BasicStroke((float) (line * 0.8)));
        gc.draw(cheese);
        for (int i = 0; i < 6; i++) crack(gc, -halfW + r.nextDouble() * halfW * 2, top + 0.04 * H, Math.PI / 2 + (r.nextDouble() - 0.5), 0.05 * H, line, r, 1);
        grime(gc, tri.getBounds2D(), seed + 21, 14, light);
        // 해진 펠트 구멍 + 실밥
        gc.setColor(c(HOLE, Math.max(light, 0.4)));
        gc.fill(blob(-0.12 * H, 0.05 * H, 0.025 * H, 0.018 * H, seed + 22, 0.35, 8));
        gc.fill(blob(0.1 * H, -0.05 * H, 0.014 * H, 0.012 * H, seed + 23, 0.35, 8));
        gc.dispose();
        stitchLine(g, new double[]{-halfW + 0.02 * H, top + 0.05 * H, -0.05 * H, tipY - 0.06 * H}, line, light);
        outline(g, tri, line * 1.3, light);

        // 위쪽 말린 크러스트 (금 감)
        Path2D crust = blob(0, top - 0.005 * H, halfW * 1.04, 0.055 * H, seed + 24, 0.05, 18);
        g.setPaint(new GradientPaint(0, (float) (top - 0.06 * H), c(new Color(0xb8904a), light),
                0, (float) (top + 0.05 * H), c(new Color(0x5e4220), light)));
        g.fill(crust);
        Graphics2D gk = (Graphics2D) g.create();
        gk.clip(crust);
        for (int i = 0; i < 7; i++) crack(gk, -halfW + i * halfW / 3.3 + r.nextDouble() * 0.04 * H, top - 0.05 * H, Math.PI / 2 + (r.nextDouble() - 0.5) * 0.6, 0.06 * H, line, r, 1);
        grime(gk, crust.getBounds2D(), seed + 25, 5, light);
        gk.dispose();
        outline(g, crust, line * 1.3, light);

        // 페퍼로니 눈 두 개 (검은 눈구멍이 뚫림) + 실에 매달린 세 번째
        double eyeY = top + 0.16 * H;
        pepperoniEye(g, -0.11 * H, eyeY + 0.005 * H, 0.068 * H, light, line, seed + 30);
        pepperoniEye(g, 0.095 * H, eyeY - 0.008 * H, 0.062 * H, light, line, seed + 31);
        double hx = 0.21 * H + Math.sin(p.armR() * 3) * 0.012 * H, hy = eyeY + 0.17 * H;
        g.setColor(c(THREAD, light));
        g.setStroke(new BasicStroke((float) (line * 0.7)));
        g.draw(new QuadCurve2D.Double(0.15 * H, eyeY + 0.04 * H, 0.22 * H, eyeY + 0.08 * H, hx, hy - 0.045 * H));
        Path2D loose = blob(hx, hy, 0.045 * H, 0.04 * H, seed + 32, 0.12, 10);
        fillRough(g, loose, PEPPERONI, light, seed + 33, line);

        // 너무 넓은 웃음 + 누런 이 + 살점처럼 늘어진 치즈
        double my = top + 0.3 * H, mw = 0.2 * H;
        double open = 0.05 * H + 0.08 * H * p.mouth();
        Path2D grin = new Path2D.Double();
        grin.moveTo(-mw, my - 0.035 * H);
        grin.quadTo(0, my + 0.02 * H, mw * 1.05, my - 0.05 * H);
        grin.quadTo(mw * 0.6, my + open + 0.04 * H, 0, my + open + 0.045 * H);
        grin.quadTo(-mw * 0.65, my + open + 0.03 * H, -mw, my - 0.035 * H);
        grin.closePath();
        g.setColor(c(HOLE, Math.max(0.6, light)));
        g.fill(grin);
        Graphics2D gt = (Graphics2D) g.create();
        gt.clip(grin);
        Random rt = new Random(seed + 34);
        for (int i = 0; i < 11; i++) { // 윗니 (몇 개는 빠짐)
            if (i == 3 || i == 8) continue;
            double x = -mw + 2 * mw * (i + 0.1) / 11;
            double tw = 2 * mw / 11 * 0.82, th = (0.04 + rt.nextDouble() * 0.02) * H;
            Path2D tooth = blob(x + tw / 2, my - 0.03 * H + th * 0.4, tw / 2, th / 1.6, seed + 35 + i, 0.12, 8);
            gt.setColor(c(TOOTH, light));
            gt.fill(tooth);
            gt.setColor(c(new Color(0x6e5e3a), light));
            gt.setStroke(new BasicStroke((float) (line * 0.7)));
            gt.draw(tooth);
        }
        for (int i = 0; i < 8; i++) { // 아랫니
            double x = -mw * 0.75 + 1.5 * mw * (i + 0.2) / 8;
            double th = (0.02 + rt.nextDouble() * 0.015) * H, bot = my + open + 0.035 * H - Math.abs(x) / mw * 0.02 * H;
            Path2D tooth = blob(x + 0.01 * H, bot - th * 0.4, 0.011 * H, th / 1.6, seed + 50 + i, 0.15, 8);
            gt.setColor(c(TOOTH.darker(), light));
            gt.fill(tooth);
        }
        // 이 사이로 늘어진 치즈 가닥
        for (int i = 0; i < 5; i++) {
            double x = -mw * 0.7 + i * mw * 0.35 + rt.nextDouble() * 0.02 * H;
            double y0 = my - 0.005 * H, y1 = my + open * (0.6 + rt.nextDouble() * 0.5) + 0.02 * H;
            Path2D str = new Path2D.Double();
            str.moveTo(x - 0.01 * H, y0);
            str.quadTo(x - 0.004 * H, (y0 + y1) / 2, x - 0.002 * H, y1);
            str.quadTo(x + 0.008 * H, y1 + 0.012 * H, x + 0.006 * H, y1 - 0.004 * H);
            str.quadTo(x + 0.006 * H, (y0 + y1) / 2, x + 0.012 * H, y0);
            str.closePath();
            gt.setColor(c(CHEESE, light * 0.95));
            gt.fill(str);
            gt.setColor(c(CHEESE_DARK, light));
            gt.setStroke(new BasicStroke((float) (line * 0.5)));
            gt.draw(str);
        }
        gt.dispose();
        outline(g, grin, line * 1.2, light);
        // 칠이 벗겨진 입가
        g.setColor(UiStyle.alpha(c(CRUST_DARK, light), 0.7));
        g.fill(blob(mw * 0.9, my - 0.06 * H, 0.03 * H, 0.015 * H, seed + 60, 0.3, 8));
    }

    /** 페퍼로니 눈: 둔한 빨간 원에 검은 눈구멍이 뚫림 (눈동자는 eyes() 에서) */
    private static void pepperoniEye(Graphics2D g, double x, double y, double r, double light, double line, long seed) {
        Path2D disc = blob(x, y, r, r * 0.96, seed, 0.06, 12);
        fillRough(g, disc, PEPPERONI, light, seed + 1, line);
        g.setColor(c(new Color(0x5e241a), light));
        g.fill(new Ellipse2D.Double(x - r * 0.75, y + r * 0.35, r * 0.25, r * 0.22));
        g.fill(new Ellipse2D.Double(x + r * 0.5, y - r * 0.7, r * 0.22, r * 0.2));
        Path2D hole = blob(x + r * 0.05, y + r * 0.02, r * 0.52, r * 0.55, seed + 2, 0.15, 10);
        g.setColor(c(HOLE, Math.max(light, 0.6)));
        g.fill(hole);
    }

    // ==================================================================
    // ④ 깨진 오뚝이
    // ==================================================================

    private static void rolyPoly(Graphics2D g, double H, double light, Pose p) {
        double line = lineWidth(H, 0.007);
        long seed = 404;
        double cy = 0.04 * H, rx = 0.36 * H, ry = 0.46 * H;
        double split = 0.02 * H + 0.06 * H * p.mouth(); // 갈라진 틈의 너비

        // 알 모양 몸 (아래가 무겁고 넓음)
        Path2D egg = new Path2D.Double();
        Random r = new Random(seed);
        for (int i = 0; i <= 40; i++) {
            double a = -Math.PI / 2 + Math.PI * 2 * i / 40;
            double k = 1 + (r.nextDouble() - 0.5) * 0.02;
            double x = rx * Math.cos(a) * (1 + 0.13 * Math.sin(a)) * k, y = cy + ry * Math.sin(a) * k;
            if (i == 0) egg.moveTo(x, y);
            else egg.lineTo(x, y);
        }
        egg.closePath();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-rx * 0.35, cy - ry * 0.45), (float) (ry * 1.5),
                new float[]{0f, 0.55f, 1f}, new Color[]{c(ROLY_RED_LIGHT, light), c(ROLY_RED, light), c(new Color(0x2e0c0a), light)}));
        g.fill(egg);
        Graphics2D gb = (Graphics2D) g.create();
        gb.clip(egg);
        // 더러운 크림색 배 + 번진 금색 무늬
        Path2D belly = blob(-0.03 * H, cy + ry * 0.55, rx * 0.5, ry * 0.32, seed + 1, 0.12, 14);
        gb.setColor(c(ROLY_CREAM, light * 0.7));
        gb.fill(belly);
        gb.setColor(UiStyle.alpha(c(ROLY_GOLD, light), 0.55));
        gb.setStroke(new BasicStroke((float) (line * 1.8), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int k = 0; k < 3; k++) {
            double ox = -rx * 0.35 + k * rx * 0.32, oy = cy + ry * 0.5 + (k % 2) * 0.03 * H;
            Path2D swirl = new Path2D.Double();
            swirl.moveTo(ox - 0.04 * H, oy);
            swirl.quadTo(ox - 0.04 * H, oy - 0.05 * H, ox, oy - 0.045 * H);
            swirl.quadTo(ox + 0.04 * H, oy - 0.03 * H, ox + 0.01 * H, oy + 0.008 * H);
            gb.draw(swirl);
        }
        gb.setColor(UiStyle.alpha(c(ROLY_GOLD, light), 0.4));
        gb.fill(blob(rx * 0.2, cy + ry * 0.68, 0.06 * H, 0.02 * H, seed + 2, 0.4, 9)); // 번진 금칠
        // 칠이 벗겨져 회색 나무가 보이는 자리
        for (int i = 0; i < 9; i++) {
            double px = (r.nextDouble() - 0.5) * rx * 1.7, py = cy + (r.nextDouble() - 0.55) * ry * 1.6;
            gb.setColor(c(ROLY_WOOD, light));
            gb.fill(blob(px, py, (0.02 + r.nextDouble() * 0.04) * H, (0.015 + r.nextDouble() * 0.025) * H, seed + 10 + i, 0.4, 9));
        }
        grime(gb, egg.getBounds2D(), seed + 20, 14, light);
        // 표면의 잔금
        gb.setColor(c(new Color(0x1a0a08), light));
        for (int i = 0; i < 9; i++) {
            crack(gb, (r.nextDouble() - 0.5) * rx * 1.6, cy + (r.nextDouble() - 0.5) * ry * 1.5, r.nextDouble() * Math.PI * 2,
                    (0.06 + r.nextDouble() * 0.08) * H, line, r, 1);
        }

        Random rt = new Random(seed + 30);

        // 머리 꼭대기부터 배까지 갈라진 큰 틈 (속은 어둠, 그 안에서 작은 눈이 내다봄)
        double[][] spine = {{0.04, -0.42}, {0.0, -0.36}, {0.05, -0.3}, {0.01, -0.24}, {0.06, -0.17}, {0.02, -0.1}, {0.07, -0.02}, {0.03, 0.06}, {0.08, 0.15}, {0.05, 0.24}};
        Path2D gap = new Path2D.Double();
        for (int i = 0; i < spine.length; i++) {
            double w = split * Math.sin(Math.PI * (i + 0.5) / spine.length) + 0.004 * H;
            double x = spine[i][0] * H - w, y = spine[i][1] * H;
            if (i == 0) gap.moveTo(spine[0][0] * H, spine[0][1] * H - 0.02 * H);
            gap.lineTo(x, y);
        }
        for (int i = spine.length - 1; i >= 0; i--) {
            double w = split * Math.sin(Math.PI * (i + 0.5) / spine.length) + 0.004 * H;
            gap.lineTo(spine[i][0] * H + w + 0.006 * H * ((i % 2) * 2 - 1), spine[i][1] * H);
        }
        gap.closePath();
        gb.setColor(c(HOLE, Math.max(light, 0.8)));
        gb.fill(gap);
        gb.setColor(c(new Color(0x3a1410), light));
        gb.setStroke(new BasicStroke((float) (line * 0.9)));
        gb.draw(gap);
        // 틈에서 갈라져 나간 금
        for (int i = 1; i < spine.length - 1; i += 2) {
            crack(gb, spine[i][0] * H, spine[i][1] * H, (i % 4 == 1 ? Math.PI : 0) + (rt.nextDouble() - 0.5) * 0.8,
                    (0.05 + rt.nextDouble() * 0.05) * H, line * 1.2, rt, 2);
        }
        // 너무 넓게 다시 그린 일그러진 웃음: 큰 틈 위에 그려서 또렷하게 (덧칠한 붉은 입술, 삐죽한 누런 이, 입가의 금)
        double my = -0.04 * H, op = 0.03 * H * p.mouth();
        double lx = -0.28 * H, ly = my - 0.1 * H, rx2 = 0.3 * H, ry2 = my - 0.14 * H;
        Path2D smile = new Path2D.Double();
        smile.moveTo(lx, ly);
        smile.curveTo(-0.15 * H, my + 0.02 * H, 0.12 * H, my + 0.0, rx2, ry2);            // 윗선
        smile.curveTo(0.17 * H, my + 0.09 * H + op, -0.12 * H, my + 0.13 * H + op, lx, ly); // 아랫선 (아래로 처짐)
        smile.closePath();
        gb.setColor(c(new Color(0xb5483c), light));
        gb.setStroke(new BasicStroke((float) (line * 3.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        gb.draw(smile);
        gb.setColor(c(HOLE, Math.max(light, 0.7)));
        gb.fill(smile);
        Graphics2D gs = (Graphics2D) gb.create();
        gs.clip(smile);
        for (int i = 0; i < 13; i++) { // 위아래에서 삐죽 나온 이 (크기·간격 제각각)
            double t = (i + 0.3 + rt.nextDouble() * 0.4) / 13;
            double x = lx + (rx2 - lx) * t;
            double upY = my - 0.02 * H - (1 - Math.sin(Math.PI * t)) * 0.07 * H; // 입꼬리 쪽은 위로 올라감
            double tw = (0.012 + rt.nextDouble() * 0.012) * H, th = (0.025 + rt.nextDouble() * 0.035) * H;
            Path2D tooth = new Path2D.Double();
            if (i % 2 == 0) {
                tooth.moveTo(x - tw, upY - 0.02 * H);
                tooth.lineTo(x + (rt.nextDouble() - 0.5) * tw, upY + th);
                tooth.lineTo(x + tw, upY - 0.02 * H);
            } else {
                double lowY = my + 0.1 * H * Math.sin(Math.PI * t) + op;
                tooth.moveTo(x - tw, lowY + 0.03 * H);
                tooth.lineTo(x + (rt.nextDouble() - 0.5) * tw, lowY - th * 0.8);
                tooth.lineTo(x + tw, lowY + 0.03 * H);
            }
            tooth.closePath();
            gs.setColor(c(new Color(0xc4b591), light * 0.9));
            gs.fill(tooth);
            gs.setColor(c(new Color(0x4a3a28), light));
            gs.setStroke(new BasicStroke((float) (line * 0.6)));
            gs.draw(tooth);
        }
        gs.dispose();
        gb.setColor(c(HOLE, Math.max(light, 0.6)));
        crack(gb, lx, ly, Math.PI * 1.15, 0.09 * H, line * 1.6, rt, 2);
        crack(gb, rx2, ry2, -Math.PI * 0.15, 0.1 * H, line * 1.6, rt, 2);

        // 긁혀 파인 눈구멍 두 개 (비대칭) + 둘레의 긁힌 자국
        for (int s = -1; s <= 1; s += 2) {
            double ex = s < 0 ? -0.13 * H : 0.15 * H, ey = s < 0 ? -0.2 * H : -0.215 * H;
            Path2D gouge = blob(ex, ey, (s < 0 ? 0.058 : 0.048) * H, (s < 0 ? 0.04 : 0.05) * H, seed + 40 + s, 0.3, 9);
            gb.setColor(UiStyle.alpha(c(new Color(0xb8aea0), light * 0.8), 0.7));
            gb.setStroke(new BasicStroke((float) (line * 0.8), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int k = 0; k < 6; k++) {
                double a = rt.nextDouble() * Math.PI * 2, len = (0.03 + rt.nextDouble() * 0.04) * H;
                gb.draw(new Line2D.Double(ex + Math.cos(a) * 0.03 * H, ey + Math.sin(a) * 0.03 * H,
                        ex + Math.cos(a) * len, ey + Math.sin(a) * len));
            }
            gb.setColor(c(HOLE, Math.max(light, 0.7)));
            gb.fill(gouge);
        }
        gb.dispose();
        outline(g, egg, line * 1.2, light);
    }

    // ==================================================================
    // 눈 (몸과 같은 좌표계)
    // ==================================================================

    /** 종류별 눈. light < 0 이면 "어둠 위에 다시 그리기"(빛나는 부분만) */
    private static void eyes(Graphics2D g0, Kind kind, double H, double glow, double light, Pose p) {
        boolean overlay = light < 0;
        double li = overlay ? 1 : light;
        double line = lineWidth(H, 0.01);
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.transform(headFrame(kind, H));
            switch (kind) {
                case RABBIT -> {
                    double hx = 0.01 * H, hy = -0.2 * H;
                    // 화면 왼쪽: 굵은 X 실밥 눈 (빛날 때는 검붉게 달아오름)
                    double ex = hx - 0.05 * H, ey = hy - 0.02 * H, s = 0.024 * H;
                    if (glow > 0) glowDot(g, ex, ey, s * 2.6, new Color(200, 60, 60), glow * 0.45);
                    if (!overlay || glow > 0) {
                        g.setColor(overlay ? new Color(120, 40, 40, (int) (200 * glow)) : c(THREAD, li));
                        g.setStroke(new BasicStroke((float) (line * 1.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.draw(new Line2D.Double(ex - s, ey - s * 0.9, ex + s, ey + s));
                        g.draw(new Line2D.Double(ex - s * 0.9, ey + s, ex + s * 1.1, ey - s));
                    }
                    // 화면 오른쪽: 빈 구멍 속 작은 흰 눈동자
                    double px = hx + 0.058 * H, py = hy - 0.024 * H;
                    if (!overlay) {
                        g.setColor(c(HOLE, Math.max(li, 0.6)));
                        g.fill(blob(px, py, 0.03 * H, 0.033 * H, 9001, 0.2, 9));
                    }
                    pinPupil(g, px + 0.004 * H, py + 0.002 * H, 0.007 * H, glow, overlay);
                }
                case PORCELAIN -> {
                    double faceY = -0.23 * H;
                    double ex = -0.065 * H, ey = faceY - 0.012 * H;
                    double sx = 0.065 * H, sy = faceY - 0.012 * H;
                    if (glow > 0) {
                        glowDot(g, ex, ey, 0.08 * H * (1 + glow * 0.5), new Color(150, 200, 255), glow * 0.8);
                        glowDot(g, sx, sy + 0.004 * H, 0.025 * H, new Color(255, 60, 40), glow * 0.6);
                    }
                    if (!overlay) {
                        // 흰자가 다 보이게 노려보는 눈 + 아래 눈꺼풀 그늘
                        g.setColor(c(new Color(0xf2eee4), li));
                        g.fill(blob(ex, ey, 0.04 * H, 0.03 * H, 9101, 0.06, 12));
                        g.setColor(c(OUTLINE, li));
                        g.setStroke(new BasicStroke((float) (line * 0.7)));
                        g.draw(blob(ex, ey, 0.04 * H, 0.03 * H, 9101, 0.06, 12));
                    }
                    Color iris = UiStyle.mix(c(GLASS_BLUE, li), new Color(0xd8ecff), glow * 0.7);
                    g.setColor(iris);
                    g.fill(new Ellipse2D.Double(ex + 0.002 * H - 0.015 * H, ey - 0.015 * H, 0.03 * H, 0.03 * H));
                    g.setColor(glow > 0.5 ? new Color(0x101820) : c(HOLE, li));
                    g.fill(new Ellipse2D.Double(ex + 0.002 * H - 0.006 * H, ey - 0.006 * H, 0.012 * H, 0.012 * H));
                    if (!overlay) {
                        g.setColor(c(OUTLINE, li));
                        g.setStroke(new BasicStroke((float) (line * 0.55), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        for (int i = 0; i < 4; i++) {
                            double a = Math.PI + 0.45 + i * 0.7;
                            double x0 = ex + Math.cos(a) * 0.038 * H, y0 = ey + Math.sin(a) * 0.028 * H;
                            g.draw(new Line2D.Double(x0, y0, x0 + Math.cos(a) * 0.028 * H, y0 + Math.sin(a) * 0.03 * H));
                        }
                    }
                    // 빈 눈구멍 깊은 곳의 붉은 점
                    if (glow > 0) {
                        g.setColor(new Color(255, 70, 50, (int) (210 * glow)));
                        g.fill(new Ellipse2D.Double(sx - 0.005 * H, sy, 0.01 * H, 0.01 * H));
                    }
                }
                case SLICE -> {
                    double eyeY = -0.43 * H + 0.16 * H;
                    double[][] pts = {{-0.11 * H + 0.003 * H, eyeY + 0.007 * H}, {0.095 * H + 0.003 * H, eyeY - 0.006 * H}};
                    for (double[] e : pts) pinPupil(g, e[0], e[1], 0.008 * H, glow, overlay);
                }
                case ROLYPOLY -> {
                    // 긁혀 파인 눈구멍 깊은 곳의 희미한 흰 빛 + 틈 속에서 내다보는 작은 눈
                    pinPupil(g, -0.125 * H, -0.198 * H, 0.009 * H, glow, overlay);
                    pinPupil(g, 0.152 * H, -0.212 * H, 0.008 * H, glow, overlay);
                    double sx = 0.035 * H, sy = -0.27 * H;
                    double open = 0.02 * H + 0.06 * H * p.mouth();
                    double er = Math.min(0.022 * H, open * 0.75);
                    if (glow > 0) glowDot(g, sx, sy, er * 3, new Color(255, 245, 225), glow * 0.6);
                    g.setColor(overlay ? new Color(240, 235, 220, (int) (220 * glow)) : c(new Color(0xe6dfcf), Math.max(li, 0.5)));
                    g.fill(new Ellipse2D.Double(sx - er, sy - er * 0.75, er * 2, er * 1.5));
                    g.setColor(HOLE);
                    g.fill(new Ellipse2D.Double(sx - er * 0.35, sy - er * 0.4, er * 0.7, er * 0.8));
                }
            }
        } finally {
            g.dispose();
        }
    }

    /** 빈 구멍 속 작은 흰 눈동자 (빛나면 번짐) */
    private static void pinPupil(Graphics2D g, double x, double y, double r, double glow, boolean overlay) {
        if (glow > 0) glowDot(g, x, y, r * 7, new Color(250, 245, 225), glow * 0.9);
        if (overlay && glow <= 0) return;
        int a = overlay ? (int) (255 * Math.min(1, glow)) : 255;
        g.setColor(new Color(PUPIL.getRed(), PUPIL.getGreen(), PUPIL.getBlue(), a));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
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
    // 도구 (거친 모양·때·실밥·금·바늘·손가락)
    // ==================================================================

    /**
     * 울퉁불퉁한 둥근 덩어리: 타원 둘레의 점 n 개를 반지름 ±jag 만큼 흔든 뒤 중점을 지나는 곡선으로 잇는다.
     * 같은 seed 면 늘 같은 모양 (매 프레임 떨리지 않음)
     */
    static Path2D blob(double cx, double cy, double rx, double ry, long seed, double jag, int n) {
        Random r = new Random(seed);
        double[] xs = new double[n], ys = new double[n];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            double k = 1 + jag * (r.nextDouble() * 2 - 1);
            xs[i] = cx + Math.cos(a) * rx * k;
            ys[i] = cy + Math.sin(a) * ry * k;
        }
        Path2D p = new Path2D.Double();
        p.moveTo((xs[n - 1] + xs[0]) / 2, (ys[n - 1] + ys[0]) / 2);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            p.quadTo(xs[i], ys[i], (xs[i] + xs[j]) / 2, (ys[i] + ys[j]) / 2);
        }
        p.closePath();
        return p;
    }

    /** 꺾인 선(점 x,y,...)을 따라 점마다 너비(widths)가 다른 띠 (팔·다리·귀) */
    static Shape strip(double[] pts, double[] widths) {
        int n = pts.length / 2;
        double[] lx = new double[n], ly = new double[n], rx = new double[n], ry = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            double dx = pts[b * 2] - pts[a * 2], dy = pts[b * 2 + 1] - pts[a * 2 + 1];
            double len = Math.max(1e-9, Math.hypot(dx, dy));
            double nx = -dy / len, ny = dx / len, w = widths[Math.min(i, widths.length - 1)] / 2;
            lx[i] = pts[i * 2] + nx * w;
            ly[i] = pts[i * 2 + 1] + ny * w;
            rx[i] = pts[i * 2] - nx * w;
            ry[i] = pts[i * 2 + 1] - ny * w;
        }
        Path2D p = new Path2D.Double();
        p.moveTo(lx[0], ly[0]);
        for (int i = 1; i < n; i++) p.lineTo(lx[i], ly[i]);
        // 끝은 둥글게
        p.quadTo(pts[(n - 1) * 2] + (pts[(n - 1) * 2] - pts[(n - 2) * 2]) * 0.15, pts[(n - 1) * 2 + 1] + (pts[(n - 1) * 2 + 1] - pts[(n - 2) * 2 + 1]) * 0.15,
                rx[n - 1], ry[n - 1]);
        for (int i = n - 2; i >= 0; i--) p.lineTo(rx[i], ry[i]);
        p.closePath();
        return p;
    }

    /** 2차 곡선(시작 → 조절점 → 끝)을 따라 너비가 w0 → wMid → w1 로 변하는 띠 (축 늘어진 천 귀) */
    static Shape curveStrip(double x0, double y0, double cx, double cy, double x1, double y1, int n,
                            double w0, double wMid, double w1) {
        double[] pts = new double[n * 2], ws = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) (n - 1), u = 1 - t;
            pts[i * 2] = u * u * x0 + 2 * u * t * cx + t * t * x1;
            pts[i * 2 + 1] = u * u * y0 + 2 * u * t * cy + t * t * y1;
            ws[i] = t < 0.5 ? w0 + (wMid - w0) * t * 2 : wMid + (w1 - wMid) * (t - 0.5) * 2;
        }
        return strip(pts, ws);
    }

    /**
     * 채우고 아래쪽에 그늘을 깐 뒤 거친 윤곽선. 면이 크게 그려질 때(가로·세로 70 px 넘음, 연타 화면 등)는
     * 짧은 털·결 자국을 흩뿌려서 매끈한 만화 면이 아니라 낡고 엉킨 천처럼 보이게 한다.
     */
    private static void fillRough(Graphics2D g, Shape s, Color base, double light, long seed, double line) {
        g.setColor(c(base, light));
        g.fill(s);
        Rectangle2D b = s.getBounds2D();
        Graphics2D gs = (Graphics2D) g.create();
        gs.clip(s);
        gs.setPaint(new GradientPaint(0, (float) b.getMinY(), new Color(0, 0, 0, 0), 0, (float) b.getMaxY(), new Color(10, 6, 6, 120)));
        gs.fill(b);
        double sz = Math.min(b.getWidth(), b.getHeight());
        if (sz > 70) {
            Random r = new Random(seed * 7 + 3);
            int n = (int) Math.min(160, b.getWidth() * b.getHeight() / 900);
            gs.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < n; i++) {
                double x = b.getMinX() + r.nextDouble() * b.getWidth(), y = b.getMinY() + r.nextDouble() * b.getHeight();
                double a = Math.PI / 2 + (r.nextDouble() - 0.5) * 1.4, len = 3 + r.nextDouble() * 7;
                gs.setColor(r.nextBoolean() ? new Color(0, 0, 0, 55) : new Color(255, 240, 230, 22));
                gs.draw(new Line2D.Double(x, y, x + Math.cos(a) * len, y + Math.sin(a) * len));
            }
        }
        gs.dispose();
        outline(g, s, line, light);
    }

    /** 두 겹 윤곽선 (굵고 흐린 검정 + 가는 검정) → 깨끗한 만화 선보다 지저분하게 */
    private static void outline(Graphics2D g, Shape s, double line, double light) {
        g.setColor(UiStyle.alpha(c(OUTLINE, light), 0.45));
        g.setStroke(new BasicStroke((float) (line * 2.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(s);
        g.setColor(c(OUTLINE, light));
        g.setStroke(new BasicStroke((float) line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(s);
    }

    /** 때·얼룩: 반투명 갈색 덩어리 + 아래로 흐른 줄 (이미 clip 된 Graphics2D 에) */
    private static void grime(Graphics2D g, Rectangle2D b, long seed, int count, double light) {
        Random r = new Random(seed);
        for (int i = 0; i < count; i++) {
            double x = b.getMinX() + r.nextDouble() * b.getWidth(), y = b.getMinY() + r.nextDouble() * b.getHeight();
            double rr = (0.08 + r.nextDouble() * 0.18) * Math.min(b.getWidth(), b.getHeight());
            g.setColor(UiStyle.alpha(c(GRIME, light), 0.18 + r.nextDouble() * 0.25));
            g.fill(blob(x, y, rr, rr * (0.5 + r.nextDouble() * 0.6), seed * 31 + i, 0.35, 8));
            if (i % 3 == 0) {
                g.fill(new Rectangle2D.Double(x - rr * 0.08, y, rr * 0.16, rr * (1.2 + r.nextDouble() * 1.5)));
            }
        }
    }

    /** 실밥 줄 (꺾인 선을 따라 짧은 사선 땀) */
    private static void stitchLine(Graphics2D g, double[] pts, double line, double light) {
        g.setColor(c(THREAD, light));
        g.setStroke(new BasicStroke((float) line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i + 3 < pts.length; i += 2) {
            double x0 = pts[i], y0 = pts[i + 1], x1 = pts[i + 2], y1 = pts[i + 3];
            double len = Math.hypot(x1 - x0, y1 - y0);
            int n = Math.max(2, (int) (len / (line * 5)));
            double nx = -(y1 - y0) / len, ny = (x1 - x0) / len;
            for (int k = 0; k <= n; k++) {
                double t = k / (double) n, x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t;
                g.draw(new Line2D.Double(x - nx * line * 1.6, y - ny * line * 1.6, x + nx * line * 1.6 + (x1 - x0) / len * line, y + ny * line * 1.6 + (y1 - y0) / len * line));
            }
        }
    }

    /** 금 하나: (x, y) 에서 angle 방향으로 지그재그, depth 만큼 가지를 침 */
    private static void crack(Graphics2D g, double x, double y, double angle, double len, double line, Random r, int depth) {
        Path2D p = new Path2D.Double();
        p.moveTo(x, y);
        double cx = x, cy = y;
        int seg = 4;
        for (int i = 1; i <= seg; i++) {
            double a = angle + (r.nextDouble() - 0.5) * 0.9;
            cx += Math.cos(a) * len / seg;
            cy += Math.sin(a) * len / seg;
            p.lineTo(cx, cy);
            if (depth > 0 && i == 2) crack(g, cx, cy, angle + (r.nextBoolean() ? 0.8 : -0.8), len * 0.45, line * 0.8, r, depth - 1);
        }
        g.setStroke(new BasicStroke((float) (line * 0.9), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(p);
    }

    /** 바늘 이빨 하나 (뿌리가 굵고 끝이 뾰족, 금속 빛) */
    private static void needle(Graphics2D g, double x0, double y0, double x1, double y1, double w, double light) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 0.5) return;
        double nx = -(y1 - y0) / len * w / 2, ny = (x1 - x0) / len * w / 2;
        Path2D n = new Path2D.Double();
        n.moveTo(x0 + nx, y0 + ny);
        n.lineTo(x1, y1);
        n.lineTo(x0 - nx, y0 - ny);
        n.closePath();
        g.setColor(c(NEEDLE, light));
        g.fill(n);
        g.setColor(c(new Color(0x5a5e64), light));
        g.setStroke(new BasicStroke((float) Math.max(0.5, w * 0.25)));
        g.draw(n);
    }

    /**
     * 가늘고 긴 손가락 n 개 (손목 (x, y) 에서 팔 방향 angle 쪽으로, 끝이 살짝 굽음).
     * spread = 벌어짐 정도, side = 왼손 -1 / 오른손 +1 (굽는 방향)
     */
    private static void claws(Graphics2D g, double x, double y, double angle, double len, int n, double spread,
                              double line, double light, Color color, int side) {
        for (int i = 0; i < n; i++) {
            double a = angle + (i - (n - 1) / 2.0) * 0.32 * spread;
            double l = len * (i == 0 || i == n - 1 ? 0.78 : 1.0);
            double mx = x - Math.sin(a) * l * 0.55, my = y + Math.cos(a) * l * 0.55;
            double a2 = a + side * 0.35;
            double ex = mx - Math.sin(a2) * l * 0.5, ey = my + Math.cos(a2) * l * 0.5;
            g.setColor(c(OUTLINE, light));
            g.setStroke(new BasicStroke((float) (line * 2.4), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D f = new Path2D.Double();
            f.moveTo(x, y);
            f.quadTo(mx, my, ex, ey);
            g.draw(f);
            g.setColor(c(color, light));
            g.setStroke(new BasicStroke((float) (line * 1.3), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(f);
        }
    }

    /** 선 굵기: 키에 비례하되 1~3.5 px (아주 크게 그려도 굵고 깨끗한 만화 선이 되지 않게) */
    private static double lineWidth(double H, double k) {
        return Math.max(1, Math.min(3.5, H * k));
    }

    /** 밝기에 따라 원래 색과 실루엣(거의 검정) 사이를 섞는다 */
    private static Color c(Color base, double light) {
        return UiStyle.mix(DARK, base, Math.max(0, Math.min(1, light)));
    }
}
