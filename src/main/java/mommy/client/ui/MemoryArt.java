package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Random;

/**
 * 등반 중 체크포인트에서 보는 "기억 조각" 그림 (STORY_1~3).
 * 바위 틈에서 아들의 흔적을 하나씩 발견한다: 크레용 그림 → 인형을 안은 사진 → 작은 운동화.
 * 1280×720 기준 좌표.
 *
 * 담당: 연출·UI팀
 */
final class MemoryArt {

    private MemoryArt() {
    }

    /** 어두운 바위 바닥 + 등불 빛 (기억 조각 공통 배경) */
    private static void rockyBackground(Graphics2D g, long seed) {
        ArtKit.sky(g, new Color(0x0d0c11), new Color(0x07060a));
        Random rnd = new Random(seed);
        for (int i = 0; i < 22; i++) {
            int v = rnd.nextInt(8);
            g.setColor(new Color(0x14 + v, 0x12 + v, 0x19 + v));
            g.fill(ArtKit.rock(rnd.nextDouble() * 1280, rnd.nextDouble() * 720,
                    80 + rnd.nextDouble() * 120, 50 + rnd.nextDouble() * 70, seed + i));
        }
        ArtKit.glow(g, 640, 360, 560, new Color(0xffc985), 55);
    }

    /** 기억 조각 1: 구겨진 종이에 그린 아들의 크레용 그림 "엄마 아빠 나" */
    static void drawing(Graphics2D g) {
        rockyBackground(g, 40);
        Graphics2D gp = (Graphics2D) g.create();
        gp.rotate(-0.05, 640, 360);
        // 종이 (가장자리가 울퉁불퉁)
        Path2D paper = new Path2D.Double();
        Random rnd = new Random(8);
        paper.moveTo(270, 130);
        for (int i = 1; i <= 10; i++) paper.lineTo(270 + i * 74, 130 + rnd.nextDouble() * 10 - 5);
        for (int i = 1; i <= 6; i++) paper.lineTo(1010 + rnd.nextDouble() * 10 - 5, 130 + i * 78);
        for (int i = 1; i <= 10; i++) paper.lineTo(1010 - i * 74, 598 + rnd.nextDouble() * 10 - 5);
        for (int i = 1; i <= 5; i++) paper.lineTo(270 + rnd.nextDouble() * 10 - 5, 598 - i * 78);
        paper.closePath();
        gp.setColor(new Color(0xe6dcc4));
        gp.fill(paper);
        gp.clip(paper);
        // 구김 자국
        gp.setStroke(new BasicStroke(2));
        for (int i = 0; i < 9; i++) {
            gp.setColor(new Color(0, 0, 0, 22));
            gp.draw(new Line2D.Double(270 + rnd.nextDouble() * 740, 130, 270 + rnd.nextDouble() * 740, 600));
            gp.setColor(new Color(255, 255, 255, 40));
            gp.draw(new Line2D.Double(270, 130 + rnd.nextDouble() * 470, 1010, 130 + rnd.nextDouble() * 470));
        }
        // 해
        crayonCircle(gp, 360, 210, 45, new Color(0xe8b830), rnd);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            crayonLine(gp, 360 + Math.cos(a) * 60, 210 + Math.sin(a) * 60, 360 + Math.cos(a) * 90, 210 + Math.sin(a) * 90, new Color(0xe8b830), rnd);
        }
        // 집
        crayonLine(gp, 760, 300, 920, 300, new Color(0x7a5030), rnd);
        crayonLine(gp, 760, 300, 760, 420, new Color(0x7a5030), rnd);
        crayonLine(gp, 920, 300, 920, 420, new Color(0x7a5030), rnd);
        crayonLine(gp, 740, 305, 840, 220, new Color(0xc03a30), rnd);
        crayonLine(gp, 840, 220, 940, 305, new Color(0xc03a30), rnd);
        crayonLine(gp, 825, 360, 825, 420, new Color(0x7a5030), rnd);
        crayonLine(gp, 855, 360, 855, 420, new Color(0x7a5030), rnd);
        crayonLine(gp, 825, 360, 855, 360, new Color(0x7a5030), rnd);
        // 손잡은 세 사람: 엄마(분홍), 나(초록, 작게), 아빠(파랑)
        stickFigure(gp, 430, 340, 1.0, new Color(0xd05a8a), true, rnd);
        stickFigure(gp, 540, 395, 0.6, new Color(0x3a9a4a), false, rnd);
        stickFigure(gp, 650, 340, 1.05, new Color(0x3a6ac0), false, rnd);
        crayonLine(gp, 460, 410, 515, 425, new Color(0x555555), rnd);
        crayonLine(gp, 565, 425, 620, 410, new Color(0x555555), rnd);
        // 풀
        for (int x = 290; x < 1000; x += 26) {
            crayonLine(gp, x, 560, x + 13, 530, new Color(0x4a9a3a), rnd);
            crayonLine(gp, x + 13, 530, x + 26, 560, new Color(0x4a9a3a), rnd);
        }
        // 삐뚤빼뚤한 글씨
        gp.setFont(UiFonts.bold(34));
        childText(gp, "엄마", 395, 520, new Color(0xd05a8a));
        childText(gp, "나", 528, 520, new Color(0x3a9a4a));
        childText(gp, "아빠", 615, 520, new Color(0x3a6ac0));
        gp.dispose();
    }

    /** 기억 조각 2: 빛바랜 즉석 사진. 생일날 피자가게 앞에서 인형을 꼭 안은 아들 */
    static void photo(Graphics2D g) {
        rockyBackground(g, 70);
        Graphics2D gp = (Graphics2D) g.create();
        gp.rotate(0.06, 640, 360);
        // 사진 테두리
        gp.setColor(new Color(0, 0, 0, 120));
        gp.fill(new RoundRectangle2D.Double(438, 108, 420, 520, 6, 6));
        gp.setColor(new Color(0xe7e1d2));
        gp.fill(new RoundRectangle2D.Double(430, 100, 420, 520, 6, 6));
        Rectangle2D pic = new Rectangle2D.Double(455, 125, 370, 380);
        gp.setColor(new Color(0xb79a72));
        gp.fill(pic);
        Graphics2D gi = (Graphics2D) gp.create();
        gi.clip(pic);
        // 사진 속 가게 앞
        gi.setColor(new Color(0x8a6e4e));
        gi.fill(new Rectangle2D.Double(455, 125, 370, 170));
        gi.setColor(new Color(0x5e4630));
        gi.fill(new Rectangle2D.Double(480, 150, 320, 50));
        gi.setFont(UiFonts.bold(34));
        gi.setColor(new Color(0xe8d2a8));
        gi.drawString("피자", 600, 188);
        gi.setColor(new Color(0x9a7e5c));
        gi.fill(new Rectangle2D.Double(455, 400, 370, 105));
        // 풍선
        gi.setColor(new Color(0xc49a6a));
        gi.fill(new Ellipse2D.Double(495, 215, 46, 56));
        gi.fill(new Ellipse2D.Double(745, 205, 42, 52));
        gi.setColor(new Color(0x6a5038));
        gi.draw(new Line2D.Double(518, 271, 530, 400));
        gi.draw(new Line2D.Double(766, 257, 750, 400));
        // 아이 + 품에 안은 인형
        ArtKit.person(gi, 640, 500, 250, false, new Color(0x4a3420));
        DollArt.draw(gi, 640, 375, 120, 1.0, 0, false, false);
        // 빛바랜 갈색 효과
        gi.setColor(new Color(112, 76, 30, 95));
        gi.fill(pic);
        // 긁힘
        Random rnd = new Random(4);
        gi.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < 10; i++) {
            gi.setColor(new Color(255, 245, 225, 70));
            double x = 455 + rnd.nextDouble() * 370;
            gi.draw(new Line2D.Double(x, 125, x + rnd.nextDouble() * 60 - 30, 505));
        }
        gi.dispose();
        // 아래 여백의 손글씨
        gp.setFont(UiFonts.bold(28));
        childText(gp, "일곱 살 생일", 545, 575, new Color(0x3a3a5a));
        // 찢어진 귀퉁이
        Path2D tear = new Path2D.Double();
        tear.moveTo(850, 100);
        tear.lineTo(790, 100);
        tear.lineTo(810, 118);
        tear.lineTo(800, 135);
        tear.lineTo(850, 160);
        tear.closePath();
        gp.setColor(new Color(0x0e0d12));
        gp.fill(tear);
        gp.dispose();
    }

    /** 기억 조각 3: 바위 틈에 끼어 있는 작은 운동화 한 짝 (옆에서 본 모습, 앞코가 오른쪽) */
    static void shoe(Graphics2D g) {
        rockyBackground(g, 90);
        // 신발이 끼인 두 바위 (뒤쪽)
        g.setColor(new Color(0x1d1a23));
        g.fill(ArtKit.rock(330, 560, 260, 150, 11));
        g.fill(ArtKit.rock(990, 575, 260, 150, 12));
        g.setColor(new Color(0x2c2834));
        g.setStroke(new BasicStroke(2));
        g.draw(ArtKit.rock(330, 560, 260, 150, 11));
        g.draw(ArtKit.rock(990, 575, 260, 150, 12));

        // 윗부분 (빛바랜 빨강): 뒤꿈치 → 발목 → 혀 → 앞코로 내려가는 비탈
        Path2D upper = new Path2D.Double();
        upper.moveTo(470, 478);
        upper.lineTo(466, 392);
        upper.curveTo(472, 372, 520, 368, 548, 384);
        upper.lineTo(578, 352);
        upper.curveTo(610, 352, 618, 372, 622, 384);
        upper.curveTo(700, 400, 780, 424, 812, 452);
        upper.curveTo(822, 462, 820, 474, 812, 478);
        upper.closePath();
        g.setColor(new Color(0xa33a3a));
        g.fill(upper);
        // 발 넣는 구멍 (어두운 안쪽)
        g.setColor(new Color(0x2a1212));
        g.fill(new Ellipse2D.Double(478, 374, 72, 22));
        // 앞코 덮개 (흰 고무)
        Graphics2D gt = (Graphics2D) g.create();
        gt.clip(upper);
        gt.setColor(new Color(0xd8d2c6));
        gt.fill(new Ellipse2D.Double(730, 420, 140, 90));
        gt.dispose();
        // 찍찍이 띠 두 개 (비탈을 따라 비스듬히)
        Graphics2D gs = (Graphics2D) g.create();
        gs.rotate(0.28, 640, 410);
        gs.setColor(new Color(0x2a2a3a));
        gs.fill(new RoundRectangle2D.Double(590, 378, 120, 22, 10, 10));
        gs.fill(new RoundRectangle2D.Double(605, 412, 120, 22, 10, 10));
        gs.dispose();
        g.setColor(new Color(0x5a1a1a));
        g.setStroke(new BasicStroke(3));
        g.draw(upper);
        // 밑창 (두꺼운 흰 고무, 앞코가 살짝 들림)
        Path2D sole = new Path2D.Double();
        sole.moveTo(462, 474);
        sole.lineTo(816, 474);
        sole.curveTo(836, 474, 838, 500, 820, 506);
        sole.lineTo(476, 508);
        sole.curveTo(458, 508, 452, 480, 462, 474);
        sole.closePath();
        g.setColor(new Color(0xc9c3b6));
        g.fill(sole);
        g.setColor(new Color(0x8a8478));
        g.setStroke(new BasicStroke(2));
        g.draw(sole);
        for (int x = 490; x < 810; x += 22) g.draw(new Line2D.Double(x, 498, x + 8, 508)); // 밑창 무늬
        // 진흙 얼룩
        Random rnd = new Random(2);
        for (int i = 0; i < 16; i++) {
            g.setColor(new Color(60, 42, 26, 150));
            double sx = 470 + rnd.nextDouble() * 330, sy = 400 + rnd.nextDouble() * 100;
            g.fill(new Ellipse2D.Double(sx, sy, 8 + rnd.nextDouble() * 22, 5 + rnd.nextDouble() * 12));
        }
        // 앞쪽 작은 돌멩이 (틈에 끼인 느낌)
        g.setColor(new Color(0x24202b));
        g.fill(ArtKit.rock(520, 540, 90, 40, 31));
        g.fill(ArtKit.rock(800, 545, 80, 36, 32));
    }

    // ---------------- 크레용 느낌 도구 ----------------

    /** 크레용 선: 살짝 어긋난 얇은 선 여러 개를 겹쳐 그린다 */
    private static void crayonLine(Graphics2D g, double x1, double y1, double x2, double y2, Color c, Random rnd) {
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 4; i++) {
            g.setColor(UiStyle.alpha(c, 0.55 + rnd.nextDouble() * 0.3));
            g.draw(new Line2D.Double(x1 + rnd.nextGaussian() * 1.8, y1 + rnd.nextGaussian() * 1.8,
                    x2 + rnd.nextGaussian() * 1.8, y2 + rnd.nextGaussian() * 1.8));
        }
    }

    private static void crayonCircle(Graphics2D g, double cx, double cy, double r, Color c, Random rnd) {
        int n = 18;
        for (int i = 0; i < n; i++) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            crayonLine(g, cx + Math.cos(a0) * r, cy + Math.sin(a0) * r, cx + Math.cos(a1) * r, cy + Math.sin(a1) * r, c, rnd);
        }
        g.setColor(UiStyle.alpha(c, 0.35));
        g.fill(new Ellipse2D.Double(cx - r * 0.8, cy - r * 0.8, r * 1.6, r * 1.6));
    }

    /** 아이가 그린 사람 (동그라미 머리 + 막대 몸). 엄마는 세모 치마와 긴 머리 */
    private static void stickFigure(Graphics2D g, double x, double y, double s, Color c, boolean mom, Random rnd) {
        crayonCircle(g, x, y - 60 * s, 28 * s, c, rnd);
        if (mom) {
            crayonLine(g, x - 26 * s, y - 70 * s, x - 34 * s, y - 20 * s, new Color(0x5a3a20), rnd);
            crayonLine(g, x + 26 * s, y - 70 * s, x + 34 * s, y - 20 * s, new Color(0x5a3a20), rnd);
            crayonLine(g, x, y - 32 * s, x - 40 * s, y + 50 * s, c, rnd);
            crayonLine(g, x, y - 32 * s, x + 40 * s, y + 50 * s, c, rnd);
            crayonLine(g, x - 40 * s, y + 50 * s, x + 40 * s, y + 50 * s, c, rnd);
        } else {
            crayonLine(g, x, y - 32 * s, x, y + 40 * s, c, rnd);
        }
        crayonLine(g, x - 12 * s, y + 50 * s, x - 20 * s, y + 100 * s, c, rnd);
        crayonLine(g, x + 12 * s, y + 50 * s, x + 20 * s, y + 100 * s, c, rnd);
        crayonLine(g, x - 45 * s, y + 5 * s, x + 45 * s, y + 5 * s, c, rnd);
        // 웃는 입
        g.setColor(c);
        g.setStroke(new BasicStroke(2f));
        g.draw(new java.awt.geom.Arc2D.Double(x - 12 * s, y - 70 * s, 24 * s, 20 * s, 200, 140, java.awt.geom.Arc2D.OPEN));
    }

    /** 글자마다 조금씩 기울이고 높낮이를 흔들어 아이 글씨처럼 */
    private static void childText(Graphics2D g, String text, double x, double y, Color c) {
        Random rnd = new Random(text.hashCode());
        double cx = x;
        g.setColor(c);
        for (int i = 0; i < text.length(); i++) {
            String ch = text.substring(i, i + 1);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(cx, y + rnd.nextDouble() * 8 - 4);
            g2.rotate(rnd.nextDouble() * 0.3 - 0.15);
            g2.drawString(ch, 0, 0);
            g2.dispose();
            cx += g.getFontMetrics().stringWidth(ch) + 2;
        }
    }
}
