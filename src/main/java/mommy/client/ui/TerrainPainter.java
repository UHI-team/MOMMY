package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.TexturePaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;

/**
 * 등반 화면의 지형·체크포인트 그리기.
 *  - 지형: 재질(MapData.terrainKinds)마다 다른 질감(MaterialTextures) + 가장자리 그늘 + 윤곽선 + 윗면 하이라이트.
 *          철판은 가장자리를 따라 리벳을 박는다. 오목한 다각형도 그대로 칠한다(Java2D 가 알아서 채움).
 *  - 체크포인트: 깃대 + 깃발 + 매달린 등불. 도착한 곳은 등불이 켜지고 깃발이 붉어진다
 *  - 배경은 BackdropPainter, 장식은 DecorPainter 가 그린다
 *
 * paintCheckpoints 는 월드 변환이 걸린 Graphics2D 에 월드 좌표(m)로,
 * 지형·이름표는 화면 좌표로 그린다(지형은 모양만 카메라 변환으로 바꿔서 칠함 → 질감을 1:1 픽셀로 칠해 빠름).
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class TerrainPainter {

    private static final Color POLE = new Color(0x3a2a1c);

    private TerrainPainter() {
    }

    /** 재질별 윗면 하이라이트·윤곽 색과 굵기 (m) */
    private record Look(Color top, double topWidth, Color edge, double edgeWidth) {
    }

    private static Look look(String kind) {
        return switch (kind) {
            case MapData.KIND_CONCRETE -> new Look(new Color(160, 168, 176, 160), 0.06, new Color(0x121417), 0.06);
            case MapData.KIND_WOOD -> new Look(new Color(222, 172, 120, 170), 0.055, new Color(0x170e08), 0.05);
            case MapData.KIND_METAL -> new Look(new Color(225, 235, 245, 190), 0.035, new Color(0x101317), 0.05);
            case MapData.KIND_BOX -> new Look(new Color(232, 200, 140, 150), 0.05, new Color(0x241a10), 0.05);
            case MapData.KIND_ICE -> new Look(new Color(244, 251, 255, 220), 0.08, new Color(0x34506a), 0.05);
            default -> new Look(new Color(190, 182, 170, 150), 0.07, new Color(0x17120f), 0.06);
        };
    }

    // ------------------------------------------------------------------
    // 지형
    // ------------------------------------------------------------------

    /** 맵마다 한 번만 계산해 두는 값 (윗면 선, 리벳 자리, 경계 상자) */
    private static final class MapCache {
        final MapData map;
        final List<Shape> shapes = new ArrayList<>();
        final List<String> kinds = new ArrayList<>();
        final List<Rectangle2D> bounds = new ArrayList<>();
        final List<Path2D> tops = new ArrayList<>();
        final List<double[]> rivets = new ArrayList<>();

        MapCache(MapData map) {
            this.map = map;
            for (int i = 0; i < map.terrain().size(); i++) {
                Shape s = map.terrain().get(i);
                String kind = MaterialTextures.normalize(map.terrainKinds().get(i));
                shapes.add(s);
                kinds.add(kind);
                bounds.add(s.getBounds2D());
                tops.add(topEdges(s));
                rivets.add(MapData.KIND_METAL.equals(kind) ? rivetPoints(s) : new double[0]);
            }
        }
    }

    private static MapCache cache;

    private static synchronized MapCache cacheFor(MapData map) {
        if (cache == null || cache.map != map) cache = new MapCache(map);
        return cache;
    }

    /**
     * 지형 그리기 (화면 좌표의 Graphics2D 에).
     * 모양은 월드 좌표라서 카메라 변환으로 화면 좌표 모양으로 바꾼 뒤, 재질 질감(TexturePaint)을 변환 없이 칠한다.
     * (월드 변환을 건 채로 질감을 칠하면 Java2D 가 느린 길로 그려서 프레임마다 5ms 넘게 걸렸다)
     * 마지막에 지형과 겹치는 crack 장식(기름 비탈 등)을 지형 위에 그린다(DecorPainter.paintSurfaceMarks).
     */
    static void paintTerrain(Graphics2D g, MapData map, CameraView cam, int w, int h) {
        if (map == null || cam == null) return;
        paintTerrain(g, map, cam.worldToScreen(w, h), cam.pixelsPerMeter(), viewRect(cam, w, h, 0.6));
    }

    /**
     * 지형 그리기 (변환을 직접 받는 판). WorldTileCache 가 조각(타일)마다 부른다.
     *
     * @param g    변환 없는(픽셀 좌표) Graphics2D
     * @param wt   월드(m) → g 픽셀 변환 (확대·뒤집기·이동만)
     * @param ppm  1 m 가 g 에서 몇 픽셀인가
     * @param view 그릴 월드 사각형 (이 밖의 지형은 건너뜀)
     */
    static void paintTerrain(Graphics2D g, MapData map, AffineTransform wt, double ppm, Rectangle2D view) {
        if (map == null) return;
        MapCache mc = cacheFor(map);
        Point2D origin = wt.transform(new Point2D.Double(0, 0), null);

        // 화면에 걸친 지형만 (월드 경계 상자로 먼저 거른다)
        List<Integer> shown = new ArrayList<>();
        List<Shape> screen = new ArrayList<>();
        for (int i = 0; i < mc.shapes.size(); i++) {
            if (!mc.bounds.get(i).intersects(view)) continue;
            shown.add(i);
            screen.add(wt.createTransformedShape(mc.shapes.get(i)));
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            // 1) 바닥 그늘: 지형 둘레로 번지는 어두운 띠 (배경 벽에 드리운 그림자 + 안쪽 가장자리 어둡게)
            g2.setStroke(new BasicStroke((float) Math.max(2, 0.42 * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(0, 0, 0, 95));
            for (Shape s : screen) g2.draw(s);
            // 2) 재질 질감
            for (int k = 0; k < shown.size(); k++) {
                String kind = mc.kinds.get(shown.get(k));
                int tile = (int) Math.round(MaterialTextures.tileMeters(kind) * ppm);
                g2.setPaint(new TexturePaint(MaterialTextures.tile(kind, ppm),
                        new Rectangle2D.Double(Math.floor(origin.getX()), Math.floor(origin.getY()), Math.max(16, tile), Math.max(16, tile))));
                g2.fill(screen.get(k));
            }
            // 3) 안쪽 가장자리 그늘 (모양 안쪽으로만 보이게 반투명 굵은 선)
            g2.setStroke(new BasicStroke((float) Math.max(2, 0.18 * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(0, 0, 0, 70));
            for (Shape s : screen) g2.draw(s);
            // 4) 윤곽선
            for (int k = 0; k < shown.size(); k++) {
                Look l = look(mc.kinds.get(shown.get(k)));
                g2.setStroke(new BasicStroke((float) Math.max(1, l.edgeWidth * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(l.edge);
                g2.draw(screen.get(k));
            }
            // 5) 윗면 하이라이트 (밟을 수 있는 면이 잘 보이게): 굵고 흐린 선 + 가늘고 밝은 선
            for (int idx : shown) {
                Path2D top = mc.tops.get(idx);
                if (top == null) continue;
                Look l = look(mc.kinds.get(idx));
                Shape ts = wt.createTransformedShape(top);
                g2.setStroke(new BasicStroke((float) Math.max(2, l.topWidth * 2.2 * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(UiStyle.alpha(l.top, l.top.getAlpha() / 255.0 * 0.25));
                g2.draw(ts);
                g2.setStroke(new BasicStroke((float) Math.max(1.2, l.topWidth * ppm), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(l.top);
                g2.draw(ts);
            }
            // 6) 철판 리벳
            double rr = Math.max(1.5, 0.03 * ppm);
            for (int idx : shown) {
                double[] pts = mc.rivets.get(idx);
                for (int i = 0; i + 1 < pts.length; i += 2) {
                    if (!view.contains(pts[i], pts[i + 1])) continue;
                    Point2D p0 = wt.transform(new Point2D.Double(pts[i], pts[i + 1]), null);
                    Point2D.Double p = new Point2D.Double(p0.getX(), p0.getY());
                    g2.setColor(new Color(0x15181c));
                    g2.fill(new Ellipse2D.Double(p.x - rr, p.y - rr + rr * 0.35, rr * 2, rr * 2));
                    g2.setColor(new Color(0x8a939c));
                    g2.fill(new Ellipse2D.Double(p.x - rr, p.y - rr, rr * 2, rr * 2));
                    g2.setColor(new Color(0xd8e0e8));
                    g2.fill(new Ellipse2D.Double(p.x - rr * 0.45, p.y - rr * 0.6, rr * 0.7, rr * 0.6));
                }
            }
            // 7) 지형 위 자국: 지형과 겹치는 crack 장식(기름 비탈 등)은 지형 모양 안에서만, 지형 위에 그린다
            g2.transform(wt);
            DecorPainter.paintSurfaceMarks(g2, map, view);
        } finally {
            g2.dispose();
        }
    }

    /** 카메라가 비추는 월드 사각형 (margin m 만큼 넓게) */
    static Rectangle2D viewRect(CameraView cam, int w, int h, double margin) {
        double hw = w / cam.pixelsPerMeter() / 2 + margin, hh = h / cam.pixelsPerMeter() / 2 + margin;
        return new Rectangle2D.Double(cam.centerX() - hw, cam.centerY() - hh, hw * 2, hh * 2);
    }

    /**
     * 지형 윗면(위쪽이 비어 있는 선분)만 모은 선.
     * 선분 가운데에서 조금 위는 지형 밖이고 조금 아래는 지형 안이면 "윗면" 으로 본다 (오목한 모양도 됨).
     */
    static Path2D topEdges(Shape s) {
        Path2D out = new Path2D.Double();
        boolean any = false;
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
                    if (!s.contains(mx, my + 0.06) && s.contains(mx, my - 0.06)) {
                        out.append(new Line2D.Double(px, py, x, y), false);
                        any = true;
                    }
                }
                px = x;
                py = y;
            }
            it.next();
        }
        return any ? out : null;
    }

    /** 철판 가장자리 안쪽 0.1 m 에 0.4 m 마다 리벳 자리 (x, y, x, y, ...) */
    static double[] rivetPoints(Shape s) {
        List<Double> out = new ArrayList<>();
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
                if (len > 0.3) {
                    double nx = -dy / len, ny = dx / len;
                    int n = (int) Math.floor((len - 0.2) / 0.4);
                    for (int i = 0; i <= n; i++) {
                        double t = (0.1 + (len - 0.2) * (n == 0 ? 0.5 : i / (double) n)) / len;
                        double bx = px + dx * t, by = py + dy * t;
                        // 안쪽 방향 고르기
                        double ix = bx + nx * 0.1, iy = by + ny * 0.1;
                        if (!s.contains(ix, iy)) {
                            ix = bx - nx * 0.1;
                            iy = by - ny * 0.1;
                        }
                        if (s.contains(ix, iy)) {
                            out.add(ix);
                            out.add(iy);
                        }
                    }
                }
                px = x;
                py = y;
            }
            it.next();
        }
        double[] a = new double[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    // ------------------------------------------------------------------
    // 체크포인트 (월드 좌표)
    // ------------------------------------------------------------------

    /** 체크포인트가 서 있는 땅 높이 = 서 있을 때 몸 기준점 y + 몸 상자 아래 (BODY_BOTTOM 은 음수) */
    static double groundY(MapData.Checkpoint cp) {
        return cp.y() + GameConfig.BODY_BOTTOM;
    }

    private static double poleHeight(MapData.Checkpoint cp) {
        return cp.index() == GameConfig.SUMMIT_INDEX ? 3.0 : 2.2;
    }

    /** 깃대·깃발·등불. reached 이하 번호는 도착한 것 */
    static void paintCheckpoints(Graphics2D g, MapData map, int reached, long now) {
        if (map == null) return;
        Graphics2D g2 = (Graphics2D) g.create();
        Stroke line = new BasicStroke(0.04f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        for (MapData.Checkpoint cp : map.checkpoints()) {
            boolean summit = cp.index() == GameConfig.SUMMIT_INDEX;
            boolean done = cp.index() <= reached;
            double ground = groundY(cp);
            double poleH = poleHeight(cp);
            double px = cp.x() + 0.7, top = ground + poleH;
            // 깃대 + 받침돌
            g2.setColor(new Color(0x2a2420));
            g2.fill(new RoundRectangle2D.Double(px - 0.16, ground - 0.05, 0.32, 0.14, 0.06, 0.06));
            g2.setColor(POLE);
            g2.fill(new Rectangle2D.Double(px - 0.035, ground, 0.07, poleH));
            // 깃발 (바람에 살짝 흔들림)
            double wave = Math.sin(now / 300.0 + cp.index()) * 0.06;
            Path2D flag = new Path2D.Double();
            flag.moveTo(px + 0.035, top);
            flag.curveTo(px + 0.35, top + 0.08 + wave, px + 0.55, top - 0.1 - wave, px + (summit ? 1.0 : 0.75), top - 0.2 + wave);
            flag.lineTo(px + 0.035, top - (summit ? 0.55 : 0.42));
            flag.closePath();
            g2.setColor(summit ? (done ? UiStyle.GOLD : new Color(0x7a6a40)) : (done ? UiStyle.ACCENT : new Color(0x4a4448)));
            g2.fill(flag);
            g2.setStroke(new BasicStroke(0.02f));
            g2.setColor(new Color(0x1a1412));
            g2.draw(flag);
            // 등불 (깃대 왼쪽 팔에 매달림)
            double lx = px - 0.34, ly = top - 0.5;
            g2.setStroke(line);
            g2.setColor(POLE);
            g2.draw(new Line2D.Double(px, top - 0.18, lx, top - 0.18));
            g2.draw(new Line2D.Double(lx, top - 0.18, lx, ly + 0.15));
            Color glass = done ? new Color(0xffd27a) : new Color(0x5a4a30);
            if (done) {
                float flicker = (float) (0.85 + 0.15 * Math.sin(now / 90.0 + cp.index() * 2));
                g2.setPaint(new RadialGradientPaint(new Point2D.Double(lx, ly), 1.0f,
                        new float[]{0f, 1f}, new Color[]{new Color(255, 200, 110, Math.round(110 * flicker)), new Color(255, 200, 110, 0)}));
                g2.fill(new Ellipse2D.Double(lx - 1.0, ly - 1.0, 2.0, 2.0));
            }
            g2.setColor(glass);
            g2.fill(new RoundRectangle2D.Double(lx - 0.1, ly - 0.15, 0.2, 0.28, 0.07, 0.07));
            g2.setColor(new Color(0x1c1410));
            g2.setStroke(new BasicStroke(0.028f));
            g2.draw(new RoundRectangle2D.Double(lx - 0.1, ly - 0.15, 0.2, 0.28, 0.07, 0.07));
            g2.draw(new Line2D.Double(lx - 0.07, ly + 0.15, lx + 0.07, ly + 0.15));
        }
        g2.dispose();
    }

    /** 등불 자리 (월드) */
    private static Point2D.Double lanternAt(MapData.Checkpoint cp) {
        double px = cp.x() + 0.7, top = groundY(cp) + poleHeight(cp);
        return new Point2D.Double(px - 0.34, top - 0.5);
    }

    /** 등불 자리의 빛 (어둠에 작은 구멍). 켜진 등불은 크고 밝게, 안 켜진 것은 길잡이로 희미하게. 반지름은 m 단위 */
    static List<DarknessPainter.Light> lanternLights(MapData map, CameraView cam, int w, int h, int reached, long now) {
        List<DarknessPainter.Light> out = new ArrayList<>();
        if (map == null || cam == null) return out;
        double ppm = cam.pixelsPerMeter();
        for (MapData.Checkpoint cp : map.checkpoints()) {
            boolean done = cp.index() <= reached;
            Point2D.Double l = lanternAt(cp);
            Point2D.Double p = cam.toScreen(l.x, l.y, w, h);
            if (p.x < -4 * ppm || p.x > w + 4 * ppm || p.y < -4 * ppm || p.y > h + 4 * ppm) continue;
            float flicker = (float) (0.9 + 0.1 * Math.sin(now / 90.0 + cp.index() * 2));
            if (done) out.add(DarknessPainter.Light.meters(p.x, p.y, GamePanel.LANTERN_LIGHT_M, ppm, 0.72f * flicker));
            else out.add(DarknessPainter.Light.meters(p.x, p.y, GamePanel.LANTERN_DIM_M, ppm, 0.4f));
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
            double top = groundY(cp) + poleHeight(cp);
            Point2D.Double p = cam.toScreen(cp.x() + 0.7, top + 0.25, w, h);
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
