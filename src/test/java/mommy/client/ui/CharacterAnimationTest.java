package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 캐릭터 뼈대(IK)·애니메이션(착지 찌그러짐, 날 때 늘어남, 휘날림, 눈 깜빡임) 확인.
 * 여러 프레임을 한 장에 늘어놓은 그림을 build/ui-preview/anim_*.png 로 저장한다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
class CharacterAnimationTest {

    private static final double DT = 1 / 60.0;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    // ------------------------------------------------------------------
    // 계산 확인
    // ------------------------------------------------------------------

    @Test
    void elbowKeepsBoneLengths() {
        double[] e = new double[2];
        double r1 = CharacterRig.UPPER_ARM, r2 = CharacterRig.FOREARM;
        for (double ang = 0; ang < 2 * Math.PI; ang += 0.3) {
            for (double d = 0.1; d < 0.58; d += 0.07) {
                double hx = 0.2 + Math.cos(ang) * d, hy = -0.1 + Math.sin(ang) * d;
                for (double bend : new double[]{-1, 1}) {
                    CharacterRig.elbow(0.2, -0.1, r1, hx, hy, r2, bend, e);
                    assertEquals(r1, Math.hypot(e[0] - 0.2, e[1] + 0.1), 1e-6, "위팔 길이");
                    assertEquals(r2, Math.hypot(e[0] - hx, e[1] - hy), 1e-6, "아래팔 길이");
                }
            }
        }
        // 닿지 않으면 쭉 편 팔 (어깨-팔꿈치-손이 일직선)
        CharacterRig.elbow(0, 0, r1, 1.5, 0, r2, 1, e);
        assertEquals(0, e[1], 1e-9);
        assertTrue(e[0] > 0 && e[0] < 1.5);
    }

    @Test
    void handsStayOnHandleForAllHammerPoses() {
        for (double len : new double[]{GameConfig.HAMMER_MIN_LEN, 1.2, 1.9, GameConfig.HAMMER_MAX_LEN}) {
            for (double ang = -Math.PI; ang < Math.PI; ang += 0.25) {
                PlayerState s = new PlayerState(3, 4, 0, ang, len, 0, 0);
                CharacterAnimator a = new CharacterAnimator();
                a.update(s, Role.DAD, 0);
                CharacterRig.Pose p = a.pose();
                // 손이 망치 직선 위, 손잡이 끝과 망치 머리 사이에 있다
                for (double grip : new double[]{p.gripL, p.gripR}) {
                    assertTrue(grip < len - 0.15, "손이 망치 머리에 너무 붙음 len=" + len);
                    double butt = -Math.hypot(p.buttX - s.x(), p.buttY - s.y());
                    assertTrue(grip > butt, "손이 손잡이 끝을 벗어남");
                }
                assertEquals(0, cross(p.dirX, p.dirY, p.handLX - s.x(), p.handLY - s.y()), 1e-9);
                // 팔이 닿는다 (위팔 + 아래팔 길이 안)
                double reach = CharacterRig.UPPER_ARM + CharacterRig.FOREARM + 1e-6;
                assertTrue(Math.hypot(p.handLX - p.shoulderLX, p.handLY - p.shoulderLY) <= reach, "왼팔이 안 닿음 ang=" + ang);
                assertTrue(Math.hypot(p.handRX - p.shoulderRX, p.handRY - p.shoulderRY) <= reach, "오른팔이 안 닿음 ang=" + ang);
            }
        }
    }

    @Test
    void landingSquashesThenRecovers() {
        CharacterAnimator a = new CharacterAnimator();
        List<PlayerState> fall = fallAndLand(5);
        double minSquash = 0;
        for (PlayerState s : fall) {
            a.update(s, Role.MOM, DT);
            minSquash = Math.min(minSquash, a.squash());
        }
        System.out.println("[anim] 5 m 낙하 착지: 최대 찌그러짐 " + String.format("%.3f", minSquash));
        assertEquals(1, a.landings(), "착지 한 번");
        assertTrue(minSquash < -0.05, "착지하면 찌그러짐: " + minSquash);
        PlayerState rest = fall.get(fall.size() - 1);
        for (int i = 0; i < 90; i++) a.update(rest, Role.MOM, DT);
        assertTrue(Math.abs(a.squash()) < 0.01, "1.5초 뒤 다시 펴짐: " + a.squash());
    }

