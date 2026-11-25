package mommy.client.game;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.RouteStep;

/**
 * 등반 봇 결과 그림 (테스트 전용, 창 없이 PNG). 지형, 의도한 길(노란 점), 봇이 지나간 몸 기준점(색 선: 시간에 따라
 * 파랑 → 빨강), 망치 머리(옅은 점), 떨어진 곳(빨간 X), 표시점(분홍 원)을 그린다. 좌표는 원본 px 를 m 로 바꿔 그린다.
 * 어려운 곳(MapData.HardZone)은 반투명 빨간 상자로 늘 그리고, 협동 장치는 {@link #devices} 로 그린다.
 *
 * 담당: 검증팀
 */
final class ClimbPlot {

    private static final Color BG = new Color(20, 18, 26);
    private static final Color TERRAIN = new Color(104, 90, 80);
    private static final Color EDGE = new Color(170, 150, 130);

    private final MapData map;
    private final BufferedImage img;
    private final Graphics2D g;
    private final AffineTransform world;
    private final double ppm;

    /** 맵의 (x0, y0) ~ (x1, y1) m 영역을 1 m = ppm 픽셀로 */
    ClimbPlot(MapData map, double x0, double y0, double x1, double y1, double ppm) {
        this.map = map;
        this.ppm = ppm;
        int w = (int) Math.round((x1 - x0) * ppm), h = (int) Math.round((y1 - y0) * ppm);
        img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        world = new AffineTransform();
        world.scale(ppm, -ppm);
        world.translate(-x0, -y1);
        g.setTransform(world);
        g.setStroke(new BasicStroke((float) (1.0 / ppm)));
        for (int gx = (int) Math.floor(x0); gx <= x1; gx++) {
            g.setColor(gx % 5 == 0 ? new Color(255, 255, 255, 36) : new Color(255, 255, 255, 12));
            g.draw(new Line2D.Double(gx, y0, gx, y1));
        }
        for (int gy = (int) Math.floor(y0); gy <= y1; gy++) {
            g.setColor(gy % 5 == 0 ? new Color(255, 255, 255, 36) : new Color(255, 255, 255, 12));
            g.draw(new Line2D.Double(x0, gy, x1, gy));
        }
        g.setColor(new Color(255, 40, 40, 40));
        for (MapData.HardZone z : map.hardZones()) g.fill(z.area());
        for (Shape s : map.terrain()) {
            g.setColor(TERRAIN);
            g.fill(s);
            g.setColor(EDGE);
            g.draw(s);
        }
    }

    /**
     * 협동 장치: 지금 상태 모양(on 에 든 장치는 켜짐, 나머지는 꺼짐)은 주황으로 칠하고, 다른 상태 모양은 초록 점선.
     * 버튼(노랑)·발판(하늘색) 칸도 그린다.
     */
    ClimbPlot devices(String... on) {
        List<String> onIds = on == null ? List.of() : Arrays.asList(on);
        BasicStroke dash = new BasicStroke((float) (1.5 / ppm), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10,
                new float[] {(float) (4 / ppm), (float) (3 / ppm)}, 0);
        for (MapData.Device d : map.devices()) {
            boolean isOn = onIds.contains(d.id());
            Shape now = isOn ? d.onShape() : d.offShape(), other = isOn ? d.offShape() : d.onShape();
            if (now != null) {
                g.setColor(new Color(230, 130, 40, 200));
                g.fill(now);
            }
            if (other != null) {
                g.setStroke(dash);
                g.setColor(new Color(90, 220, 120, 200));
                g.draw(other);
            }
        }
        for (MapData.Trigger t : map.triggers()) {
            g.setColor(MapData.TRIGGER_BUTTON.equals(t.kind()) ? new Color(255, 220, 0, 150) : new Color(120, 200, 255, 150));
            g.fill(t.area());
        }
        return this;
    }

    /** 의도한 길: 노란 점과 번호 */
    ClimbPlot route(List<RouteStep> route) {
        g.setColor(new Color(255, 220, 60, 150));
        double r = 0.07;
        for (RouteStep s : route) {
            g.fill(new Ellipse2D.Double(s.x() - r, s.y() - r, 2 * r, 2 * r));
            if (s.hasHook()) {
                g.setColor(new Color(255, 90, 90, 160));
                g.fill(new Ellipse2D.Double(s.hookX() - r, s.hookY() - r, 2 * r, 2 * r));
                g.setColor(new Color(255, 220, 60, 150));
            }
        }
        if (ppm >= 20) {
            AffineTransform keep = g.getTransform();
            g.setTransform(new AffineTransform());
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            for (RouteStep s : route) {
                double[] p = toPixel(s.x(), s.y());
                g.drawString(String.valueOf(s.index()), (float) p[0] + 4, (float) p[1] - 4);
            }
            g.setTransform(keep);
        }
        return this;
    }

    /** 지나간 자리 {몸 x, 몸 y, 망치 x, 망치 y} (px). 망치는 every 프레임마다 점 */
    ClimbPlot trail(List<double[]> trail, int hammerEvery) {
        if (trail == null || trail.isEmpty()) return this;
        g.setStroke(new BasicStroke((float) (1.6 / ppm)));
        int n = trail.size();
        for (int i = 1; i < n; i++) {
            double[] a = trail.get(i - 1), b = trail.get(i);
            float t = (float) i / n;
            g.setColor(Color.getHSBColor(0.62f - 0.62f * t, 0.85f, 1f));
            g.draw(new Line2D.Double(a[0] / ClimbBot.PX, a[1] / ClimbBot.PX, b[0] / ClimbBot.PX, b[1] / ClimbBot.PX));
        }
        if (hammerEvery > 0) {
            g.setColor(new Color(200, 230, 255, 70));
            double r = 0.05;
            for (int i = 0; i < n; i += hammerEvery) {
                double[] a = trail.get(i);
                g.fill(new Ellipse2D.Double(a[2] / ClimbBot.PX - r, a[3] / ClimbBot.PX - r, 2 * r, 2 * r));
            }
        }
        return this;
    }

    /** 표시: 떨어진 곳 등 (m) */
    ClimbPlot mark(double x, double y, Color c, double radius) {
        g.setStroke(new BasicStroke((float) (2.0 / ppm)));
        g.setColor(c);
        g.draw(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
        return this;
    }

    /** 몸 상자 (m) */
    ClimbPlot body(double x, double y, Color c) {
        g.setStroke(new BasicStroke((float) (1.5 / ppm)));
        g.setColor(c);
        g.draw(new Rectangle2D.Double(x + TerrainCollider.BODY_L / ClimbBot.PX, y + TerrainCollider.BODY_B / ClimbBot.PX,
                (TerrainCollider.BODY_R - TerrainCollider.BODY_L) / ClimbBot.PX,
                (TerrainCollider.BODY_T - TerrainCollider.BODY_B) / ClimbBot.PX));
        return this;
    }

    /** 화면 위쪽 글자 */
    ClimbPlot caption(String text, int line) {
        AffineTransform keep = g.getTransform();
        g.setTransform(new AffineTransform());
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        g.setColor(Color.BLACK);
        g.drawString(text, 9, 19 + line * 18);
        g.setColor(Color.WHITE);
        g.drawString(text, 8, 18 + line * 18);
        g.setTransform(keep);
        return this;
    }

    private double[] toPixel(double x, double y) {
        double[] p = {x, y};
        world.transform(p, 0, p, 0, 1);
        return p;
    }

    void save(String name) {
        try {
            File dir = new File("build/climb");
            dir.mkdirs();
            ImageIO.write(img, "png", new File(dir, name + ".png"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
