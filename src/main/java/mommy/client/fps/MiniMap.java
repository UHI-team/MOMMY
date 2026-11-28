package mommy.client.fps;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import mommy.client.ui.UiFonts;
import mommy.common.Role;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeMap.Zone;
import mommy.common.escape.FpsState;

/**
 * 오른쪽 아래 미니맵: 지금 있는 층(1층·지하)의 평면도. 위가 늘 북쪽, 반투명, 크기는 화면 짧은 변의 1/4.
 *   방(구역마다 다른 색)·벽(밝은 선)·높은 선반·계단(줄무늬)·출구 문(초록, 누가 열쇠를 들면 깜빡임)
 *   나 = 보는 방향 화살표, 상대 = 역할 색 점 (다른 층이면 빈 동그라미와 ↑↓)
 *   열쇠 자리와 인형은 그리지 않는다 (찾는 게 게임이라서).
 * Tab 을 누르는 동안: 화면 가운데에 층 전체를 크게, 방 이름도.
 *
 * 평면도는 층마다 처음 한 번 그림(BufferedImage → JavaFX Image)으로 만들어 두고, 프레임마다 내 주변을 잘라 붙인다.
 * 그림은 맵 둘레로 MARGIN m 를 비워 둬서 가장자리에서도 잘라 낼 자리가 있다.
 *
 * 담당: 허윤(화면)
 */
final class MiniMap {

    /** 평면도 그림의 1 m 당 픽셀 */
    static final int PX = 10;
    /** 평면도 둘레 빈 칸 (m) */
    static final int MARGIN = 18;
    /** 작은 지도에 보이는 넓이 (m, 한 변) */
    static final double VIEW_M = 32;

    final Canvas canvas = new Canvas(10, 10);
    private final EscapeMap map;
    private final Image[] plans = new Image[2];
    private final List<List<RoomLabel>> labels = new ArrayList<>();
    private boolean big;
    /** 지난번에 그린 상태 (같으면 다시 그리지 않는다 — 큰 창에서 매 프레임 다시 그리면 초당 장수가 떨어져서) */
    private String lastKey = "";
    private double lastDrawSec = -1;

    record RoomLabel(String text, double x, double z) {
    }

    MiniMap(EscapeMap map) {
        this.map = map;
        canvas.setMouseTransparent(true);
        for (int level = 0; level < 2; level++) {
            plans[level] = SwingFXUtils.toFXImage(renderPlan(map, level), null);
            labels.add(roomLabels(map, level));
        }
    }

    void setBig(boolean on) {
        big = on;
    }

    boolean isBig() {
        return big;
    }

    // ==================================================================
    // 평면도 그림 (처음 한 번, 화면 없이도 그릴 수 있음 → 테스트)
    // ==================================================================

