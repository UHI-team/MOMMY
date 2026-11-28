package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Random;

import mommy.common.GameConfig;

/**
 * 정상 단계 그림 (대개편: 정상의 큰 쇠망치로 자기 항아리 깨기).
 *
 *   큰 쇠망치   : 든 사람은 등반 망치 대신 굵은 자루 + 커다란 쇳덩이 머리 (paintBigHandle·paintBigHead)
 *                 바닥에 놓인 망치는 누운 모양 + 희미한 빛 (paintGroundHammer)
 *   금 간 항아리 : 맞은 횟수만큼 금이 늘어난다. 4번이면 이가 빠지고 금이 온몸에 (paintCracks, 몸 좌표)
 *   깨진 항아리 : 항아리 몸은 사라지고 발목 높이의 들쭉날쭉한 밑동만 남는다. 그 위로 두 다리로 선 사람 (paintLegs·paintBrokenBase)
 *                 둘레 바닥에 옹기 조각이 흩어진다 (paintShards, 깨진 순간부터 0.5초 동안 튀어 나감)
 *
 * 좌표: CharacterPainter 와 같다. "몸 좌표"(paintCracks·paintLegs·paintBrokenBase)는 CharacterRig.Pose.body 변환이 걸린 상태,
 *       나머지는 worldToScreen 변환이 걸린 월드 좌표(m, y 위쪽 +)로 그린다.
 * 디자인은 우리 캐릭터의 옹기 항아리에 맞춰 새로 그렸다(원작 그림을 쓰지 않음).
 *
 * 담당: 연출·UI팀(그래픽) — 대개편 흐름 팀이 추가
 */
final class SummitArt {

    /** 캐릭터 한 명의 정상 단계 모습 */
    record Look(boolean bigHammer, int hits, boolean broken) {
        static final Look NONE = new Look(false, 0, false);
    }

    private static final Color OUTLINE = new Color(0x1a1210);
    private static final Color HANDLE = new Color(0x5e3b22);
    private static final Color HANDLE_LIGHT = new Color(0x8c5f3a);
    private static final Color BAND = new Color(0x3d4148);
    private static final Color IRON = new Color(0x585e66);
    private static final Color IRON_LIGHT = new Color(0xa9b1ba);
    private static final Color IRON_DARK = new Color(0x22252a);
    private static final Color CRACK = new Color(0x140a05);
    private static final Color POT_LIGHT = new Color(0x8f5c39);
    private static final Color POT_MID = new Color(0x5a321e);
    private static final Color POT_DARK = new Color(0x26130a);
    private static final Color POT_INSIDE = new Color(0x120a06);
    private static final Color SHOE = new Color(0x1e1714);

