package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;

/**
 * 등반 화면 배경: 높이에 따라 바뀌는 시차(parallax) 배경. 화면 좌표로 그린다.
 *
 * 구역 (체크포인트 높이를 경계로, 경계 ±1.5 m 에서 서서히 섞임. 체크포인트가 없으면 맵 높이 비율로)
 *   0 지하   : 젖은 붉은 벽돌 벽 / 앞에 굵은 배관(밸브)        ~ 1번 체크포인트
 *   1 창고   : 빛바랜 파티 벽화 콘크리트 벽 / 쇠 선반과 상자 더미   ~ 2번
 *   2 환풍구 : 골진 철판 덕트 벽 / 천천히 도는 큰 환풍기·창살       ~ 3번
 *   3 바깥   : 새벽 하늘(별이 스러지고 지평선이 붉어짐) / 지붕·전봇대 실루엣   ~ 정상
 *
 * 층마다 카메라보다 느리게 움직인다(먼 벽 0.3배, 앞 소품 0.6배) → 깊이감.
 * 층 그림은 몇 m 짜리 타일을 지금 배율로 한 번 그려 두고(캐시) 이어 붙인다. 도는 환풍기·별·먼지만 매 프레임 그린다.
 * 지형보다 어둡고 채도가 낮게 그려서 밟을 수 있는 지형이 눈에 잘 띄게 했다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class BackdropPainter {

    static final int BASEMENT = 0, STORAGE = 1, VENT = 2, OUTSIDE = 3;
    private static final double FAR = 0.3, MID = 0.6;
    private static final double FAR_TILE = 4.0, MID_TILE = 6.0;
    private static final double BLEND_M = 1.5;

    private static final Map<String, BufferedImage> TILES = new HashMap<>();

    private BackdropPainter() {
    }

    // ------------------------------------------------------------------
    // 구역
    // ------------------------------------------------------------------

    /** 구역 경계 높이 3개 (m) */
    static double[] boundaries(MapData map) {
        double[] b = new double[3];
        double top = map != null ? map.height() : 60;
        for (int i = 0; i < 3; i++) {
            MapData.Checkpoint cp = map != null ? map.checkpoint(i + 1) : null;
            b[i] = cp != null ? cp.y() : top * (0.25 + 0.24 * i);
        }
        return b;
    }

    /** 높이 y 에서 구역마다 섞는 비율 (합 1) */
    static double[] weights(double y, MapData map) {
        double[] b = boundaries(map);
        double[] w = new double[4];
        int zone = 0;
        while (zone < 3 && y >= b[zone]) zone++;
        w[zone] = 1;
        // 가까운 경계와 섞기
        for (int i = 0; i < 3; i++) {
            double d = y - b[i];
            if (Math.abs(d) < BLEND_M) {
                double t = (d + BLEND_M) / (2 * BLEND_M); // 0 = 아래 구역, 1 = 위 구역
                t = t * t * (3 - 2 * t);
                w = new double[4];
                w[i] = 1 - t;
                w[i + 1] = t;
                break;
            }
        }
        return w;
    }

    /** 바깥(새벽) 정도 0~1: 바깥 구역 비율 × 정상에 가까운 정도. 어둠을 걷어 내는 데 쓴다 */
    static double outsideAmount(CameraView cam, MapData map) {
        if (cam == null || map == null) return 0;
        double[] b = boundaries(map);
        MapData.Checkpoint top = map.checkpoint(GameConfig.SUMMIT_INDEX);
        double summit = top != null ? top.y() : map.height();
        double w = weights(cam.centerY(), map)[OUTSIDE];
        double up = Math.max(0, Math.min(1, (cam.centerY() - b[2]) / Math.max(1, summit - b[2])));
        return w * (0.35 + 0.65 * up);
    }

    // ------------------------------------------------------------------
    // 그리기
    // ------------------------------------------------------------------

    static void paint(Graphics2D g, int w, int h, CameraView cam, MapData map, long now) {
        if (cam == null) {
            g.setColor(new Color(3, 2, 8));
            g.fillRect(0, 0, w, h);
            return;
        }
        double[] wt = weights(cam.centerY(), map);
        Composite old = g.getComposite();
        boolean first = true;
        for (int z = 0; z < 4; z++) {
            if (wt[z] <= 0.001) continue;
            if (!first) g.setComposite(AlphaComposite.SrcOver.derive((float) wt[z]));
            paintZone(g, z, w, h, cam, map, now);
            first = false;
        }
        g.setComposite(old);
        paintDust(g, w, h, cam, now, wt[OUTSIDE]);
    }

    private static void paintZone(Graphics2D g, int zone, int w, int h, CameraView cam, MapData map, long now) {
        double ppm = cam.pixelsPerMeter();
        if (zone == OUTSIDE) {
            paintSky(g, w, h, cam, map, now);
            paintSkyline(g, w, h, cam, map, now);
            return;
        }
        tileLayer(g, tile(zone, false, ppm), FAR_TILE, FAR, w, h, cam);
        tileLayer(g, tile(zone, true, ppm), MID_TILE, MID, w, h, cam);
        if (zone == VENT) paintFans(g, w, h, cam, now);
        if (zone == BASEMENT) paintDrips(g, w, h, cam, now);
    }

    /** 층 하나를 화면 가득 이어 붙인다. factor = 카메라 대비 움직이는 비율 */
    private static void tileLayer(Graphics2D g, BufferedImage img, double tileM, double factor, int w, int h, CameraView cam) {
        double ppm = cam.pixelsPerMeter();
        double size = img.getWidth();
        // 층 원점(월드 0,0)이 화면에서 있는 곳
        double ox = w / 2.0 - cam.centerX() * factor * ppm;
        double oy = h / 2.0 + cam.centerY() * factor * ppm;
        double startX = ox - Math.ceil(ox / size) * size;
        double startY = oy - Math.ceil(oy / size) * size;
        for (double y = startY; y < h; y += size) {
            for (double x = startX; x < w; x += size) {
                g.drawImage(img, (int) Math.floor(x), (int) Math.floor(y), null);
            }
        }
    }

    private static synchronized BufferedImage tile(int zone, boolean mid, double ppm) {
        double m = mid ? MID_TILE : FAR_TILE;
        int size = Math.max(32, (int) Math.round(m * ppm));
        String key = zone + (mid ? "m" : "f") + "@" + size;
        BufferedImage img = TILES.get(key);
        if (img == null) {
            String prefix = zone + (mid ? "m" : "f") + "@";
            TILES.keySet().removeIf(k -> k.startsWith(prefix));
            img = new BufferedImage(size, size, mid ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            Graphics2D t = img.createGraphics();
            UiStyle.smooth(t);
            t.scale(size / m, size / m);
            switch (zone) {
                case BASEMENT -> {
                    if (mid) basementPipes(t, m);
                    else brickWall(t, m);
                }
                case STORAGE -> {
                    if (mid) shelves(t, m);
                    else muralWall(t, m);
                }
                default -> {
                    if (mid) ductGrilles(t, m);
                    else ductWall(t, m);
                }
            }
            // 안개: 배경을 어둡고 흐리게 (지형이 눈에 띄도록). 중간층은 그린 부분만 어둡게(SrcAtop)
            t.setTransform(new java.awt.geom.AffineTransform());
            t.setComposite(mid ? AlphaComposite.SrcAtop : AlphaComposite.SrcOver);
            t.setColor(new Color(6, 5, 12, mid ? 120 : 105));
            t.fillRect(0, 0, size, size);
            t.dispose();
            TILES.put(key, img);
        }
        return img;
    }

    // ------------------------------------------------------------------
    // 지하
    // ------------------------------------------------------------------

    private static void brickWall(Graphics2D g, double m) {
        g.setColor(new Color(0x0d0908));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        Random r = new Random(41);
        double bw = 0.5, bh = 0.25;
        for (int row = 0; row < (int) (m / bh); row++) {
            double off = (row % 2) * bw / 2;
            for (int col = -1; col <= (int) (m / bw); col++) {
                int v = r.nextInt(10);
                Color c = new Color(0x2a + v, 0x19 + v / 2, 0x15 + v / 2);
                g.setColor(c);
                g.fill(new Rectangle2D.Double(col * bw + off + 0.02, row * bh + 0.02, bw - 0.04, bh - 0.04));
                g.setColor(new Color(255, 200, 170, 10));
                g.fill(new Rectangle2D.Double(col * bw + off + 0.02, row * bh + 0.02, bw - 0.04, 0.025));
            }
        }
        // 습기 얼룩 + 이끼
        for (int i = 0; i < 7; i++) {
            double x = r.nextDouble() * m, y = r.nextDouble() * m * 0.6;
            double len = 0.6 + r.nextDouble() * 1.2;
            g.setPaint(new GradientPaint((float) x, (float) y, new Color(8, 14, 10, 150), (float) x, (float) (y + len), new Color(8, 14, 10, 0)));
            g.fill(new Rectangle2D.Double(x - 0.1, y, 0.2 + r.nextDouble() * 0.3, len));
        }
        for (int i = 0; i < 10; i++) {
            double x = r.nextDouble() * m, y = m - r.nextDouble() * 0.6;
            g.setColor(new Color(30, 48, 28, 90));
            g.fill(new Ellipse2D.Double(x, y, 0.2 + r.nextDouble() * 0.3, 0.1 + r.nextDouble() * 0.15));
        }
    }

    private static void basementPipes(Graphics2D g, double m) {
        Random r = new Random(43);
        // 가로 배관 두 줄
        pipeH(g, 0, m, 1.3, 0.28);
        pipeH(g, 0, m, 4.4, 0.18);
        // 세로 배관 + 밸브 바퀴
        pipeV(g, 2.1, 0, m, 0.32);
        double vy = 2.6;
        g.setColor(new Color(0x3a1414));
        g.setStroke(new BasicStroke(0.06f));
        g.draw(new Ellipse2D.Double(2.1 - 0.28, vy - 0.28, 0.56, 0.56));
        g.draw(new Line2D.Double(2.1 - 0.28, vy, 2.1 + 0.28, vy));
        g.draw(new Line2D.Double(2.1, vy - 0.28, 2.1, vy + 0.28));
        // 가는 전선 다발
        g.setColor(new Color(10, 10, 12, 200));
        g.setStroke(new BasicStroke(0.035f));
        for (int i = 0; i < 3; i++) {
            double y0 = 3.2 + i * 0.07;
            g.draw(new QuadCurve2D.Double(3.0, y0, 4.5, y0 + 0.5 + r.nextDouble() * 0.2, 6.0, y0));
        }
    }

    private static void pipeH(Graphics2D g, double x0, double x1, double y, double d) {
        g.setPaint(new LinearGradientPaint(0, (float) (y - d / 2), 0, (float) (y + d / 2), new float[]{0f, 0.35f, 1f},
                new Color[]{new Color(0x262a2e), new Color(0x3e464c), new Color(0x101214)}));
        g.fill(new Rectangle2D.Double(x0, y - d / 2, x1 - x0, d));
        for (double x = x0 + 0.8; x < x1; x += 2.0) {
            g.setColor(new Color(0x30363a));
            g.fill(new RoundRectangle2D.Double(x - 0.06, y - d * 0.65, 0.12, d * 1.3, 0.04, 0.04));
        }
    }

    private static void pipeV(Graphics2D g, double x, double y0, double y1, double d) {
        g.setPaint(new LinearGradientPaint((float) (x - d / 2), 0, (float) (x + d / 2), 0, new float[]{0f, 0.35f, 1f},
                new Color[]{new Color(0x262a2e), new Color(0x444c52), new Color(0x101214)}));
        g.fill(new Rectangle2D.Double(x - d / 2, y0, d, y1 - y0));
        for (double y = y0 + 0.5; y < y1; y += 1.8) {
            g.setColor(new Color(0x30363a));
            g.fill(new RoundRectangle2D.Double(x - d * 0.65, y - 0.06, d * 1.3, 0.12, 0.04, 0.04));
        }
    }

    /** 배관에서 떨어지는 물방울 (중간층과 같이 움직임) */
    private static void paintDrips(Graphics2D g, int w, int h, CameraView cam, long now) {
        double ppm = cam.pixelsPerMeter();
        double ox = w / 2.0 - cam.centerX() * MID * ppm, oy = h / 2.0 + cam.centerY() * MID * ppm;
        double size = MID_TILE * ppm;
        double t = now / 1000.0;
        g.setColor(new Color(140, 170, 190, 120));
        for (int k = 0; k < 3; k++) {
            double px = (0.9 + k * 1.9) * ppm;               // 타일 안 x
            double phase = (t * 0.6 + k * 0.37) % 1.0;
            double py = (1.3 + 0.14) * ppm + phase * phase * 2.8 * ppm; // 아래로 가속
            for (double tx = ox - Math.ceil(ox / size) * size; tx < w; tx += size) {
                for (double ty = oy - Math.ceil(oy / size) * size; ty < h; ty += size) {
                    double x = tx + px, y = ty + py;
                    if (x < -5 || x > w + 5 || y < -5 || y > h + 5) continue;
                    g.fill(new Ellipse2D.Double(x - 1.5, y - 3, 3, 5));
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 창고
    // ------------------------------------------------------------------

    private static void muralWall(Graphics2D g, double m) {
        g.setColor(new Color(0x1a1816));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        Random r = new Random(47);
        // 큰 콘크리트 판
        for (double y = 0; y < m; y += 1.0) {
            for (double x = 0; x < m; x += 2.0) {
                int v = r.nextInt(8);
                g.setColor(new Color(0x24 + v, 0x22 + v, 0x20 + v));
                g.fill(new Rectangle2D.Double(x + 0.02, y + 0.02, 1.96, 0.96));
            }
        }
        // 빛바랜 파티 벽화: 줄무늬 띠 + 풍선 + 별
        double by = m * 0.55;
        Color[] stripes = {new Color(0x3a2626), new Color(0x262e38), new Color(0x38331f)};
        for (int i = 0; i < 3; i++) {
            g.setColor(stripes[i]);
            g.fill(new Rectangle2D.Double(0, by + i * 0.16, m, 0.12));
        }
        for (int i = 0; i < 2; i++) {
            double x = 0.6 + i * 1.9 + r.nextDouble() * 0.3, y = 0.5 + r.nextDouble() * 0.8;
            g.setColor(stripes[i % 3]);
            g.fill(new Ellipse2D.Double(x, y, 0.36, 0.44));
            g.setColor(new Color(0x2a2626));
            g.setStroke(new BasicStroke(0.02f));
            g.draw(new QuadCurve2D.Double(x + 0.18, y + 0.44, x + 0.3, y + 0.8, x + 0.15, y + 1.1));
        }
        // 벗겨진 페인트 자국
        for (int i = 0; i < 9; i++) {
            g.setColor(new Color(0x16, 0x14, 0x12, 200));
            double x = r.nextDouble() * m, y = r.nextDouble() * m;
            g.fill(new Ellipse2D.Double(x, y, 0.15 + r.nextDouble() * 0.4, 0.08 + r.nextDouble() * 0.2));
        }
    }

    private static void shelves(Graphics2D g, double m) {
        Random r = new Random(53);
        Color steel = new Color(0x1c1e22), box = new Color(0x2a2219), boxDark = new Color(0x1c1610);
        // 기둥 3개 → 선반 2칸
        double[] posts = {0.4, 2.9, 5.4};
        for (double y = 0.6; y < m; y += 1.4) {
            g.setColor(steel);
            g.fill(new Rectangle2D.Double(posts[0], y, posts[2] - posts[0] + 0.08, 0.07));
            for (int bay = 0; bay < 2; bay++) {
                double x = posts[bay] + 0.15;
                while (x < posts[bay + 1] - 0.3) {
                    double bw = 0.35 + r.nextDouble() * 0.5, bh = 0.3 + r.nextDouble() * 0.6;
                    if (x + bw > posts[bay + 1] - 0.05) break;
                    if (r.nextInt(5) > 0) {
                        g.setColor(r.nextBoolean() ? box : boxDark);
                        g.fill(new Rectangle2D.Double(x, y - bh, bw, bh));
                        g.setColor(new Color(0x3a3020));
                        g.fill(new Rectangle2D.Double(x + bw / 2 - 0.03, y - bh, 0.06, bh * 0.4));
                    }
                    x += bw + 0.05;
                }
            }
        }
        for (double px : posts) {
            g.setColor(steel);
            g.fill(new Rectangle2D.Double(px, 0, 0.08, m));
            g.setColor(new Color(0x2c3036));
            for (double y = 0.2; y < m; y += 0.3) g.fill(new Rectangle2D.Double(px + 0.025, y, 0.03, 0.08));
        }
    }

    // ------------------------------------------------------------------
    // 환풍구
    // ------------------------------------------------------------------

    private static void ductWall(Graphics2D g, double m) {
        g.setColor(new Color(0x15181b));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        // 세로 골
        for (double x = 0; x < m; x += 0.25) {
            g.setPaint(new GradientPaint((float) x, 0, new Color(0x202428), (float) (x + 0.25), 0, new Color(0x121416)));
            g.fill(new Rectangle2D.Double(x, 0, 0.25, m));
        }
        // 가로 이음 + 리벳
        for (double y = 0.9; y < m; y += 2.0) {
            g.setColor(new Color(0x0c0e10));
            g.fill(new Rectangle2D.Double(0, y, m, 0.08));
            g.setColor(new Color(0x2e3439));
            for (double x = 0.12; x < m; x += 0.5) g.fill(new Ellipse2D.Double(x, y + 0.015, 0.05, 0.05));
        }
        Random r = new Random(59);
        for (int i = 0; i < 3; i++) {
            g.setColor(new Color(50, 28, 14, 45));
            g.fill(new Ellipse2D.Double(r.nextDouble() * m, r.nextDouble() * m, 0.12, 0.4));
        }
    }

    /** 환풍기 자리 (중간층 타일 안, m) */
    private static final double FAN_X = 1.8, FAN_Y = 2.0, FAN_R = 1.1;

    private static void ductGrilles(Graphics2D g, double m) {
        // 환풍기 테두리 (날개는 매 프레임 따로 그림)
        g.setColor(new Color(0x1e2226));
        g.fill(new Rectangle2D.Double(FAN_X - FAN_R - 0.2, FAN_Y - FAN_R - 0.2, FAN_R * 2 + 0.4, FAN_R * 2 + 0.4));
        g.setComposite(AlphaComposite.Clear);
        g.fill(new Ellipse2D.Double(FAN_X - FAN_R, FAN_Y - FAN_R, FAN_R * 2, FAN_R * 2));
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(new Color(0x2a3036));
        g.setStroke(new BasicStroke(0.05f));
        g.draw(new Ellipse2D.Double(FAN_X - FAN_R, FAN_Y - FAN_R, FAN_R * 2, FAN_R * 2));
        // 창살 통풍구
        double gx = 4.0, gy = 4.2, gw = 1.6, gh = 1.0;
        g.setColor(new Color(0x1a1d20));
        g.fill(new Rectangle2D.Double(gx, gy, gw, gh));
        g.setColor(new Color(0x07080a));
        for (double y = gy + 0.1; y < gy + gh - 0.08; y += 0.14) g.fill(new Rectangle2D.Double(gx + 0.08, y, gw - 0.16, 0.07));
        // 가는 배관
        g.setColor(new Color(0x1c2024));
        g.fill(new Rectangle2D.Double(0, 5.6, m, 0.12));
        g.fill(new Rectangle2D.Double(4.6, 0, 0.12, 4.2));
    }

    private static void paintFans(Graphics2D g, int w, int h, CameraView cam, long now) {
        double ppm = cam.pixelsPerMeter();
        double ox = w / 2.0 - cam.centerX() * MID * ppm, oy = h / 2.0 + cam.centerY() * MID * ppm;
        double size = MID_TILE * ppm;
        double a = now / 1000.0 * 0.9;
        double r = FAN_R * ppm;
        for (double tx = ox - Math.ceil(ox / size) * size; tx < w; tx += size) {
            for (double ty = oy - Math.ceil(oy / size) * size; ty < h; ty += size) {
                double cx = tx + FAN_X * ppm, cy = ty + FAN_Y * ppm;
                if (cx + r < 0 || cx - r > w || cy + r < 0 || cy - r > h) continue;
                Graphics2D f = (Graphics2D) g.create();
                f.translate(cx, cy);
                f.setColor(new Color(0x0c0e10));
                f.fill(new Ellipse2D.Double(-r, -r, r * 2, r * 2));
                f.rotate(a);
                f.setColor(new Color(0x23282c));
                for (int i = 0; i < 5; i++) {
                    f.rotate(Math.PI * 2 / 5);
                    Path2D blade = new Path2D.Double();
                    blade.moveTo(0, 0);
                    blade.quadTo(r * 0.5, -r * 0.42, r * 0.92, -r * 0.12);
                    blade.quadTo(r * 0.62, r * 0.12, 0, 0);
                    f.fill(blade);
                }
                f.setColor(new Color(0x30363c));
                f.fill(new Ellipse2D.Double(-r * 0.14, -r * 0.14, r * 0.28, r * 0.28));
                f.dispose();
            }
        }
    }

    // ------------------------------------------------------------------
    // 바깥 (새벽 하늘)
    // ------------------------------------------------------------------

    private static BufferedImage sky;
    private static int skyKey = -1;

    private static void paintSky(Graphics2D g, int w, int h, CameraView cam, MapData map, long now) {
        double dawn = Math.max(0, Math.min(1, outsideProgress(cam, map)));
        int step = (int) Math.round(dawn * 24);
        int key = step * 100000 + w * 7 + h;
        if (sky == null || skyKey != key || sky.getWidth() != w || sky.getHeight() != h) {
            BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
            Graphics2D s = img.createGraphics();
            double f = step / 24.0;
            Color top = UiStyle.mix(new Color(0x070814), new Color(0x1a2450), f);
            Color mid = UiStyle.mix(new Color(0x0f0e22), new Color(0x4a3466), f);
            Color low = UiStyle.mix(new Color(0x1a1226), new Color(0x9a5a48), f);
            s.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[]{0f, 0.6f, 1f}, new Color[]{top, mid, low}));
            s.fillRect(0, 0, w, h);
            s.dispose();
            sky = img;
            skyKey = key;
        }
        g.drawImage(sky, 0, 0, null);
        // 별 (새벽이 될수록 스러짐, 반짝임)
        Random r = new Random(77);
        double t = now / 1000.0;
        double ppm = cam.pixelsPerMeter();
        for (int i = 0; i < 90; i++) {
            double x = mod(r.nextDouble() * 3000 - cam.centerX() * ppm * 0.05, w);
            double y = mod(r.nextDouble() * 2000 + cam.centerY() * ppm * 0.05, h * 0.8);
            double tw = 0.6 + 0.4 * Math.sin(t * (1 + r.nextDouble() * 2) + i);
            int a = (int) (200 * tw * (1 - 0.8 * dawn) * (1 - y / (h * 0.9)));
            if (a <= 4) continue;
            g.setColor(new Color(230, 235, 255, Math.min(255, a)));
            double sz = 1 + r.nextDouble() * 1.6;
            g.fill(new Ellipse2D.Double(x, y, sz, sz));
        }
        // 지는 달
        double mx = w * 0.78 - cam.centerX() * ppm * 0.03, my = h * 0.2 + dawn * h * 0.1;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(mx, my), (float) (ppm * 1.4), new float[]{0f, 1f},
                new Color[]{new Color(220, 220, 240, 60), new Color(220, 220, 240, 0)}));
        g.fill(new Ellipse2D.Double(mx - ppm * 1.4, my - ppm * 1.4, ppm * 2.8, ppm * 2.8));
        g.setColor(new Color(0xe6e4d8));
        g.fill(new Ellipse2D.Double(mx - ppm * 0.35, my - ppm * 0.35, ppm * 0.7, ppm * 0.7));
        g.setColor(UiStyle.mix(new Color(0x05060f), new Color(0x10183a), dawn));
        g.fill(new Ellipse2D.Double(mx - ppm * 0.22, my - ppm * 0.42, ppm * 0.7, ppm * 0.7));
    }

    /** 바깥 구역 안에서 얼마나 올라왔나 0~1 */
    private static double outsideProgress(CameraView cam, MapData map) {
        double[] b = boundaries(map);
        MapData.Checkpoint top = map != null ? map.checkpoint(GameConfig.SUMMIT_INDEX) : null;
        double summit = top != null ? top.y() : (map != null ? map.height() : 60);
        return (cam.centerY() - b[2] + BLEND_M) / Math.max(1, summit - b[2] + BLEND_M);
    }

    /** 지붕·전봇대 실루엣 (정상 높이 근처의 지평선에 놓고 0.5배로 움직임) + 지평선의 새벽빛 */
    private static void paintSkyline(Graphics2D g, int w, int h, CameraView cam, MapData map, long now) {
        double ppm = cam.pixelsPerMeter();
        MapData.Checkpoint top = map != null ? map.checkpoint(GameConfig.SUMMIT_INDEX) : null;
        double horizon = (top != null ? top.y() : (map != null ? map.height() : 60)) - 2.5;
        double f = 0.5;
        double baseY = h / 2.0 - (horizon - cam.centerY()) * f * ppm;
        double dawn = Math.max(0, Math.min(1, outsideProgress(cam, map)));
        // 지평선 새벽빛 (주황 → 위로 갈수록 투명)
        double glowH = 4.5 * ppm;
        if (baseY > -ppm && baseY - glowH < h) {
            g.setPaint(new GradientPaint(0, (float) (baseY - glowH), new Color(255, 140, 90, 0),
                    0, (float) baseY, new Color(255, 150, 95, (int) (40 + 110 * dawn))));
            g.fill(new Rectangle2D.Double(0, baseY - glowH, w, glowH));
        }
        if (baseY < -ppm * 4) return;
        double shift = cam.centerX() * f * ppm;
        Color silhouette = new Color(0x140f1e);
        Random r = new Random(91);
        Path2D roofs = new Path2D.Double();
        roofs.moveTo(-10, h + 10);
        double x = -mod(shift, 7 * ppm) - 7 * ppm;
        roofs.lineTo(x, baseY);
        while (x < w + 7 * ppm) {
            double bw = (1.5 + r.nextDouble() * 2.5) * ppm, bh = (0.6 + r.nextDouble() * 1.8) * ppm;
            roofs.lineTo(x, baseY - bh);
            if (r.nextInt(3) == 0) roofs.lineTo(x + bw / 2, baseY - bh - 0.6 * ppm); // 뾰족 지붕
            roofs.lineTo(x + bw, baseY - bh);
            x += bw;
            r.nextDouble(); // (예전 틈 간격 자리: 창문 계산과 난수 순서를 맞춤)
        }
        roofs.lineTo(x, baseY);
        roofs.lineTo(w + 10, h + 10);
        roofs.closePath();
        g.setColor(silhouette);
        g.fill(roofs);
        // 지평선 아래 먼 땅은 살짝 밝게 (완전히 검지 않게)
        g.setPaint(new GradientPaint(0, (float) baseY, new Color(40, 28, 44, 120), 0, (float) (baseY + 3 * ppm), new Color(40, 28, 44, 0)));
        g.fill(new Rectangle2D.Double(0, baseY, w, 3 * ppm));
        // 불 켜진 창 몇 개 (깜빡이는 것도 하나)
        Random rw = new Random(93);
        r = new Random(91);
        x = -mod(shift, 7 * ppm) - 7 * ppm;
        int k = 0;
        while (x < w + 7 * ppm) {
            double bw = (1.5 + r.nextDouble() * 2.5) * ppm, bh = (0.6 + r.nextDouble() * 1.8) * ppm;
            if (r.nextInt(3) == 0) { /* 뾰족 지붕 (위와 같은 순서로 난수를 소비) */ }
            if (rw.nextInt(2) == 0 && bh > 0.8 * ppm) {
                boolean on = k % 4 != 1 || (now / 900) % 3 != 0;
                if (on) {
                    g.setColor(new Color(255, 200, 120, 110));
                    g.fill(new Rectangle2D.Double(x + bw * 0.3, baseY - bh * 0.7, 0.14 * ppm, 0.18 * ppm));
                }
                k++;
            }
            x += bw;
            r.nextDouble();
        }
        // 전봇대 + 전선
        double poleGap = 9 * ppm;
        double px0 = -mod(shift * 1.2, poleGap) - poleGap;
        g.setColor(new Color(0x0a0810));
        g.setStroke(new BasicStroke((float) Math.max(1, 0.03 * ppm)));
        double prevX = Double.NaN;
        for (double px = px0; px < w + poleGap; px += poleGap) {
            double ty = baseY - 3.8 * ppm;
            g.fill(new Rectangle2D.Double(px - 0.08 * ppm, ty, 0.16 * ppm, baseY - ty));
            g.fill(new Rectangle2D.Double(px - 0.6 * ppm, ty + 0.25 * ppm, 1.2 * ppm, 0.08 * ppm));
            if (!Double.isNaN(prevX)) {
                for (int s = -1; s <= 1; s += 2) {
                    g.draw(new QuadCurve2D.Double(prevX + s * 0.5 * ppm, ty + 0.3 * ppm, (prevX + px) / 2, ty + 1.2 * ppm,
                            px + s * 0.5 * ppm, ty + 0.3 * ppm));
                }
            }
            prevX = px;
        }
    }

    // ------------------------------------------------------------------

    /** 천천히 떠다니는 먼지 (바깥에서는 줄어듦) */
    private static void paintDust(Graphics2D g, int w, int h, CameraView cam, long now, double outside) {
        Random rnd = new Random(42);
        double ppm = cam.pixelsPerMeter();
        double camX = cam.centerX() * ppm * 0.45;
        double camY = cam.centerY() * ppm * 0.45;
        int n = (int) (60 * (1 - 0.7 * outside));
        for (int i = 0; i < n; i++) {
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

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }
}