    /** 층 하나의 평면도. 크기 (W + 2·MARGIN)·PX × (H + 2·MARGIN)·PX, 벽 바깥은 투명 */
    static BufferedImage renderPlan(EscapeMap map, int level) {
        int w = (EscapeMap.W + 2 * MARGIN) * PX, h = (EscapeMap.H + 2 * MARGIN) * PX;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(MARGIN * PX, MARGIN * PX);
        // 방바닥
        for (int cz = 0; cz < EscapeMap.H; cz++) {
            for (int cx = 0; cx < EscapeMap.W; cx++) {
                Zone z = map.zone(level, cx, cz);
                if (z == Zone.SOLID || z == Zone.DOOR) continue;
                g.setColor(new java.awt.Color(zoneColor(z), true));
                g.fillRect(cx * PX, cz * PX, PX, PX);
                if (z == Zone.STAIR) { // 계단: 가로 줄무늬
                    g.setColor(new java.awt.Color(0x70201a10, true));
                    for (int k = 0; k < PX; k += 3) g.drawLine(cx * PX, cz * PX + k, cx * PX + PX - 1, cz * PX + k);
                }
            }
        }
        // 소품: 높은 것(선반·칸막이)은 진하게, 낮은 것(탁자)은 옅게
        double base = EscapeMap.floorOf(level);
        for (EscapeMap.Box s : map.solids()) {
            if (EscapeMap.levelOf(s.y0() + 0.01) != level) continue;
            boolean tall = s.y1() - base > FpsPhysics.MAX_STAND;
            int x0 = (int) Math.round(s.x0() * PX), z0 = (int) Math.round(s.z0() * PX);
            int x1 = (int) Math.round(s.x1() * PX), z1 = (int) Math.round(s.z1() * PX);
            g.setColor(tall ? new java.awt.Color(0xe0242018, true) : new java.awt.Color(0x50000000, true));
            g.fillRect(x0, z0, Math.max(1, x1 - x0), Math.max(1, z1 - z0));
            if (tall) {
                g.setColor(new java.awt.Color(0xa0b8ae9c, true));
                g.drawRect(x0, z0, Math.max(1, x1 - x0) - 1, Math.max(1, z1 - z0) - 1);
            }
        }
        // 벽: 걸을 수 있는 칸과 막힌 칸 사이 (출구 문 칸은 걸을 수 있는 쪽으로 본다)
        g.setColor(new java.awt.Color(0xffe6dccb, true));
        g.setStroke(new BasicStroke(2.2f));
        for (int cz = -1; cz <= EscapeMap.H; cz++) {
            for (int cx = -1; cx <= EscapeMap.W; cx++) {
                boolean open = isOpen(map, level, cx, cz);
                if (open != isOpen(map, level, cx + 1, cz)) g.drawLine((cx + 1) * PX, cz * PX, (cx + 1) * PX, (cz + 1) * PX);
                if (open != isOpen(map, level, cx, cz + 1)) g.drawLine(cx * PX, (cz + 1) * PX, (cx + 1) * PX, (cz + 1) * PX);
            }
        }
        g.dispose();
        return img;
    }

    private static boolean isOpen(EscapeMap map, int level, int cx, int cz) {
        return map.zone(level, cx, cz) != Zone.SOLID;
    }

    /** 구역 색 (ARGB, 어두운 화면에서 눈이 편하게 채도를 낮춤) */
    static int zoneColor(Zone z) {
        int rgb = switch (z) {
            case HALL -> 0x7a6450;
            case LOBBY -> 0x7a4446;
            case STAGE -> 0x6a3a52;
            case PLAY -> 0x41687a;
            case PARTY -> 0x74507a;
            case KITCHEN -> 0x5d7472;
            case OFFICE -> 0x7a5a3a;
            case STAFF -> 0x5e5e52;
            case CORRIDOR -> 0x535e50;
            case STORAGE -> 0x66593f;
            case RESTROOM -> 0x4c6878;
            case STAIR -> 0x8a8466;
            case OUTSIDE -> 0x3c4652;
            case B_CORRIDOR -> 0x4e535a;
            case DOLLROOM -> 0x664a38;
            case WORKSHOP -> 0x64503c;
            case FREEZER -> 0x4a7088;
            case BOILER -> 0x744534;
            case ELECTRIC -> 0x66663a;
            default -> 0x444444;
        };
        return 0xe0000000 | rgb;
    }

    /** 방 이름 자리: 같은 구역이 이어진 덩어리마다 가운데. 복도는 가장 큰 덩어리 하나만, 작은 방(12칸 미만)은 빼고 */
    static List<RoomLabel> roomLabels(EscapeMap map, int level) {
        boolean[][] seen = new boolean[EscapeMap.H][EscapeMap.W];
        List<RoomLabel> out = new ArrayList<>();
        java.util.Map<Zone, double[]> bestCorridor = new java.util.EnumMap<>(Zone.class);
        for (int cz = 0; cz < EscapeMap.H; cz++) {
            for (int cx = 0; cx < EscapeMap.W; cx++) {
                Zone z = map.zone(level, cx, cz);
                if (seen[cz][cx] || z == Zone.SOLID || z == Zone.DOOR) continue;
                // 같은 구역 덩어리 (4방향)
                java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
                q.add(new int[]{cx, cz});
                seen[cz][cx] = true;
                double sx = 0, sz = 0;
                int n = 0;
                while (!q.isEmpty()) {
                    int[] c = q.poll();
                    sx += c[0] + 0.5;
                    sz += c[1] + 0.5;
                    n++;
                    int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (int[] d : nb) {
                        int nx = c[0] + d[0], nz = c[1] + d[1];
                        if (nx < 0 || nz < 0 || nx >= EscapeMap.W || nz >= EscapeMap.H || seen[nz][nx]) continue;
                        if (map.zone(level, nx, nz) != z) continue;
                        seen[nz][nx] = true;
                        q.add(new int[]{nx, nz});
                    }
                }
                double mx = sx / n, mz = sz / n;
                boolean corridor = z == Zone.CORRIDOR || z == Zone.B_CORRIDOR || z == Zone.STAFF;
                if (corridor) {
                    double[] b = bestCorridor.get(z);
                    if (b == null || n > b[2]) bestCorridor.put(z, new double[]{mx, mz, n});
                } else if (n >= 12 || z == Zone.STAIR) {
                    out.add(new RoomLabel(z.label, mx, mz));
                }
            }
        }
        bestCorridor.forEach((z, b) -> out.add(new RoomLabel(z.label, b[0], b[1])));
        return out;
    }

