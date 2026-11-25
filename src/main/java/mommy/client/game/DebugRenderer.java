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
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 개발용 간단 그리기: 지형, 체크포인트, 몸 충돌 상자, 망치(자루 + 머리), 망치 목표(커서).
 * GameSandbox 화면과 테스트의 PNG 저장에 쓴다. 정식 게임 화면은 연출·UI팀이 그린다.
 * (충돌 상자 크기 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 담당: 게임플레이팀(조작)
 */
final class DebugRenderer {

    private static final Color BG = new Color(18, 16, 22);
    private static final Color TERRAIN = new Color(92, 74, 62);
    private static final Color TERRAIN_EDGE = new Color(140, 112, 90);
    private static final Color CHECK = new Color(255, 200, 80);
    private static final Color BODY = new Color(196, 120, 70);
    private static final Color HAMMER = new Color(170, 200, 230);
    private static final Color CURSOR = new Color(255, 255, 255, 150);

    private DebugRenderer() {
    }

    /** 카메라 기준으로 화면 하나를 그린다 (GameSandbox). target 은 망치 목표(월드 m), 없으면 null */
    static void drawScene(Graphics2D g, MapData map, PlayerState me, CameraView cam, int w, int h,
                          Point2D target) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        if (map == null || cam == null) return;
        AffineTransform world = cam.worldToScreen(w, h);
        drawMap(g, map, world, cam.pixelsPerMeter());
        if (me != null) drawPlayer(g, me, world, cam.pixelsPerMeter(), BODY);
        if (target != null) {
            // 원본 Cursor 스프라이트처럼 "망치 쥔 점 + 마우스" 자리에 동그라미
            Point2D c = world.transform(target, null);
            double r = 0.15 * cam.pixelsPerMeter();
            g.setColor(CURSOR);
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(c.getX() - r, c.getY() - r, 2 * r, 2 * r));
        }
    }

    static void drawScene(Graphics2D g, MapData map, PlayerState me, CameraView cam, int w, int h) {
        drawScene(g, map, me, cam, w, h, null);
    }

    /** 화면 왼쪽 위 글자 정보 (변환 없이 화면 좌표로 그린다) */
    static void drawHud(Graphics2D g, ClimbView view, long elapsedSec) {
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        g.setColor(Color.WHITE);
        g.drawString("마우스: 망치  |  F8 손맛 조정  F9 다음 체크포인트  F10 시작 위치  R 처음부터  Esc 끝", 12, 22);
        PlayerState s = view.getLocalState();
        if (s == null) return;
        g.drawString(String.format("높이 %.1f m   체크포인트 %d/%d   %d:%02d%s",
                s.y(), view.getReachedCheckpoint(), GameConfig.SUMMIT_INDEX, elapsedSec / 60, elapsedSec % 60,
                view.isAtSummit() ? "   정상 도착!" : ""), 12, 42);
    }

    /** 맵 전체를 한 장으로 (테스트 PNG). trail 은 지나간 자리, 마지막 상태는 진하게 */
    static BufferedImage overview(MapData map, List<PlayerState> trail, double ppm) {
        return region(map, trail, ppm, 0, 0, map.width(), map.height());
    }

    /** 맵의 일부 (x0, y0) ~ (x1, y1) m 만 그린다 (테스트 PNG) */
    static BufferedImage region(MapData map, List<PlayerState> trail, double ppm,
                                double x0, double y0, double x1, double y1) {
        int w = (int) Math.ceil((x1 - x0) * ppm), h = (int) Math.ceil((y1 - y0) * ppm);
        BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(BG);
            g.fillRect(0, 0, w, h);
            AffineTransform world = new AffineTransform();
            world.translate(0, h);
            world.scale(ppm, -ppm);
            world.translate(-x0, -y0);
            drawMap(g, map, world, ppm);
            // 1 m 눈금 (5 m 마다 진하게)
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(9, (int) Math.min(14, ppm * 0.45))));
            for (int y = (int) Math.floor(y0); y <= y1; y++) {
                Point2D p = world.transform(new Point2D.Double(x0, y), null);
                g.setColor(y % 5 == 0 ? new Color(255, 255, 255, 70) : new Color(255, 255, 255, 18));
                g.draw(new Line2D.Double(0, p.getY(), w, p.getY()));
                if (y % 5 == 0) g.drawString(y + "m", 2, (float) p.getY() - 2);
            }
            if (trail != null) {
                int n = trail.size();
                for (int i = 0; i < n; i += Math.max(1, n / 300)) {
                    PlayerState s = trail.get(i);
                    Point2D c = world.transform(new Point2D.Double(s.x(), s.y()), null);
                    g.setColor(new Color(120, 220, 255, 90));
                    g.fill(new Ellipse2D.Double(c.getX() - 2, c.getY() - 2, 4, 4));
                    Point2D hd = world.transform(new Point2D.Double(s.hammerHeadX(), s.hammerHeadY()), null);
                    g.setColor(new Color(255, 160, 220, 60));
                    g.fill(new Ellipse2D.Double(hd.getX() - 1.5, hd.getY() - 1.5, 3, 3));
                }
                if (n > 0) drawPlayer(g, trail.get(n - 1), world, ppm, BODY);
            }
        } finally {
            g.dispose();
        }
        return img;
    }

    private static void drawMap(Graphics2D g, MapData map, AffineTransform world, double ppm) {
        for (Shape s : map.terrain()) {
            Shape sc = world.createTransformedShape(s);
            g.setColor(TERRAIN);
            g.fill(sc);
            g.setColor(TERRAIN_EDGE);
            g.setStroke(new BasicStroke(1f));
            g.draw(sc);
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(10, (int) Math.min(16, ppm * 0.4))));
        for (MapData.Checkpoint cp : map.checkpoints()) {
            Point2D foot = world.transform(new Point2D.Double(cp.x(), cp.y() + GameConfig.BODY_BOTTOM), null);
            Point2D top = world.transform(new Point2D.Double(cp.x(), cp.y() + 1.0), null);
            g.setColor(CHECK);
            g.setStroke(new BasicStroke(2f));
            g.draw(new Line2D.Double(foot, top));
            Path2D.Double flag = new Path2D.Double();
            flag.moveTo(top.getX(), top.getY());
            flag.lineTo(top.getX() + 0.7 * ppm, top.getY() + 0.25 * ppm);
            flag.lineTo(top.getX(), top.getY() + 0.5 * ppm);
            flag.closePath();
            g.fill(flag);
            g.drawString(cp.index() + " " + cp.label(), (float) top.getX() + 4, (float) top.getY() - 4);
        }
    }

    /**
     * 몸 충돌 상자(BODY_*), 망치 쥔 점(기준점 위 20 px), 자루(쥔 점 → 머리), 머리(8 x 8 px 둥근 사각형).
     * 몸은 회전하지 않는다(원본과 같음).
     */
    static void drawPlayer(Graphics2D g, PlayerState s, AffineTransform world, double ppm, Color bodyColor) {
        Shape box = world.createTransformedShape(new Rectangle2D.Double(
                s.x() + GameConfig.BODY_LEFT, s.y() + GameConfig.BODY_BOTTOM,
                GameConfig.BODY_RIGHT - GameConfig.BODY_LEFT, GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM));
        g.setColor(bodyColor);
        g.fill(box);
        g.setColor(bodyColor.brighter());
        g.setStroke(new BasicStroke(1.5f));
        g.draw(box);
        // 기준점(PLAYER X, Y) 표시
        Point2D c = world.transform(new Point2D.Double(s.x(), s.y()), null);
        g.setColor(Color.BLACK);
        g.fill(new Ellipse2D.Double(c.getX() - 2, c.getY() - 2, 4, 4));

        Point2D pivot = world.transform(new Point2D.Double(s.x(), s.y() + GameConfig.HAMMER_PIVOT_DY), null);
        Point2D hd = world.transform(new Point2D.Double(s.hammerHeadX(), s.hammerHeadY()), null);
        g.setColor(HAMMER);
        g.setStroke(new BasicStroke((float) Math.max(2, ppm * 0.05)));
        g.draw(new Line2D.Double(pivot, hd));
        double hr = GameConfig.HAMMER_HEAD_RADIUS * ppm;
        g.fill(new RoundRectangle2D.Double(hd.getX() - hr, hd.getY() - hr, 2 * hr, 2 * hr, hr, hr));
    }
}
