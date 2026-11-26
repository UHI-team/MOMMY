package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;

import mommy.client.api.CameraView;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 망치 내밀어 끌어올리기 그림 (12주차 후반, 사용자 의견: 순간이동 대신 E 로 망치를 내밀고 F 로 잡아 끌어올림).
 *
 *   OFFER (위 사람이 E): 망치 머리가 따뜻하게 빛나고, 둘레에 "여기 잡아" 점선 원(잡을 수 있는 반경 HELP_GRAB_RADIUS)이 숨 쉬듯 커졌다 작아진다.
 *          아래 사람 손이 원 안에 들어오면 원이 초록으로 바뀌고 굵어진다(지금 F 를 누르면 잡힘). 가까우면 손 → 망치 머리 점선.
 *   HOLD  (아래 사람이 F): 아래 사람의 두 팔이 위로 뻗어 망치 머리를 붙잡는다(소매는 역할 색, 손은 살색).
 *          망치 머리 둘레에 손가락이 감기고, 팽팽하게 당기는 떨림 선이 생긴다.
 * 좌표는 화면(px). 글자(잡아!, [F] 잡기 …)는 paintLabels 로 HUD 쪽에서 또렷하게 그린다.
 *
 * 담당: 허윤(클라이언트·화면)
 */
final class HelpGrabArt {

    private static final Color SKIN = new Color(0xeac4a2);
    private static final Color SKIN_LINE = new Color(0x7a5238);
    private static final Color GLOW = new Color(255, 214, 140);
    private static final Color OK = new Color(120, 230, 140);

    private HelpGrabArt() {
    }

    /** 아래 사람 손(망치 쥔 점)과 위 사람 망치 머리 사이 거리 (m) */
    static double reach(PlayerState helper, PlayerState target) {
        if (helper == null || target == null) return Double.NaN;
        double hx = target.x(), hy = target.y() + GameConfig.HAMMER_PIVOT_DY;
        return Math.hypot(helper.hammerHeadX() - hx, helper.hammerHeadY() - hy);
    }

    /** 잡을 수 있는 거리인지 (화면 표시용, 서버는 여유를 더 준다) */
    static boolean inReach(PlayerState helper, PlayerState target) {
        double d = reach(helper, target);
        return !Double.isNaN(d) && d <= GameConfig.HELP_GRAB_RADIUS;
    }

