package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.TexturePaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;

/**
 * 등반 화면의 배경·지형·체크포인트 그리기.
 *  - 배경: 위로 올라갈수록 조금씩 밝아지는 밤하늘 (정상 = 새벽이 가까움) + 떠다니는 찬 먼지
 *  - 지형: 바위 질감(코드로 만든 TexturePaint) + 가장자리 안쪽 그림자 + 윗면의 서리 + 윤곽선
 *  - 체크포인트: 깃대 + 깃발 + 매달린 등불. 도착한 곳은 등불이 켜지고 깃발이 붉어진다
 *
 * paintTerrain/paintCheckpoints 는 월드 변환이 걸린 Graphics2D 에 월드 좌표(m)로,
 * 나머지(배경·이름표)는 화면 좌표로 그린다.
 *
 * 담당: 연출·UI팀
 */
final class TerrainPainter {

    private static final Color ROCK_EDGE = new Color(0x7d6c5e);
    private static final Color FROST = new Color(0xb4c2d8);
    private static final Color POLE = new Color(0x3a2a1c);

    private static MapData edgeCacheMap;
    private static Path2D edgeCache;

    private TerrainPainter() {
    }

    // ------------------------------------------------------------------
    // 배경 (화면 좌표)
    // ------------------------------------------------------------------

    static void paintBackground(Graphics2D g, int w, int h, CameraView cam, MapData map, long now) {
        double frac = 0;
        if (cam != null && map != null && map.height() > 0) frac = Math.max(0, Math.min(1, cam.centerY() / map.height()));
        g.drawImage(skyImage(w, h, frac), 0, 0, null);
        // 천천히 떠다니는 먼지 (카메라보다 느리게 움직여 깊이감)
        Random rnd = new Random(42);
        double camX = cam != null ? cam.centerX() * cam.pixelsPerMeter() * 0.3 : 0;
        double camY = cam != null ? cam.centerY() * cam.pixelsPerMeter() * 0.3 : 0;
        for (int i = 0; i < 60; i++) {
            double baseX = rnd.nextDouble() * 2000, baseY = rnd.nextDouble() * 2000;
            double speed = 4 + rnd.nextDouble() * 8;
            double x = mod(baseX - camX + Math.sin(now / 2300.0 + i) * 20, w + 40) - 20;
            double y = mod(baseY + camY + now / 1000.0 * speed, h + 40) - 20;
            int a = 40 + rnd.nextInt(60);
            g.setColor(new Color(200, 210, 230, a));
            double r = 1 + rnd.nextDouble() * 1.5;
            g.fill(new Ellipse2D.Double(x, y, r, r));
        }
    }

    private static BufferedImage sky;
    private static int skyStep = -1;

