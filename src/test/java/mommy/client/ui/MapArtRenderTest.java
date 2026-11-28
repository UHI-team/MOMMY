package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.brightness;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;
import mommy.client.ui.preview.PreviewData;

/**
 * 새 맵 그림(재질·장식·시차 배경)을 어둠 없이 그려서 눈으로 확인하는 테스트.
 * 결과: build/ui-preview/map_*.png
 *
 * 담당: 연출·UI팀(그래픽)
 */
class MapArtRenderTest {

    static final int W = 1024, H = 720;
    static final double PPM = H / 9.0;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    /** 재질 6가지를 오목한 다각형으로 나란히 */
    @Test
    void terrainMaterials() {
        String[] kinds = {MapData.KIND_ROCK, MapData.KIND_CONCRETE, MapData.KIND_WOOD, MapData.KIND_METAL,
                MapData.KIND_BOX, MapData.KIND_ICE, "lava?"};
        List<Shape> terrain = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < kinds.length; i++) {
            double x = 0.4 + i * 1.75;
            // ㄷ자(오목) 모양 + 아래 계단
            terrain.add(poly(x, 1, x + 1.5, 1, x + 1.5, 4.5, x + 0.9, 4.5, x + 0.9, 3.2, x + 0.5, 3.2, x + 0.5, 4.0,
                    x, 4.0));
            names.add(kinds[i]);
        }
        MapData map = new MapData(13, 6, terrain, names, null, List.of(), 1, 2, 2);
        CameraView cam = new CameraView(6.4, 3.0, PPM);
        BufferedImage img = new BufferedImage(W, H / 9 * 6, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x1c1a20));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        TerrainPainter.paintTerrain(g, map, cam, img.getWidth(), img.getHeight());
        g.setFont(UiFonts.bold(13));
        g.setColor(UiStyle.TEXT);
        for (int i = 0; i < kinds.length; i++) {
            Point2D.Double p = cam.toScreen(0.5 + i * 1.75, 0.6, img.getWidth(), img.getHeight());
            g.drawString(kinds[i], (float) p.x, (float) p.y);
        }
        g.dispose();
        save(img, "map_materials");
        // 질감 타일은 같은 배율이면 다시 그리지 않는다
        assertSame(MaterialTextures.tile(MapData.KIND_WOOD, PPM), MaterialTextures.tile(MapData.KIND_WOOD, PPM));
        assertEquals(MapData.KIND_ROCK, MaterialTextures.normalize("lava?"));
    }

    /** 장식 kind 전부(맵팀의 새 kind valve·ladder·fence·hazard·crack, 대개편 pillar·icicle 포함) + 모르는 kind */
    @Test
    void decorKinds() {
        String[] known = DecorPainter.KNOWN_KINDS;
        int cols = 7;
        double cell = 1.9;
        int rows = (known.length + 1 + cols - 1) / cols;
        int iw = (int) (cols * cell * PPM), ih = (int) (rows * cell * PPM);
        BufferedImage img = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x2a2630));
        g.fillRect(0, 0, iw, ih);
        AffineTransform screen = g.getTransform();
        AffineTransform t = new AffineTransform();
        t.translate(0, ih);
        t.scale(PPM, -PPM);
        g.transform(t);
        List<String> all = new ArrayList<>(List.of(known));
        all.add("something_new");
        for (int i = 0; i < all.size(); i++) {
            String k = all.get(i);
            double cx = (i % cols + 0.5) * cell, cy = (rows - i / cols - 0.5) * cell + 0.1;
            double[] wh = sizeFor(k);
            DecorPainter.paintOne(g, new MapData.Decor(k, cx, cy, wh[0], wh[1], 0), 1_000L * i);
        }
        g.setTransform(screen);
        g.setFont(UiFonts.plain(12));
        g.setColor(UiStyle.TEXT_DIM);
        for (int i = 0; i < all.size(); i++) {
            int x = (int) ((i % cols) * cell * PPM) + 6, y = (int) ((i / cols + 1) * cell * PPM) - 6;
            g.drawString(all.get(i), x, y);
        }
        g.dispose();
        save(img, "map_decor");
    }

    private static double[] sizeFor(String k) {
        return switch (k) {
            case "pizza_box" -> new double[]{0.6, 0.4};
            case "pipe" -> new double[]{1.6, 0.3};
            case "sign" -> new double[]{1.5, 0.5};
            case "lamp" -> new double[]{0.5, 1.4};
            case "curtain" -> new double[]{1.5, 1.4};
            case "chair" -> new double[]{0.5, 0.9};
            case "table" -> new double[]{1.3, 0.9};
            case "arcade" -> new double[]{0.8, 1.6};
            case "poster" -> new double[]{0.7, 0.9};
            case "chain" -> new double[]{0.12, 1.4};
            case "crate" -> new double[]{0.8, 0.8};
            case "mushroom" -> new double[]{0.7, 0.5};
            case "plant" -> new double[]{0.6, 0.9};
            case "window" -> new double[]{1.0, 1.2};
            case "fan", "vent" -> new double[]{1.2, 1.0};
            case "balloon" -> new double[]{0.4, 1.4};
            case "cable" -> new double[]{1.6, 0.8};
            case "cobweb" -> new double[]{1.0, 1.0};
            case "valve" -> new double[]{0.7, 0.7};
            case "ladder" -> new double[]{1.7, 0.5};
            case "fence" -> new double[]{1.7, 1.0};
            case "hazard" -> new double[]{0.6, 0.6};
            case "crack" -> new double[]{1.7, 0.4};
            case "pillar" -> new double[]{0.6, 1.7};
            case "icicle" -> new double[]{1.2, 0.6};
            default -> new double[]{0.9, 0.7};
        };
    }

    /** 연습 맵의 네 구역을 어둠 없이 (배경 시차 층 + 장식 + 지형) */
    @Test
    void zonesWithoutDarkness() {
        MapData map = PreviewData.map();
        double[][] views = {{12, 7.0}, {13, 22.0}, {10, 35.0}, {12, 52.0}};
        String[] names = {"basement", "storage", "vent", "outside"};
        double[] bright = new double[4];
        for (int i = 0; i < views.length; i++) {
            CameraView cam = new CameraView(views[i][0], views[i][1], PPM);
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            UiStyle.smooth(g);
            BackdropPainter.paint(g, W, H, cam, map, 5_000);
            bright[i] = brightness(img, 0, 0, W, H);
            AffineTransform screen = g.getTransform();
            g.transform(cam.worldToScreen(W, H));
            DecorPainter.paint(g, map, cam, W, H, 5_000);
            g.setTransform(screen);
            TerrainPainter.paintTerrain(g, map, cam, W, H);
            g.transform(cam.worldToScreen(W, H));
            TerrainPainter.paintCheckpoints(g, map, i, 5_000);
            g.dispose();
            save(img, "map_zone_" + names[i]);
        }
        // 구역 비율: 아래는 지하, 위는 바깥
        assertEquals(1.0, BackdropPainter.weights(3, map)[BackdropPainter.BASEMENT], 1e-9);
        assertEquals(1.0, BackdropPainter.weights(57, map)[BackdropPainter.OUTSIDE], 1e-9);
        double[] mix = BackdropPainter.weights(map.checkpoint(1).y(), map);
        assertEquals(0.5, mix[BackdropPainter.BASEMENT], 1e-9, "경계에서는 반반 섞임");
        assertTrue(bright[3] > bright[0], "바깥(새벽 하늘)이 지하보다 밝다");
        // 시간에 따라 바뀌는 연출 측정용 (배경만 그리는 시간)
        CameraView cam = new CameraView(12, 22, PPM);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        for (int k = 0; k < 30; k++) BackdropPainter.paint(g, W, H, cam, map, k * 16L);
        long t0 = System.nanoTime();
        for (int k = 0; k < 60; k++) BackdropPainter.paint(g, W, H, cam, map, k * 16L);
        System.out.println("[perf] BackdropPainter.paint 평균 " + String.format("%.2f", (System.nanoTime() - t0) / 1e6 / 60) + "ms");
        g.dispose();
    }

    private static Shape poly(double... xy) {
        Path2D p = new Path2D.Double();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i + 1 < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.closePath();
        return p;
    }
}
