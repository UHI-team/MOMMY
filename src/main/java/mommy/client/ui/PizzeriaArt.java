package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Random;

import mommy.common.Role;

/**
 * 피자가게 장면 그림: 비 오는 가게 앞, 손전등 속 가게 안, 인형, 점프스케어, 추락, 낭떠러지 아래.
 * 1280×720 기준 좌표.
 *
 * 담당: 연출·UI팀
 */
final class PizzeriaArt {

    private PizzeriaArt() {
    }

    /** 비 오는 밤, 네온 간판이 깜빡이는 피자가게 앞. 엄마·아빠가 손전등을 들고 다가간다 */
    static void exterior(Graphics2D g) {
        ArtKit.sky(g, new Color(0x06070f), new Color(0x121522));
        // 뒤쪽 건물들
        g.setColor(new Color(0x0a0c15));
        g.fill(new Rectangle2D.Double(0, 140, 260, 520));
        g.fill(new Rectangle2D.Double(1010, 90, 270, 570));
        g.setColor(new Color(0x14182a));
        for (int i = 0; i < 6; i++) {
            g.fill(new Rectangle2D.Double(30 + (i % 3) * 70, 190 + (i / 3) * 110, 36, 50));
            g.fill(new Rectangle2D.Double(1040 + (i % 3) * 75, 150 + (i / 3) * 120, 36, 50));
        }
        // 가게 벽
        g.setColor(new Color(0x16121b));
        g.fill(new Rectangle2D.Double(290, 190, 700, 470));
        // 차양 (빛바랜 줄무늬)
        for (int i = 0; i < 14; i++) {
            Path2D stripe = new Path2D.Double();
            double x0 = 290 + i * 50;
            stripe.moveTo(x0, 300);
            stripe.lineTo(x0 + 50, 300);
            stripe.lineTo(x0 + 56, 345);
            stripe.lineTo(x0 - 6, 345);
            stripe.closePath();
            g.setColor(i % 2 == 0 ? new Color(0x3e161b) : new Color(0x1d1014));
            g.fill(stripe);
        }

        // 네온 간판 "해피 피자" ("해피"는 꺼져 가고 "피자"만 밝음)
        g.setColor(new Color(0x0a0a0e));
        g.fill(new Rectangle2D.Double(420, 200, 440, 90));
        g.setFont(UiFonts.bold(62));
        FontMetrics fm = g.getFontMetrics();
        String dim = "해피 ", bright = "피자";
        int tw = fm.stringWidth(dim + bright);
        int tx = 640 - tw / 2, ty = 268;
        ArtKit.glow(g, 640 + fm.stringWidth(dim) / 2.0, 245, 260, new Color(0xff4a5a), 90);
        neonText(g, dim, tx, ty, new Color(0x5a2028), 0.25);
        neonText(g, bright, tx + fm.stringWidth(dim), ty, new Color(0xff6070), 1.0);

        // 어두운 유리창 (빗물 반사 줄)
        Rectangle2D w1 = new Rectangle2D.Double(330, 370, 220, 210);
        Rectangle2D w2 = new Rectangle2D.Double(730, 370, 220, 210);
        for (Rectangle2D w : new Rectangle2D[]{w1, w2}) {
            g.setColor(new Color(0x07080d));
            g.fill(w);
            g.setColor(new Color(255, 120, 130, 22));
            g.fill(new Rectangle2D.Double(w.getX() + 30, w.getY(), 20, w.getHeight()));
            g.setColor(new Color(0x2a2230));
            g.setStroke(new BasicStroke(4));
            g.draw(w);
        }
        // 살짝 열린 문
        g.setColor(new Color(0x020203));
        g.fill(new Rectangle2D.Double(585, 380, 110, 280));
        g.setColor(new Color(0x221c26));
        Path2D door = new Path2D.Double();
        door.moveTo(605, 380);
        door.lineTo(695, 380);
        door.lineTo(695, 660);
        door.lineTo(605, 660);
        door.closePath();
        g.fill(door);
        g.setColor(new Color(0x000000));
        g.fill(new Rectangle2D.Double(585, 380, 20, 280)); // 열린 틈

        // 인도 + 물웅덩이에 비친 간판
        g.setColor(new Color(0x0b0c12));
        g.fill(new Rectangle2D.Double(0, 660, 1280, 60));
        g.setColor(new Color(255, 96, 112, 45));
        g.fill(new Ellipse2D.Double(540, 680, 260, 22));
        g.setColor(new Color(255, 96, 112, 70));
        g.fill(new Rectangle2D.Double(620, 686, 110, 5));

        // 손전등 빛 (아빠 손에서 문 쪽으로)
        Path2D beam = new Path2D.Double();
        beam.moveTo(340, 520);
        beam.lineTo(600, 420);
        beam.lineTo(640, 600);
        beam.closePath();
        g.setPaint(new GradientPaint(340, 520, new Color(255, 240, 200, 110), 620, 500, new Color(255, 240, 200, 0)));
        g.fill(beam);

        // 앞쪽에 뒷모습의 엄마·아빠
        ArtKit.person(g, 230, 740, 330, true, new Color(0x030305));
        ArtKit.person(g, 330, 745, 350, false, new Color(0x030305));

        ArtKit.rain(g, 3, 520, new Color(0xa8b4d0));
    }

