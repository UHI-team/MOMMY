package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbView;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 협동 장치(MapData.devices)와 그것을 켜는 버튼·발판(MapData.triggers)을 그린다 (12주차). GamePanel 이 EDT 에서만 쓴다.
 *
 *   GATE   문     : 쇠창살 셔터 + 위의 감개 상자 + 양옆 레일. 켜지면 셔터가 감개 상자 속으로 올라가고, 꺼지면 내려온다.
 *                   (가로로 긴 문은 왼쪽 상자 속으로 미끄러져 들어감)
 *   LIFT   승강판 : 줄무늬 철판 + 위쪽 들보에 매단 도르래 두 개 + 쇠사슬 + 반대편 밧줄 끝의 평형추.
 *                   켜지면 위 위치(onShape)로, 꺼지면 아래 위치(offShape)로 움직이고 도르래가 그만큼 돈다.
 *   BRIDGE 다리   : 받침 쪽(지형이 닿은 끝)의 기둥과 판자 두루마리. 켜지면 판자가 한 장씩 차례로 펼쳐지고 밧줄이 당겨진다.
 *   BUTTON 버튼   : 망치로 내려치는 큰 버섯 버튼. 가장 가까운 바닥·벽·천장을 찾아 그쪽에 붙인다. 눌리면 머리가 쑥 들어간다.
 *   PLATE  발판   : 바닥에 박힌 줄무늬 철판. 올라서면 내려간다.
 *
 * 충돌은 서버 상태가 바뀌는 순간 바로 바뀌지만(조작팀), 그림은 ANIM_MS 동안 미끄러지듯 움직인다.
 * 연결된 장치를 알기 쉽게: 장치마다 색(COLORS)과 모양 기호(●▲■◆)를 하나씩 정해서 장치·버튼·발판의 표시등을 같은 색으로 칠한다.
 * 표시등은 어둠을 덮은 뒤 한 번 더 그려서(paintLamps) 어둠 속에서도 보이고, 장치가 켜지거나 꺼지는 순간
 * 버튼·발판에서 장치까지 같은 색 점선으로 빛이 한 번 흐른다.
 *
 * 눌림 그림: 내 것은 ClimbView.pressedDevices(), 상대 것은 보간된 상대 위치로 직접 판정(망치 머리 / 몸 상자가 영역과 겹침).
 * 어려운 구간(HardZone)은 일부러 표시하지 않는다(맵 장식으로 분위기만 — 맵팀).
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class DevicePainter {

    /** 장치가 열리고 닫히는 그림 시간 (ms) */
    static final int ANIM_MS = 450;
    /** 버튼·발판이 눌리는 그림 시간 (ms) */
    static final int PRESS_MS = 110;
    /** 켜짐/꺼짐 순간 연결선 빛이 흐르는 시간 (ms) */
    static final int LINK_MS = 800;

    /** 장치 표시등 색 (장치 순서대로 돌려 씀) */
    static final Color[] COLORS = {new Color(0xf2b84b), new Color(0x4fd1e0), new Color(0xe05bd0),
            new Color(0x9be05b), new Color(0xf07848), new Color(0x9c8cf0)};

    private static final Color OUTLINE = new Color(0x161210);
    private static final Color IRON = new Color(0x3a3f46);
    private static final Color IRON_LIGHT = new Color(0x7a828c);
    private static final Color IRON_DARK = new Color(0x1c1f24);
    private static final Color RUST = new Color(0x7a4424);
    private static final Color WOOD = new Color(0x86653f);
    private static final Color WOOD_DARK = new Color(0x5a4228);
    private static final Color ROPE = new Color(0xc8a874);

    /** 진행값 애니메이션 하나 */
    private static final class Anim {
        boolean on;
        long changedAt;
        double from;
        long linkAt = -1;
    }

    /** 버튼·발판의 붙는 방향과 받침 자리 (맵마다 한 번 계산) */
    private record TriggerGeom(MapData.Trigger trigger, int index, double rot, double baseX, double baseY, double scale) {
    }

    /** 표시등 하나 (이번 프레임, 월드 좌표) */
    private record Lamp(double x, double y, Color color, int symbol, boolean on, String deviceId, boolean isDevice) {
    }

    private final Map<String, Anim> anims = new HashMap<>();
    private final Map<Integer, Anim> presses = new HashMap<>();
    private final List<Lamp> lamps = new ArrayList<>();

    private MapData cachedMap;
    private final Map<String, Integer> colorIndex = new HashMap<>();
    private final Map<String, Integer> triggerCount = new HashMap<>();
    private final List<TriggerGeom> triggerGeoms = new ArrayList<>();
    private final Map<String, Boolean> bridgeHingeLeft = new HashMap<>();
    /** 승강판마다 도르래 바퀴 가운데 높이 (천장이 낮으면 천장 바로 밑으로) */
    private final Map<String, Double> liftPulleyY = new HashMap<>();
    private final List<Rectangle2D> terrainBounds = new ArrayList<>();

    void clear() {
        anims.clear();
        presses.clear();
        lamps.clear();
    }

    /** 장치 id 의 표시등 색 */
    Color colorOf(String deviceId) {
        Integer i = colorIndex.get(deviceId);
        return COLORS[Math.floorMod(i == null ? 0 : i, COLORS.length)];
    }

    // ==================================================================
    // 상태
    // ==================================================================

    /** 장치 진행값 0(꺼짐) ~ 1(켜짐). 상태가 바뀌면 지금 값에서 새 목표로 ANIM_MS 동안 움직인다 */
    double progress(String id, boolean on, long now) {
        Anim a = anims.get(id);
        if (a == null) {
            a = new Anim();
            a.on = on;
            a.from = on ? 1 : 0;
            a.changedAt = now - ANIM_MS;
            anims.put(id, a);
        } else if (a.on != on) {
            a.from = value(a, now, ANIM_MS);
            a.on = on;
            a.changedAt = now;
            a.linkAt = now;
        }
        return value(a, now, ANIM_MS);
    }

    private static double value(Anim a, long now, int ms) {
        double t = Math.max(0, Math.min(1, (now - a.changedAt) / (double) ms));
        double e = t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2; // 천천히 출발·천천히 멈춤
        double target = a.on ? 1 : 0;
        return a.from + (target - a.from) * e;
    }

    private double pressAmount(int triggerIndex, boolean pressed, long now) {
        Anim a = presses.get(triggerIndex);
        if (a == null) {
            a = new Anim();
            a.on = pressed;
            a.from = pressed ? 1 : 0;
            a.changedAt = now - PRESS_MS;
            presses.put(triggerIndex, a);
        } else if (a.on != pressed) {
            a.from = value(a, now, PRESS_MS);
            a.on = pressed;
            a.changedAt = now;
        }
        return value(a, now, PRESS_MS);
    }

    /** 이 사람이 이 버튼·발판을 누르고 있는지 (그림용 판정: 버튼 = 망치 머리, 발판 = 몸 상자) */
    static boolean presses(MapData.Trigger t, PlayerState s) {
        if (s == null || t == null || t.area() == null) return false;
        Rectangle2D a = t.area();
        if (MapData.TRIGGER_PLATE.equals(t.kind())) {
            double x0 = s.x() + GameConfig.BODY_LEFT, x1 = s.x() + GameConfig.BODY_RIGHT;
            double y0 = s.y() + GameConfig.BODY_BOTTOM, y1 = s.y() + GameConfig.BODY_TOP;
            return a.intersects(x0, y0, x1 - x0, y1 - y0);
        }
        double r = GameConfig.HAMMER_HEAD_RADIUS;
        return a.intersects(s.hammerHeadX() - r, s.hammerHeadY() - r, r * 2, r * 2);
    }

    // ==================================================================
    // 맵 기하 (맵이 바뀔 때 한 번)
    // ==================================================================

    private void prepare(MapData map) {
        if (map == cachedMap) return;
        cachedMap = map;
        colorIndex.clear();
        triggerCount.clear();
        triggerGeoms.clear();
        bridgeHingeLeft.clear();
        liftPulleyY.clear();
        terrainBounds.clear();
        for (Shape s : map.terrain()) terrainBounds.add(s.getBounds2D());
        for (int i = 0; i < map.devices().size(); i++) colorIndex.put(map.devices().get(i).id(), i);
        for (MapData.Trigger t : map.triggers()) triggerCount.merge(t.deviceId(), 1, Integer::sum);
        for (int i = 0; i < map.triggers().size(); i++) triggerGeoms.add(geomOf(map, map.triggers().get(i), i));
        for (MapData.Device d : map.devices()) {
            if (MapData.DEVICE_LIFT.equals(d.kind())) liftPulleyY.put(d.id(), pulleyYFor(map, d));
        }
        for (MapData.Device d : map.devices()) {
            if (!MapData.DEVICE_BRIDGE.equals(d.kind())) continue;
            Shape s = d.onShape() != null ? d.onShape() : d.offShape();
            if (s == null) continue;
            Rectangle2D b = s.getBounds2D();
            boolean left = solid(map, b.getMinX() - 0.15, b.getCenterY()) || solid(map, b.getMinX() - 0.15, b.getCenterY() - 0.2);
            boolean right = solid(map, b.getMaxX() + 0.15, b.getCenterY()) || solid(map, b.getMaxX() + 0.15, b.getCenterY() - 0.2);
            boolean hingeLeft;
            if (left != right) {
                hingeLeft = left;
            } else {
                // 둘 다(또는 둘 다 아님)면 연결된 발판·버튼이 있는 쪽을 받침으로
                double tx = Double.NaN;
                for (MapData.Trigger t : map.triggers()) {
                    if (t.deviceId().equals(d.id())) tx = t.area().getCenterX();
                }
                hingeLeft = Double.isNaN(tx) || tx <= b.getCenterX();
            }
            bridgeHingeLeft.put(d.id(), hingeLeft);
        }
    }

    /** 평형추가 위 위치 판 오른쪽 끝에서 이만큼 바깥에 매달린다 (m) */
    static final double COUNTERWEIGHT_DX = 0.3;
    /** 도르래 들보가 위 위치 판보다 이만큼 위에 매달린다 (천장이 없을 때) */
    static final double PULLEY_ABOVE = 1.5;
    /** 바퀴 가운데에서 들보 윗면까지 (바퀴 반지름 0.17 + 걸쇠 0.07 + 들보 0.14) */
    static final double PULLEY_TOP_EXTRA = 0.38;

    /**
     * 승강판 도르래 바퀴 가운데 높이. 위 위치 판 위로 PULLEY_ABOVE 만큼이 기본이고, 들보 양 끝·가운데에서 위로 훑어
     * 천장(지형)이 그보다 낮으면 들보 윗면이 천장 아랫면에 닿도록 내린다 (들보가 천장 속으로 파고들어 보이지 않게).
     * 판과 너무 가까워지면(0.6 m) 그 이상은 내리지 않는다.
     */
    private double pulleyYFor(MapData map, MapData.Device d) {
        Rectangle2D off = d.offShape() != null ? d.offShape().getBounds2D() : d.onShape().getBounds2D();
        Rectangle2D on = d.onShape() != null ? d.onShape().getBounds2D() : off;
        double top = Math.max(off.getMaxY(), on.getMaxY());
        double want = top + PULLEY_ABOVE;
        double ceiling = Double.MAX_VALUE;
        double[] xs = {on.getMinX() + 0.15 - 0.45, on.getCenterX(), on.getMaxX() - 0.15 + 0.45, on.getMaxX() + COUNTERWEIGHT_DX};
        for (double x : xs) {
            for (double y = top + 0.05; y <= want + PULLEY_TOP_EXTRA + 0.05; y += 0.04) {
                if (solid(map, x, y)) {
                    ceiling = Math.min(ceiling, y);
                    break;
                }
            }
        }
        if (ceiling == Double.MAX_VALUE) return want;
        return Math.max(top + 0.6, Math.min(want, ceiling - PULLEY_TOP_EXTRA - 0.02));
    }

    /** 미리보기·확인용: 승강판 도르래 바퀴 가운데 높이 (맵 기하를 먼저 계산) */
    double pulleyY(MapData map, String deviceId) {
        prepare(map);
        Double y = liftPulleyY.get(deviceId);
        return y != null ? y : Double.NaN;
    }

    /** 지형 안인지 (경계 상자로 먼저 거름) */
    private boolean solid(MapData map, double x, double y) {
        List<Shape> ts = map.terrain();
        for (int i = 0; i < ts.size(); i++) {
            if (terrainBounds.get(i).contains(x, y) && ts.get(i).contains(x, y)) return true;
        }
        return false;
    }

    /**
     * 버튼·발판이 붙을 자리 찾기. 영역 가운데에서 아래·왼쪽·오른쪽·위로 1 m 까지 4 cm 씩 가 보며
     * 가장 먼저 닿는 지형 면에 붙인다 (못 찾으면 영역 아래쪽 바닥).
     */
    private TriggerGeom geomOf(MapData map, MapData.Trigger t, int index) {
        Rectangle2D a = t.area();
        double cx = a.getCenterX(), cy = a.getCenterY();
        double scale = Math.max(0.7, Math.min(1.5, Math.max(a.getWidth(), a.getHeight()) / 0.7));
        boolean plate = MapData.TRIGGER_PLATE.equals(t.kind());
        // 방향: 바닥(위를 봄, rot 0), 왼쪽 벽(오른쪽을 봄, -90°), 오른쪽 벽(왼쪽을 봄, +90°), 천장(아래를 봄, 180°)
        double[][] dirs = plate ? new double[][]{{0, -1, 0}} : new double[][]{{0, -1, 0}, {-1, 0, -Math.PI / 2}, {1, 0, Math.PI / 2}, {0, 1, Math.PI}};
        double best = Double.MAX_VALUE;
        double bx = cx, by = a.getMinY(), rot = 0;
        for (double[] d : dirs) {
            double start = d[1] != 0 ? a.getHeight() / 2 - 0.3 : a.getWidth() / 2 - 0.3;
            start = Math.max(0, start);
            for (double s = start; s <= 1.0 + start; s += 0.04) {
                double x = cx + d[0] * s, y = cy + d[1] * s;
                if (solid(map, x, y)) {
                    if (s < best) {
                        best = s;
                        bx = x - d[0] * 0.02;
                        by = y - d[1] * 0.02;
                        rot = d[2];
                    }
                    break;
                }
            }
        }
        if (best == Double.MAX_VALUE) {
            bx = cx;
            by = a.getMinY();
            rot = 0;
        }
        return new TriggerGeom(t, index, rot, bx, by, scale);
    }

    // ==================================================================
    // 그리기 (월드 변환이 걸린 Graphics2D, m, y 위 +)
    // ==================================================================

    /**
     * 장치·버튼·발판 전부. 지형 다음, 캐릭터 전에 그린다.
     *
     * @param view 장치 켜짐(isDeviceOn)·내 눌림(pressedDevices)
     * @param me   내 상태, opp 상대 상태 (눌림 그림용, null 가능)
     */
    void paint(Graphics2D g, MapData map, ClimbView view, PlayerState me, PlayerState opp,
               Rectangle2D viewRect, long now) {
        lamps.clear();
        if (map == null || (map.devices().isEmpty() && map.triggers().isEmpty())) return;
        prepare(map);
        Set<String> mine = view != null ? view.pressedDevices() : Set.of();
        for (MapData.Device d : map.devices()) {
            boolean on = view != null && view.isDeviceOn(d.id());
            double p = progress(d.id(), on, now);
            Rectangle2D b = bounds(d);
            if (b == null) continue;
            Color col = colorOf(d.id());
            int sym = colorIndex.getOrDefault(d.id(), 0);
            if (viewRect != null && !viewRect.intersects(b.getMinX() - 2, b.getMinY() - 1, b.getWidth() + 4, b.getHeight() + 4)) {
                // 화면 밖: 표시등 자리만 기억 (연결선 빛이 화면 밖으로 이어지게)
                lamps.add(new Lamp(b.getCenterX(), b.getMaxY(), col, sym, on, d.id(), true));
                continue;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                switch (d.kind() == null ? "" : d.kind()) {
                    case MapData.DEVICE_LIFT -> paintLift(g2, d, p, col, sym, on);
                    case MapData.DEVICE_BRIDGE -> paintBridge(g2, d, p, col, sym, on);
                    default -> paintGate(g2, d, p, col, sym, on);
                }
            } finally {
                g2.dispose();
            }
        }
        for (TriggerGeom tg : triggerGeoms) {
            MapData.Trigger t = tg.trigger();
            boolean on = view != null && view.isDeviceOn(t.deviceId());
            boolean pressed = presses(t, me) || presses(t, opp)
                    || (mine.contains(t.deviceId()) && triggerCount.getOrDefault(t.deviceId(), 0) == 1);
            double k = pressAmount(tg.index(), pressed, now);
            Color col = colorOf(t.deviceId());
            int sym = colorIndex.getOrDefault(t.deviceId(), 0);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.translate(tg.baseX(), tg.baseY());
                g2.rotate(tg.rot());
                double s = tg.scale();
                if (MapData.TRIGGER_PLATE.equals(t.kind())) paintPlate(g2, t.area().getWidth(), k, col, on);
                else paintButton(g2, s, k, col, on);
                // 표시등 자리 (받침 좌표 → 월드: 받침 자리로 옮기고 rot 만큼 돌림)
                double lx = MapData.TRIGGER_PLATE.equals(t.kind()) ? -t.area().getWidth() / 2 - 0.02 : 0.28 * s;
                double ly = MapData.TRIGGER_PLATE.equals(t.kind()) ? 0.02 : 0.035 * s;
                double cr = Math.cos(tg.rot()), sr = Math.sin(tg.rot());
                lamps.add(new Lamp(tg.baseX() + lx * cr - ly * sr, tg.baseY() + lx * sr + ly * cr, col, sym, on, t.deviceId(), false));
            } finally {
                g2.dispose();
            }
        }
    }

    private static Rectangle2D bounds(MapData.Device d) {
        Shape s = d.offShape() != null ? d.offShape() : d.onShape();
        return s != null ? s.getBounds2D() : null;
    }

    // ------------------------------------------------------------------
    // 문 (GATE)
    // ------------------------------------------------------------------

    private void paintGate(Graphics2D g, MapData.Device d, double p, Color col, int sym, boolean on) {
        Rectangle2D b = bounds(d);
        boolean vertical = b.getHeight() >= b.getWidth() * 0.8;
        if (!vertical) {
            paintHatch(g, d, b, p, col, sym, on);
            return;
        }
        double x0 = b.getMinX(), x1 = b.getMaxX(), y0 = b.getMinY(), y1 = b.getMaxY(), w = x1 - x0, h = y1 - y0;
        // 양옆 레일
        g.setColor(IRON_DARK);
        g.fill(new Rectangle2D.Double(x0 - 0.06, y0, 0.07, h));
        g.fill(new Rectangle2D.Double(x1 - 0.01, y0, 0.07, h));
        g.setColor(IRON_LIGHT);
        g.setStroke(new BasicStroke(0.012f));
        g.draw(new Line2D.Double(x0 - 0.02, y0, x0 - 0.02, y1));
        g.draw(new Line2D.Double(x1 + 0.03, y0, x1 + 0.03, y1));
        // 셔터 (아래 끝이 p 만큼 올라감). 가로 막대는 셔터와 같이 움직여서 움직임이 보인다
        double bottom = y0 + p * h;
        if (bottom < y1 - 0.02) {
            Graphics2D gs = (Graphics2D) g.create();
            gs.clip(new Rectangle2D.Double(x0, bottom, w, y1 - bottom));
            gs.setColor(new Color(0x23272c));
            int bars = Math.max(3, (int) Math.round(w / 0.11));
            gs.setStroke(new BasicStroke(0.035f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
            for (int i = 0; i <= bars; i++) {
                double x = x0 + 0.02 + (w - 0.04) * i / bars;
                gs.setColor(IRON);
                gs.draw(new Line2D.Double(x, bottom, x, y1));
                gs.setColor(new Color(255, 255, 255, 40));
                gs.setStroke(new BasicStroke(0.008f));
                gs.draw(new Line2D.Double(x - 0.008, bottom, x - 0.008, y1));
                gs.setStroke(new BasicStroke(0.035f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
            }
            for (double y = bottom + 0.42; y < y1; y += 0.5) {
                gs.setColor(IRON);
                gs.fill(new Rectangle2D.Double(x0, y, w, 0.06));
                gs.setColor(RUST);
                gs.fill(new Rectangle2D.Double(x0 + w * 0.3, y, w * 0.15, 0.03));
            }
            // 아래 굵은 막대 + 장치 색 줄무늬
            hazardBar(gs, x0, bottom, w, 0.1, col);
            gs.dispose();
        }
        // 위 감개 상자 (셔터가 말려 들어가는 곳) + 표시등
        double hy = y1, hh = 0.3;
        RoundRectangle2D box = new RoundRectangle2D.Double(x0 - 0.12, hy, w + 0.24, hh, 0.06, 0.06);
        g.setPaint(new GradientPaint(0, (float) (hy + hh), new Color(0x4a5058), 0, (float) hy, new Color(0x262a30)));
        g.fill(box);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(box);
        hazardBar(g, x0 - 0.12, hy, w + 0.24, 0.06, col);
        for (double rx : new double[]{x0 - 0.06, x1 + 0.06}) MaterialTextures.rivet(g, rx, hy + hh - 0.07);
        lamp(g, b.getCenterX(), hy + hh * 0.62, 0.055, col, on);
        lamps.add(new Lamp(b.getCenterX(), hy + hh * 0.62, col, sym, on, d.id(), true));
    }

    /** 가로로 긴 문(뚜껑): 왼쪽 상자 속으로 미끄러져 들어간다 */
    private void paintHatch(Graphics2D g, MapData.Device d, Rectangle2D b, double p, Color col, int sym, boolean on) {
        double x0 = b.getMinX(), x1 = b.getMaxX(), y0 = b.getMinY(), w = b.getWidth(), h = b.getHeight();
        double right = x1 - p * w;
        if (right > x0 + 0.02) {
            Graphics2D gs = (Graphics2D) g.create();
            gs.clip(new Rectangle2D.Double(x0, y0, right - x0, h));
            gs.setColor(IRON);
            gs.fill(new Rectangle2D.Double(x0, y0, w, h));
            gs.setColor(IRON_DARK);
            for (double x = right - 0.08; x > x0; x -= 0.16) gs.fill(new Rectangle2D.Double(x - 0.03, y0 + h * 0.2, 0.05, h * 0.6));
            hazardBar(gs, right - 0.1, y0, 0.1, h, col);
            gs.setColor(OUTLINE);
            gs.setStroke(new BasicStroke(0.015f));
            gs.draw(new Rectangle2D.Double(x0, y0, right - x0, h));
            gs.dispose();
        }
        RoundRectangle2D box = new RoundRectangle2D.Double(x0 - 0.3, y0 - 0.08, 0.3, h + 0.16, 0.05, 0.05);
        g.setColor(new Color(0x30353c));
        g.fill(box);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(box);
        lamp(g, x0 - 0.15, y0 + h / 2, 0.05, col, on);
        lamps.add(new Lamp(x0 - 0.15, y0 + h / 2, col, sym, on, d.id(), true));
    }

    // ------------------------------------------------------------------
    // 승강판 (LIFT)
    // ------------------------------------------------------------------

    private void paintLift(Graphics2D g, MapData.Device d, double p, Color col, int sym, boolean on) {
        Rectangle2D off = d.offShape() != null ? d.offShape().getBounds2D() : d.onShape().getBounds2D();
        Rectangle2D onB = d.onShape() != null ? d.onShape().getBounds2D() : off;
        double cx = off.getCenterX() + (onB.getCenterX() - off.getCenterX()) * p;
        double cy = off.getCenterY() + (onB.getCenterY() - off.getCenterY()) * p;
        double pw = off.getWidth() + (onB.getWidth() - off.getWidth()) * p;
        double ph = Math.max(0.12, off.getHeight() + (onB.getHeight() - off.getHeight()) * p);
        Rectangle2D plat = new Rectangle2D.Double(cx - pw / 2, cy - ph / 2, pw, ph);
        double travel = Math.hypot(onB.getCenterX() - off.getCenterX(), onB.getCenterY() - off.getCenterY());
        double topY = liftPulleyY.getOrDefault(d.id(), Math.max(off.getMaxY(), onB.getMaxY()) + PULLEY_ABOVE);
        double wlx = onB.getMinX() + 0.15, wrx = onB.getMaxX() - 0.15, wr = 0.17;
        // 들보 + 걸쇠
        g.setColor(IRON_DARK);
        g.fill(new Rectangle2D.Double(wlx - 0.45, topY + 0.24, wrx - wlx + 0.9, 0.14));
        g.setColor(IRON_LIGHT);
        g.setStroke(new BasicStroke(0.012f));
        g.draw(new Line2D.Double(wlx - 0.45, topY + 0.37, wrx + 0.45, topY + 0.37));
        g.setColor(IRON);
        g.setStroke(new BasicStroke(0.04f));
        g.draw(new Line2D.Double(wlx, topY + 0.24, wlx, topY));
        g.draw(new Line2D.Double(wrx, topY + 0.24, wrx, topY));
        // 반대편 밧줄 + 평형추: 들보 오른쪽 끝(판 바깥)에 매달려, 승강판이 오르면 내려감 (판과 겹치지 않게)
        double cwx = onB.getMaxX() + COUNTERWEIGHT_DX, cwTop = topY - 0.3 - 0.6 * p;
        g.setColor(ROPE);
        g.setStroke(new BasicStroke(0.025f));
        g.draw(new Line2D.Double(wrx + wr, topY, cwx, topY + 0.2));
        g.draw(new Line2D.Double(cwx, topY + 0.24, cwx, cwTop));
        g.setColor(new Color(0x2a2c30));
        g.fill(new RoundRectangle2D.Double(cwx - 0.11, cwTop - 0.34, 0.22, 0.34, 0.04, 0.04));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.015f));
        g.draw(new RoundRectangle2D.Double(cwx - 0.11, cwTop - 0.34, 0.22, 0.34, 0.04, 0.04));
        // 쇠사슬 두 줄 (도르래 → 승강판 윗면 양 끝)
        chain(g, wlx, topY, plat.getMinX() + 0.15, plat.getMaxY());
        chain(g, wrx, topY, plat.getMaxX() - 0.15, plat.getMaxY());
        // 도르래 (움직인 거리만큼 돎)
        double spin = travel * p / wr;
        for (double wx : new double[]{wlx, wrx}) pulley(g, wx, topY, wr, spin);
        // 승강판: 줄무늬 철판 + 앞쪽 장치 색 줄무늬 + 밑 받침
        g.setColor(IRON_DARK);
        g.fill(new Rectangle2D.Double(plat.getMinX() + 0.08, plat.getMinY() - 0.1, plat.getWidth() - 0.16, 0.1));
        g.setPaint(new GradientPaint(0, (float) plat.getMaxY(), new Color(0x6a727c), 0, (float) plat.getMinY(), new Color(0x353a42)));
        g.fill(plat);
        Graphics2D gt = (Graphics2D) g.create();
        gt.clip(plat);
        gt.setColor(new Color(255, 255, 255, 35));
        gt.setStroke(new BasicStroke(0.012f));
        for (double x = plat.getMinX(); x < plat.getMaxX(); x += 0.12) {
            gt.draw(new Line2D.Double(x, plat.getMaxY() - 0.03, x + 0.05, plat.getMaxY() - 0.01));
        }
        gt.dispose();
        hazardBar(g, plat.getMinX(), plat.getMinY(), plat.getWidth(), Math.min(0.07, ph * 0.45), col);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.018f));
        g.draw(plat);
        lamp(g, plat.getMaxX() - 0.12, plat.getCenterY() + ph * 0.15, 0.045, col, on);
        lamps.add(new Lamp(plat.getMaxX() - 0.12, plat.getCenterY() + ph * 0.15, col, sym, on, d.id(), true));
    }

    /** 쇠사슬: 위 (x0, y0) → 아래 (x1, y1), 고리를 번갈아 */
    private static void chain(Graphics2D g, double x0, double y0, double x1, double y1) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 0.05) return;
        double ang = Math.atan2(y1 - y0, x1 - x0);
        Graphics2D c = (Graphics2D) g.create();
        c.translate(x0, y0);
        c.rotate(ang);
        double link = 0.09;
        int n = (int) (len / (link * 0.8));
        for (int i = 0; i < n; i++) {
            double x = i * link * 0.8 + link / 2;
            c.setColor(new Color(0x15151a));
            c.setStroke(new BasicStroke(0.024f));
            if (i % 2 == 0) {
                c.draw(new Ellipse2D.Double(x - link / 2, -0.028, link, 0.056));
                c.setColor(new Color(0x8a8e96));
                c.setStroke(new BasicStroke(0.01f));
                c.draw(new Ellipse2D.Double(x - link / 2, -0.028, link, 0.056));
            } else {
                c.draw(new Line2D.Double(x - link * 0.42, 0, x + link * 0.42, 0));
                c.setColor(new Color(0x9a9ea6));
                c.setStroke(new BasicStroke(0.01f));
                c.draw(new Line2D.Double(x - link * 0.38, 0, x + link * 0.38, 0));
            }
        }
        c.dispose();
    }

    /** 도르래 바퀴 (바퀴살이 spin 만큼 돎) */
    private static void pulley(Graphics2D g, double x, double y, double r, double spin) {
        g.setColor(new Color(0x2c3036));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        g.setColor(IRON_LIGHT);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(new Ellipse2D.Double(x - r * 0.8, y - r * 0.8, r * 1.6, r * 1.6));
        g.setStroke(new BasicStroke(0.018f));
        for (int i = 0; i < 4; i++) {
            double a = spin + i * Math.PI / 4 * 2;
            g.draw(new Line2D.Double(x - Math.cos(a) * r * 0.78, y - Math.sin(a) * r * 0.78, x + Math.cos(a) * r * 0.78, y + Math.sin(a) * r * 0.78));
        }
        g.setColor(new Color(0xb0b6be));
        g.fill(new Ellipse2D.Double(x - r * 0.18, y - r * 0.18, r * 0.36, r * 0.36));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.016f));
        g.draw(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    // ------------------------------------------------------------------
    // 다리 (BRIDGE)
    // ------------------------------------------------------------------

    private void paintBridge(Graphics2D g, MapData.Device d, double p, Color col, int sym, boolean on) {
        Shape shape = d.onShape() != null ? d.onShape() : d.offShape();
        Rectangle2D b = shape.getBounds2D();
        boolean hingeLeft = bridgeHingeLeft.getOrDefault(d.id(), true);
        double hingeX = hingeLeft ? b.getMinX() : b.getMaxX();
        double dir = hingeLeft ? 1 : -1;
        int n = Math.max(3, (int) Math.round(b.getWidth() / 0.34));
        double pwid = b.getWidth() / n;
        double extent = 0; // 펼쳐진 길이 (m)
        Graphics2D gp = (Graphics2D) g.create();
        gp.clip(shape);
        for (int i = 0; i < n; i++) {
            double q = Math.max(0, Math.min(1, p * n - i));
            if (q <= 0) break;
            double slide = (1 - q) * pwid * 0.9; // 앞 판자 밑에서 미끄러져 나옴
            double xa = hingeX + dir * (i * pwid - slide);
            double x = hingeLeft ? xa : xa - pwid;
            Rectangle2D plank = new Rectangle2D.Double(x + 0.012, b.getMinY() - 0.02, pwid - 0.024, b.getHeight() + 0.04);
            gp.setColor(i % 2 == 0 ? WOOD : new Color(0x7a5a38));
            gp.fill(plank);
            gp.setColor(WOOD_DARK);
            gp.setStroke(new BasicStroke(0.01f));
            gp.draw(new Line2D.Double(x + 0.04, b.getMinY() + b.getHeight() * 0.35, x + pwid - 0.05, b.getMinY() + b.getHeight() * 0.4));
            gp.setColor(new Color(0x2a2a2c));
            gp.fill(new Ellipse2D.Double(x + pwid / 2 - 0.018, b.getMaxY() - 0.06, 0.036, 0.036));
            gp.setColor(OUTLINE);
            gp.setStroke(new BasicStroke(0.014f));
            gp.draw(plank);
            extent = (i + q) * pwid;
        }
        gp.dispose();
        // 판자 두루마리 (펼쳐질수록 작아짐) + 기둥 + 밧줄
        double rollR = 0.1 + 0.16 * (1 - p);
        double rollX = hingeX - dir * (rollR + 0.04), rollY = b.getMaxY() + rollR;
        g.setColor(WOOD_DARK);
        g.fill(new Ellipse2D.Double(rollX - rollR, rollY - rollR, rollR * 2, rollR * 2));
        g.setColor(WOOD);
        g.setStroke(new BasicStroke(0.018f));
        for (double rr = rollR * 0.8; rr > 0.03; rr -= 0.05) g.draw(new Ellipse2D.Double(rollX - rr, rollY - rr, rr * 2, rr * 2));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.014f));
        g.draw(new Ellipse2D.Double(rollX - rollR, rollY - rollR, rollR * 2, rollR * 2));
        double postX = hingeX - dir * 0.02, postTop = b.getMaxY() + 1.0;
        g.setColor(WOOD_DARK);
        g.fill(new Rectangle2D.Double(postX - 0.05, b.getMinY() - 0.1, 0.1, postTop - b.getMinY() + 0.1));
        g.setColor(OUTLINE);
        g.draw(new Rectangle2D.Double(postX - 0.05, b.getMinY() - 0.1, 0.1, postTop - b.getMinY() + 0.1));
        if (extent > 0.05) {
            double tipX = hingeX + dir * extent;
            g.setColor(ROPE);
            g.setStroke(new BasicStroke(0.022f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double sag = 0.25 * (1 - p) + 0.06;
            g.draw(new QuadCurve2D.Double(postX, postTop - 0.06, (postX + tipX) / 2, (postTop + b.getMaxY()) / 2 - sag, tipX, b.getMaxY() + 0.02));
        }
        lamp(g, postX, postTop - 0.2, 0.05, col, on);
        lamps.add(new Lamp(postX, postTop - 0.2, col, sym, on, d.id(), true));
    }

    // ------------------------------------------------------------------
    // 버튼·발판 (받침 자리를 원점, 붙은 면에서 바깥쪽 = +y 인 좌표)
    // ------------------------------------------------------------------

    /**
     * 망치로 내려치는 큰 버섯 버튼. k = 눌림 0~1.
     * 버튼 영역은 바닥에 얇게 깔린 띠(조작팀 연습 맵: 높이 0.25 m)라서, 망치 머리(반지름 0.1 m)가 바닥에 닿아 있을 때
     * 눌린 버튼 위에 얹힌 것처럼 보이도록 낮게 그린다 (안 눌림 약 0.2 m, 눌림 약 0.12 m).
     */
    private static void paintButton(Graphics2D g, double s, double k, Color col, boolean on) {
        // 받침판 + 볼트
        RoundRectangle2D base = new RoundRectangle2D.Double(-0.34 * s, -0.02, 0.68 * s, 0.09 * s, 0.05, 0.05);
        g.setPaint(new GradientPaint(0, 0, new Color(0x2a2e34), 0, (float) (0.07 * s), new Color(0x555c66)));
        g.fill(base);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.018f));
        g.draw(base);
        MaterialTextures.rivet(g, -0.28 * s, 0.035 * s);
        // 버섯 머리 (눌리면 목 속으로 쑥 들어감: 목 위쪽만 보이게 잘라 그림)
        double neckTop = 0.12 * s;
        double bottom = neckTop - 0.02 * s - 0.08 * s * k;
        double rx = 0.22 * s, ry = 0.11 * s;
        Path2D dome = new Path2D.Double();
        dome.moveTo(-rx, bottom);
        dome.curveTo(-rx, bottom + ry * 1.35, rx, bottom + ry * 1.35, rx, bottom);
        dome.closePath();
        Graphics2D gd = (Graphics2D) g.create();
        gd.clip(new Rectangle2D.Double(-rx * 1.2, neckTop - 0.005, rx * 2.4, ry * 3));
        Color face = on ? col : UiStyle.mix(new Color(0x1a1a1e), col, 0.55);
        gd.setPaint(new GradientPaint(0, (float) (bottom + ry), face.brighter(), 0, (float) bottom, face.darker()));
        gd.fill(dome);
        gd.setColor(new Color(255, 255, 255, on ? 150 : 70));
        gd.fill(new Ellipse2D.Double(-rx * 0.55, bottom + ry * 0.45, rx * 0.5, ry * 0.32));
        gd.setColor(OUTLINE);
        gd.setStroke(new BasicStroke(0.02f));
        gd.draw(dome);
        gd.dispose();
        // 목 (장치 색 줄무늬 띠) - 머리 앞에 그려서 들어간 부분을 가림
        hazardBar(g, -0.2 * s, 0.07 * s, 0.4 * s, neckTop - 0.07 * s, col);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.016f));
        g.draw(new Rectangle2D.Double(-0.2 * s, 0.07 * s, 0.4 * s, neckTop - 0.07 * s));
        lamp(g, 0.28 * s, 0.035 * s, 0.032, col, on);
    }

    /** 바닥에 박힌 발판. w = 영역 너비, k = 눌림 0~1 */
    private static void paintPlate(Graphics2D g, double w, double k, Color col, boolean on) {
        // 바닥 홈
        g.setColor(new Color(0x141518));
        g.fill(new Rectangle2D.Double(-w / 2 - 0.05, -0.05, w + 0.1, 0.09));
        // 철판 (눌리면 내려감)
        double top = 0.08 - 0.05 * k;
        Rectangle2D plate = new Rectangle2D.Double(-w / 2, top - 0.08, w, 0.08);
        g.setPaint(new GradientPaint(0, (float) top, new Color(0x7a828c), 0, (float) (top - 0.08), new Color(0x3c424a)));
        g.fill(plate);
        g.setColor(new Color(255, 255, 255, 45));
        g.setStroke(new BasicStroke(0.01f));
        for (double x = -w / 2 + 0.06; x < w / 2; x += 0.11) g.draw(new Line2D.Double(x, top - 0.02, x + 0.04, top - 0.005));
        hazardBar(g, -w / 2, top - 0.08, 0.1, 0.08, col);
        hazardBar(g, w / 2 - 0.1, top - 0.08, 0.1, 0.08, col);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.016f));
        g.draw(plate);
        lamp(g, -w / 2 - 0.02, 0.02, 0.035, col, on);
    }

    // ------------------------------------------------------------------

    /** 장치 색·검정 사선 줄무늬 띠 */
    private static void hazardBar(Graphics2D g, double x, double y, double w, double h, Color col) {
        Graphics2D c = (Graphics2D) g.create();
        Rectangle2D r = new Rectangle2D.Double(x, y, w, h);
        c.clip(r);
        c.setColor(new Color(0x18181a));
        c.fill(r);
        c.setColor(UiStyle.mix(col, new Color(0x6a6a6a), 0.25));
        double step = Math.max(0.08, h * 1.4);
        for (double sx = x - h * 2; sx < x + w + h; sx += step * 2) {
            Path2D band = new Path2D.Double();
            band.moveTo(sx, y);
            band.lineTo(sx + step, y);
            band.lineTo(sx + step + h, y + h);
            band.lineTo(sx + h, y + h);
            band.closePath();
            c.fill(band);
        }
        c.dispose();
    }

    /** 작은 표시등 (켜지면 장치 색으로 빛남) */
    private static void lamp(Graphics2D g, double x, double y, double r, Color col, boolean on) {
        if (on) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) (r * 3), new float[]{0f, 1f},
                    new Color[]{UiStyle.alpha(col, 0.6), UiStyle.alpha(col, 0)}));
            g.fill(new Ellipse2D.Double(x - r * 3, y - r * 3, r * 6, r * 6));
        }
        g.setColor(on ? UiStyle.mix(col, Color.WHITE, 0.35) : UiStyle.mix(new Color(0x101012), col, 0.35));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke((float) (r * 0.3)));
        g.draw(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    // ==================================================================
    // 어둠 위 표시등 (화면 좌표)
    // ==================================================================

    /**
     * 표시등을 어둠 위에 한 번 더 그린다(켜진 것은 밝게, 꺼진 것은 희미하게) + 모양 기호.
     * 장치가 막 켜지거나 꺼졌으면 버튼·발판 → 장치로 같은 색 점선 빛이 흐른다.
     */
    void paintLamps(Graphics2D g0, CameraView cam, int w, int h, long now) {
        if (cam == null || lamps.isEmpty()) return;
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            // 1) 연결선 빛
            for (Lamp dev : lamps) {
                if (!dev.isDevice()) continue;
                Anim a = anims.get(dev.deviceId());
                if (a == null || a.linkAt < 0 || now - a.linkAt > LINK_MS) continue;
                double k = (now - a.linkAt) / (double) LINK_MS;
                Point2D.Double pd = cam.toScreen(dev.x(), dev.y(), w, h);
                for (Lamp t : lamps) {
                    if (t.isDevice() || !t.deviceId().equals(dev.deviceId())) continue;
                    Point2D.Double pt = cam.toScreen(t.x(), t.y(), w, h);
                    float alpha = (float) (1 - k);
                    g.setColor(UiStyle.alpha(dev.color(), 0.55 * alpha));
                    g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{6f, 7f},
                            (float) (13 - (now / 20.0) % 13))); // 점선이 장치 쪽으로 흐름
                    g.draw(new Line2D.Double(pt, pd));
                    double m = Math.min(1, k * 1.6);
                    double bx = pt.x + (pd.x - pt.x) * m, by = pt.y + (pd.y - pt.y) * m;
                    g.setPaint(new RadialGradientPaint(new Point2D.Double(bx, by), 12f, new float[]{0f, 1f},
                            new Color[]{UiStyle.alpha(dev.color(), 0.9 * alpha), UiStyle.alpha(dev.color(), 0)}));
                    g.fill(new Ellipse2D.Double(bx - 12, by - 12, 24, 24));
                }
            }
            // 2) 표시등 + 기호
            for (Lamp l : lamps) {
                Point2D.Double p = cam.toScreen(l.x(), l.y(), w, h);
                if (p.x < -20 || p.x > w + 20 || p.y < -20 || p.y > h + 20) continue;
                double pulse = l.on() ? 0.85 + 0.15 * Math.sin(now / 180.0) : 1;
                if (l.on()) {
                    double r = 13 * pulse;
                    g.setPaint(new RadialGradientPaint(p, (float) r, new float[]{0f, 1f},
                            new Color[]{UiStyle.alpha(l.color(), 0.75), UiStyle.alpha(l.color(), 0)}));
                    g.fill(new Ellipse2D.Double(p.x - r, p.y - r, r * 2, r * 2));
                }
                symbol(g, p.x, p.y - 10, 4.2, l.symbol(), UiStyle.alpha(l.color(), l.on() ? 0.95 : 0.5));
                g.setColor(l.on() ? UiStyle.mix(l.color(), Color.WHITE, 0.4) : UiStyle.alpha(l.color(), 0.45));
                g.fill(new Ellipse2D.Double(p.x - 3, p.y - 3, 6, 6));
            }
        } finally {
            g.dispose();
        }
    }

    /** 색을 못 구별해도 알 수 있게 장치마다 모양 기호 (● ▲ ■ ◆) */
    private static void symbol(Graphics2D g, double x, double y, double r, int idx, Color c) {
        g.setColor(c);
        switch (Math.floorMod(idx, 4)) {
            case 0 -> g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
            case 1 -> {
                Path2D t = new Path2D.Double();
                t.moveTo(x, y - r * 1.1);
                t.lineTo(x + r, y + r * 0.8);
                t.lineTo(x - r, y + r * 0.8);
                t.closePath();
                g.fill(t);
            }
            case 2 -> g.fill(new Rectangle2D.Double(x - r * 0.85, y - r * 0.85, r * 1.7, r * 1.7));
            default -> {
                Path2D dmd = new Path2D.Double();
                dmd.moveTo(x, y - r * 1.15);
                dmd.lineTo(x + r, y);
                dmd.lineTo(x, y + r * 1.15);
                dmd.lineTo(x - r, y);
                dmd.closePath();
                g.fill(dmd);
            }
        }
    }
}