    // ==================================================================
    // 프레임마다 (FX 스레드)
    // ==================================================================

    /**
     * @param keyHeld  누가 열쇠를 들었는지 (출구 문이 깜빡인다)
     * @param exitOpen 출구 문이 열렸는지
     */
    void draw(double w, double h, FpsState me, FpsState opp, Role oppRole, boolean keyHeld, boolean exitOpen, double timeSec) {
        int level = EscapeMap.levelOf(me.y());
        // 눈에 띄게 바뀐 것이 없으면 그대로 둔다 (위치 5 cm, 방향 2도, 깜빡임은 초당 20번 단위). 큰 지도로 바뀌면 바로
        String key = big + "|" + level + "|" + (int) w + "x" + (int) h + "|" + Math.round(me.x() * 20) + "," + Math.round(me.z() * 20)
                + "|" + Math.round(me.yaw() / 2) + "|" + (opp == null ? "-" : Math.round(opp.x() * 10) + "," + Math.round(opp.z() * 10)
                + "," + EscapeMap.levelOf(opp.y())) + "|" + keyHeld + exitOpen + "|" + (keyHeld && !exitOpen ? (long) (timeSec * 20) : 0);
        if (key.equals(lastKey) || (!big && timeSec - lastDrawSec < 1 / 30.0 && timeSec >= lastDrawSec)) return; // 작은 지도는 초당 30번까지
        lastKey = key;
        lastDrawSec = timeSec;
        if (big) drawBig(w, h, level, me, opp, oppRole, keyHeld, exitOpen, timeSec);
        else drawSmall(w, h, level, me, opp, oppRole, keyHeld, exitOpen, timeSec);
    }