    private static final BasicStroke LINE = new BasicStroke(0.016f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private SummitArt() {
    }

    // ==================================================================
    // 큰 쇠망치
    // ==================================================================

    /** 큰 망치 자루 (굵고 짙은 나무, 머리 쪽에 쇠띠). (x0, y0) → (x1, y1) 은 망치 방향 */
    static void paintBigHandle(Graphics2D g, double x0, double y0, double x1, double y1) {
        Line2D line = new Line2D.Double(x0, y0, x1, y1);
        g.setStroke(new BasicStroke(0.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(OUTLINE);
        g.draw(line);
        g.setStroke(new BasicStroke(0.07f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(HANDLE);
        g.draw(line);
        double dx = x1 - x0, dy = y1 - y0, l = Math.max(1e-9, Math.hypot(dx, dy));
        double ux = dx / l, uy = dy / l, nx = -uy, ny = ux;
        if (ny < 0) {
            nx = -nx;
            ny = -ny;
        }
        g.setStroke(new BasicStroke(0.016f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(HANDLE_LIGHT);
        g.draw(new Line2D.Double(x0 + nx * 0.016, y0 + ny * 0.016, x1 - ux * 0.25 + nx * 0.016, y1 - uy * 0.25 + ny * 0.016));
        // 머리 바로 아래 쇠띠
        g.setStroke(new BasicStroke(0.09f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        g.setColor(BAND);
        g.draw(new Line2D.Double(x1 - ux * 0.32, y1 - uy * 0.32, x1 - ux * 0.2, y1 - uy * 0.2));
    }

    /** 큰 망치 머리: 손잡이에 수직인 커다란 쇳덩이. 가운데 (hx, hy), 망치 방향 각 angle */
    static void paintBigHead(Graphics2D g0, double hx, double hy, double angle) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.translate(hx, hy);
            g.rotate(angle);
            double ax = 0.17, ay = 0.29; // 반 크기 (등반 망치의 두 배 넘게)
            RoundRectangle2D block = new RoundRectangle2D.Double(-ax, -ay, ax * 2, ay * 2, 0.06, 0.06);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(-0.05, 0.08), 0.36f, new float[]{0f, 0.55f, 1f},
                    new Color[]{IRON_LIGHT, IRON, IRON_DARK}));
            g.fill(block);
            // 양 끝 때리는 면 (넓게 튀어나옴)
            g.setColor(IRON_DARK);
            g.fill(new RoundRectangle2D.Double(-ax - 0.02, ay - 0.07, ax * 2 + 0.04, 0.09, 0.03, 0.03));
            g.fill(new RoundRectangle2D.Double(-ax - 0.02, -ay - 0.02, ax * 2 + 0.04, 0.09, 0.03, 0.03));
            // 긁힌 자국·녹
            g.setStroke(new BasicStroke(0.008f));
            g.setColor(new Color(0xc9d0d8));
            g.draw(new Line2D.Double(-0.1, 0.12, 0.06, 0.16));
            g.draw(new Line2D.Double(-0.08, -0.06, 0.02, -0.03));
            g.setColor(UiStyle.alpha(new Color(0x8a4a24), 0.75));
            g.fill(new Ellipse2D.Double(0.04, -0.17, 0.07, 0.05));
            g.fill(new Ellipse2D.Double(-0.12, 0.02, 0.05, 0.07));
            // 자루가 박힌 쐐기
            g.setColor(new Color(0x3a2414));
            g.fill(new Ellipse2D.Double(-0.06, -0.04, 0.06, 0.08));
            g.setStroke(new BasicStroke(0.022f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(OUTLINE);
            g.draw(block);
        } finally {
            g.dispose();
        }
    }

    /**
     * 바닥에 누워 있는 큰 쇠망치 (월드 좌표). (x, y) = 바닥에 닿은 가운데.
     * highlight(0~1) 면 테두리가 금빛으로 맥동한다 (주울 수 있을 만큼 가까울 때).
     */
    static void paintGroundHammer(Graphics2D g, double x, double y, long now, double highlight) {
        // 자루: 왼쪽으로 비스듬히 누움 (끝이 땅에 닿고 머리 쪽이 살짝 들림)
        double hx = x + 0.55, hy = y + 0.3;
        double bx = x - 0.75, by = y + 0.05;
        if (highlight > 0) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(now / 180.0));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y + 0.2), 1.3f, new float[]{0f, 1f},
                    new Color[]{new Color(255, 214, 120, (int) (90 * highlight * (0.6 + 0.4 * pulse))), new Color(255, 214, 120, 0)}));
            g.fill(new Ellipse2D.Double(x - 1.3, y - 1.1, 2.6, 2.6));
        }
        // 그림자
        g.setColor(new Color(0, 0, 0, 90));
        g.fill(new Ellipse2D.Double(x - 0.95, y - 0.05, 1.9, 0.12));
        paintBigHandle(g, bx, by, hx, hy);
        double angle = Math.atan2(hy - by, hx - bx);
        paintBigHead(g, hx, hy, angle);
    }

    // ==================================================================
    // 항아리 (몸 좌표)
    // ==================================================================

    /** 금 한 줄 = 점들 (몸 좌표). 맞을 때마다 앞에서부터 하나씩 더 그린다 */
    private static final double[][][] CRACKS = {
            // 1번: 입구 오른쪽에서 배까지
            {{0.09, -0.3}, {0.12, -0.38}, {0.1, -0.45}, {0.15, -0.53}, {0.13, -0.6}},
            // 2번: 입구 왼쪽에서 비스듬히 + 가지
            {{-0.16, -0.31}, {-0.13, -0.4}, {-0.18, -0.48}, {-0.14, -0.58}, {-0.19, -0.67}},
            {{-0.13, -0.4}, {-0.06, -0.44}, {-0.03, -0.52}},
            // 3번: 배를 가로지르는 금
            {{-0.29, -0.62}, {-0.2, -0.6}, {-0.12, -0.66}, {-0.02, -0.62}, {0.07, -0.68}, {0.17, -0.64}, {0.2, -0.7}},
            {{0.13, -0.6}, {0.2, -0.66}},
            // 4번: 아래로 쩍
            {{-0.02, -0.62}, {0.0, -0.72}, {-0.05, -0.8}, {-0.02, -0.9}},
            {{-0.19, -0.67}, {-0.22, -0.78}, {-0.16, -0.86}},
            {{0.07, -0.68}, {0.12, -0.78}, {0.09, -0.88}},
    };
    /** 맞은 횟수 → 그릴 금 줄 수 */
    private static final int[] CRACKS_FOR_HITS = {0, 1, 3, 5, 8};

    /** 맞은 횟수만큼 금 (항아리 모양 안쪽만). 4번 맞으면 입구 이가 빠진다 */
    static void paintCracks(Graphics2D g, int hits) {
        if (hits <= 0) return;
        int lines = CRACKS_FOR_HITS[Math.min(hits, CRACKS_FOR_HITS.length - 1)];
        Shape oldClip = g.getClip();
        Path2D pot = CharacterPainter.potShape();
        g.clip(pot);
        for (int i = 0; i < lines; i++) {
            Path2D p = new Path2D.Double();
            double[][] pts = CRACKS[i];
            p.moveTo(pts[0][0], pts[0][1]);
            for (int k = 1; k < pts.length; k++) p.lineTo(pts[k][0], pts[k][1]);
            // 밝은 가장자리 (갈라진 단면) 위에 짙은 금
            g.setStroke(new BasicStroke(0.026f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0xb98a60));
            g.draw(p);
            g.setStroke(new BasicStroke(0.014f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(CRACK);
            g.draw(p);
        }
        if (hits >= 4) {
            // 입구 오른쪽 이가 빠짐 (안쪽 어둠이 보임)
            Path2D chip = new Path2D.Double();
            chip.moveTo(0.03, -0.28);
            chip.lineTo(0.09, -0.36);
            chip.lineTo(0.15, -0.31);
            chip.lineTo(0.17, -0.27);
            chip.closePath();
            g.setColor(POT_INSIDE);
            g.fill(chip);
        }
        g.setClip(oldClip);
    }

    /** 깨진 뒤 항아리 밖으로 나온 두 다리 (엄마: 치마 + 검은 스타킹, 아빠: 작업 바지). 몸통 뒤에 먼저 그린다 */
    static void paintLegs(Graphics2D g, boolean dad) {
        double top = CharacterRig.POT_MOUTH_Y - 0.04, foot = CharacterRig.POT_BOTTOM;
        Color leg = dad ? new Color(0x2a2a30) : new Color(0x1c1618);
        for (int s = -1; s <= 1; s += 2) {
            double x = s * 0.065;
            RoundRectangle2D l = new RoundRectangle2D.Double(x - 0.05, foot + 0.05, 0.1, top - foot - 0.05, 0.05, 0.05);
            g.setColor(leg);
            g.fill(l);
            g.setStroke(LINE);
            g.setColor(OUTLINE);
            g.draw(l);
            // 신발 (앞쪽이 오른쪽)
            RoundRectangle2D shoe = new RoundRectangle2D.Double(x - 0.06, foot, 0.16, 0.07, 0.05, 0.05);
            g.setColor(SHOE);
            g.fill(shoe);
            g.setColor(OUTLINE);
            g.draw(shoe);
        }
        if (!dad) {
            // 엄마 치마 (몸통 아래로 무릎까지)
            Path2D skirt = new Path2D.Double();
            skirt.moveTo(-0.14, top + 0.02);
            skirt.lineTo(0.14, top + 0.02);
            skirt.lineTo(0.19, top - 0.3);
            skirt.lineTo(-0.19, top - 0.3);
            skirt.closePath();
            g.setColor(new Color(0x5a2436));
            g.fill(skirt);
            g.setColor(OUTLINE);
            g.draw(skirt);
        } else {
            // 아빠 허리띠
            g.setColor(new Color(0x1a1412));
            g.fill(new RoundRectangle2D.Double(-0.15, top - 0.03, 0.3, 0.05, 0.02, 0.02));
        }
    }

    /** 깨진 항아리 밑동: 발목 높이의 들쭉날쭉한 옹기 테두리 (다리 앞에) */
    static void paintBrokenBase(Graphics2D g) {
        double cx = CharacterRig.POT_CX, yb = CharacterRig.POT_BOTTOM, fb = CharacterRig.POT_FOOT_HALF;
        Path2D base = new Path2D.Double();
        base.moveTo(cx - fb - 0.05, yb);
        base.lineTo(cx - fb - 0.08, yb + 0.12);
        base.lineTo(cx - 0.12, yb + 0.2);
        base.lineTo(cx - 0.07, yb + 0.11);
        base.lineTo(cx - 0.01, yb + 0.17);
        base.lineTo(cx + 0.06, yb + 0.09);
        base.lineTo(cx + 0.12, yb + 0.22);
        base.lineTo(cx + fb + 0.08, yb + 0.1);
        base.lineTo(cx + fb + 0.05, yb);
        base.closePath();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - 0.05, yb + 0.1), 0.3f,
                new float[]{0f, 0.6f, 1f}, new Color[]{POT_LIGHT, POT_MID, POT_DARK}));
        g.fill(base);
        g.setStroke(LINE);
        g.setColor(OUTLINE);
        g.draw(base);
    }

    /**
     * 깨진 항아리 조각들 (월드 좌표). (x, groundY) 둘레 바닥에 흩어진다.
     * ageMs = 깨진 뒤 지난 시간: 처음 0.5초 동안 위로 튀었다가 바닥에 떨어진다.
     */
    static void paintShards(Graphics2D g, double x, double groundY, long seed, long ageMs) {
        Random rnd = new Random(seed);
        double t = Math.max(0, Math.min(1, ageMs / 500.0));
        for (int i = 0; i < 13; i++) {
            double tx = x + (rnd.nextDouble() - 0.5) * 2.2;     // 떨어질 자리
            double size = 0.05 + rnd.nextDouble() * 0.09;
            double rot = rnd.nextDouble() * Math.PI * 2;
            double up = 0.4 + rnd.nextDouble() * 0.8;           // 튀어 오르는 높이
            double px = x + (tx - x) * t;
            double py = groundY + size * 0.3 + up * 4 * t * (1 - t);
            Path2D p = new Path2D.Double();
            int n = 3 + rnd.nextInt(2);
            for (int k = 0; k < n; k++) {
                double a = rot + k * Math.PI * 2 / n + rnd.nextDouble() * 0.5;
                double r = size * (0.6 + rnd.nextDouble() * 0.5);
                double vx = px + Math.cos(a) * r, vy = py + Math.sin(a) * r * 0.6;
                if (k == 0) p.moveTo(vx, vy);
                else p.lineTo(vx, vy);
            }
            p.closePath();
            g.setColor(UiStyle.mix(POT_MID, POT_LIGHT, rnd.nextDouble() * 0.6));
            g.fill(p);
            g.setStroke(new BasicStroke(0.01f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(OUTLINE);
            g.draw(p);
        }
    }

    /** 맞은 순간 항아리 둘레에 번지는 흙먼지 고리 (월드 좌표, 맞은 뒤 0.35초) */
    static void paintHitPuff(Graphics2D g, double bodyX, double bodyY, long ageMs) {
        if (ageMs < 0 || ageMs > 350) return;
        double k = ageMs / 350.0;
        double cx = bodyX + CharacterRig.POT_CX, cy = bodyY + CharacterRig.POT_BELLY_Y;
        double r = 0.25 + 0.5 * k;
        g.setStroke(new BasicStroke((float) (0.05 * (1 - k)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(230, 210, 180, (int) (170 * (1 - k))));
        g.draw(new Ellipse2D.Double(cx - r, cy - r * 0.7, r * 2, r * 1.4));
    }

    /** 바닥 높이 (몸 기준점 y → 항아리 바닥이 닿는 땅) */
    static double groundOf(double bodyY) {
        return bodyY + GameConfig.BODY_BOTTOM;
    }
}
