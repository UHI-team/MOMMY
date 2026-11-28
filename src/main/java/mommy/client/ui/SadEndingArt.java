package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 새 ENDING 컷신 대체 그림 (대개편: 슬픈 엔딩, 영상 video/ENDING.mp4 가 없을 때 슬라이드로 보인다).
 *   outside : 잿빛 새벽, 불 꺼진 피자가게 앞. 멀리 주저앉은 엄마와 그 옆에 선 아빠
 *   mom     : 길바닥에 주저앉아 얼굴을 감싸고 우는 엄마 ("우리 준이… 이제 어떡해…")
 *   dad     : 말없이 담배를 피우는 아빠 옆모습, 담뱃불과 피어오르는 연기
 *   tear    : 아빠 눈가에 맺힌 눈물 한 방울로 확대
 * 1280×720 기준 좌표. 사람은 실루엣과 단순한 면으로만 그린다.
 *
 * 담당: 연출·UI팀(그래픽) — 대개편 흐름 팀이 추가
 */
final class SadEndingArt {

    private static final Color ASH_TOP = new Color(0x56606c);
    private static final Color ASH_LOW = new Color(0x9a9a98);
    private static final Color ROAD = new Color(0x2c2c30);
    private static final Color MOM_CLOTH = new Color(0x6e3446);
    private static final Color DAD_CLOTH = new Color(0x22324c);
    private static final Color SKIN = new Color(0xc9a68a);
    private static final Color HAIR = new Color(0x221816);

    private SadEndingArt() {
    }

    /** 잿빛 새벽의 가게 앞 (먼 모습) */
    static void outside(Graphics2D g) {
        ArtKit.sky(g, ASH_TOP, ASH_LOW);
        // 불 꺼진 가게 (간판 글자 없음)
        g.setColor(new Color(0x2a2a2e));
        g.fill(new Rectangle2D.Double(180, 210, 620, 330));
        g.setColor(new Color(0x1c1c20));
        g.fill(new Rectangle2D.Double(150, 190, 680, 34));
        g.setColor(new Color(0x3a3436));
        g.fill(new RoundRectangle2D.Double(330, 140, 320, 56, 14, 14)); // 꺼진 간판
        g.setColor(new Color(0x16161a));
        for (int i = 0; i < 3; i++) g.fill(new Rectangle2D.Double(220 + i * 190, 280, 140, 150)); // 어두운 창
        g.fill(new Rectangle2D.Double(430, 380, 110, 160)); // 문
        // 멀리 건물들
        g.setColor(new Color(0x464c56));
        g.fill(new Rectangle2D.Double(880, 250, 160, 290));
        g.fill(new Rectangle2D.Double(1060, 300, 220, 240));
        // 길
        g.setPaint(new GradientPaint(0, 540, ROAD, 0, 720, new Color(0x141416)));
        g.fill(new Rectangle2D.Double(0, 540, 1280, 180));
        g.setColor(new Color(0x4a4a4e));
        g.fill(new Rectangle2D.Double(0, 536, 1280, 8)); // 보도 턱
        // 주저앉은 엄마와 선 아빠 (작게)
        crouchedMom(g, 900, 640, 0.42, new Color(0x141216));
        ArtKit.person(g, 990, 650, 170, false, new Color(0x121214));
        // 담배 연기 한 줄
        smoke(g, 1000, 515, 0.6);
        mist(g);
    }

    /** 주저앉아 얼굴을 감싸고 우는 엄마 (가까이) */
    static void mom(Graphics2D g) {
        ArtKit.sky(g, new Color(0x3c434e), new Color(0x7d7e80));
        g.setPaint(new GradientPaint(0, 520, ROAD, 0, 720, new Color(0x121214)));
        g.fill(new Rectangle2D.Double(0, 520, 1280, 200));
        ArtKit.glow(g, 640, 470, 360, new Color(0xd8dce4), 30);
        crouchedMom(g, 640, 690, 1.25, null);
        // 떨어진 눈물 자국 (길바닥)
        g.setColor(new Color(170, 185, 205, 90));
        g.fill(new Ellipse2D.Double(600, 700, 14, 5));
        g.fill(new Ellipse2D.Double(668, 704, 10, 4));
        mist(g);
    }