    private void drawSmall(double w, double h, int level, FpsState me, FpsState opp, Role oppRole, boolean keyHeld, boolean exitOpen,
                           double t) {
        double size = Math.round(Math.max(140, Math.min(w, h) * 0.25));
        resize(size, size);
        canvas.relocate(w - size - 16, h - size - 16);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, size, size);
        g.setFill(Color.rgb(8, 6, 10, 0.55));
        g.fillRoundRect(0, 0, size, size, 16, 16);
        double scale = size / VIEW_M;
        double ox = me.x() - VIEW_M / 2, oz = me.z() - VIEW_M / 2; // 왼쪽 위 모서리 (월드 m)
        g.save();
        g.beginPath();
        g.rect(3, 3, size - 6, size - 6);
        g.closePath();
        g.clip();
        g.setGlobalAlpha(0.88);
        g.drawImage(plans[level], (ox + MARGIN) * PX, (oz + MARGIN) * PX, VIEW_M * PX, VIEW_M * PX, 0, 0, size, size);
        g.setGlobalAlpha(1);
        if (level == EscapeMap.F1) drawDoor(g, ox, oz, scale, size, keyHeld, exitOpen, t, true);
        drawOpponent(g, ox, oz, scale, size, level, opp, oppRole, true);
        drawMe(g, size / 2, size / 2, me.yaw(), Math.max(7, size / 26));
        g.restore();
        // 북쪽 표시·층 이름
        g.setFont(Font.font(UiFonts.family(), FontWeight.BOLD, 12));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.TOP);
        g.setFill(Color.rgb(240, 232, 220, 0.85));
        g.fillText("N", size / 2, 4);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText(level == EscapeMap.F1 ? "1층" : "지하", 8, 4);
        g.setTextAlign(TextAlignment.RIGHT);
        g.setFill(Color.rgb(240, 232, 220, 0.55));
        g.fillText("Tab", size - 8, 4);
    }

    private void drawBig(double w, double h, int level, FpsState me, FpsState opp, Role oppRole, boolean keyHeld, boolean exitOpen,
                         double t) {
        double scale = Math.min((w - 80) / EscapeMap.W, (h - 140) / EscapeMap.H);
        double mw = EscapeMap.W * scale, mh = EscapeMap.H * scale;
        double cw = mw + 40, ch = mh + 70;
        resize(cw, ch);
        canvas.relocate((w - cw) / 2, (h - ch) / 2);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, cw, ch);
        g.setFill(Color.rgb(8, 6, 10, 0.78));
        g.fillRoundRect(0, 0, cw, ch, 22, 22);
        g.setFont(Font.font(UiFonts.family(), FontWeight.BOLD, 18));
        g.setTextBaseline(VPos.TOP);
        g.setTextAlign(TextAlignment.LEFT);
        g.setFill(Color.rgb(240, 232, 220));
        g.fillText(level == EscapeMap.F1 ? "1층 지도" : "지하 지도", 20, 14);
        g.setFont(Font.font(UiFonts.family(), FontWeight.NORMAL, 13));
        g.setTextAlign(TextAlignment.RIGHT);
        g.setFill(Color.rgb(220, 212, 200, 0.7));
        g.fillText("위가 북쪽 · Tab 을 떼면 닫힘", cw - 20, 18);
        double left = 20, top = 50;
        g.save();
        g.translate(left, top);
        g.setGlobalAlpha(0.92);
        g.drawImage(plans[level], MARGIN * PX, MARGIN * PX, EscapeMap.W * PX, EscapeMap.H * PX, 0, 0, mw, mh);
        g.setGlobalAlpha(1);
        // 방 이름
        g.setFont(Font.font(UiFonts.family(), FontWeight.BOLD, Math.max(11, scale * 1.15)));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        for (RoomLabel l : labels.get(level)) {
            g.setFill(Color.rgb(0, 0, 0, 0.6));
            g.fillText(l.text(), l.x() * scale + 1, l.z() * scale + 1);
            g.setFill(Color.rgb(250, 244, 232, 0.92));
            g.fillText(l.text(), l.x() * scale, l.z() * scale);
        }
        if (level == EscapeMap.F1) drawDoor(g, 0, 0, scale, Math.max(mw, mh), keyHeld, exitOpen, t, false);
        drawOpponent(g, 0, 0, scale, Math.max(mw, mh), level, opp, oppRole, false);
        drawMe(g, me.x() * scale, me.z() * scale, me.yaw(), Math.max(8, scale * 0.9));
        g.restore();
    }

    private void resize(double w, double h) {
        if (canvas.getWidth() != w) canvas.setWidth(w);
        if (canvas.getHeight() != h) canvas.setHeight(h);
    }

    /** 출구 문 (초록). 열쇠를 누가 들었으면 깜빡이고, 작은 지도에서 화면 밖이면 가장자리에 화살표 */
    private static void drawDoor(GraphicsContext g, double ox, double oz, double scale, double size, boolean keyHeld, boolean exitOpen,
                                 double t, boolean clampToEdge) {
        double dx = (EscapeMap.DOOR_CX + 0.5 - ox) * scale, dz = (EscapeMap.doorZ() - oz) * scale;
        double alpha = exitOpen ? 1.0 : keyHeld ? 0.3 + 0.7 * (0.5 + 0.5 * Math.sin(t * 9)) : 0.85;
        Color c = Color.rgb(70, 235, 110, alpha);
        boolean inside = dx >= 0 && dz >= 0 && dx <= size && dz <= size;
        if (inside || !clampToEdge) {
            double hw = Math.max(3, scale * 0.5), hh = Math.max(5, scale * (EscapeMap.DOOR_CZ1 - EscapeMap.DOOR_CZ0 + 1) / 2);
            g.setFill(c);
            g.fillRect(dx - hw, dz - hh, hw * 2, hh * 2);
            if (keyHeld && !exitOpen) {
                g.setStroke(Color.rgb(140, 255, 170, alpha * 0.8));
                g.setLineWidth(2);
                double r = hh + 4 + 3 * Math.sin(t * 9);
                g.strokeOval(dx - r, dz - r, r * 2, r * 2);
            }
            g.setFont(Font.font(UiFonts.family(), FontWeight.BOLD, Math.max(11, scale * 0.9)));
            g.setTextAlign(TextAlignment.LEFT);
            g.setTextBaseline(VPos.CENTER);
            g.setFill(Color.rgb(160, 255, 180, Math.max(0.5, alpha)));
            g.fillText("출구", dx + hw + 3, dz);
            return;
        }
        // 가장자리 화살표 (가운데에서 문 쪽으로)
        double cx = size / 2, cz = size / 2, vx = dx - cx, vz = dz - cz;
        double k = (size / 2 - 12) / Math.max(Math.abs(vx), Math.abs(vz));
        double ex = cx + vx * k, ez = cz + vz * k;
        double a = Math.atan2(vz, vx);
        g.setFill(c);
        g.fillPolygon(new double[]{ex + Math.cos(a) * 8, ex + Math.cos(a + 2.4) * 7, ex + Math.cos(a - 2.4) * 7},
                new double[]{ez + Math.sin(a) * 8, ez + Math.sin(a + 2.4) * 7, ez + Math.sin(a - 2.4) * 7}, 3);
    }

    /** 상대: 같은 층이면 역할 색 점, 다른 층이면 빈 동그라미 + ↑↓. 작은 지도에서 멀면 가장자리에 */
    private static void drawOpponent(GraphicsContext g, double ox, double oz, double scale, double size, int level, FpsState opp, Role role,
                                     boolean clampToEdge) {
        if (opp == null) return;
        double px = (opp.x() - ox) * scale, pz = (opp.z() - oz) * scale;
        if (clampToEdge) {
            px = Math.max(8, Math.min(size - 8, px));
            pz = Math.max(8, Math.min(size - 8, pz));
        }
        Color c = Models3D.roleColor(role != null ? role : Role.DAD);
        double r = Math.max(4.5, scale * 0.38);
        int oppLevel = EscapeMap.levelOf(opp.y());
        if (oppLevel == level) {
            g.setFill(c);
            g.fillOval(px - r, pz - r, r * 2, r * 2);
            g.setStroke(Color.WHITE);
            g.setLineWidth(1.5);
            g.strokeOval(px - r, pz - r, r * 2, r * 2);
        } else {
            g.setStroke(c);
            g.setLineWidth(2);
            g.strokeOval(px - r, pz - r, r * 2, r * 2);
            g.setFont(Font.font(UiFonts.family(), FontWeight.BOLD, 11));
            g.setTextAlign(TextAlignment.LEFT);
            g.setTextBaseline(VPos.CENTER);
            g.setFill(c.brighter());
            g.fillText(oppLevel == EscapeMap.F1 ? "↑" : "↓", px + r + 2, pz);
        }
    }

    /** 나: 보는 방향을 가리키는 화살표 (yaw 0 = 위) */
    private static void drawMe(GraphicsContext g, double x, double z, double yawDeg, double s) {
        double a = Math.toRadians(yawDeg), cos = Math.cos(a), sin = Math.sin(a);
        double[][] pts = {{0, -s * 1.25}, {-s * 0.78, s * 0.85}, {0, s * 0.4}, {s * 0.78, s * 0.85}};
        double[] xs = new double[4], zs = new double[4];
        for (int i = 0; i < 4; i++) {
            xs[i] = x + pts[i][0] * cos - pts[i][1] * sin;
            zs[i] = z + pts[i][0] * sin + pts[i][1] * cos;
        }
        g.setFill(Color.rgb(255, 236, 160));
        g.fillPolygon(xs, zs, 4);
        g.setStroke(Color.rgb(30, 20, 10));
        g.setLineWidth(1.4);
        g.strokePolygon(xs, zs, 4);
    }
}
