package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.Random;

import mommy.client.ui.CreepyDollArt.Kind;
import mommy.client.ui.CreepyDollArt.Pose;

/**
 * DOOR 컷신 대체 그림 (대개편, 영상 video/DOOR.mp4 가 없을 때 슬라이드로 보인다).
 *   open  : 동트는 정상의 뒷골목. 깨진 항아리 조각을 뒤로하고, 엄마·아빠가 살짝 열린 가게 뒷문 앞에 선다(뒷모습)
 *   slam  : 어둠 속에서 철문이 쾅 닫힌다. 문틈의 빛이 사라지는 순간과 먼지
 *   dark  : 완전한 어둠, 멀리 작은 눈빛 둘 ("마미?")
 *   rush  : 손전등 빛 끝에서 박사의 인형들과 해피 박사가 달려든다 (점프스케어 다음 장)
 * 1280×720 기준 좌표. 인형·박사는 CreepyDollArt·DoctorArt 를 쓴다. 피·잔혹 표현 없이 어둠·눈빛·실루엣으로만.
 *
 * 담당: 연출·UI팀(그래픽) — 대개편 흐름 팀이 추가
 */
final class DoorArt {

    private static final Color BRICK = new Color(0x3a2a26);
    private static final Color BRICK_DARK = new Color(0x241a18);
    private static final Color STEEL = new Color(0x4b5058);
    private static final Color STEEL_DARK = new Color(0x2a2d33);
    private static final Color SHARD = new Color(0x6a3e24);

    private DoorArt() {
    }

