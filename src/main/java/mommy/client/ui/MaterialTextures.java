package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import mommy.client.api.MapData;

/**
 * 지형 재질 질감 타일 (코드로 그린 그림, 파일 없음).
 * 재질마다 몇 m 짜리 정사각형 타일을 "지금 화면 배율(1m = ppm px)" 크기로 직접 그려 둔다.
 * TerrainPainter 가 TexturePaint 로 지형 모양 안을 이 타일로 채운다(월드 원점에 맞춰 이어 붙임).
 * 배율(창 크기)이 바뀔 때만 다시 그린다.
 *
 *   rock     바위: 얼룩 + 비스듬한 지층 + 금 + 작은 자갈
 *   concrete 콘크리트 블록 벽: 블록 줄눈 + 물 흘러내린 얼룩 + 금 + 붉은 벽돌 몇 장
 *   wood     나무판: 가로 판자(엇갈림), 나뭇결, 옹이, 판자 끝의 못 두 개
 *   metal    철판: 1m 판, 판 가장자리 리벳, 비스듬한 광택, 아래쪽 녹
 *   box      쌓인 종이 상자: 골판지 결(세로 잔줄), 포장 테이프, 피자 그림 도장
 *   ice      얼음(예약): 푸른 얼룩, 흰 금, 반짝임
 *
 * 그림 좌표는 "화면 방향"(y 아래 +)이고 단위는 m 이다(ppm 배로 키워 그림).
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class MaterialTextures {

    /** 재질별 타일 크기 (m) */
    static double tileMeters(String kind) {
        return switch (kind) {
            case MapData.KIND_WOOD, MapData.KIND_METAL -> 2.0;
            case MapData.KIND_CONCRETE, MapData.KIND_BOX -> 2.4;
            default -> 2.5;
        };
    }

    private static final Map<String, BufferedImage> CACHE = new HashMap<>();

    private MaterialTextures() {
    }

    /** kind 재질의 타일 (한 변 = tileMeters · ppm px). 같은 크기면 다시 그리지 않는다 */
    static synchronized BufferedImage tile(String kind, double ppm) {
        String k = normalize(kind);
        int size = Math.max(16, (int) Math.round(tileMeters(k) * ppm));
        String key = k + "@" + size;
        BufferedImage img = CACHE.get(key);
        if (img == null) {
            CACHE.keySet().removeIf(old -> old.startsWith(k + "@")); // 예전 배율 것은 버림
            img = draw(k, size);
            CACHE.put(key, img);
        }
        return img;
    }

    /** 모르는 재질 이름은 바위로 */
    static String normalize(String kind) {
        if (kind == null) return MapData.KIND_ROCK;
        return switch (kind) {
            case MapData.KIND_CONCRETE, MapData.KIND_WOOD, MapData.KIND_METAL, MapData.KIND_BOX, MapData.KIND_ICE -> kind;
            default -> MapData.KIND_ROCK;
        };
    }

    private static BufferedImage draw(String kind, int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        double m = tileMeters(kind);
        double s = size / m;
        g.scale(s, s);
        switch (kind) {
            case MapData.KIND_CONCRETE -> concrete(g, m);
            case MapData.KIND_WOOD -> wood(g, m);
            case MapData.KIND_METAL -> metal(g, m);
            case MapData.KIND_BOX -> boxes(g, m);
            case MapData.KIND_ICE -> ice(g, m);
            default -> rock(g, m);
        }
        g.dispose();
        return img;
    }

    /** 타일 경계에 걸친 도형을 반대편에도 그려서 이음매가 안 보이게 */
    private interface Stamp {
        void at(double dx, double dy);
    }

    private static void wrap(double m, Stamp s) {
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) s.at(i * m, j * m);
        }
    }

    // ------------------------------------------------------------------

    private static void rock(Graphics2D g, double m) {
        g.setColor(new Color(0x3b3430));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        Random r = new Random(3);
        // 얼룩
        for (int i = 0; i < 80; i++) {
            int v = r.nextInt(24) - 12;
            Color c = new Color(0x3b + v, 0x34 + v, 0x30 + v + r.nextInt(5));
            double x = r.nextDouble() * m, y = r.nextDouble() * m, rr = 0.06 + r.nextDouble() * 0.28;
            g.setColor(c);
            wrap(m, (dx, dy) -> g.fill(new Ellipse2D.Double(x + dx - rr, y + dy - rr * 0.6, rr * 2, rr * 1.2)));
        }
        // 비스듬한 지층 (어두운 띠)
        g.setStroke(new BasicStroke(0.05f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int k = 0; k < 4; k++) {
            double y0 = k * m / 4 + r.nextDouble() * 0.2;
            Path2D band = new Path2D.Double();
            band.moveTo(0, y0);
            for (int i = 1; i <= 10; i++) band.lineTo(m * i / 10.0, y0 + Math.sin(i * 0.9 + k) * 0.05 + i * 0.012);
            g.setColor(new Color(0x2e2825));
            wrap(m, (dx, dy) -> g.draw(band.createTransformedShape(java.awt.geom.AffineTransform.getTranslateInstance(dx, dy))));
        }
        // 작은 자갈 (밝은 점)
        for (int i = 0; i < 60; i++) {
            double x = r.nextDouble() * m, y = r.nextDouble() * m, rr = 0.012 + r.nextDouble() * 0.03;
            g.setColor(new Color(0x2a2420));
            g.fill(new Ellipse2D.Double(x - rr, y - rr * 0.7, rr * 2, rr * 1.7));
            g.setColor(new Color(0x544a42));
            g.fill(new Ellipse2D.Double(x - rr, y - rr, rr * 2, rr * 1.6));
            g.setColor(new Color(0x6c6056));
            g.fill(new Ellipse2D.Double(x - rr * 0.7, y - rr * 0.85, rr, rr * 0.7));
        }
        // 금
        g.setStroke(new BasicStroke(0.018f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 10; i++) {
            double x = r.nextDouble() * m, y = r.nextDouble() * m;
            Path2D crack = new Path2D.Double();
            crack.moveTo(x, y);
            for (int k = 0; k < 4; k++) {
                x += r.nextDouble() * 0.24 - 0.12;
                y += r.nextDouble() * 0.16 + 0.04;
                crack.lineTo(x, y);
            }
            g.setColor(new Color(0x1d1916));
            Path2D c = crack;
            wrap(m, (dx, dy) -> g.draw(c.createTransformedShape(java.awt.geom.AffineTransform.getTranslateInstance(dx, dy))));
        }
    }

    private static void concrete(Graphics2D g, double m) {
        g.setColor(new Color(0x2e3033));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        Random r = new Random(5);
        double bw = 0.6, bh = 0.3, gap = 0.025;
        int rows = (int) Math.round(m / bh), cols = (int) Math.round(m / bw);
        for (int row = 0; row < rows; row++) {
            double off = (row % 2) * bw / 2;
            for (int col = -1; col < cols; col++) {
                double x = col * bw + off, y = row * bh;
                boolean brick = r.nextInt(9) == 0;
                int v = r.nextInt(14) - 7;
                Color c = brick ? new Color(0x5a3328 + 0x010101 * Math.max(0, v))
                        : new Color(0x43 + v, 0x46 + v, 0x4a + v);
                RoundRectangle2D block = new RoundRectangle2D.Double(x + gap / 2, y + gap / 2, bw - gap, bh - gap, 0.03, 0.03);
                g.setColor(c);
                wrap(m, (dx, dy) -> g.fill(new Rectangle2D.Double(block.getX() + dx, block.getY() + dy, block.getWidth(), block.getHeight())));
                // 블록 윗면 밝게, 아랫면 어둡게 (입체)
                g.setColor(new Color(255, 255, 255, 22));
                g.fill(new Rectangle2D.Double(x + gap / 2, y + gap / 2, bw - gap, 0.03));
                g.setColor(new Color(0, 0, 0, 40));
                g.fill(new Rectangle2D.Double(x + gap / 2, y + bh - gap / 2 - 0.035, bw - gap, 0.035));
                // 콘크리트 기포
                g.setColor(new Color(0, 0, 0, 50));
                for (int k = 0; k < 5; k++) {
                    double px = x + 0.05 + r.nextDouble() * (bw - 0.1), py = y + 0.05 + r.nextDouble() * (bh - 0.1);
                    g.fill(new Ellipse2D.Double(px, py, 0.015, 0.015));
                }
            }
        }
        // 물 흘러내린 얼룩 (세로)
        for (int i = 0; i < 6; i++) {
            double x = r.nextDouble() * m, y = r.nextDouble() * m, len = 0.4 + r.nextDouble() * 0.9;
            g.setPaint(new GradientPaint((float) x, (float) y, new Color(20, 24, 20, 90), (float) x, (float) (y + len), new Color(20, 24, 20, 0)));
            g.fill(new Rectangle2D.Double(x, y, 0.05 + r.nextDouble() * 0.06, len));
        }
        // 금
        g.setStroke(new BasicStroke(0.014f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0x1b1c1e));
        for (int i = 0; i < 5; i++) {
            double x = r.nextDouble() * m, y = r.nextDouble() * m;
            Path2D crack = new Path2D.Double();
            crack.moveTo(x, y);
            for (int k = 0; k < 5; k++) {
                x += r.nextDouble() * 0.16 - 0.08;
                y += 0.05 + r.nextDouble() * 0.08;
                crack.lineTo(x, y);
            }
            g.draw(crack);
        }
    }

    private static void wood(Graphics2D g, double m) {
        Random r = new Random(9);
        double ph = 0.25, pl = 1.0;
        int rows = (int) Math.round(m / ph);
        g.setColor(new Color(0x1c120b));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        for (int row = 0; row < rows; row++) {
            double off = (row * 0.37) % pl;
            for (int k = -1; k < (int) (m / pl) + 1; k++) {
                double x = k * pl + off, y = row * ph;
                int v = r.nextInt(22) - 11;
                Color base = new Color(0x6a + v, 0x46 + v, 0x2a + v / 2);
                Rectangle2D plank = new Rectangle2D.Double(x + 0.012, y + 0.012, pl - 0.024, ph - 0.024);
                g.setColor(base);
                wrap(m, (dx, dy) -> g.fill(new Rectangle2D.Double(plank.getX() + dx, plank.getY() + dy, plank.getWidth(), plank.getHeight())));
                // 나뭇결 (물결치는 가는 선)
                g.setStroke(new BasicStroke(0.008f));
                for (int l = 0; l < 4; l++) {
                    double gy = y + 0.04 + l * 0.05 + r.nextDouble() * 0.02;
                    Path2D grain = new Path2D.Double();
                    grain.moveTo(x + 0.02, gy);
                    for (int i = 1; i <= 8; i++) grain.lineTo(x + 0.02 + (pl - 0.04) * i / 8, gy + Math.sin(i * 1.1 + l + row) * 0.008);
                    g.setColor(new Color(0x4a, 0x2e, 0x1a, 150));
                    wrap(m, (dx, dy) -> g.draw(grain.createTransformedShape(java.awt.geom.AffineTransform.getTranslateInstance(dx, dy))));
                }
                // 옹이
                if (r.nextInt(3) == 0) {
                    double kx = x + 0.15 + r.nextDouble() * (pl - 0.3), ky = y + ph / 2;
                    g.setColor(new Color(0x3a2414));
                    wrap(m, (dx, dy) -> g.fill(new Ellipse2D.Double(kx + dx - 0.035, ky + dy - 0.022, 0.07, 0.044)));
                }
                // 판자 윗변 밝게
                g.setColor(new Color(255, 220, 170, 30));
                wrap(m, (dx, dy) -> g.fill(new Rectangle2D.Double(plank.getX() + dx, plank.getY() + dy, plank.getWidth(), 0.025)));
                // 못 두 개 (판자 양 끝)
                for (double nx : new double[]{x + 0.06, x + pl - 0.06}) {
                    for (double ny : new double[]{y + 0.07, y + ph - 0.07}) {
                        wrap(m, (dx, dy) -> {
                            g.setColor(new Color(0x2a2a2c));
                            g.fill(new Ellipse2D.Double(nx + dx - 0.016, ny + dy - 0.016, 0.032, 0.032));
                            g.setColor(new Color(0x8a8a90));
                            g.fill(new Ellipse2D.Double(nx + dx - 0.009, ny + dy - 0.011, 0.012, 0.012));
                        });
                    }
                }
            }
        }
    }

    private static void metal(Graphics2D g, double m) {
        Random r = new Random(13);
        double plate = 1.0;
        int n = (int) Math.round(m / plate);
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double x = i * plate, y = j * plate;
                int v = r.nextInt(12) - 6;
                g.setColor(new Color(0x4b + v, 0x52 + v, 0x5a + v));
                g.fill(new Rectangle2D.Double(x, y, plate, plate));
                // 비스듬한 광택 줄
                for (int k = 0; k < 3; k++) {
                    double o = 0.15 + k * 0.3 + r.nextDouble() * 0.1;
                    Path2D sheen = new Path2D.Double();
                    sheen.moveTo(x + o, y);
                    sheen.lineTo(x + o + 0.08, y);
                    sheen.lineTo(x, y + o + 0.08);
                    sheen.lineTo(x, y + o);
                    sheen.closePath();
                    g.setColor(new Color(255, 255, 255, 14 + k * 4));
                    g.fill(sheen);
                }
                // 녹 (판 아래쪽)
                for (int k = 0; k < 3; k++) {
                    double rx = x + r.nextDouble() * plate, ry = y + plate - 0.05 - r.nextDouble() * 0.2;
                    g.setColor(new Color(0x7a, 0x40, 0x1e, 90));
                    g.fill(new Ellipse2D.Double(rx - 0.06, ry - 0.03, 0.12, 0.06 + r.nextDouble() * 0.12));
                }
                // 판 이음매
                g.setStroke(new BasicStroke(0.02f));
                g.setColor(new Color(0x24282c));
                g.draw(new Rectangle2D.Double(x + 0.01, y + 0.01, plate - 0.02, plate - 0.02));
                g.setStroke(new BasicStroke(0.01f));
                g.setColor(new Color(255, 255, 255, 40));
                g.draw(new Line2D.Double(x + 0.025, y + 0.025, x + plate - 0.025, y + 0.025));
                // 리벳
                for (int k = 0; k < 4; k++) {
                    double t = 0.1 + k * 0.8 / 3;
                    rivet(g, x + t * plate, y + 0.07);
                    rivet(g, x + t * plate, y + plate - 0.07);
                }
                rivet(g, x + 0.07, y + 0.5);
                rivet(g, x + plate - 0.07, y + 0.5);
            }
        }
    }

    static void rivet(Graphics2D g, double x, double y) {
        double rr = 0.026;
        g.setColor(new Color(0x23272b));
        g.fill(new Ellipse2D.Double(x - rr, y - rr + 0.006, rr * 2, rr * 2));
        g.setColor(new Color(0x7d858e));
        g.fill(new Ellipse2D.Double(x - rr, y - rr, rr * 2, rr * 2));
        g.setColor(new Color(0xc8d0d8));
        g.fill(new Ellipse2D.Double(x - rr * 0.5, y - rr * 0.6, rr * 0.7, rr * 0.6));
    }

    private static void boxes(Graphics2D g, double m) {
        Random r = new Random(21);
        double bw = 0.8, bh = 0.4;
        int rows = (int) Math.round(m / bh);
        g.setColor(new Color(0x2a1e12));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        for (int row = 0; row < rows; row++) {
            double off = (row % 2) * 0.4 + (row % 3) * 0.13;
            for (int k = -1; k < (int) (m / bw) + 1; k++) {
                double x = k * bw + off, y = row * bh;
                double ww = bw - 0.04 - r.nextDouble() * 0.06;
                int v = r.nextInt(20) - 10;
                Color c = new Color(0x9a + v, 0x74 + v, 0x46 + v / 2);
                double fx = x + 0.02, fy = y + 0.02, fh = bh - 0.03;
                wrap(m, (dx, dy) -> {
                    g.setColor(c);
                    g.fill(new Rectangle2D.Double(fx + dx, fy + dy, ww, fh));
                    // 골판지 결 (세로 잔줄)
                    g.setColor(new Color(0, 0, 0, 22));
                    g.setStroke(new BasicStroke(0.006f));
                    for (double lx = fx + 0.03; lx < fx + ww - 0.01; lx += 0.035) {
                        g.draw(new Line2D.Double(lx + dx, fy + dy + 0.01, lx + dx, fy + dy + fh - 0.01));
                    }
                    // 뚜껑 접힌 선
                    g.setColor(new Color(0, 0, 0, 60));
                    g.setStroke(new BasicStroke(0.012f));
                    g.draw(new Line2D.Double(fx + dx, fy + dy + 0.07, fx + dx + ww, fy + dy + 0.07));
                    // 포장 테이프 (가운데 세로 띠)
                    g.setColor(new Color(0xc8a868));
                    g.fill(new Rectangle2D.Double(fx + dx + ww / 2 - 0.045, fy + dy, 0.09, 0.16));
                    g.setColor(new Color(255, 255, 255, 50));
                    g.fill(new Rectangle2D.Double(fx + dx + ww / 2 - 0.045, fy + dy, 0.02, 0.16));
                    // 아랫변 그늘
                    g.setColor(new Color(0, 0, 0, 55));
                    g.fill(new Rectangle2D.Double(fx + dx, fy + dy + fh - 0.04, ww, 0.04));
                });
                // 피자 도장 (빨간 원 + 조각) 또는 화살표 표시
                int mark = r.nextInt(4);
                double mx = fx + 0.12 + r.nextDouble() * (ww - 0.45), my = fy + 0.2;
                wrap(m, (dx, dy) -> {
                    if (mark == 0) {
                        g.setColor(new Color(0x9a2a20));
                        g.setStroke(new BasicStroke(0.018f));
                        g.draw(new Ellipse2D.Double(mx + dx, my + dy - 0.06, 0.12, 0.12));
                        Path2D slice = new Path2D.Double();
                        slice.moveTo(mx + dx + 0.06, my + dy);
                        slice.lineTo(mx + dx + 0.105, my + dy - 0.04);
                        slice.lineTo(mx + dx + 0.105, my + dy + 0.03);
                        slice.closePath();
                        g.fill(slice);
                    } else if (mark == 1) {
                        g.setColor(new Color(0x3a2a1a));
                        g.setStroke(new BasicStroke(0.014f));
                        g.draw(new Line2D.Double(mx + dx + 0.04, my + dy + 0.06, mx + dx + 0.04, my + dy - 0.06));
                        g.draw(new Line2D.Double(mx + dx + 0.04, my + dy - 0.06, mx + dx + 0.01, my + dy - 0.03));
                        g.draw(new Line2D.Double(mx + dx + 0.04, my + dy - 0.06, mx + dx + 0.07, my + dy - 0.03));
                    }
                });
            }
        }
    }

    private static void ice(Graphics2D g, double m) {
        g.setColor(new Color(0x6f8fa8));
        g.fill(new Rectangle2D.Double(0, 0, m, m));
        Random r = new Random(31);
        for (int i = 0; i < 50; i++) {
            double x = r.nextDouble() * m, y = r.nextDouble() * m, rr = 0.1 + r.nextDouble() * 0.35;
            int v = r.nextInt(30) - 15;
            Color c = new Color(0x6f + v, 0x8f + v, Math.min(255, 0xa8 + v), 140);
            g.setColor(c);
            wrap(m, (dx, dy) -> g.fill(new Ellipse2D.Double(x + dx - rr, y + dy - rr * 0.5, rr * 2, rr)));
        }
        g.setStroke(new BasicStroke(0.012f));
        g.setColor(new Color(235, 245, 255, 150));
        for (int i = 0; i < 12; i++) {
            double x = r.nextDouble() * m, y = r.nextDouble() * m;
            double a = r.nextDouble() * Math.PI;
            g.draw(new Line2D.Double(x, y, x + Math.cos(a) * 0.4, y + Math.sin(a) * 0.4));
        }
    }
}
