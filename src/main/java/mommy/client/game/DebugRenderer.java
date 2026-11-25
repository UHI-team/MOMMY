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
import java.awt.image.BufferedImage;
import java.util.List;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 개발용 간단 그리기: 지형, 체크포인트, 항아리, 망치.
 * GameSandbox 화면과 테스트의 PNG 저장에 쓴다. 정식 게임 화면은 연출·UI팀이 그린다.
 *
 * 담당: 게임플레이팀
 */
final class DebugRenderer {

    private static final Color BG = new Color(18, 16, 22);
    private static final Color TERRAIN = new Color(92, 74, 62);
    private static final Color TERRAIN_EDGE = new Color(140, 112, 90);
    private static final Color CHECK = new Color(255, 200, 80);
    private static final Color POT = new Color(196, 120, 70);
    private static final Color HAMMER = new Color(170, 200, 230);

    private DebugRenderer() {
    }

    /** 카메라 기준으로 화면 하나를 그린다 (GameSandbox) */
    static void drawScene(Graphics2D g, MapData map, PlayerState me, CameraView cam, int w, int h) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        if (map == null || cam == null) return;
        AffineTransform world = cam.worldToScreen(w, h);
        drawMap(g, map, world, cam.pixelsPerMeter());
        if (me != null) drawPlayer(g, me, world, cam.pixelsPerMeter(), POT);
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
        int w = (int) Math.ceil(map.width() * ppm), h = (int) Math.ceil(map.height() * ppm);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(BG);
            g.fillRect(0, 0, w, h);
            AffineTransform world = new AffineTransform();
            world.translate(0, h);
            world.scale(ppm, -ppm);
            drawMap(g, map, world, ppm);
            // 1 m 눈금 (5 m 마다 진하게)
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(9, (int) (ppm * 0.45))));
            for (int y = 0; y <= map.height(); y++) {
                Point2D p = world.transform(new Point2D.Double(0, y), null);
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
                }
                if (n > 0) drawPlayer(g, trail.get(n - 1), world, ppm, POT);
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
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(10, (int) (ppm * 0.4))));
        for (MapData.Checkpoint cp : map.checkpoints()) {
            Point2D foot = world.transform(new Point2D.Double(cp.x(), cp.y() - GameConfig.POT_RADIUS), null);
            Point2D top = world.transform(new Point2D.Double(cp.x(), cp.y() + 1.6), null);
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

    /** 항아리(원 + 바닥판)와 망치(자루 + 머리) */
    static void drawPlayer(Graphics2D g, PlayerState s, AffineTransform world, double ppm, Color potColor) {
        double r = GameConfig.POT_RADIUS;
        AffineTransform body = new AffineTransform(world);
        body.translate(s.x(), s.y());
        body.rotate(s.bodyAngle());
        Path2D.Double base = new Path2D.Double();
        base.moveTo(-0.28, -r);
        base.lineTo(0.28, -r);
        base.lineTo(0.38, -0.32);
        base.lineTo(-0.38, -0.32);
        base.closePath();
        g.setColor(potColor);
        g.fill(body.createTransformedShape(new Ellipse2D.Double(-r, -r, 2 * r, 2 * r)));
        g.fill(body.createTransformedShape(base));
        g.setColor(potColor.darker());
        g.setStroke(new BasicStroke(2f));
        g.draw(body.createTransformedShape(new Line2D.Double(-0.45, 0.2, 0.45, 0.2))); // 항아리 입구 선
        Point2D c = world.transform(new Point2D.Double(s.x(), s.y()), null);
        Point2D hd = world.transform(new Point2D.Double(s.hammerHeadX(), s.hammerHeadY()), null);
        g.setColor(HAMMER);
        g.setStroke(new BasicStroke((float) Math.max(2, ppm * 0.06)));
        g.draw(new Line2D.Double(c, hd));
        double hr = GameConfig.HAMMER_HEAD_RADIUS * ppm;
        g.fill(new Ellipse2D.Double(hd.getX() - hr, hd.getY() - hr, 2 * hr, 2 * hr));
    }
}
