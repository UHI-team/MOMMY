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

import mommy.common.Role;

/**
 * 엔딩 그림: 정상의 일출, 햇빛 속의 인형, 셋이 함께 집으로.
 * 1280×720 기준 좌표.
 *
 * 담당: 연출·UI팀
 */
final class MorningArt {

    private MorningArt() {
    }

    /** 낭떠러지 끝에서 맞는 아침 해. 항아리 속 엄마·아빠가 해를 바라본다 */
    static void sunrise(Graphics2D g) {
        ArtKit.sky(g, new float[]{0f, 0.45f, 0.68f, 1f},
                new Color[]{new Color(0x2b3a6b), new Color(0xc9708a), new Color(0xf6c27a), new Color(0xf8dca0)});
        // 해 + 빛줄기
        ArtKit.glow(g, 640, 480, 520, new Color(0xffe2a0), 150);
        Graphics2D gr = (Graphics2D) g.create();
        for (int i = 0; i < 14; i++) {
            double a = Math.PI + Math.PI * (i + 0.5) / 14;
            Path2D ray = new Path2D.Double();
            ray.moveTo(640, 480);
            ray.lineTo(640 + Math.cos(a - 0.03) * 900, 480 + Math.sin(a - 0.03) * 900);
            ray.lineTo(640 + Math.cos(a + 0.03) * 900, 480 + Math.sin(a + 0.03) * 900);
            ray.closePath();
            gr.setColor(new Color(255, 240, 200, 26));
            gr.fill(ray);
        }
        gr.dispose();
        g.setColor(new Color(0xfff2c8));
        g.fill(new Ellipse2D.Double(550, 390, 180, 180));
        // 구름
        g.setColor(new Color(255, 214, 200, 110));
        g.fill(new Ellipse2D.Double(120, 160, 260, 50));
        g.fill(new Ellipse2D.Double(220, 140, 180, 50));
        g.fill(new Ellipse2D.Double(880, 210, 300, 46));
        // 먼 산 + 안개
        g.setColor(new Color(0x7a5a7a));
        Path2D far = new Path2D.Double();
        far.moveTo(0, 500);
        far.lineTo(200, 450);
        far.lineTo(420, 490);
        far.lineTo(560, 470);
        far.lineTo(760, 495);
        far.lineTo(980, 445);
        far.lineTo(1280, 490);
        far.lineTo(1280, 720);
        far.lineTo(0, 720);
        far.closePath();
        g.fill(far);
        g.setColor(new Color(255, 230, 220, 70));
        g.fill(new Rectangle2D.Double(0, 480, 1280, 40));
        // 앞쪽 낭떠러지 끝 (실루엣)
        Path2D cliff = new Path2D.Double();
        cliff.moveTo(0, 560);
        cliff.lineTo(380, 545);
        cliff.lineTo(900, 550);
        cliff.lineTo(1000, 580);
        cliff.lineTo(1040, 720);
        cliff.lineTo(0, 720);
        cliff.closePath();
        g.setColor(new Color(0x24182a));
        g.fill(cliff);
        g.setColor(new Color(0x3a2a3a));
        g.setStroke(new BasicStroke(2));
        for (int x = 20; x < 900; x += 22) {
            g.draw(new Line2D.Double(x, 552, x - 4, 538));
            g.draw(new Line2D.Double(x + 6, 552, x + 10, 540));
        }
        // 엄마·아빠 (등반 화면과 같은 캐릭터)
        ArtKit.potCharacter(g, 560, 548, 80, 0, 0.0, 2.2, 1.5, Role.MOM);   // 망치를 높이 든 엄마
        ArtKit.potCharacter(g, 560, 548, 80, 2.0, 0.05, 0.9, 1.6, Role.DAD); // 망치를 높이 든 아빠
    }

