package mommy.client.game.map;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;

/**
 * 맵 미리보기 그림 (테스트 전용, 창 없이 PNG 로 저장).
 * 재질별 색 지형, 장식 상자(이름), 체크포인트 깃발, 스폰 위치의 몸 상자, 의도한 길(노란 선)과 망치 걸 곳(빨간 점),
 * 크기 비교용 사람 키(1.24 m 몸 상자)와 망치 최대 길이(1.93 m) 원을 같이 그린다.
 * 12주차: 어려운 곳(HardZone, 반투명 빨강), 협동 장치(꺼짐 모양 = 주황 칠, 켜짐 모양 = 초록 점선),
 * 버튼(노랑)·발판(하늘색) 영역, 장치를 켜야 하는 걸음(초록 점)도 그린다.
 *
 * 담당: 맵팀
 */
final class MapPreview {

    private static final Map<String, Color> KIND_COLORS = Map.of(
            MapData.KIND_ROCK, new Color(118, 104, 92),
            MapData.KIND_CONCRETE, new Color(128, 130, 136),
            MapData.KIND_WOOD, new Color(150, 98, 52),
            MapData.KIND_METAL, new Color(88, 112, 134),
            MapData.KIND_BOX, new Color(196, 164, 108),
            MapData.KIND_ICE, new Color(170, 210, 235));

    private static final Color[] SECTION_BG = {
            new Color(26, 22, 30), new Color(30, 26, 22), new Color(20, 28, 34), new Color(36, 32, 52)};

    private MapPreview() {
    }

