package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Random;

import mommy.client.ui.CreepyDollArt.Kind;
import mommy.client.ui.CreepyDollArt.Pose;
import mommy.common.Role;

/**
 * PUSHED 컷신 그림 (12주차): 인형 연타에 실패하면 박사의 인형들이 두 사람을 다시 낭떠러지 맨 아래로 밀어 떨어뜨린다.
 *   grab    : 낭떠러지 끝. 등불 빛 속 항아리 두 개를 오른쪽에서 몰려든 인형 넷이 움켜쥐고 민다. 어둠 저편에 박사의 안경 두 알
 *   scare   : 점프스케어. 귀 찢어진 토끼가 실밥이 뜯긴 입을 벌리고 화면 가득, 뒤로 다른 인형들의 눈빛
 *   fall    : 아래로 굴러떨어지는 항아리 둘. 위쪽 낭떠러지 끝에 인형 넷이 줄지어 내려다보고, 그 뒤에 키 큰 박사의 실루엣과 빛나는 안경
 *   bottom  : 다시 맨 아래(PizzeriaArt.cliffBottom) + 까마득한 위에서 내려다보는 작은 눈빛들과 안경
 * 1280×720 기준 좌표. 인형·박사는 CreepyDollArt·DoctorArt (Grok 에셋 팀 프롬프트 디자인을 Java2D 로 직접 그림).
 * 피·잔혹 표현 없이 어둠·눈빛·실루엣으로만 무섭게 한다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class PushedArt {

    private PushedArt() {
    }

    /** 낭떠러지 끝에서 인형들이 항아리를 움켜쥐고 민다 */
    static void grab(Graphics2D g) {
        ArtKit.sky(g, new Color(0x100e17), new Color(0x040306));
        // 먼 절벽 벽 (오른쪽 위로 높이)
        g.setColor(new Color(0x0d0c13));
        Path2D wall = new Path2D.Double();
        wall.moveTo(560, 0);
        wall.lineTo(1280, 0);
        wall.lineTo(1280, 560);
        wall.lineTo(620, 560);
        wall.lineTo(660, 380);
        wall.lineTo(600, 220);
        wall.closePath();
        g.fill(wall);
        // 디딘 턱 (왼쪽 끝이 낭떠러지)
        Path2D ledge = new Path2D.Double();
        ledge.moveTo(300, 560);
        ledge.lineTo(1280, 560);
        ledge.lineTo(1280, 720);
        ledge.lineTo(360, 720);
        ledge.lineTo(330, 640);
        ledge.closePath();
        g.setPaint(new GradientPaint(0, 560, new Color(0x2a2530), 0, 720, new Color(0x0c0a10)));
        g.fill(ledge);
        g.setColor(new Color(0x3a3442));
        g.setStroke(new BasicStroke(3));
        g.draw(new Line2D.Double(300, 560, 1280, 560));
        // 아래로 떨어지는 작은 돌
        Random rnd = new Random(41);
        g.setColor(new Color(0x2a2630));
        for (int i = 0; i < 7; i++) g.fill(ArtKit.rock(250 + rnd.nextDouble() * 70, 590 + i * 18, 6 + rnd.nextDouble() * 5, 5, i));
        // 등불 빛
        ArtKit.glow(g, 520, 500, 330, new Color(0xffc985), 70);
        // 낭떠러지 끝으로 밀리는 엄마·아빠 (몸이 왼쪽으로 기움)
        ArtKit.potCharacter(g, 330, 560, 100, 1.1, 0.22, 2.6, 1.5, Role.MOM);
        ArtKit.potCharacter(g, 330, 560, 100, 2.6, 0.12, 2.9, 1.7, Role.DAD);
        // 몰려든 인형 넷 (앞이 크고 밝음, 뒤로 갈수록 작고 어두움)
        CreepyDollArt.draw(g, Kind.ROLYPOLY, 1140, 470, 150, 0.22, 1.0, Pose.lunge(0.4));
        CreepyDollArt.draw(g, Kind.PORCELAIN, 1015, 455, 190, 0.3, 1.0, Pose.lunge(0.7));
        CreepyDollArt.draw(g, Kind.SLICE, 870, 420, 280, 0.42, 1.0, Pose.lunge(0.85));
        CreepyDollArt.draw(g, Kind.RABBIT, 720, 450, 220, 0.6, 1.0, Pose.lunge(1));
        // 어둠 (등불 쪽만 밝음)
        g.setPaint(new RadialGradientPaint(new Point2D.Double(560, 480), 760f, new float[]{0f, 0.45f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 110), new Color(0, 0, 0, 235)}));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 어둠 위에 다시: 인형 눈빛, 멀리 박사의 안경
        CreepyDollArt.drawEyes(g, Kind.ROLYPOLY, 1140, 470, 150, 1.0, Pose.lunge(0.4));
        CreepyDollArt.drawEyes(g, Kind.PORCELAIN, 1015, 455, 190, 1.0, Pose.lunge(0.7));
        CreepyDollArt.drawEyes(g, Kind.SLICE, 870, 420, 280, 1.0, Pose.lunge(0.85));
        DoctorArt.glasses(g, 1090, 150, 7, 0.9);
    }

    /** 점프스케어: 실밥이 뜯긴 입을 벌린 토끼가 화면 가득 */
    static void scare(Graphics2D g) {
        g.setPaint(new RadialGradientPaint(new Point2D.Double(640, 360), 800f, new float[]{0f, 1f},
                new Color[]{new Color(0x3c0610), new Color(0x050003)}));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 뒤의 다른 인형들 눈빛
        CreepyDollArt.drawEyes(g, Kind.SLICE, 190, 380, 520, 1.0, Pose.lunge(1));
        CreepyDollArt.drawEyes(g, Kind.PORCELAIN, 1100, 420, 460, 1.0, Pose.lunge(1));
        // 흔들린 잔상 + 토끼 얼굴 (얼굴 가운데가 화면 y 340 에 오게)
        double size = 1300, cy = 340 - CreepyDollArt.faceY(Kind.RABBIT) * size;
        Graphics2D ghost = (Graphics2D) g.create();
        ghost.setComposite(AlphaComposite.SrcOver.derive(0.28f));
        CreepyDollArt.draw(ghost, Kind.RABBIT, 672, cy + 8, size, 0.9, 1.0, Pose.lunge(1));
        ghost.dispose();
        CreepyDollArt.draw(g, Kind.RABBIT, 640, cy, size, 0.85, 1.0, Pose.lunge(1));
        g.setColor(new Color(150, 0, 0, 45));
        g.fill(new Rectangle2D.Double(0, 0, 1280, 720));
        // 긁힌 자국
        Random rnd = new Random(29);
        g.setStroke(new BasicStroke(1.5f));
        for (int i = 0; i < 18; i++) {
            double x = rnd.nextDouble() * 1280;
            g.setColor(new Color(255, 255, 255, 30 + rnd.nextInt(50)));
            g.draw(new Line2D.Double(x, 0, x + rnd.nextDouble() * 40 - 20, 720));
        }
    }

    /** 굴러떨어지는 항아리 둘, 위에서 내려다보는 인형 넷과 박사 */
    static void fall(Graphics2D g) {
        ArtKit.sky(g, new Color(0x16131e), new Color(0x000000));
        // 양쪽 절벽 벽
        g.setColor(new Color(0x0c0b12));
        Path2D left = new Path2D.Double();
        left.moveTo(0, 0);
        left.lineTo(330, 0);
        left.lineTo(300, 260);
        left.lineTo(360, 400);
        left.lineTo(300, 560);
        left.lineTo(340, 720);
        left.lineTo(0, 720);
        left.closePath();
        g.fill(left);
        Path2D right = new Path2D.Double();
        right.moveTo(1280, 0);
        right.lineTo(920, 0);
        right.lineTo(960, 200);
        right.lineTo(910, 380);
        right.lineTo(980, 540);
        right.lineTo(930, 720);
        right.lineTo(1280, 720);
        right.closePath();
        g.fill(right);
        g.setColor(new Color(0x2a2633));
        g.setStroke(new BasicStroke(3));
        g.draw(left);
        g.draw(right);
        // 위쪽 낭떠러지 끝 (왼쪽 벽에서 튀어나옴)
        Path2D edge = new Path2D.Double();
        edge.moveTo(300, 250);
        edge.lineTo(770, 255);
        edge.lineTo(790, 272);
        edge.lineTo(700, 300);
        edge.lineTo(300, 312);
        edge.closePath();
        g.setColor(new Color(0x08070c));
        g.fill(edge);
        g.setColor(new Color(0x2a2633));
        g.draw(edge);
        // 박사 (실루엣, 안경만 빛남) + 줄지어 내려다보는 인형 넷
        DoctorArt.draw(g, 575, 252, 250, 0.07, 1.0, 0.18);
        Object[][] row = {{Kind.RABBIT, 420.0, 120.0}, {Kind.PORCELAIN, 495.0, 100.0}, {Kind.SLICE, 655.0, 150.0}, {Kind.ROLYPOLY, 735.0, 90.0}};
        for (Object[] r : row) {
            Kind k = (Kind) r[0];
            double x = (Double) r[1], hh = (Double) r[2];
            CreepyDollArt.draw(g, k, x, 252 - hh / 2, hh, 0.14, 1.0, Pose.stand());
        }
        // 바람에 날리는 속도선
        Random rnd = new Random(9);
        for (int i = 0; i < 70; i++) {
            double x = 380 + rnd.nextDouble() * 520, y = 300 + rnd.nextDouble() * 420;
            g.setColor(new Color(255, 255, 255, 15 + rnd.nextInt(30)));
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new Line2D.Double(x, y, x, y - 40 - rnd.nextDouble() * 80));
        }
        // 굴러떨어지는 항아리 둘 (등반 화면과 같은 캐릭터를 돌려서)
        tumbling(g, 540, 470, -0.7, Role.MOM, UiStyle.MOM);
        tumbling(g, 720, 590, 2.3, Role.DAD, UiStyle.DAD);
        // 아래는 끝없는 어둠
        g.setPaint(new GradientPaint(0, 520, new Color(0, 0, 0, 0), 0, 720, new Color(0, 0, 0, 255)));
        g.fill(new Rectangle2D.Double(0, 520, 1280, 200));
        // 눈빛은 어둠 위에 한 번 더
        for (Object[] r : row) {
            Kind k = (Kind) r[0];
            double x = (Double) r[1], hh = (Double) r[2];
            CreepyDollArt.drawEyes(g, k, x, 252 - hh / 2, hh, 1.0, Pose.stand());
        }
    }

    private static void tumbling(Graphics2D g, double x, double y, double angle, Role role, Color tint) {
        ArtKit.glow(g, x, y, 150, tint, 40);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.rotate(angle, x, y);
        ArtKit.potCharacter(g2, x, y + 60, 85, 0, 0, angle > 1 ? 2.6 : 0.5, 1.4, role);
        g2.dispose();
    }

    /** 다시 맨 아래: 낭떠러지 아래 그림 + 까마득한 위에서 내려다보는 작은 눈빛·안경 */
    static void bottom(Graphics2D g) {
        PizzeriaArt.cliffBottom(g);
        double[][] eyes = {{612, 52, 0}, {650, 60, 1}, {742, 48, 2}, {780, 62, 3}};
        for (double[] e : eyes) {
            Kind k = Kind.values()[(int) e[2]];
            CreepyDollArt.drawEyes(g, k, e[0], e[1], 40, 0.9, Pose.stand());
        }
        DoctorArt.glasses(g, 700, 26, 4, 0.8);
    }
}