    /** 동트는 뒷골목, 살짝 열린 가게 뒷문 앞의 두 사람 (뒷모습), 발밑의 깨진 항아리 조각 */
    static void open(Graphics2D g) {
        ArtKit.sky(g, new float[]{0f, 0.45f, 1f},
                new Color[]{new Color(0x2a2f45), new Color(0x6b5a62), new Color(0x2a2224)});
        // 벽돌 벽 (가게 뒤편)
        g.setPaint(new GradientPaint(0, 120, BRICK, 0, 600, BRICK_DARK));
        g.fill(new Rectangle2D.Double(0, 120, 1280, 480));
        bricks(g, 120, 600);
        // 지붕 처마
        g.setColor(new Color(0x15100f));
        g.fill(new Rectangle2D.Double(0, 104, 1280, 22));
        // 문틀 + 살짝 열린 철문 (안쪽은 따뜻한 어둠)
        double dx = 560, dy = 250, dw = 170, dh = 330;
        g.setColor(new Color(0x120c0a));
        g.fill(new Rectangle2D.Double(dx - 12, dy - 12, dw + 24, dh + 12));
        g.setPaint(new GradientPaint((float) dx, (float) dy, new Color(0x3a2414), (float) (dx + dw), (float) dy, new Color(0x0a0605)));
        g.fill(new Rectangle2D.Double(dx, dy, dw, dh));
        ArtKit.glow(g, dx + 40, dy + dh * 0.55, 120, new Color(0xffb36a), 70);
        // 문짝 (오른쪽으로 열려 원근으로 좁아짐)
        Path2D leaf = new Path2D.Double();
        leaf.moveTo(dx + dw * 0.42, dy);
        leaf.lineTo(dx + dw + 30, dy - 18);
        leaf.lineTo(dx + dw + 30, dy + dh + 10);
        leaf.lineTo(dx + dw * 0.42, dy + dh);
        leaf.closePath();
        g.setPaint(new GradientPaint((float) (dx + dw * 0.4), 0, STEEL, (float) (dx + dw + 30), 0, STEEL_DARK));
        g.fill(leaf);
        g.setColor(new Color(0x15171b));
        g.setStroke(new BasicStroke(3));
        g.draw(leaf);
        g.setStroke(new BasicStroke(2));
        g.draw(new Line2D.Double(dx + dw * 0.6, dy + dh * 0.33, dx + dw + 20, dy + dh * 0.3));
        g.draw(new Line2D.Double(dx + dw * 0.6, dy + dh * 0.66, dx + dw + 20, dy + dh * 0.68));
        g.setColor(new Color(0x8a8f96));
        g.fill(new Ellipse2D.Double(dx + dw * 0.5, dy + dh * 0.5, 10, 14)); // 손잡이
        // 문 위 꺼진 비상등
        g.setColor(new Color(0x2c2f2a));
        g.fill(new Rectangle2D.Double(dx + dw / 2 - 26, dy - 44, 52, 18));
        // 땅
        g.setPaint(new GradientPaint(0, 580, new Color(0x2c2826), 0, 720, new Color(0x0e0c0c)));
        g.fill(new Rectangle2D.Double(0, 580, 1280, 140));
        // 깨진 항아리 조각 (두 무더기)
        shards(g, 330, 650, 11);
        shards(g, 930, 660, 7);
        // 엄마·아빠 뒷모습 (항아리 밖으로 나와 처음 두 발로 선 모습)
        ArtKit.glow(g, 640, 560, 260, new Color(0xffd9a0), 26);
        ArtKit.person(g, 520, 690, 300, true, new Color(0x161012));
        ArtKit.person(g, 760, 696, 320, false, new Color(0x121013));
        // 아빠 손에 든 큰 쇠망치 (자루가 땅으로)
        g.setColor(new Color(0x24201c));
        g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(830, 470, 880, 690));
        g.setColor(new Color(0x1e2024));
        Path2D head = new Path2D.Double();
        head.moveTo(855, 670);
        head.lineTo(915, 656);
        head.lineTo(922, 690);
        head.lineTo(862, 704);
        head.closePath();
        g.fill(head);
    }

    /** 철문이 쾅 닫히는 순간: 문틈의 빛이 가는 선으로 남고 먼지가 날린다 */
    static void slam(Graphics2D g) {
        g.setColor(new Color(0x050404));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 닫힌 문의 윤곽 (안쪽에서 본 모습)
        g.setColor(new Color(0x101114));
        g.fill(new Rectangle2D.Double(470, 120, 340, 600));
        g.setColor(new Color(0x1a1c20));
        g.setStroke(new BasicStroke(4));
        g.draw(new Rectangle2D.Double(470, 120, 340, 600));
        // 문틈 빛 (마지막 한 줄)
        g.setColor(new Color(255, 214, 160, 200));
        g.fill(new Rectangle2D.Double(806, 120, 4, 600));
        ArtKit.glow(g, 808, 420, 160, new Color(0xffc890), 60);
        // 먼지
        Random rnd = new Random(41);
        for (int i = 0; i < 160; i++) {
            double x = 700 + rnd.nextGaussian() * 140, y = 140 + rnd.nextDouble() * 560, r = 1 + rnd.nextDouble() * 2.4;
            g.setColor(new Color(220, 200, 170, 30 + rnd.nextInt(90)));
            g.fill(new Ellipse2D.Double(x, y, r, r));
        }
        // 충격선
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 255, 255, 60));
        for (int i = 0; i < 9; i++) {
            double a = -1.2 + i * 0.3;
            g.draw(new Line2D.Double(808 + Math.cos(a) * 60, 420 + Math.sin(a) * 60,
                    808 + Math.cos(a) * 150, 420 + Math.sin(a) * 150));
        }
    }

    /** 완전한 어둠, 멀리 작은 눈빛 둘 */
    static void dark(Graphics2D g) {
        g.setColor(Color.BLACK);
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        ArtKit.glow(g, 618, 330, 36, new Color(0xfff1b8), 60);
        ArtKit.glow(g, 662, 334, 30, new Color(0xfff1b8), 50);
        g.setColor(new Color(0x9c8f62));
        g.fill(new Ellipse2D.Double(612, 324, 12, 12));
        g.fill(new Ellipse2D.Double(657, 329, 10, 10));
    }

    /** 손전등 빛 끝에서 인형들과 해피 박사가 달려든다 */
    static void rush(Graphics2D g) {
        g.setColor(new Color(0x050406));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 손전등 원뿔 (아래 가운데에서 위로)
        Path2D cone = new Path2D.Double();
        cone.moveTo(560, 720);
        cone.lineTo(720, 720);
        cone.lineTo(1150, 80);
        cone.lineTo(130, 80);
        cone.closePath();
        g.setPaint(new GradientPaint(0, 720, new Color(255, 236, 190, 70), 0, 80, new Color(255, 236, 190, 8)));
        g.fill(cone);
        // 복도 바닥 줄
        g.setColor(new Color(0x1a1714));
        g.setStroke(new BasicStroke(2));
        for (int i = 0; i < 6; i++) {
            double y = 430 + i * i * 12;
            g.draw(new Line2D.Double(0, y, 1280, y));
        }
        // 뒤에서 키 큰 박사 (빛나는 안경)
        DoctorArt.draw(g, 640, 470, 330, 0.25, 1.0, 0.08);
        // 앞으로 달려드는 인형 넷 (가까울수록 크게, 밝게)
        CreepyDollArt.draw(g, Kind.PORCELAIN, 400, 420, 180, 0.45, 0.9, Pose.lunge(0.6));
        CreepyDollArt.draw(g, Kind.SLICE, 900, 430, 220, 0.5, 0.9, Pose.lunge(0.8));
        CreepyDollArt.draw(g, Kind.ROLYPOLY, 250, 560, 230, 0.65, 1.0, Pose.lunge(0.9));
        CreepyDollArt.draw(g, Kind.RABBIT, 1010, 560, 300, 0.7, 1.0, Pose.lunge(1.0));
        ArtKit.vignette(g, 0.5);
    }

    // ------------------------------------------------------------------

    /** 벽돌 줄눈 */
    private static void bricks(Graphics2D g, double top, double bottom) {
        g.setColor(new Color(0x1a1211));
        g.setStroke(new BasicStroke(2));
        int row = 0;
        for (double y = top; y < bottom; y += 28, row++) {
            g.draw(new Line2D.Double(0, y, 1280, y));
            double off = (row % 2) * 34;
            for (double x = off; x < 1280; x += 68) g.draw(new Line2D.Double(x, y, x, y + 28));
        }
    }

    /** 깨진 옹기 조각 무더기 */
    private static void shards(Graphics2D g, double cx, double cy, int count) {
        Random rnd = new Random((long) (cx * 7 + cy));
        for (int i = 0; i < count; i++) {
            double x = cx + rnd.nextGaussian() * 60, y = cy + rnd.nextGaussian() * 12;
            double s = 10 + rnd.nextDouble() * 22, a = rnd.nextDouble() * Math.PI;
            Path2D p = new Path2D.Double();
            for (int k = 0; k < 4; k++) {
                double t = a + k * Math.PI / 2 + rnd.nextDouble() * 0.6;
                double r = s * (0.5 + rnd.nextDouble() * 0.5);
                if (k == 0) p.moveTo(x + Math.cos(t) * r, y + Math.sin(t) * r * 0.5);
                else p.lineTo(x + Math.cos(t) * r, y + Math.sin(t) * r * 0.5);
            }
            p.closePath();
            g.setColor(UiStyle.mix(SHARD, Color.BLACK, rnd.nextDouble() * 0.5));
            g.fill(p);
            g.setColor(new Color(0x1a0f08));
            g.setStroke(new BasicStroke(1.5f));
            g.draw(p);
        }
    }
}