    /**
     * 맵 일부(x0~x1, y0~y1)를 ppm(1 m 당 픽셀) 배율로 그린다.
     *
     * @param detail  true 면 1 m 격자, 장식 이름, 서는 자리마다 몸 상자, 걸음 번호, 망치 닿는 원을 그린다
     * @param problem 문제 칸(틈·가시) 표시용 래스터와 깊이 (없으면 null)
     */
    static BufferedImage render(MapData map, List<RouteStep> route, double x0, double y0, double x1, double y1,
                                double ppm, boolean detail, MapRaster raster, float[] problem) {
        int w = (int) Math.round((x1 - x0) * ppm), h = (int) Math.round((y1 - y0) * ppm);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        AffineTransform px = g.getTransform();
        AffineTransform world = new AffineTransform();
        world.scale(ppm, -ppm);
        world.translate(-x0, -y1);
        float line = (float) (1.0 / ppm);

        // ---- 배경: 구간별 색 ----
        double[] cuts = {0, BasementCliffMap.CP1_TOP, BasementCliffMap.CP2_TOP, BasementCliffMap.CP3_TOP,
                map.height()};
        g.setTransform(world);
        for (int s = 0; s < 4; s++) {
            g.setColor(SECTION_BG[s]);
            g.fill(new Rectangle2D.Double(0, cuts[s], map.width(), cuts[s + 1] - cuts[s]));
        }
        // ---- 격자 ----
        for (int gx = (int) Math.floor(x0); gx <= x1; gx++) {
            boolean major = gx % 5 == 0;
            if (!detail && !major) continue;
            g.setColor(major ? new Color(255, 255, 255, 40) : new Color(255, 255, 255, 16));
            g.setStroke(new BasicStroke(line));
            g.draw(new Line2D.Double(gx, y0, gx, y1));
        }
        for (int gy = (int) Math.floor(y0); gy <= y1; gy++) {
            boolean major = gy % 5 == 0;
            if (!detail && !major) continue;
            g.setColor(major ? new Color(255, 255, 255, 40) : new Color(255, 255, 255, 16));
            g.setStroke(new BasicStroke(line));
            g.draw(new Line2D.Double(x0, gy, x1, gy));
        }

        // ---- 장식 (뒤에) ----
        for (MapData.Decor d : map.decor()) {
            Shape r = new Rectangle2D.Double(-d.w() / 2, -d.h() / 2, d.w(), d.h());
            AffineTransform t = new AffineTransform();
            t.translate(d.x(), d.y());
            t.rotate(d.angle());
            Shape s = t.createTransformedShape(r);
            Color c = decorColor(d.kind());
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 90));
            g.fill(s);
            g.setColor(c);
            g.setStroke(new BasicStroke(line * 1.2f));
            g.draw(s);
        }

        // ---- 지형 ----
        for (int i = 0; i < map.terrain().size(); i++) {
            Shape s = map.terrain().get(i);
            Color c = KIND_COLORS.getOrDefault(map.terrainKinds().get(i), Color.GRAY);
            g.setColor(c);
            g.fill(s);
            g.setColor(c.darker().darker());
            g.setStroke(new BasicStroke(line * 1.5f));
            g.draw(s);
        }

        // ---- 어려운 곳 (HardZone) ----
        for (MapData.HardZone z : map.hardZones()) {
            g.setColor(new Color(255, 40, 40, 55));
            g.fill(z.area());
            g.setColor(new Color(255, 70, 70, 200));
            g.setStroke(new BasicStroke(line * 1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1,
                    new float[] {line * 8, line * 5}, 0));
            g.draw(z.area());
        }
        // ---- 협동 장치: 꺼짐 모양(주황 칠), 켜짐 모양(초록 점선) ----
        for (MapData.Device d : map.devices()) {
            if (d.offShape() != null) {
                g.setColor(new Color(255, 150, 40, 170));
                g.fill(d.offShape());
                g.setColor(new Color(255, 190, 90));
                g.setStroke(new BasicStroke(line * 1.5f));
                g.draw(d.offShape());
            }
            if (d.onShape() != null) {
                g.setColor(new Color(90, 255, 120, 70));
                g.fill(d.onShape());
                g.setColor(new Color(90, 255, 120));
                g.setStroke(new BasicStroke(line * 2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1,
                        new float[] {line * 4, line * 3}, 0));
                g.draw(d.onShape());
            }
        }
        // ---- 버튼(노랑)·발판(하늘색) ----
        for (MapData.Trigger t : map.triggers()) {
            boolean button = MapData.TRIGGER_BUTTON.equals(t.kind());
            g.setColor(button ? new Color(255, 230, 40, 220) : new Color(80, 210, 255, 220));
            g.fill(t.area());
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(line));
            g.draw(t.area());
        }

        // ---- 문제 칸 ----
        if (raster != null && problem != null) {
            g.setColor(new Color(255, 0, 60, 220));
            for (int k = 0; k < problem.length; k++) {
                if (problem[k] > 0) {
                    g.fill(new Rectangle2D.Double(raster.cellX(k) - raster.res / 2, raster.cellY(k) - raster.res / 2,
                            raster.res, raster.res));
                }
            }
        }

        // ---- 의도한 길 ----
        if (route != null) {
            for (int i = 1; i < route.size(); i++) {
                RouteStep a = route.get(i - 1), b = route.get(i);
                g.setColor(new Color(255, 220, 60, 200));
                g.setStroke(new BasicStroke(line * 2.2f));
                g.draw(new Line2D.Double(a.x(), a.y(), b.x(), b.y()));
                if (b.hasHook()) {
                    // 앞 자리 몸 기준점 → 망치 걸 곳
                    g.setColor(new Color(255, 80, 80, 230));
                    g.setStroke(new BasicStroke(line * 1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1,
                            new float[] {line * 5, line * 4}, 0));
                    g.draw(new Line2D.Double(a.x(), a.y(), b.hookX(), b.hookY()));
                    double hr = GameConfig.HAMMER_HEAD_RADIUS;
                    g.fill(new Ellipse2D.Double(b.hookX() - hr, b.hookY() - hr, 2 * hr, 2 * hr));
                }
            }
            for (RouteStep s : route) {
                if (detail) drawBody(g, s.x(), s.y(), new Color(255, 255, 255, 110), line);
                g.setColor(s.device() != null ? new Color(90, 255, 120) : new Color(255, 220, 60));
                double r = detail ? 0.08 : 0.25;
                g.fill(new Ellipse2D.Double(s.x() - r, s.y() - r, 2 * r, 2 * r));
            }
        }

        // ---- 체크포인트 ----
        for (MapData.Checkpoint c : map.checkpoints()) {
            double gy = c.y() - BasementCliffMap.STAND;
            g.setColor(new Color(90, 230, 120));
            g.setStroke(new BasicStroke(line * 2.5f));
            g.draw(new Line2D.Double(c.x(), gy, c.x(), gy + 2.2));
            Path2D flag = new Path2D.Double();
            flag.moveTo(c.x(), gy + 2.2);
            flag.lineTo(c.x() + 1.0, gy + 1.9);
            flag.lineTo(c.x(), gy + 1.6);
            flag.closePath();
            g.fill(flag);
            if (detail) reach(g, c.x(), c.y(), line);
        }

        // ---- 스폰 (엄마 분홍, 아빠 파랑) + 크기 비교 ----
        drawBody(g, map.momSpawnX(), map.spawnY(), new Color(255, 120, 170), line);
        drawBody(g, map.dadSpawnX(), map.spawnY(), new Color(110, 170, 255), line);
        // 아빠가 망치를 최대 길이로 오른쪽 위 45도로 뻗은 모습
        double ang = Math.toRadians(45), len = GameConfig.HAMMER_MAX_LEN;
        double hx = map.dadSpawnX() + Math.cos(ang) * len, hy = map.spawnY() + Math.sin(ang) * len;
        g.setColor(new Color(230, 230, 230));
        g.setStroke(new BasicStroke(line * 2f));
        g.draw(new Line2D.Double(map.dadSpawnX(), map.spawnY() + GameConfig.HAMMER_PIVOT_DY, hx, hy));
        double hr = GameConfig.HAMMER_HEAD_RADIUS;
        g.fill(new Rectangle2D.Double(hx - hr, hy - hr, 2 * hr, 2 * hr));
        if (detail) reach(g, map.dadSpawnX(), map.spawnY(), line);

        // ---- 글자 (픽셀 좌표) ----
        g.setTransform(px);
        Font small = new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(10, (int) (ppm * 0.28)));
        Font mid = new Font(Font.SANS_SERIF, Font.BOLD, Math.max(11, (int) (ppm * 0.4)));
        g.setFont(small);
        g.setColor(new Color(255, 255, 255, 150));
        for (int gy = (int) Math.ceil(y0 / 5) * 5; gy <= y1; gy += 5) {
            g.drawString(gy + "m", 3, (int) ((y1 - gy) * ppm) - 2);
        }
        if (detail) {
            for (MapData.Decor d : map.decor()) {
                if (!inView(d.x(), d.y(), x0, y0, x1, y1)) continue;
                g.setColor(decorColor(d.kind()).brighter());
                g.drawString(d.kind(), (int) ((d.x() - x0) * ppm) - 12, (int) ((y1 - d.y()) * ppm) + 4);
            }
            g.setColor(new Color(255, 200, 120));
            for (MapData.Device d : map.devices()) {
                Shape sh = d.offShape() != null ? d.offShape() : d.onShape();
                Rectangle2D bb = sh.getBounds2D();
                if (!inView(bb.getCenterX(), bb.getMaxY(), x0, y0, x1, y1)) continue;
                g.drawString(d.id() + " " + d.kind(), (int) ((bb.getMinX() - x0) * ppm),
                        (int) ((y1 - bb.getMaxY()) * ppm) - 4);
            }
            for (MapData.Trigger t : map.triggers()) {
                Rectangle2D a = t.area();
                if (!inView(a.getCenterX(), a.getCenterY(), x0, y0, x1, y1)) continue;
                g.setColor(MapData.TRIGGER_BUTTON.equals(t.kind()) ? new Color(255, 240, 90) : new Color(120, 220, 255));
                g.drawString(t.deviceId() + (MapData.TRIGGER_BUTTON.equals(t.kind()) ? " 버튼" : " 발판"),
                        (int) ((a.getMinX() - x0) * ppm), (int) ((y1 - a.getMinY()) * ppm) + 14);
            }
            if (route != null) {
                g.setColor(new Color(255, 240, 140));
                for (RouteStep s : route) {
                    if (!inView(s.x(), s.y(), x0, y0, x1, y1)) continue;
                    g.drawString(String.valueOf(s.index()), (int) ((s.x() - x0) * ppm) + 5,
                            (int) ((y1 - s.y()) * ppm) - 14);
                }
            }
        }
        g.setFont(mid);
        for (MapData.Checkpoint c : map.checkpoints()) {
            if (!inView(c.x(), c.y(), x0, y0, x1, y1)) continue;
            String label = c.index() == GameConfig.SUMMIT_INDEX ? "SUMMIT" : "CP" + c.index();
            g.setColor(new Color(150, 255, 170));
            g.drawString(label, (int) ((c.x() - x0 + 1.1) * ppm), (int) ((y1 - c.y() - 1.0) * ppm));
        }
        legend(g, small, w);
        g.dispose();
        return img;
    }

    private static boolean inView(double x, double y, double x0, double y0, double x1, double y1) {
        return x >= x0 && x <= x1 && y >= y0 && y <= y1;
    }

    /** 몸 충돌 상자 (기준점 x, y) */
    private static void drawBody(Graphics2D g, double x, double y, Color c, float line) {
        Shape body = new Rectangle2D.Double(x + GameConfig.BODY_LEFT, y + GameConfig.BODY_BOTTOM,
                GameConfig.BODY_RIGHT - GameConfig.BODY_LEFT, GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM);
        g.setColor(c);
        g.setStroke(new BasicStroke(line * 1.5f));
        g.draw(body);
    }

    /** 망치가 닿는 범위 (기준점에서 1.93 m) */
    private static void reach(Graphics2D g, double x, double y, float line) {
        double r = GameConfig.HAMMER_MAX_LEN;
        g.setColor(new Color(255, 255, 255, 70));
        g.setStroke(new BasicStroke(line, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1,
                new float[] {line * 6, line * 6}, 0));
        g.draw(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
    }

    private static Color decorColor(String kind) {
        int hsh = Math.abs(kind.hashCode());
        float hue = (hsh % 360) / 360f;
        return Color.getHSBColor(hue, 0.55f, 0.95f);
    }

    private static void legend(Graphics2D g, Font f, int w) {
        g.setFont(f);
        int y = 16;
        for (String k : List.of(MapData.KIND_ROCK, MapData.KIND_CONCRETE, MapData.KIND_WOOD, MapData.KIND_METAL,
                MapData.KIND_BOX)) {
            g.setColor(KIND_COLORS.get(k));
            g.fillRect(w - 90, y - 10, 12, 12);
            g.setColor(Color.WHITE);
            g.drawString(k, w - 72, y);
            y += 16;
        }
    }

    static void save(BufferedImage img, Path file) throws IOException {
        Files.createDirectories(file.getParent());
        ImageIO.write(img, "png", file.toFile());
    }
}