    private static void neonText(Graphics2D g, String s, int x, int y, Color c, double strength) {
        g.setStroke(new BasicStroke(8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Shape outline = g.getFont().createGlyphVector(g.getFontRenderContext(), s).getOutline(x, y);
        g.setColor(UiStyle.alpha(c, 0.25 * strength));
        g.draw(outline);
        g.setColor(c);
        g.fill(outline);
        g.setColor(UiStyle.alpha(Color.WHITE, 0.55 * strength));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(outline);
    }

    /** 손전등 원뿔 안에만 보이는 어둡고 추운 가게 안 (넘어진 의자, 고깔모자, 바람 빠진 풍선) */
    static void inside(Graphics2D g) {
        g.setColor(new Color(0x030304));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        Path2D cone = new Path2D.Double();
        cone.moveTo(150, 720);
        cone.lineTo(760, 200);
        cone.lineTo(1280, 420);
        cone.lineTo(1280, 640);
        cone.lineTo(260, 760);
        cone.closePath();

        Graphics2D gc = (Graphics2D) g.create();
        gc.clip(cone);
        // 체크무늬 바닥
        gc.setColor(new Color(0x2a2626));
        gc.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        for (int i = 0; i < 20; i++) {
            for (int j = 0; j < 8; j++) {
                if ((i + j) % 2 == 0) continue;
                gc.setColor(new Color(0x141213));
                gc.fill(new Rectangle2D.Double(i * 70 - (j * 18), 470 + j * 34, 70, 34));
            }
        }
        // 벽
        gc.setColor(new Color(0x2e2228));
        gc.fill(new Rectangle2D.Double(0, 0, 1280, 470));
        // 늘어진 축하 장식 줄
        gc.setStroke(new BasicStroke(3));
        for (int i = 0; i < 12; i++) {
            double x = 620 + i * 60;
            gc.setColor(i % 2 == 0 ? new Color(0x7a3a3a) : new Color(0x3a5a7a));
            Path2D flag = new Path2D.Double();
            flag.moveTo(x, 290 + Math.sin(i * 0.5) * 10);
            flag.lineTo(x + 40, 290 + Math.sin(i * 0.5 + 0.5) * 10);
            flag.lineTo(x + 20, 330);
            flag.closePath();
            gc.fill(flag);
        }
        // 둥근 탁자들
        table(gc, 820, 470, 120);
        table(gc, 1110, 450, 100);
        // 넘어진 의자
        Graphics2D gch = (Graphics2D) gc.create();
        gch.rotate(1.2, 640, 600);
        gch.setColor(new Color(0x4a3a30));
        gch.fill(new Rectangle2D.Double(600, 560, 80, 12));
        gch.fill(new Rectangle2D.Double(600, 520, 10, 90));
        gch.fill(new Rectangle2D.Double(670, 572, 10, 50));
        gch.fill(new Rectangle2D.Double(604, 572, 10, 50));
        gch.dispose();
        // 바닥의 고깔모자
        Path2D hat = new Path2D.Double();
        hat.moveTo(930, 640);
        hat.lineTo(990, 560);
        hat.lineTo(1020, 655);
        hat.closePath();
        gc.setColor(new Color(0x6a4a8a));
        gc.fill(hat);
        gc.setColor(new Color(0xd8c070));
        gc.fill(new Ellipse2D.Double(982, 550, 16, 16));
        // 바람 빠진 풍선
        gc.setColor(new Color(0x8a2a2a));
        gc.fill(new Ellipse2D.Double(470, 610, 60, 34));
        gc.setColor(new Color(0x9a9a9a));
        gc.setStroke(new BasicStroke(1.5f));
        gc.draw(new Line2D.Double(500, 640, 560, 700));
        // 빛이 멀어질수록 어두워짐
        gc.setPaint(new RadialGradientPaint(new Point2D.Double(150, 720), 1250f,
                new float[]{0f, 0.35f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 90), new Color(0, 0, 0, 240)}));
        gc.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        gc.setPaint(new RadialGradientPaint(new Point2D.Double(150, 720), 900f,
                new float[]{0f, 1f}, new Color[]{new Color(255, 236, 190, 70), new Color(255, 236, 190, 0)}));
        gc.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        gc.dispose();

        // 추위: 화면 가장자리 성에
        Random rnd = new Random(21);
        for (int i = 0; i < 900; i++) {
            double x = rnd.nextDouble() * 1280, y = rnd.nextDouble() * 720;
            double edge = Math.min(Math.min(x, 1280 - x), Math.min(y, 720 - y));
            if (edge > 90 * rnd.nextDouble()) continue;
            g.setColor(new Color(190, 215, 255, 40 + rnd.nextInt(60)));
            g.fill(new Ellipse2D.Double(x, y, 2.5, 2.5));
        }
        // 입김
        for (int i = 0; i < 4; i++) {
            ArtKit.glow(g, 210 + i * 40, 600 - i * 30, 70 + i * 10, new Color(0xdfe8ff), 25);
        }
    }

    private static void table(Graphics2D g, double x, double y, double r) {
        g.setColor(new Color(0x3a2e2a));
        g.fill(new Rectangle2D.Double(x - 8, y, 16, 110));
        g.fill(new Ellipse2D.Double(x - r * 0.4, y + 100, r * 0.8, 18));
        g.setColor(new Color(0x5a4a40));
        g.fill(new Ellipse2D.Double(x - r, y - 18, r * 2, 36));
    }

    /** 손전등 끝, 낡은 무대 위에 앉아 있는 인형. close 면 더 크게, 눈이 더 밝게 */
    static void dollInDark(Graphics2D g, boolean close) {
        double dx = close ? 660 : 820, dy = close ? 400 : 430;
        double dollH = close ? 520 : 270;
        double floorY = dy + dollH * 0.36;

        // 무대: 낡은 붉은 커튼 + 판자 바닥 (전체를 그린 뒤 빛 밖은 어둠으로 덮는다)
        g.setColor(new Color(0x3a1016));
        g.fill(new Rectangle2D.Double(0, 0, 1280, floorY));
        g.setColor(new Color(0x24080c));
        for (double x = dx - 1400; x < 1280; x += dollH * 0.16) {
            g.fill(new Rectangle2D.Double(x, 0, dollH * 0.05, floorY));
        }
        g.setColor(new Color(0x2c1f18));
        g.fill(new Rectangle2D.Double(0, floorY, 1280, 720 - floorY));
        g.setColor(new Color(0x1a110c));
        g.setStroke(new BasicStroke(3));
        for (int i = -12; i < 12; i++) {
            double x = dx + i * dollH * 0.22;
            g.draw(new Line2D.Double(x, floorY, x - dollH * 0.15, 720));
        }
        DollArt.draw(g, dx, dy, dollH, 0.62, close ? 1.0 : 0.55, true, false);

        // 손전등이 비춘 동그란 자리만 남기고 어둡게 (가장자리는 부드럽게)
        float r = (float) (dollH * 0.95);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(dx, dy), r,
                new float[]{0f, 0.55f, 0.85f, 1f},
                new Color[]{new Color(2, 2, 3, 0), new Color(2, 2, 3, 70), new Color(2, 2, 3, 225), new Color(2, 2, 3, 255)}));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 왼쪽 아래에서 들어오는 손전등 빛줄기 (희미하게)
        Path2D beam = new Path2D.Double();
        beam.moveTo(-20, 720);
        beam.lineTo(dx - dollH * 0.55, dy - dollH * 0.55);
        beam.lineTo(dx + dollH * 0.45, dy + dollH * 0.6);
        beam.lineTo(140, 760);
        beam.closePath();
        g.setPaint(new GradientPaint(0, 720, new Color(255, 236, 190, 38), (float) dx, (float) dy, new Color(255, 236, 190, 0)));
        g.fill(beam);
        // 빛나는 눈은 어둠 위에 한 번 더 (어둠 속에서도 보이게)
        if (close) ArtKit.glow(g, dx - dollH * 0.08, dy - dollH * 0.33, dollH * 0.2, new Color(0xfff1b8), 40);
    }

    /** 점프스케어: 인형 얼굴이 화면 가득, 찢어진 입, 하얗게 타는 눈 */
    static void scare(Graphics2D g) {
        g.setPaint(new RadialGradientPaint(new Point2D.Double(640, 360), 800f,
                new float[]{0f, 1f}, new Color[]{new Color(0x4a0606), new Color(0x050000)}));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 흔들린 잔상
        Graphics2D ghost = (Graphics2D) g.create();
        ghost.setComposite(AlphaComposite.SrcOver.derive(0.28f));
        DollArt.draw(ghost, 668, 770, 1500, 0.9, 1.0, false, true);
        ghost.dispose();
        DollArt.draw(g, 640, 780, 1500, 0.85, 1.0, false, true);
        // 붉은 기운
        g.setColor(new Color(160, 0, 0, 45));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 긁힌 자국
        Random rnd = new Random(13);
        g.setStroke(new BasicStroke(1.5f));
        for (int i = 0; i < 18; i++) {
            double x = rnd.nextDouble() * 1280;
            g.setColor(new Color(255, 255, 255, 30 + rnd.nextInt(50)));
            g.draw(new Line2D.Double(x, 0, x + rnd.nextDouble() * 40 - 20, 720));
        }
    }

    /** 어둠 속으로 떨어지는 엄마·아빠. 위쪽 낭떠러지 끝에서 인형이 내려다본다 */
    static void falling(Graphics2D g) {
        ArtKit.sky(g, new Color(0x17151f), new Color(0x000000));
        // 양쪽 절벽 벽
        g.setColor(new Color(0x0c0b12));
        Path2D left = new Path2D.Double();
        left.moveTo(0, 0);
        left.lineTo(360, 0);
        left.lineTo(330, 120);
        left.lineTo(380, 240);
        left.lineTo(320, 400);
        left.lineTo(360, 560);
        left.lineTo(300, 720);
        left.lineTo(0, 720);
        left.closePath();
        g.fill(left);
        Path2D right = new Path2D.Double();
        right.moveTo(1280, 0);
        right.lineTo(900, 0);
        right.lineTo(950, 140);
        right.lineTo(900, 300);
        right.lineTo(970, 470);
        right.lineTo(920, 720);
        right.lineTo(1280, 720);
        right.closePath();
        g.fill(right);
        g.setColor(new Color(0x2a2633));
        g.setStroke(new BasicStroke(3));
        g.draw(left);
        g.draw(right);

        // 위쪽 낭떠러지 끝 + 내려다보는 인형 (실루엣, 빛나는 눈)
        g.setColor(new Color(0x08070c));
        Path2D edge = new Path2D.Double();          // 왼쪽 벽에서 튀어나온 낭떠러지 끝
        edge.moveTo(330, 150);
        edge.lineTo(700, 160);
        edge.lineTo(720, 178);
        edge.lineTo(640, 200);
        edge.lineTo(330, 215);
        edge.closePath();
        g.fill(edge);
        g.setColor(new Color(0x2a2633));
        g.draw(edge);
        ArtKit.glow(g, 668, 95, 110, new Color(0xfff1b8), 30);
        DollArt.draw(g, 668, 95, 130, 0.15, 1.0, false, false); // 낭떠러지 끝에 서서 내려다보는 인형

        // 바람에 날리는 속도선
        Random rnd = new Random(5);
        for (int i = 0; i < 70; i++) {
            double x = 380 + rnd.nextDouble() * 520, y = 120 + rnd.nextDouble() * 600;
            g.setColor(new Color(255, 255, 255, 15 + rnd.nextInt(30)));
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new Line2D.Double(x, y, x, y - 40 - rnd.nextDouble() * 80));
        }
        // 떨어지며 뒤집힌 두 사람
        drawTumbling(g, 560, 380, 190, -0.7, true);
        drawTumbling(g, 740, 500, 205, 2.4, false);
        // 아래는 끝없는 어둠
        g.setPaint(new GradientPaint(0, 480, new Color(0, 0, 0, 0), 0, 720, new Color(0, 0, 0, 255)));
        g.fill(new Rectangle2D.Double(0, 480, 1280, 240));
    }

    private static void drawTumbling(Graphics2D g, double x, double y, double h, double angle, boolean mom) {
        ArtKit.glow(g, x, y, h * 0.75, mom ? UiStyle.MOM : UiStyle.DAD, 45);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.rotate(angle, x, y);
        ArtKit.person(g2, x, y + h / 2, h, mom, mom ? new Color(0x5a3a4c) : new Color(0x3a4660));
        g2.dispose();
    }

    /** 낭떠러지 아래: 깨진 항아리 조각들 사이, 항아리에 들어간 엄마·아빠가 망치를 들고 위를 본다 */
    static void cliffBottom(Graphics2D g) {
        ArtKit.sky(g, new Color(0x0d0c16), new Color(0x050507));
        // 아주 먼 위쪽의 희미한 빛 (가야 할 곳)
        ArtKit.glow(g, 700, 0, 180, new Color(0xbfc8ff), 50);
        // 양쪽 높은 절벽
        g.setColor(new Color(0x111018));
        Path2D wallL = new Path2D.Double();
        wallL.moveTo(0, 0);
        wallL.lineTo(520, 0);
        wallL.lineTo(470, 160);
        wallL.lineTo(400, 180);
        wallL.lineTo(420, 330);
        wallL.lineTo(300, 360);
        wallL.lineTo(330, 520);
        wallL.lineTo(0, 600);
        wallL.closePath();
        g.fill(wallL);
        Path2D wallR = new Path2D.Double();
        wallR.moveTo(1280, 0);
        wallR.lineTo(880, 0);
        wallR.lineTo(930, 130);
        wallR.lineTo(1010, 150);
        wallR.lineTo(980, 300);
        wallR.lineTo(1080, 330);
        wallR.lineTo(1040, 520);
        wallR.lineTo(1280, 600);
        wallR.closePath();
        g.fill(wallR);
        g.setColor(new Color(0x2c2836));
        g.setStroke(new BasicStroke(3));
        g.draw(wallL);
        g.draw(wallR);
        // 바닥
        g.setColor(new Color(0x0e0d13));
        g.fill(new Rectangle2D.Double(0, 600, 1280, 120));
        for (int i = 0; i < 8; i++) {
            g.setColor(new Color(0x18161f));
            g.fill(ArtKit.rock(80 + i * 160, 640 + (i % 3) * 18, 50, 22, i));
        }
        // 깨진 항아리 조각
        g.setColor(new Color(0x6e3b22));
        double[][] shards = {{330, 625}, {380, 640}, {860, 630}, {905, 648}, {960, 628}};
        for (double[] s : shards) {
            Path2D p = new Path2D.Double();
            p.moveTo(s[0], s[1]);
            p.lineTo(s[0] + 24, s[1] - 10);
            p.lineTo(s[0] + 30, s[1] + 6);
            p.lineTo(s[0] + 8, s[1] + 10);
            p.closePath();
            g.fill(p);
        }
        // 등불 빛
        ArtKit.glow(g, 640, 540, 340, new Color(0xffc985), 70);
        // 엄마·아빠 (등반 화면과 같은 캐릭터)
        ArtKit.potCharacter(g, 470, 610, 115, 0, 0.05, 2.1, 1.7, Role.MOM);
        ArtKit.potCharacter(g, 470, 610, 115, 2.6, -0.08, 1.0, 1.9, Role.DAD);
        // 사방의 어둠
        g.setPaint(new RadialGradientPaint(new Point2D.Double(640, 520), 700f,
                new float[]{0f, 0.5f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 120), new Color(0, 0, 0, 230)}));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        ArtKit.glow(g, 700, 0, 120, new Color(0xbfc8ff), 60);
    }
}
