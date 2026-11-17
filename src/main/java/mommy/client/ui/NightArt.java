package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 밤 장면 그림: 프롤로그(집 창문, 전화기)와 에필로그(침실, 어둠).
 * 1280×720 기준 좌표.
 *
 * 담당: 연출·UI팀
 */
final class NightArt {

    private static final Color SILHOUETTE = new Color(0x05060c);

    private NightArt() {
    }

    /** 밤의 집: 불 켜진 창문 안에 아들을 기다리는 엄마·아빠, 마당의 빈 그네 */
    static void house(Graphics2D g) {
        ArtKit.sky(g, new Color(0x070a1c), new Color(0x1d1b38));
        ArtKit.stars(g, 1, 150, 430);
        // 달
        ArtKit.glow(g, 1040, 130, 200, new Color(0xc8d0ff), 70);
        g.setColor(new Color(0xe9e6d6));
        g.fill(new Ellipse2D.Double(994, 84, 92, 92));
        g.setColor(new Color(0xcfcab8));
        g.fill(new Ellipse2D.Double(1020, 104, 18, 18));
        g.fill(new Ellipse2D.Double(1050, 130, 12, 12));
        // 먼 언덕
        Path2D hills = new Path2D.Double();
        hills.moveTo(0, 560);
        hills.curveTo(240, 500, 420, 540, 640, 520);
        hills.curveTo(860, 500, 1060, 540, 1280, 510);
        hills.lineTo(1280, 720);
        hills.lineTo(0, 720);
        hills.closePath();
        g.setColor(new Color(0x0d0f22));
        g.fill(hills);

        // 집
        g.setColor(SILHOUETTE);
        g.fill(new Rectangle2D.Double(360, 330, 400, 320));
        Path2D roof = new Path2D.Double();
        roof.moveTo(330, 335);
        roof.lineTo(560, 185);
        roof.lineTo(790, 335);
        roof.closePath();
        g.fill(roof);
        g.fill(new Rectangle2D.Double(660, 205, 40, 90)); // 굴뚝

        // 불 켜진 창문 + 엄마·아빠 실루엣
        Rectangle2D lit = new Rectangle2D.Double(410, 400, 130, 115);
        ArtKit.glow(g, 475, 457, 190, new Color(0xf4c76e), 70);
        g.setPaint(new GradientPaint(410, 400, new Color(0xf6d27e), 410, 515, new Color(0xd88c3c)));
        g.fill(lit);
        Graphics2D gw = (Graphics2D) g.create();
        gw.clip(lit);
        ArtKit.person(gw, 450, 560, 150, true, new Color(0x2a1608));
        ArtKit.person(gw, 505, 565, 165, false, new Color(0x2a1608));
        gw.dispose();
        g.setColor(SILHOUETTE);
        g.setStroke(new BasicStroke(6));
        g.draw(lit);
        g.draw(new Line2D.Double(475, 400, 475, 515));
        g.draw(new Line2D.Double(410, 457, 540, 457));
        // 창문 빛이 땅에 비침
        Path2D spill = new Path2D.Double();
        spill.moveTo(410, 650);
        spill.lineTo(540, 650);
        spill.lineTo(600, 720);
        spill.lineTo(380, 720);
        spill.closePath();
        g.setColor(new Color(244, 199, 110, 35));
        g.fill(spill);

        // 꺼진 창문
        Rectangle2D dark = new Rectangle2D.Double(590, 400, 120, 115);
        g.setColor(new Color(0x0c0e1c));
        g.fill(dark);
        g.setColor(SILHOUETTE);
        g.draw(dark);
        g.draw(new Line2D.Double(650, 400, 650, 515));
        // 다락 둥근 창
        g.setColor(new Color(0x0c0e1c));
        g.fill(new Ellipse2D.Double(535, 260, 50, 50));

        // 땅
        g.setColor(new Color(0x04050a));
        g.fill(new Rectangle2D.Double(0, 650, 1280, 70));
        // 울타리
        g.setStroke(new BasicStroke(4));
        for (int x = 20; x < 330; x += 34) {
            g.fill(new Rectangle2D.Double(x, 610, 10, 45));
        }
        g.draw(new Line2D.Double(10, 625, 330, 625));

        // 나무와 빈 그네 (아들이 타던)
        g.setColor(SILHOUETTE);
        Path2D trunk = new Path2D.Double();
        trunk.moveTo(960, 655);
        trunk.lineTo(975, 400);
        trunk.lineTo(990, 655);
        trunk.closePath();
        g.fill(trunk);
        g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(975, 450, 1110, 415));
        g.draw(new Line2D.Double(975, 430, 900, 360));
        g.fill(new Ellipse2D.Double(880, 290, 260, 150));
        g.fill(new Ellipse2D.Double(840, 330, 160, 110));
        g.setStroke(new BasicStroke(2));
        g.setColor(new Color(0x2a2c44));
        g.draw(new Line2D.Double(1060, 428, 1065, 560));
        g.draw(new Line2D.Double(1100, 418, 1105, 560));
        g.setColor(new Color(0x1a1c30));
        g.fill(new Rectangle2D.Double(1055, 558, 56, 8));