    @Test
    void fastFlightStretchesAndHairTrails() {
        CharacterAnimator a = new CharacterAnimator();
        double x = 2, y = 3;
        for (int i = 0; i < 40; i++) {
            x += 8 * DT;   // 오른쪽으로 초속 8 m
            a.update(new PlayerState(x, y, 0, 0.6, 1.5, 8, 0), Role.MOM, DT);
        }
        assertTrue(a.stretch() > 0.05, "빨리 날면 늘어남: " + a.stretch());
        assertTrue(a.hair().tipX() < a.hair().x[0] - 0.1, "머리카락이 뒤(왼쪽)로 휘날림");
        assertTrue(a.scarf().tipX() < a.scarf().x[0], "스카프도 뒤로");
        assertTrue(a.fear() > 0.3, "무서운 표정");
    }

    @Test
    void blinksEveryFewSeconds() {
        CharacterAnimator a = new CharacterAnimator(11);
        PlayerState s = new PlayerState(0, 0, 0, 0.5, 1.4, 0, 0);
        int blinks = 0;
        boolean was = false;
        for (int i = 0; i < 60 * 20; i++) {
            a.update(s, Role.DAD, DT);
            boolean closed = a.eyesClosed();
            if (closed && !was) blinks++;
            was = closed;
        }
        assertTrue(blinks >= 3 && blinks <= 25, "20초에 깜빡임 " + blinks + "번");
    }

    @Test
    void opponentLandingIsDetectedThroughInterpolation() {
        // 상대: 30Hz 로 받은 값을 보간한 상태 (속도가 몇 프레임에 걸쳐 바뀜)
        CharacterAnimator a = new CharacterAnimator();
        double y = 6, vy = 0;
        for (int i = 0; i < 50; i++) {
            vy -= 9.8 * DT;
            y += vy * DT;
            a.update(new PlayerState(1, y, 0, 1, 1.4, 0, vy), Role.DAD, DT);
        }
        double v0 = vy;
        for (int k = 1; k <= 3; k++) a.update(new PlayerState(1, y, 0, 1, 1.4, 0, v0 * (1 - k / 3.0)), Role.DAD, DT);
        assertEquals(1, a.landings());
    }

    private static double cross(double ax, double ay, double bx, double by) {
        return ax * by - ay * bx;
    }

    /** 높이 h 에서 떨어져 y = 1 에 착지한 뒤 멈춰 있는 상태 목록 (60Hz) */
    private static List<PlayerState> fallAndLand(double h) {
        List<PlayerState> out = new ArrayList<>();
        double y = 1 + h, vy = 0;
        while (y > 1) {
            vy -= 9.8 * DT;
            y = Math.max(1, y + vy * DT);
            out.add(new PlayerState(2, y, 0, -0.4, 1.3, 0, y > 1 ? vy : 0));
        }
        for (int i = 0; i < 12; i++) out.add(new PlayerState(2, 1, 0, -0.4, 1.3, 0, 0));
        return out;
    }

    // ------------------------------------------------------------------
    // 그림
    // ------------------------------------------------------------------

    /** 망치 여러 각도 (엄마 윗줄, 아빠 아랫줄) */
    @Test
    void hammerAnglesSheet() {
        int cols = 8;
        double cell = 3.0, ppm = 70;
        BufferedImage img = sheet(cols, 2, cell, ppm);
        Graphics2D g = world(img, ppm, 2 * cell);
        for (int row = 0; row < 2; row++) {
            Role role = row == 0 ? Role.MOM : Role.DAD;
            for (int i = 0; i < cols; i++) {
                double ang = -Math.PI / 2 + i * Math.PI * 2 / cols;
                double len = 0.9 + (i % 3) * 0.55;
                double cx = cell * (i + 0.5), cy = cell * (1 - row) + 1.55;
                ground(g, cx, cy + GameConfig.BODY_BOTTOM, cell);
                CharacterAnimator a = new CharacterAnimator(i);
                PlayerState s = new PlayerState(cx, cy, 0, ang, len, 0, 0);
                a.update(s, role, 0);
                for (int k = 0; k < 60; k++) a.update(s, role, DT);
                CharacterPainter.paint(g, a, 1f);
            }
        }
        g.dispose();
        save(img, "anim_hammer_angles");
    }