    /** 세상 위(어둠 전)에: 망치 머리 빛·잡는 원·매달린 팔 */
    static void paint(Graphics2D g0, CameraView cam, int w, int h, String state, PlayerState helper, PlayerState target,
                      Role targetRole, long now) {
        if (state == null || cam == null || helper == null) return;
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            double ppm = cam.pixelsPerMeter();
            Point2D.Double head = cam.toScreen(helper.hammerHeadX(), helper.hammerHeadY(), w, h);
            double pulse = 0.5 + 0.5 * Math.sin(now / 260.0);
            // 망치 머리 빛
            double gr = ppm * (0.55 + 0.1 * pulse);
            g.setPaint(new RadialGradientPaint(head, (float) gr, new float[]{0f, 1f},
                    new Color[]{UiStyle.alpha(GLOW, 0.55), UiStyle.alpha(GLOW, 0)}));
            g.fill(new Ellipse2D.Double(head.x - gr, head.y - gr, gr * 2, gr * 2));

            if (Protocol_HOLD.equals(state) && target != null) {
                paintArms(g, cam, w, h, head, target, targetRole, ppm, now);
                return;
            }
            // OFFER: 잡을 수 있는 반경 점선 원
            boolean ok = inReach(helper, target);
            double r = GameConfig.HELP_GRAB_RADIUS * ppm * (ok ? 1 : 0.94 + 0.06 * pulse);
            float dash = (float) Math.max(4, ppm * 0.12);
            g.setStroke(new BasicStroke(ok ? 3.2f : 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                    new float[]{dash, dash * 0.8f}, (float) (now / 40.0 % (dash * 1.8))));
            g.setColor(ok ? OK : UiStyle.alpha(GLOW, 0.85));
            g.draw(new Ellipse2D.Double(head.x - r, head.y - r, r * 2, r * 2));
            // 아래 사람 손이 가까우면 손 → 망치 머리 점선
            if (target != null) {
                double d = reach(helper, target);
                if (d < GameConfig.HELP_GRAB_RADIUS * 3) {
                    Point2D.Double hand = cam.toScreen(target.x(), target.y() + GameConfig.HAMMER_PIVOT_DY, w, h);
                    g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{3f, 5f}, 0f));
                    g.setColor(ok ? UiStyle.alpha(OK, 0.9) : UiStyle.alpha(GLOW, 0.5));
                    g.draw(new Line2D.Double(hand, head));
                }
            }
        } finally {
            g.dispose();
        }
    }

    /** 매달린 사람의 두 팔: 어깨 → 망치 머리 (소매 역할 색, 손 살색), 팽팽한 떨림 */
    private static void paintArms(Graphics2D g, CameraView cam, int w, int h, Point2D.Double head, PlayerState target,
                                  Role targetRole, double ppm, long now) {
        Point2D.Double pivot = cam.toScreen(target.x(), target.y() + GameConfig.HAMMER_PIVOT_DY - 0.08, w, h);
        Color sleeve = targetRole == Role.DAD ? new Color(0x2f3f63) : new Color(0xb4566e);
        double shoulder = ppm * 0.13;
        double jitter = Math.sin(now / 37.0) * ppm * 0.012;
        for (int s = -1; s <= 1; s += 2) {
            double sx = pivot.x + s * shoulder, sy = pivot.y;
            double hx = head.x + s * ppm * 0.05 + jitter, hy = head.y + ppm * 0.03;
            // 팔꿈치: 가운데에서 바깥쪽으로 살짝 굽힘
            double mx = (sx + hx) / 2 + s * ppm * 0.06, my = (sy + hy) / 2;
            Path2D arm = new Path2D.Double();
            arm.moveTo(sx, sy);
            arm.quadTo(mx, my, hx, hy);
            g.setStroke(new BasicStroke((float) Math.max(3, ppm * 0.11), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0x1a1412));
            g.draw(arm);
            g.setStroke(new BasicStroke((float) Math.max(2, ppm * 0.08), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(sleeve);
            g.draw(arm);
            // 손 (망치 머리를 감싼 주먹)
            double hr = Math.max(2.5, ppm * 0.055);
            g.setColor(SKIN);
            g.fill(new Ellipse2D.Double(hx - hr, hy - hr, hr * 2, hr * 2));
            g.setStroke(new BasicStroke(1.2f));
            g.setColor(SKIN_LINE);
            g.draw(new Ellipse2D.Double(hx - hr, hy - hr, hr * 2, hr * 2));
        }
        // 팽팽함: 망치 머리 둘레 짧은 떨림 선
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setComposite(AlphaComposite.SrcOver.derive(0.6f));
        g.setColor(GLOW);
        for (int i = 0; i < 4; i++) {
            double a = now / 90.0 + i * Math.PI / 2;
            double r0 = ppm * 0.16, r1 = ppm * (0.24 + 0.03 * Math.sin(now / 60.0 + i));
            g.draw(new Line2D.Double(head.x + Math.cos(a) * r0, head.y + Math.sin(a) * r0,
                    head.x + Math.cos(a) * r1, head.y + Math.sin(a) * r1));
        }
    }

    /** HUD 쪽 글자: 망치 머리 위 "잡아!", 내 머리 위 "[F] 잡기" / "[F] 놓기" 등 */
    static void paintLabels(Graphics2D g0, CameraView cam, int w, int h, String state, PlayerState helper, PlayerState target,
                            boolean meHelper, long now) {
        if (state == null || cam == null || helper == null) return;
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            Point2D.Double head = cam.toScreen(helper.hammerHeadX(), helper.hammerHeadY(), w, h);
            String top;
            String mine = null;
            boolean hold = Protocol_HOLD.equals(state);
            if (hold) {
                top = meHelper ? "마우스로 들어 올려!" : null;
                mine = meHelper ? null : "[F] 놓기";
            } else {
                top = "잡아!";
                if (!meHelper) mine = inReach(helper, target) ? "[F] 잡기!" : "망치 머리에 손을 대 봐";
            }
            if (top != null) tag(g, top, head.x, head.y - cam.pixelsPerMeter() * 0.62, hold ? GLOW : GLOW, now);
            if (mine != null && target != null) {
                Point2D.Double me = cam.toScreen(target.x(), target.y() + GameConfig.HAMMER_PIVOT_DY + 0.9, w, h);
                tag(g, mine, me.x, me.y, mine.startsWith("[F] 잡") ? OK : new Color(230, 220, 200), now);
            }
        } finally {
            g.dispose();
        }
    }

    private static void tag(Graphics2D g, String text, double cx, double cy, Color color, long now) {
        g.setFont(UiFonts.bold(15));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(text);
        double bob = Math.sin(now / 200.0) * 2;
        double x = cx - tw / 2.0 - 9, y = cy - fm.getHeight() + bob;
        g.setColor(new Color(0, 0, 0, 165));
        g.fill(new RoundRectangle2D.Double(x, y, tw + 18, fm.getHeight() + 6, 12, 12));
        g.setColor(color);
        g.setStroke(new BasicStroke(1.4f));
        g.draw(new RoundRectangle2D.Double(x, y, tw + 18, fm.getHeight() + 6, 12, 12));
        g.drawString(text, (float) (x + 9), (float) (y + 3 + fm.getAscent()));
    }

    /** Protocol.HELP_HOLD 와 같은 값 (ui 패키지에서 common 을 덜 끌어오려고) */
    private static final String Protocol_HOLD = mommy.common.Protocol.HELP_HOLD;
}