        // 가로등 (희미하게)
        g.setColor(SILHOUETTE);
        g.fill(new Rectangle2D.Double(196, 430, 8, 225));
        ArtKit.glow(g, 200, 430, 90, new Color(0xffe0a0), 60);
        g.setColor(new Color(0xffe8b0));
        g.fill(new Ellipse2D.Double(190, 420, 20, 18));
    }

    /** 울리는 전화기: 램프 불빛 아래 탁자, 가족사진, 9시를 넘긴 벽시계 */
    static void phone(Graphics2D g) {
        ArtKit.sky(g, new Color(0x140e0c), new Color(0x1f1612));
        ArtKit.glow(g, 420, 160, 700, new Color(0xffc985), 60);

        // 벽시계 (9시 10분)
        double cx = 260, cy = 210, r = 72;
        g.setColor(new Color(0x2a1e15));
        g.fill(new Ellipse2D.Double(cx - r - 8, cy - r - 8, (r + 8) * 2, (r + 8) * 2));
        g.setColor(new Color(0xcfc3a6));
        g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        g.setColor(new Color(0x3a2a1a));
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12;
            g.fill(new Ellipse2D.Double(cx + Math.sin(a) * r * 0.82 - 3, cy - Math.cos(a) * r * 0.82 - 3, 6, 6));
        }
        g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double hourA = Math.PI * 2 * (9 + 10 / 60.0) / 12;
        g.draw(new Line2D.Double(cx, cy, cx + Math.sin(hourA) * r * 0.5, cy - Math.cos(hourA) * r * 0.5));
        g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double minA = Math.PI * 2 * 10 / 60;
        g.draw(new Line2D.Double(cx, cy, cx + Math.sin(minA) * r * 0.78, cy - Math.cos(minA) * r * 0.78));

        // 탁자
        Path2D table = new Path2D.Double();
        table.moveTo(0, 480);
        table.lineTo(1280, 470);
        table.lineTo(1280, 720);
        table.lineTo(0, 720);
        table.closePath();
        g.setPaint(new GradientPaint(0, 470, new Color(0x3b2417), 0, 720, new Color(0x140b07)));
        g.fill(table);
        g.setColor(new Color(0x5a3a26));
        g.setStroke(new BasicStroke(3));
        g.draw(new Line2D.Double(0, 480, 1280, 470));

        // 가족사진 액자 (엄마, 아빠, 아들)
        g.setColor(new Color(0x3a2a1a));
        g.fill(new Rectangle2D.Double(900, 330, 180, 145));
        g.setColor(new Color(0x6d7f99));
        Rectangle2D photo = new Rectangle2D.Double(914, 344, 152, 117);
        g.fill(photo);
        Graphics2D gp = (Graphics2D) g.create();
        gp.clip(photo);
        ArtKit.person(gp, 950, 470, 105, true, new Color(0x2b3346));
        ArtKit.person(gp, 1030, 470, 115, false, new Color(0x2b3346));
        ArtKit.person(gp, 990, 470, 62, false, new Color(0x2b3346));
        gp.dispose();

        // 전화기 몸체
        double px = 640, py = 470;
        Path2D base = new Path2D.Double();
        base.moveTo(px - 150, py);
        base.lineTo(px - 110, py - 115);
        base.lineTo(px + 110, py - 115);
        base.lineTo(px + 150, py);
        base.closePath();
        g.setPaint(new GradientPaint(0, (float) (py - 115), new Color(0x7a1d1d), 0, (float) py, new Color(0x3a0b0b)));
        g.fill(base);
        g.setColor(new Color(0x1e0606));
        g.setStroke(new BasicStroke(3));
        g.draw(base);
        // 다이얼
        g.setColor(new Color(0xd9cdb4));
        g.fill(new Ellipse2D.Double(px - 52, py - 105, 104, 104));
        g.setColor(new Color(0x2a0a0a));
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI * 0.35 + i * Math.PI * 0.15;
            g.fill(new Ellipse2D.Double(px + Math.cos(a) * 36 - 8, py - 53 + Math.sin(a) * 36 - 8, 16, 16));
        }
        g.setColor(new Color(0x8a1d1d));
        g.fill(new Ellipse2D.Double(px - 14, py - 67, 28, 28));

        // 들썩이는 수화기 (살짝 기울어짐)
        Graphics2D gh = (Graphics2D) g.create();
        gh.translate(0, 26); // 받침 바로 위에 얹힌 채로
        gh.rotate(-0.10, px, py - 150);
        Path2D handset = new Path2D.Double();
        handset.moveTo(px - 175, py - 140);
        handset.curveTo(px - 160, py - 185, px + 160, py - 185, px + 175, py - 140);
        handset.lineTo(px + 135, py - 130);
        handset.curveTo(px + 100, py - 155, px - 100, py - 155, px - 135, py - 130);
        handset.closePath();
        gh.setColor(new Color(0x6a1818));
        gh.fill(handset);
        gh.fill(new RoundRectangle2D.Double(px - 195, py - 150, 75, 45, 30, 30));
        gh.fill(new RoundRectangle2D.Double(px + 120, py - 150, 75, 45, 30, 30));
        gh.dispose();

        // 꼬인 전화선
        Path2D cord = new Path2D.Double();
        cord.moveTo(px + 150, py - 20);
        for (int i = 1; i <= 30; i++) {
            double t = i / 30.0;
            cord.lineTo(px + 150 + t * 200, py + 10 + Math.sin(t * Math.PI * 14) * 10 + t * 60);
        }
        g.setColor(new Color(0x4a1010));
        g.setStroke(new BasicStroke(4));
        g.draw(cord);

        // 따르릉 떨림 표시
        g.setColor(new Color(240, 217, 160, 170));
        g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int k = 0; k < 3; k++) {
            double rr = 50 + k * 24;
            g.draw(new Arc2D.Double(px - 175 - rr, py - 120 - rr, rr * 2, rr * 2, 105, 60, Arc2D.OPEN));
            g.draw(new Arc2D.Double(px + 175 - rr, py - 120 - rr, rr * 2, rr * 2, 15, 60, Arc2D.OPEN));
        }
    }

    /** 밤의 침실: 달빛, 침대에서 일어나 앉은 엄마, 03:12 시계. withDoll 이면 구석 의자에 인형 */
    static void bedroom(Graphics2D g, boolean withDoll) {
        ArtKit.sky(g, new Color(0x141a33), new Color(0x0e1122));
        // 엄마 뒤 벽에 비친 달빛 (실루엣이 잘 보이게)
        ArtKit.glow(g, 300, 400, 260, new Color(0x7f93d0), 55);
        // 창문 + 달빛
        Rectangle2D win = new Rectangle2D.Double(820, 110, 250, 290);
        g.setPaint(new GradientPaint(820, 110, new Color(0x5a6fa8), 820, 400, new Color(0x26345e)));
        g.fill(win);
        ArtKit.glow(g, 945, 220, 300, new Color(0x8fa6e0), 45);
        g.setColor(new Color(0x090b15));
        g.setStroke(new BasicStroke(10));
        g.draw(win);
        g.draw(new Line2D.Double(945, 110, 945, 400));
        g.draw(new Line2D.Double(820, 255, 1070, 255));
        // 커튼
        g.setColor(new Color(0x111426));
        Path2D curtainL = new Path2D.Double();
        curtainL.moveTo(780, 90);
        curtainL.lineTo(850, 90);
        curtainL.curveTo(830, 250, 860, 350, 830, 440);
        curtainL.lineTo(780, 440);
        curtainL.closePath();
        g.fill(curtainL);
        Path2D curtainR = new Path2D.Double();
        curtainR.moveTo(1110, 90);
        curtainR.lineTo(1040, 90);
        curtainR.curveTo(1060, 250, 1030, 350, 1060, 440);
        curtainR.lineTo(1110, 440);
        curtainR.closePath();
        g.fill(curtainR);

        // 바닥 + 달빛 자국
        g.setColor(new Color(0x07080f));
        g.fill(new Rectangle2D.Double(0, 540, 1280, 180));
        Path2D patch = new Path2D.Double();
        patch.moveTo(760, 560);
        patch.lineTo(1000, 560);
        patch.lineTo(1100, 720);
        patch.lineTo(800, 720);
        patch.closePath();
        g.setColor(new Color(143, 166, 224, 38));
        g.fill(patch);

        // 침대
        g.setColor(new Color(0x10121f));
        g.fill(new Rectangle2D.Double(80, 330, 40, 280));
        g.setColor(new Color(0x181b2e));
        g.fill(new Rectangle2D.Double(80, 480, 580, 100));
        g.setColor(new Color(0x23283f));
        g.fill(new Ellipse2D.Double(120, 430, 150, 60)); // 베개
        // 일어나 앉은 엄마 (상반신만 이불 위로)
        ArtKit.person(g, 300, 640, 300, true, new Color(0x05060c));
        Path2D blanket = new Path2D.Double();
        blanket.moveTo(150, 520);
        blanket.curveTo(300, 495, 450, 540, 660, 505);
        blanket.lineTo(660, 600);
        blanket.lineTo(150, 600);
        blanket.closePath();
        g.setColor(new Color(0x262c48));
        g.fill(blanket);

        // 협탁 + 디지털 시계 03:12
        g.setColor(new Color(0x0d0f1a));
        g.fill(new Rectangle2D.Double(690, 470, 110, 130));
        g.setColor(new Color(0x050508));
        g.fill(new RoundRectangle2D.Double(700, 440, 90, 34, 8, 8));
        ArtKit.glow(g, 745, 457, 60, new Color(0xff3030), 70);
        g.setFont(UiFonts.bold(24));
        g.setColor(new Color(0xff4848));
        g.drawString("03:12", 712, 466);

        // 구석 의자
        g.setColor(new Color(0x0b0c16));
        g.fill(new Rectangle2D.Double(1140, 360, 16, 250)); // 등받이
        g.fill(new Rectangle2D.Double(1050, 500, 106, 16)); // 앉는 자리
        g.fill(new Rectangle2D.Double(1054, 516, 10, 94));
        g.fill(new Rectangle2D.Double(1142, 516, 10, 94));
        if (withDoll) {
            ArtKit.glow(g, 1100, 440, 160, new Color(0x8fa6e0), 30);
            DollArt.draw(g, 1100, 435, 170, 0.32, 0.9, true, false);
        }
    }

    /** 끝: 완전한 어둠 속에 희미하게 빛나는 단추 눈 두 개 */
    static void black(Graphics2D g) {
        g.setColor(Color.BLACK);
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        Shape[] eyes = {new Ellipse2D.Double(600, 342, 22, 22), new Ellipse2D.Double(672, 356, 16, 16)};
        ArtKit.glow(g, 611, 353, 50, new Color(0xfff1b8), 70);
        ArtKit.glow(g, 680, 364, 40, new Color(0xfff1b8), 60);
        g.setColor(new Color(0x8a7f5a));
        for (Shape e : eyes) g.fill(e);
    }
}