    /** 착지: 떨어지다가 땅에 닿은 뒤 0~0.5초 (찌그러졌다 펴짐). 칸마다 땅선에 맞춰 그린다 */
    @Test
    void landingSheet() {
        int cols = 8;
        double cellW = 1.7, cellH = 2.6, ppm = 110;
        BufferedImage img = new BufferedImage((int) (cols * cellW * ppm), (int) (cellH * ppm), BufferedImage.TYPE_INT_RGB);
        Graphics2D bg = img.createGraphics();
        bg.setColor(new Color(0x2a2630));
        bg.fillRect(0, 0, img.getWidth(), img.getHeight());
        bg.dispose();
        Graphics2D g = world(img, ppm, cellH);
        CharacterAnimator a = new CharacterAnimator(3);
        List<PlayerState> fall = fallAndLand(4);
        int landAt = 0;
        for (int i = 0; i < fall.size(); i++) if (fall.get(i).vy() < 0) landAt = i + 1;
        int[] pick = {landAt - 8, landAt - 1, landAt + 1, landAt + 3, landAt + 5, landAt + 8, landAt + 12, landAt + 40};
        double groundY = 0.25;
        int col = 0;
        PlayerState rest = fall.get(fall.size() - 1);
        for (int i = 0; col < cols; i++) {
            PlayerState s = i < fall.size() ? fall.get(i) : rest;
            a.update(s, Role.MOM, DT);
            if (i == pick[col]) {
                double cx = cellW * (col + 0.5);
                ground(g, cx, groundY, cellW);
                AffineTransform before = g.getTransform();
                // 떨어지는 높이는 조금만 보이게 (칸 안에 들어오게)
                double lift = (s.y() - 1) * 0.12;
                g.translate(cx - s.x(), groundY - (1 + GameConfig.BODY_BOTTOM) + lift - (s.y() - 1));
                CharacterPainter.paint(g, a, 1f);
                g.setTransform(before);
                col++;
            }
        }
        g.dispose();
        save(img, "anim_landing");
    }