    /**
     * 배경 그라데이션 그림. 매 프레임 새로 칠하면 느려서, 높이를 32단계로 나눠
     * 단계가 바뀔 때만 다시 만든다 (EDT 에서만 부름).
     */
    private static BufferedImage skyImage(int w, int h, double frac) {
        int step = (int) Math.round(frac * 32);
        if (sky == null || sky.getWidth() != w || sky.getHeight() != h || step != skyStep) {
            double f = step / 32.0;
            Color top = UiStyle.mix(new Color(0x0a0910), new Color(0x1a1d38), f);
            Color bottom = UiStyle.mix(new Color(0x050407), new Color(0x0e0f1e), f);
            BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setPaint(new GradientPaint(0, 0, top, 0, h, bottom));
            g.fillRect(0, 0, w, h);
            g.dispose();
            sky = img;
            skyStep = step;
        }
        return sky;
    }

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }

    // ------------------------------------------------------------------
    // 지형 (월드 좌표)
    // ------------------------------------------------------------------

    /**
     * 지형 그리기 (화면 좌표의 Graphics2D 에).
     * 바위 모양은 월드 좌표라서 카메라 변환으로 화면 좌표 모양으로 바꾼 뒤 칠한다.
     * 질감(TexturePaint)을 변환 없이 1:1 픽셀로 칠해야 Java2D 가 빠른 길로 그려서
     * (월드 변환을 건 채로 질감을 칠하면 프레임마다 5ms 넘게 걸렸다) 이렇게 했다.
     */
    static void paintTerrain(Graphics2D g, MapData map, CameraView cam, int w, int h) {
        if (map == null || cam == null) return;
        double ppm = cam.pixelsPerMeter();
        AffineTransform wt = cam.worldToScreen(w, h);
        Rectangle2D screen = new Rectangle2D.Double(-40, -40, w + 80, h + 80);
        List<Shape> shown = new ArrayList<>();
        for (Shape s : map.terrain()) {
            Shape ss = wt.createTransformedShape(s);
            if (ss.getBounds2D().intersects(screen)) shown.add(ss); // 화면 밖 바위는 건너뜀
        }
        Graphics2D g2 = (Graphics2D) g.create();
        // 질감: 2.5m 크기 타일. 월드 원점이 화면에서 있는 곳에 맞춰 놓아서 지형과 함께 움직인다
        int tile = Math.max(16, (int) Math.round(2.5 * ppm));
        Point2D.Double origin = cam.toScreen(0, 0, w, h);
        g2.setPaint(new TexturePaint(rockTile(tile),
                new Rectangle2D.Double(Math.floor(origin.x), Math.floor(origin.y), tile, tile)));
        for (Shape s : shown) g2.fill(s);
        // 가장자리 그림자: 굵은 반투명 선으로 입체감 (바깥쪽으로 번진 부분은 어두운 배경에 묻힌다)
        g2.setStroke(new BasicStroke((float) Math.max(2, 0.45 * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(new Color(0, 0, 0, 110));
        for (Shape s : shown) g2.draw(s);
        // 윤곽선
        g2.setStroke(new BasicStroke((float) Math.max(1, 0.07 * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(ROCK_EDGE);
        for (Shape s : shown) g2.draw(s);
        // 윗면 서리 (밟을 수 있는 면이 잘 보이게)
        g2.setStroke(new BasicStroke((float) Math.max(1.5, 0.09 * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(UiStyle.alpha(FROST, 0.75));
        g2.draw(wt.createTransformedShape(topEdges(map)));
        g2.dispose();
    }

    private static BufferedImage rockBase;
    private static BufferedImage rockScaled;

    /** 바위 질감 타일을 size×size 픽셀로 (크기가 바뀔 때만 다시 만든다) */
    private static synchronized BufferedImage rockTile(int size) {
        if (rockBase == null) rockBase = makeRockTexture();
        if (rockScaled == null || rockScaled.getWidth() != size) {
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(rockBase, 0, 0, size, size, null);
            g.dispose();
            rockScaled = img;
        }
        return rockScaled;
    }

    /** 바위 질감 원본 (160×160 px): 얼룩진 회갈색 + 금 */
    private static BufferedImage makeRockTexture() {
        int n = 160;
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x3a332e));
        g.fillRect(0, 0, n, n);
        Random rnd = new Random(3);
        for (int i = 0; i < 70; i++) {
            int v = rnd.nextInt(26) - 13;
            g.setColor(new Color(0x3a + v, 0x33 + v, 0x2e + v));
            double x = rnd.nextDouble() * n, y = rnd.nextDouble() * n, r = 6 + rnd.nextDouble() * 22;
            // 가장자리에 걸치면 반대편에도 그려서 이음매가 안 보이게
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    g.fill(new Ellipse2D.Double(x + dx * n - r, y + dy * n - r * 0.7, r * 2, r * 1.4));
                }
            }
        }
        g.setStroke(new BasicStroke(1.4f));
        for (int i = 0; i < 9; i++) {
            g.setColor(new Color(0x221d1a));
            double x = rnd.nextDouble() * n, y = rnd.nextDouble() * n;
            Path2D crack = new Path2D.Double();
            crack.moveTo(x, y);
            for (int k = 0; k < 4; k++) {
                x += rnd.nextDouble() * 18 - 9;
                y += rnd.nextDouble() * 14 + 3;
                crack.lineTo(x, y);
            }
            g.draw(crack);
        }
        g.dispose();
        return img;
    }

    /**
     * 지형 윗면(위쪽이 비어 있는 선분)만 모은 선. 맵은 바뀌지 않으므로 한 번 계산해 둔다.
     * 선분 가운데에서 조금 위는 지형 밖이고 조금 아래는 지형 안이면 "윗면"으로 본다.
     */
    private static synchronized Path2D topEdges(MapData map) {
        if (edgeCacheMap == map && edgeCache != null) return edgeCache;
        Path2D out = new Path2D.Double();
        for (Shape s : map.terrain()) {
            PathIterator it = s.getPathIterator(null, 0.05);
            double[] c = new double[6];
            double sx = 0, sy = 0, px = 0, py = 0;
            while (!it.isDone()) {
                int type = it.currentSegment(c);
                if (type == PathIterator.SEG_MOVETO) {
                    sx = px = c[0];
                    sy = py = c[1];
                } else if (type == PathIterator.SEG_LINETO || type == PathIterator.SEG_CLOSE) {
                    double x = type == PathIterator.SEG_CLOSE ? sx : c[0];
                    double y = type == PathIterator.SEG_CLOSE ? sy : c[1];
                    double dx = x - px, dy = y - py;
                    double len = Math.hypot(dx, dy);
                    if (len > 0.05 && Math.abs(dy) < len * 0.75) { // 너무 가파른 벽은 빼고
                        double mx = (px + x) / 2, my = (py + y) / 2;
                        if (!s.contains(mx, my + 0.08) && s.contains(mx, my - 0.08)) {
                            out.append(new Line2D.Double(px, py, x, y), false);
                        }
                    }
                    px = x;
                    py = y;
                }
                it.next();
            }
        }
        edgeCacheMap = map;
        edgeCache = out;
        return out;
    }

    // ------------------------------------------------------------------
    // 체크포인트 (월드 좌표)
    // ------------------------------------------------------------------

    /** 깃대·깃발·등불. reached 이하 번호는 도착한 것 */
    static void paintCheckpoints(Graphics2D g, MapData map, int reached, long now) {
        if (map == null) return;
        Graphics2D g2 = (Graphics2D) g.create();
        for (MapData.Checkpoint cp : map.checkpoints()) {
            boolean summit = cp.index() == GameConfig.SUMMIT_INDEX;
            boolean done = cp.index() <= reached;
            double ground = cp.y() - GameConfig.POT_RADIUS;
            double poleH = summit ? 3.2 : 2.3;
            double px = cp.x(), top = ground + poleH;
            // 깃대
            g2.setColor(POLE);
            g2.fill(new Rectangle2D.Double(px - 0.04, ground - 0.1, 0.08, poleH + 0.1));
            // 깃발 (바람에 살짝 흔들림)
            double wave = Math.sin(now / 300.0 + cp.index()) * 0.06;
            Path2D flag = new Path2D.Double();
            flag.moveTo(px + 0.04, top);
            flag.curveTo(px + 0.4, top + 0.08 + wave, px + 0.6, top - 0.1 - wave, px + (summit ? 1.1 : 0.85), top - 0.22 + wave);
            flag.lineTo(px + 0.04, top - (summit ? 0.6 : 0.48));
            flag.closePath();
            g2.setColor(summit ? (done ? UiStyle.GOLD : new Color(0x7a6a40)) : (done ? UiStyle.ACCENT : new Color(0x4a4448)));
            g2.fill(flag);
            // 등불 (깃대 왼쪽 팔에 매달림)
            double lx = px - 0.38, ly = top - 0.55;
            g2.setStroke(new BasicStroke(0.04f));
            g2.setColor(POLE);
            g2.draw(new Line2D.Double(px, top - 0.2, lx, top - 0.2));
            g2.draw(new Line2D.Double(lx, top - 0.2, lx, ly + 0.17));
            Color glass = done ? new Color(0xffd27a) : new Color(0x5a4a30);
            if (done) {
                float flicker = (float) (0.85 + 0.15 * Math.sin(now / 90.0 + cp.index() * 2));
                g2.setPaint(new java.awt.RadialGradientPaint(new Point2D.Double(lx, ly), 1.1f,
                        new float[]{0f, 1f}, new Color[]{new Color(255, 200, 110, Math.round(110 * flicker)), new Color(255, 200, 110, 0)}));
                g2.fill(new Ellipse2D.Double(lx - 1.1, ly - 1.1, 2.2, 2.2));
            }
            g2.setColor(glass);
            g2.fill(new RoundRectangle2D.Double(lx - 0.12, ly - 0.17, 0.24, 0.32, 0.08, 0.08));
            g2.setColor(new Color(0x1c1410));
            g2.setStroke(new BasicStroke(0.03f));
            g2.draw(new RoundRectangle2D.Double(lx - 0.12, ly - 0.17, 0.24, 0.32, 0.08, 0.08));
        }
        g2.dispose();
    }

    /** 등불 자리의 빛 (어둠에 작은 구멍). 켜진 등불은 크고 밝게, 안 켜진 것은 길잡이로 희미하게 */
    static List<DarknessPainter.Light> lanternLights(MapData map, CameraView cam, int w, int h, int reached, long now) {
        List<DarknessPainter.Light> out = new ArrayList<>();
        if (map == null || cam == null) return out;
        double ppm = cam.pixelsPerMeter();
        for (MapData.Checkpoint cp : map.checkpoints()) {
            boolean summit = cp.index() == GameConfig.SUMMIT_INDEX;
            boolean done = cp.index() <= reached;
            double top = cp.y() - GameConfig.POT_RADIUS + (summit ? 3.2 : 2.3);
            Point2D.Double p = cam.toScreen(cp.x() - 0.38, top - 0.55, w, h);
            if (p.x < -300 || p.x > w + 300 || p.y < -300 || p.y > h + 300) continue;
            float flicker = (float) (0.9 + 0.1 * Math.sin(now / 90.0 + cp.index() * 2));
            if (done) out.add(new DarknessPainter.Light(p.x, p.y, 2.0 * ppm, 0.7f * flicker));
            else out.add(new DarknessPainter.Light(p.x, p.y, 0.9 * ppm, 0.4f));
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 이름표 (화면 좌표, 어둠 위에)
    // ------------------------------------------------------------------

    static void paintCheckpointLabels(Graphics2D g, MapData map, CameraView cam, int w, int h, int reached) {
        if (map == null || cam == null) return;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setFont(UiFonts.bold(13));
        FontMetrics fm = g2.getFontMetrics();
        for (MapData.Checkpoint cp : map.checkpoints()) {
            boolean summit = cp.index() == GameConfig.SUMMIT_INDEX;
            boolean done = cp.index() <= reached;
            double top = cp.y() - GameConfig.POT_RADIUS + (summit ? 3.2 : 2.3);
            Point2D.Double p = cam.toScreen(cp.x(), top + 0.25, w, h);
            if (p.x < -100 || p.x > w + 100 || p.y < -40 || p.y > h + 40) continue;
            String text = summit ? cp.label() : cp.index() + ". " + cp.label();
            int tw = fm.stringWidth(text);
            g2.setComposite(AlphaComposite.SrcOver.derive(done || summit ? 0.95f : 0.6f));
            g2.setColor(new Color(0, 0, 0, 140));
            g2.fillRoundRect((int) (p.x - tw / 2.0 - 6), (int) (p.y - fm.getAscent() - 3), tw + 12, fm.getHeight() + 4, 8, 8);
            g2.setColor(summit ? UiStyle.GOLD : done ? new Color(0xffd9a0) : UiStyle.TEXT_DIM);
            g2.drawString(text, (float) (p.x - tw / 2.0), (float) p.y);
        }
        g2.dispose();
    }
}