    /** 말없이 담배를 피우는 아빠 (옆모습, 가슴 위) */
    static void dad(Graphics2D g) {
        ArtKit.sky(g, new Color(0x3a404a), new Color(0x6f7174));
        // 등 뒤 벽
        g.setColor(new Color(0x2c2e33));
        g.fill(new Rectangle2D.Double(0, 0, 420, 720));
        // 어깨·몸 (오른쪽을 봄)
        Path2D body = new Path2D.Double();
        body.moveTo(380, 720);
        body.curveTo(380, 560, 470, 500, 600, 492);
        body.curveTo(730, 488, 820, 540, 850, 720);
        body.closePath();
        g.setColor(DAD_CLOTH);
        g.fill(body);
        // 목도리
        g.setColor(new Color(0x8a6420));
        g.fill(new RoundRectangle2D.Double(520, 470, 170, 52, 30, 30));
        // 목·머리 (옆모습)
        g.setColor(SKIN);
        g.fill(new RoundRectangle2D.Double(575, 400, 70, 90, 30, 30));
        Path2D head = new Path2D.Double();
        head.moveTo(560, 250);
        head.curveTo(640, 200, 740, 240, 745, 330); // 이마
        head.lineTo(770, 368);                       // 코
        head.lineTo(744, 380);
        head.curveTo(748, 400, 740, 420, 720, 430);  // 입·턱
        head.curveTo(680, 450, 610, 440, 575, 420);
        head.curveTo(540, 380, 530, 300, 560, 250);
        head.closePath();
        g.fill(head);
        // 짧은 머리
        Path2D hair = new Path2D.Double();
        hair.moveTo(548, 330);
        hair.curveTo(520, 240, 620, 190, 700, 215);
        hair.curveTo(735, 228, 748, 262, 742, 290);
        hair.curveTo(700, 260, 640, 262, 600, 300);
        hair.lineTo(590, 345);
        hair.closePath();
        g.setColor(HAIR);
        g.fill(hair);
        // 안경
        g.setColor(new Color(0x1a1a1a));
        g.setStroke(new BasicStroke(5));
        g.draw(new Ellipse2D.Double(690, 300, 50, 38));
        g.draw(new Line2D.Double(690, 318, 610, 312));
        // 감은 듯 내리깐 눈
        g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(702, 322, 728, 324));
        // 담배를 문 손
        g.setColor(SKIN);
        g.fill(new RoundRectangle2D.Double(735, 405, 70, 40, 20, 20));
        g.setColor(DAD_CLOTH.darker());
        Path2D arm = new Path2D.Double();
        arm.moveTo(700, 720);
        arm.curveTo(720, 600, 740, 500, 760, 440);
        arm.lineTo(800, 446);
        arm.curveTo(790, 520, 790, 620, 800, 720);
        arm.closePath();
        g.fill(arm);
        g.setColor(new Color(0xece6da));
        g.setStroke(new BasicStroke(7, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(752, 398, 812, 380)); // 담배
        ArtKit.glow(g, 816, 379, 26, new Color(0xff7a2a), 200);
        g.setColor(new Color(0xff9a4a));
        g.fill(new Ellipse2D.Double(810, 374, 10, 10));
        smoke(g, 818, 370, 1.6);
        mist(g);
    }

    /** 아빠 눈가에 맺힌 눈물 한 방울 (아주 가까이) */
    static void tear(Graphics2D g) {
        g.setPaint(new RadialGradientPaint(new Point2D.Double(640, 330), 760f,
                new float[]{0f, 1f}, new Color[]{new Color(0xc49a7e), new Color(0x5a3e30)}));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 안경테 한쪽 (화면을 가로지름)
        g.setColor(new Color(0x18181a));
        g.setStroke(new BasicStroke(26, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Ellipse2D.Double(220, 40, 860, 520));
        // 눈 (내리깐 눈꺼풀)
        Path2D eye = new Path2D.Double();
        eye.moveTo(400, 300);
        eye.curveTo(520, 220, 760, 220, 880, 300);
        eye.curveTo(760, 350, 520, 350, 400, 300);
        eye.closePath();
        g.setColor(new Color(0xefe6dc));
        g.fill(eye);
        g.setColor(new Color(0x2a1a14));
        g.fill(new Ellipse2D.Double(590, 262, 100, 74)); // 눈동자 (반쯤 가려짐)
        g.setColor(new Color(0xb08670));
        Path2D lid = new Path2D.Double();
        lid.moveTo(390, 302);
        lid.curveTo(520, 200, 760, 200, 890, 302);
        lid.curveTo(760, 262, 520, 262, 390, 302);
        lid.closePath();
        g.fill(lid);
        g.setColor(new Color(0x2a1a14));
        g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new CubicCurve2D.Double(390, 302, 520, 262, 760, 262, 890, 302));
        // 눈물 한 방울 (아래 눈꺼풀에서 흘러내림)
        Path2D drop = new Path2D.Double();
        drop.moveTo(700, 340);
        drop.curveTo(690, 380, 664, 420, 670, 452);
        drop.curveTo(676, 486, 724, 486, 730, 452);
        drop.curveTo(736, 420, 710, 380, 700, 340);
        drop.closePath();
        g.setPaint(new GradientPaint(670, 360, new Color(225, 238, 250, 150), 730, 480, new Color(150, 175, 205, 210)));
        g.fill(drop);
        g.setColor(new Color(255, 255, 255, 220));
        g.fill(new Ellipse2D.Double(684, 430, 12, 20)); // 반짝임
        ArtKit.glow(g, 700, 450, 60, new Color(0xffffff), 50);
    }