    /** 포물선으로 날아가는 동안 (아빠): 몸이 늘어나고 목도리·머리가 뒤로 휘날림 */
    @Test
    void flightSheet() {
        double ppm = 60;
        int w = 1100, h = 420;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x2a2630));
        g.fillRect(0, 0, w, h);
        AffineTransform t = new AffineTransform();
        t.translate(30, h - 20);
        t.scale(ppm, -ppm);
        g.transform(t);
        ground(g, 1.5, 1 + GameConfig.BODY_BOTTOM, 2.5);
        ground(g, 16, 1 + GameConfig.BODY_BOTTOM, 3);
        CharacterAnimator a = new CharacterAnimator(5);
        double x = 1.5, y = 1, vx = 7.5, vy = 8.5;
        for (int k = 0; k < 20; k++) a.update(new PlayerState(x, y, 0, -2.6, 1.6, 0, 0), Role.DAD, DT);
        int frame = 0;
        while (true) {
            vy -= 9.8 * DT;
            x += vx * DT;
            y += vy * DT;
            boolean landed = y <= 1;
            if (landed) y = 1;
            double ang = Math.atan2(-vy, -vx) * 0.3 - 1.9;
            PlayerState s = new PlayerState(x, y, 0, ang, 1.6, landed ? 0 : vx, landed ? 0 : vy);
            a.update(s, Role.DAD, DT);
            if (frame % 14 == 0 || landed) CharacterPainter.paint(g, a, frame % 14 == 0 ? 1f : 0.9f);
            frame++;
            if (landed) break;
        }
        g.setStroke(new BasicStroke(0.02f));
        g.dispose();
        save(img, "anim_flight");
    }

    /** 한 캐릭터를 크게: 눈 감음, 무서운 얼굴, 고개 돌림 */
    @Test
    void faceSheet() {
        int cols = 5;
        double cell = 1.6, ppm = 160;
        BufferedImage img = sheet(cols, 2, cell, ppm);
        Graphics2D g = world(img, ppm, 2 * cell);
        double[] angles = {Math.PI * 0.95, Math.PI * 0.6, Math.PI / 2, 0.4, 0.05};
        for (int row = 0; row < 2; row++) {
            Role role = row == 0 ? Role.MOM : Role.DAD;
            for (int i = 0; i < cols; i++) {
                double cx = cell * (i + 0.5), cy = cell * (1 - row) + 1.0;
                CharacterAnimator a = new CharacterAnimator(i + 20);
                PlayerState s = new PlayerState(cx, cy, 0, angles[i], 1.0, 0, 0);
                a.update(s, role, 0);
                for (int k = 0; k < 40; k++) a.update(s, role, DT);
                if (i == 2) {
                    // 무서운 얼굴: 빠르게 떨어지는 중
                    for (int k = 0; k < 20; k++) a.update(new PlayerState(cx, cy, 0, angles[i], 1.0, 0, -9), role, DT);
                }
                CharacterPainter.paint(g, a, 1f);
            }
        }
        g.dispose();
        save(img, "anim_faces");
    }

    /** 뼈대 확인: 캐릭터 위에 어깨·팔꿈치·손 관절과 IK 의 두 원(위팔·아래팔 길이)을 겹쳐 그림 */
    @Test
    void skeletonSheet() {
        int cols = 4;
        double cell = 3.0, ppm = 90;
        BufferedImage img = sheet(cols, 1, cell, ppm);
        Graphics2D g = world(img, ppm, cell);
        double[] angles = {0.3, 1.3, 2.6, -0.9};
        for (int i = 0; i < cols; i++) {
            double cx = cell * (i + 0.5), cy = 1.4;
            CharacterAnimator a = new CharacterAnimator(i);
            PlayerState s = new PlayerState(cx, cy, 0, angles[i], 1.3, 0, 0);
            a.update(s, i % 2 == 0 ? Role.MOM : Role.DAD, 0);
            CharacterPainter.paint(g, a, 0.55f);
            CharacterRig.Pose p = a.pose();
            g.setStroke(new BasicStroke(0.012f));
            double[][] arms = {{p.shoulderLX, p.shoulderLY, p.elbowLX, p.elbowLY, p.handLX, p.handLY},
                    {p.shoulderRX, p.shoulderRY, p.elbowRX, p.elbowRY, p.handRX, p.handRY}};
            for (double[] arm : arms) {
                g.setColor(new Color(120, 200, 255, 120));
                g.draw(new java.awt.geom.Ellipse2D.Double(arm[0] - CharacterRig.UPPER_ARM, arm[1] - CharacterRig.UPPER_ARM,
                        CharacterRig.UPPER_ARM * 2, CharacterRig.UPPER_ARM * 2));
                g.setColor(new Color(255, 200, 120, 120));
                g.draw(new java.awt.geom.Ellipse2D.Double(arm[4] - CharacterRig.FOREARM, arm[5] - CharacterRig.FOREARM,
                        CharacterRig.FOREARM * 2, CharacterRig.FOREARM * 2));
                g.setStroke(new BasicStroke(0.025f));
                g.setColor(Color.WHITE);
                g.draw(new Line2D.Double(arm[0], arm[1], arm[2], arm[3]));
                g.draw(new Line2D.Double(arm[2], arm[3], arm[4], arm[5]));
                for (int k = 0; k < 6; k += 2) {
                    g.setColor(k == 2 ? new Color(0xffd040) : new Color(0x60e0ff));
                    g.fill(new java.awt.geom.Ellipse2D.Double(arm[k] - 0.035, arm[k + 1] - 0.035, 0.07, 0.07));
                }
                g.setStroke(new BasicStroke(0.012f));
            }
            // 기준점(몸 상자 위쪽)과 몸 충돌 상자
            g.setColor(new Color(255, 80, 80, 200));
            g.draw(new java.awt.geom.Rectangle2D.Double(cx + GameConfig.BODY_LEFT, cy + GameConfig.BODY_BOTTOM,
                    GameConfig.BODY_RIGHT - GameConfig.BODY_LEFT, GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM));
            g.fill(new java.awt.geom.Ellipse2D.Double(cx - 0.03, cy - 0.03, 0.06, 0.06));
        }
        g.dispose();
        save(img, "anim_skeleton");
    }

    // ------------------------------------------------------------------

    private static BufferedImage sheet(int cols, int rows, double cell, double ppm) {
        int w = (int) Math.round(cols * cell * ppm), h = (int) Math.round(rows * cell * ppm);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x2a2630));
        g.fillRect(0, 0, w, h);
        g.dispose();
        return img;
    }

    private static Graphics2D world(BufferedImage img, double ppm, double worldH) {
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        AffineTransform t = new AffineTransform();
        t.translate(0, worldH * ppm);
        t.scale(ppm, -ppm);
        g.transform(t);
        return g;
    }

    private static void ground(Graphics2D g, double cx, double y, double w) {
        g.setStroke(new BasicStroke(0.03f));
        g.setColor(new Color(0x6a6070));
        g.draw(new Line2D.Double(cx - w / 2 + 0.1, y, cx + w / 2 - 0.1, y));
    }
}
