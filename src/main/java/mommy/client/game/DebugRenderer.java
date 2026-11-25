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
import java.util.Set;
import java.util.function.Predicate;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 개발용 간단 그리기: 지형, 체크포인트, 몸 충돌 상자, 망치(자루 + 머리), 망치 목표(커서),
 * 12주차 협동 장치(지금 상태 모양은 칠하고 다른 상태 모양은 점선), 버튼·발판(누르는 중이면 초록), 어려운 구간(반투명 빨강).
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
    private static final Color GATE = new Color(200, 70, 60);
    private static final Color PLANK = new Color(90, 150, 210);
    private static final Color BUTTON = new Color(255, 150, 40);
    private static final Color PLATE = new Color(240, 220, 80);
    private static final Color PRESSED = new Color(80, 230, 120);
    private static final Color ZONE = new Color(255, 40, 40, 38);
    private static final Color ZONE_EDGE = new Color(255, 80, 80, 140);
    private static final BasicStroke DASH = new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10,
            new float[] {6, 4}, 0);

    /** 장치·스위치를 어떻게 그릴지: 켜진 장치, 누르는 장치, 어려운 구간 표시 여부 */
    record Look(Predicate<String> deviceOn, Set<String> pressed, boolean zones) {
        /** 모두 꺼짐, 누르는 것 없음, 어려운 구간 표시 */
        static final Look DEFAULT = new Look(id -> false, Set.of(), true);

        /** 게임 상태(ClimbView)대로 */
        static Look of(ClimbView view, boolean zones) {
            return new Look(view::isDeviceOn, view.pressedDevices(), zones);
        }
    }

    private DebugRenderer() {
    }

    /** 게임 상태(장치 켜짐·누르는 스위치 포함)대로 화면 하나를 그린다 (GameSandbox). target 은 망치 목표(월드 m) */
    static void drawScene(Graphics2D g, ClimbView view, int w, int h, Point2D target, boolean zones) {
        drawScene(g, view.getMap(), view.getLocalState(), view.getCamera(), w, h, target, Look.of(view, zones));
    }

    /** 카메라 기준으로 화면 하나를 그린다. target 은 망치 목표(월드 m), 없으면 null. 장치는 모두 꺼진 모양 */
    static void drawScene(Graphics2D g, MapData map, PlayerState me, CameraView cam, int w, int h,
                          Point2D target) {
        drawScene(g, map, me, cam, w, h, target, Look.DEFAULT);
    }

    static void drawScene(Graphics2D g, MapData map, PlayerState me, CameraView cam, int w, int h,
                          Point2D target, Look look) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        if (map == null || cam == null) return;
        AffineTransform world = cam.worldToScreen(w, h);
        drawMap(g, map, world, cam.pixelsPerMeter(), look);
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
        g.drawString("마우스: 망치  |  F8 손맛 조정  F9 다음 체크포인트  F10 시작 위치  F 장치 전부 켜기/끄기  "
                + "0~3 세이브 포인트로  R 처음부터  Esc 끝", 12, 22);
        PlayerState s = view.getLocalState();
        if (s == null) return;
        g.drawString(String.format("높이 %.1f m   체크포인트 %d/%d   %d:%02d%s",
                s.y(), view.getReachedCheckpoint(), GameConfig.SUMMIT_INDEX, elapsedSec / 60, elapsedSec % 60,
                view.isAtSummit() ? "   정상 도착!" : ""), 12, 42);
        MapData map = view.getMap();
        if (map != null && !map.devices().isEmpty()) {
            StringBuilder sb = new StringBuilder("장치 ");
            for (MapData.Device d : map.devices()) {
                sb.append(d.id()).append(view.isDeviceOn(d.id()) ? " 켜짐" : " 꺼짐")
                  .append(view.pressedDevices().contains(d.id()) ? "(누름)" : "").append("   ");
            }
            g.drawString(sb.toString(), 12, 62);
        }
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
            drawMap(g, map, world, ppm, Look.DEFAULT);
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

    private static void drawMap(Graphics2D g, MapData map, AffineTransform world, double ppm, Look look) {
        if (look.zones()) drawHardZones(g, map, world, ppm);
        for (Shape s : map.terrain()) {
            Shape sc = world.createTransformedShape(s);
            g.setColor(TERRAIN);
            g.fill(sc);
            g.setColor(TERRAIN_EDGE);
            g.setStroke(new BasicStroke(1f));
            g.draw(sc);
        }
        drawDevices(g, map, world, ppm, look);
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

    /** 어려운 구간: 반투명 빨강 + "어려운 구간 → 세이브 N" + 떨어짐 선(세이브 포인트 y − 1.5 m) 점선 */
    private static void drawHardZones(Graphics2D g, MapData map, AffineTransform world, double ppm) {
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(10, (int) Math.min(14, ppm * 0.35))));
        for (MapData.HardZone z : map.hardZones()) {
            if (z == null || z.area() == null) continue;
            Shape sc = world.createTransformedShape(z.area());
            g.setColor(ZONE);
            g.fill(sc);
            g.setColor(ZONE_EDGE);
            g.setStroke(new BasicStroke(1f));
            g.draw(sc);
            double lineY = map.savePointY(z.savePoint()) - GameConfig.FALL_OUT_MARGIN_M;
            Point2D a = world.transform(new Point2D.Double(z.area().getMinX(), lineY), null);
            Point2D b = world.transform(new Point2D.Double(z.area().getMaxX(), lineY), null);
            g.setStroke(DASH);
            g.draw(new Line2D.Double(a, b));
            Point2D tl = world.transform(new Point2D.Double(z.area().getMinX(), z.area().getMaxY()), null);
            g.drawString("어려운 구간 → 세이브 " + z.savePoint(), (float) tl.getX() + 4, (float) tl.getY() + 14);
        }
    }

    /** 장치(지금 상태 모양은 칠하고, 다른 상태 모양은 점선)와 버튼·발판(누르는 중이면 초록) */
    private static void drawDevices(Graphics2D g, MapData map, AffineTransform world, double ppm, Look look) {
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(9, (int) Math.min(13, ppm * 0.3))));
        for (MapData.Device d : map.devices()) {
            if (d == null) continue;
            boolean on = look.deviceOn().test(d.id());
            Color c = MapData.DEVICE_GATE.equals(d.kind()) ? GATE : PLANK;
            Shape now = on ? d.onShape() : d.offShape();
            Shape other = on ? d.offShape() : d.onShape();
            if (other != null) {
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 150));
                g.setStroke(DASH);
                g.draw(world.createTransformedShape(other));
            }
            if (now != null) {
                Shape sc = world.createTransformedShape(now);
                g.setColor(c);
                g.fill(sc);
                g.setColor(c.brighter());
                g.setStroke(new BasicStroke(1.5f));
                g.draw(sc);
            }
            Shape label = now != null ? now : other;
            if (label != null) {
                Rectangle2D r = world.createTransformedShape(label).getBounds2D();
                g.setColor(Color.WHITE);
                g.drawString(d.id() + (on ? " 켜짐" : " 꺼짐"), (float) r.getMinX(), (float) r.getMinY() - 3);
            }
        }
        for (MapData.Trigger t : map.triggers()) {
            if (t == null || t.area() == null) continue;
            boolean down = look.pressed().contains(t.deviceId());
            Shape sc = world.createTransformedShape(t.area());
            Color c = down ? PRESSED : MapData.TRIGGER_BUTTON.equals(t.kind()) ? BUTTON : PLATE;
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 110));
            g.fill(sc);
            g.setColor(c);
            g.setStroke(new BasicStroke(1.5f));
            g.draw(sc);
            Rectangle2D r = sc.getBounds2D();
            g.drawString((MapData.TRIGGER_BUTTON.equals(t.kind()) ? "버튼 " : "발판 ") + t.deviceId(),
                    (float) r.getMinX(), (float) r.getMaxY() + 12);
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