    /** 햇빛을 받은 인형이 고개를 든다. 엄마·아빠의 긴 그림자가 인형에게 닿는다 */
    static void dollSunlight(Graphics2D g) {
        ArtKit.sky(g, new Color(0xf7dba5), new Color(0xe5a46a));
        // 오른쪽 위에서 들어오는 햇살
        for (int i = 0; i < 6; i++) {
            Path2D beam = new Path2D.Double();
            beam.moveTo(1280, -50 + i * 90);
            beam.lineTo(1280, 10 + i * 90);
            beam.lineTo(300 + i * 60, 720);
            beam.lineTo(200 + i * 60, 720);
            beam.closePath();
            g.setColor(new Color(255, 250, 230, 30));
            g.fill(beam);
        }
        // 풀밭
        g.setPaint(new GradientPaint(0, 560, new Color(0x8a9a4a), 0, 720, new Color(0x55652c)));
        g.fill(new Rectangle2D.Double(0, 560, 1280, 160));
        Random rnd = new Random(9);
        g.setStroke(new BasicStroke(2f));
        for (int i = 0; i < 260; i++) {
            double x = rnd.nextDouble() * 1280, y = 565 + rnd.nextDouble() * 155;
            g.setColor(new Color(70 + rnd.nextInt(40), 95 + rnd.nextInt(40), 40, 200));
            g.draw(new Line2D.Double(x, y, x + rnd.nextDouble() * 8 - 4, y - 8 - rnd.nextDouble() * 12));
        }
        // 엄마·아빠의 긴 그림자
        g.setColor(new Color(40, 30, 20, 90));
        Path2D shadowL = new Path2D.Double();
        shadowL.moveTo(0, 690);
        shadowL.lineTo(0, 640);
        shadowL.lineTo(520, 600);
        shadowL.lineTo(540, 625);
        shadowL.closePath();
        g.fill(shadowL);
        Path2D shadowR = new Path2D.Double();
        shadowR.moveTo(0, 720);
        shadowR.lineTo(80, 720);
        shadowR.lineTo(560, 640);
        shadowR.lineTo(545, 618);
        shadowR.closePath();
        g.fill(shadowR);
        // 인형 (밝은 빛, 눈은 빛나지 않음)
        ArtKit.glow(g, 640, 430, 300, new Color(0xfff4d0), 90);
        DollArt.draw(g, 640, 450, 330, 1.0, 0.0, true, false);
        // 빛 속의 먼지
        for (int i = 0; i < 40; i++) {
            double x = 400 + rnd.nextDouble() * 600, y = 150 + rnd.nextDouble() * 400;
            g.setColor(new Color(255, 255, 240, 60 + rnd.nextInt(100)));
            g.fill(new Ellipse2D.Double(x, y, 3, 3));
        }
    }

    /** 아침 길을 걸어 집으로 가는 셋 (뒷모습): 엄마, 인형, 아빠가 손을 잡고 */
    static void walkHome(Graphics2D g) {
        ArtKit.sky(g, new Color(0x9ec5e8), new Color(0xf3dcb5));
        ArtKit.glow(g, 260, 330, 260, new Color(0xfff0c0), 140);
        // 들판
        g.setColor(new Color(0x9aad6a));
        g.fill(new Rectangle2D.Double(0, 400, 1280, 320));
        g.setColor(new Color(0x86995a));
        for (int i = 0; i < 6; i++) {
            g.fill(new Rectangle2D.Double(0, 430 + i * 50, 1280, 18));
        }
        // 길 (멀어질수록 좁아짐)
        Path2D road = new Path2D.Double();
        road.moveTo(400, 720);
        road.lineTo(620, 400);
        road.lineTo(660, 400);
        road.lineTo(880, 720);
        road.closePath();
        g.setColor(new Color(0xb3a995));
        g.fill(road);
        g.setColor(new Color(0xf0ead8));
        for (int i = 0; i < 7; i++) {
            double t0 = i / 7.0, t1 = t0 + 0.06;
            double y0 = 400 + (720 - 400) * t0 * t0, y1 = 400 + (720 - 400) * t1 * t1;
            g.setStroke(new BasicStroke((float) (2 + 6 * t0)));
            g.draw(new Line2D.Double(640, y0, 640, y1));
        }
        // 길 끝의 작은 집과 나무
        g.setColor(new Color(0x6a5a5a));
        g.fill(new Rectangle2D.Double(612, 378, 30, 22));
        Path2D roof = new Path2D.Double();
        roof.moveTo(606, 380);
        roof.lineTo(627, 362);
        roof.lineTo(648, 380);
        roof.closePath();
        g.setColor(new Color(0x8a4a3a));
        g.fill(roof);
        g.setColor(new Color(0x5a7a4a));
        g.fill(new Ellipse2D.Double(655, 360, 30, 34));
        // 뒷모습의 셋 (가운데 인형이 엄마·아빠 손을 잡음)
        Color back = new Color(0x3c3242);
        ArtKit.person(g, 520, 720, 330, true, back);
        ArtKit.person(g, 770, 725, 350, false, back);
        g.setColor(back);
        g.setStroke(new BasicStroke(10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(565, 560, 615, 600));
        g.draw(new Line2D.Double(712, 565, 665, 600));
        DollArt.draw(g, 640, 640, 150, 0.85, 0.0, false, false);
        // 아침 햇살 그림자
        g.setColor(new Color(60, 50, 40, 60));
        g.fill(new Ellipse2D.Double(430, 705, 440, 30));
    }
}