    // ------------------------------------------------------------------

    /**
     * 무릎을 꿇고 주저앉아 두 손으로 얼굴을 감싼 엄마 (옆모습 반쯤). (x, groundY) = 무릎 아래 가운데.
     * color 가 null 이면 옷·피부색을 칠하고, 아니면 그 색 실루엣.
     */
    private static void crouchedMom(Graphics2D g0, double x, double groundY, double scale, Color color) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.translate(x, groundY);
            g.scale(scale, scale);
            Color cloth = color != null ? color : MOM_CLOTH;
            Color skin = color != null ? color : SKIN;
            Color hair = color != null ? color : HAIR;
            // 치마·다리 (바닥에 퍼짐)
            Path2D skirt = new Path2D.Double();
            skirt.moveTo(-150, 0);
            skirt.curveTo(-140, -60, -80, -110, 0, -120);
            skirt.curveTo(80, -110, 140, -60, 160, 0);
            skirt.closePath();
            g.setColor(cloth.darker());
            g.fill(skirt);
            // 웅크린 등·몸통 (앞으로 숙임)
            Path2D torso = new Path2D.Double();
            torso.moveTo(-90, -100);
            torso.curveTo(-120, -200, -60, -300, 30, -290);
            torso.curveTo(90, -280, 110, -220, 90, -110);
            torso.closePath();
            g.setColor(cloth);
            g.fill(torso);
            // 묶은 긴 머리 (등 위로)
            g.setColor(hair);
            g.fill(new Ellipse2D.Double(-20, -360, 120, 110));
            Path2D tail = new Path2D.Double();
            tail.moveTo(0, -320);
            tail.curveTo(-70, -300, -90, -240, -70, -190);
            tail.curveTo(-50, -230, -20, -280, 20, -300);
            tail.closePath();
            g.fill(tail);
            // 얼굴을 감싼 두 손 (머리 앞)
            g.setColor(skin);
            g.fill(new RoundRectangle2D.Double(70, -330, 46, 70, 24, 24));
            g.fill(new RoundRectangle2D.Double(84, -300, 46, 64, 24, 24));
            // 팔 (무릎 쪽에서 얼굴로)
            g.setColor(cloth.darker());
            Path2D arm = new Path2D.Double();
            arm.moveTo(30, -180);
            arm.curveTo(80, -200, 110, -240, 100, -270);
            arm.lineTo(118, -262);
            arm.curveTo(130, -220, 100, -170, 50, -150);
            arm.closePath();
            g.fill(arm);
            // 흐느낌에 들썩이는 어깨 선
            if (color == null) {
                g.setColor(new Color(255, 255, 255, 40));
                g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new CubicCurve2D.Double(-60, -280, -40, -300, 0, -306, 30, -300));
            }
        } finally {
            g.dispose();
        }
    }

    /** 위로 구불구불 피어오르는 담배 연기 */
    private static void smoke(Graphics2D g, double x, double y, double scale) {
        for (int k = 0; k < 3; k++) {
            Path2D p = new Path2D.Double();
            p.moveTo(x, y);
            double cx = x, cy = y;
            for (int i = 0; i < 5; i++) {
                double nx = cx + (i % 2 == 0 ? 28 : -22) * scale + k * 6, ny = cy - 46 * scale;
                p.quadTo(cx + (i % 2 == 0 ? 40 : -34) * scale, cy - 23 * scale, nx, ny);
                cx = nx;
                cy = ny;
            }
            g.setColor(new Color(220, 222, 226, 46 - k * 12));
            g.setStroke(new BasicStroke((float) ((6 + k * 7) * scale), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(p);
        }
    }

    /** 잿빛 안개 한 겹 */
    private static void mist(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 380, new Color(200, 204, 210, 0), 0, 720, new Color(200, 204, 210, 40)));
        g.fill(new Rectangle2D.Double(0, 380, 1280, 340));
    }
}
