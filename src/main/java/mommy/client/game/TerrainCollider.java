package mommy.client.game;

import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.dyn4j.collision.narrowphase.Penetration;
import org.dyn4j.collision.narrowphase.Sat;
import org.dyn4j.geometry.Convex;
import org.dyn4j.geometry.Polygon;
import org.dyn4j.geometry.Rectangle;
import org.dyn4j.geometry.Transform;
import org.dyn4j.geometry.Vector2;
import org.dyn4j.geometry.decompose.Bayazit;
import org.dyn4j.geometry.decompose.Decomposer;
import org.dyn4j.geometry.decompose.EarClipping;
import org.dyn4j.geometry.decompose.SweepLine;

import mommy.client.api.MapData;
import mommy.common.GameConfig;

/**
 * 지형 겹침 검사기. 원본 Scratch 의 {@code touching (Level)} 블록을 대신한다.
 * (출처: 조작 로직 원본 griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 원본은 "그림 픽셀이 겹치는가"로 판정한다. 우리는 그림 대신 모양(다각형)으로 판정한다.
 *
 *   ① 맵의 지형 다각형(m, 오목할 수 있음)을 원본 px 단위(×40)로 바꾸고
 *   ② dyn4j 볼록 분해(EarClipping → 안 되면 Bayazit → SweepLine)로 볼록 조각들로 나눈다.
 *      (볼록하면 나누지 않고 그대로 쓴다)
 *   ③ 조각들을 64 px 격자 칸에 등록해 두고, 검사할 때는 몸·망치가 걸친 칸의 조각만 후보로 본다.
 *   ④ 후보마다 AABB(감싸는 상자)로 한 번 거르고, 남은 것만 dyn4j SAT(분리축 정리)로 정확히 검사한다.
 *      겹친 깊이가 아주 작으면(모서리끼리 딱 붙어 있으면) 닿지 않은 것으로 본다(원본 픽셀 판정과 같게).
 *
 *   몸 상자 : GameConfig.BODY_* (원본 "player hitbox" 16.75 x 49.6 px 직사각형, 회전하지 않음)
 *   망치 머리: 8 x 8 px 둥근 사각형 (원본 "hammer hitbox"). 모서리를 2 px 깎은 팔각형으로 근사
 *
 * ── 협동 장치 (12주차, 원본에 없음) ─────────────────────────────
 *   MapData.devices 의 문·승강판·다리는 꺼짐 모양(offShape)과 켜짐 모양(onShape)을 둘 다 미리 볼록 조각으로 나눠 두고,
 *   장치마다 "지금 켜져 있나"를 기억해서 지금 상태의 조각만 지형처럼 검사한다(null 모양 = 그 상태엔 부딪히는 것 없음).
 *   장치는 몇 개 안 되므로 격자에 넣지 않고 AABB → SAT 로 바로 본다. 처음엔 모두 꺼짐.
 *   setDeviceOn() 으로 상태가 바뀌면 "같은 자리면 지난 결과 재사용" 기억을 지운다.
 *
 * 좌표는 원본 px 그대로 받는다(월드 m × 40). 게임 루프 스레드에서만 쓴다(스레드 안전하지 않음).
 *
 * 담당: 게임플레이팀(조작)
 */
final class TerrainCollider {

    /** 격자 한 칸 크기 (px). 몸 상자(약 17 x 50 px)가 2 x 2 칸 안에 들어오는 크기 */
    static final double CELL = 64;
    /** 이보다 얕게 겹친 것은 닿지 않은 것으로 본다 (px). 모서리가 딱 맞닿은 경우 */
    static final double TOUCH_EPS = 1e-6;
    /** 망치 머리 반 너비 (px) = 4 */
    static final double HAMMER_HALF = GameConfig.HAMMER_HEAD_RADIUS * GameConfig.SCRATCH_PX_PER_M;
    /** 망치 머리 모서리를 깎는 크기 (px). 원본 그림이 둥근 사각형이라 팔각형으로 근사 */
    static final double HAMMER_CORNER = 2;

    // 몸 상자: 기준점(PLAYER X, Y) 기준 (px)
    static final double BODY_L = GameConfig.BODY_LEFT * GameConfig.SCRATCH_PX_PER_M;
    static final double BODY_R = GameConfig.BODY_RIGHT * GameConfig.SCRATCH_PX_PER_M;
    static final double BODY_T = GameConfig.BODY_TOP * GameConfig.SCRATCH_PX_PER_M;
    static final double BODY_B = GameConfig.BODY_BOTTOM * GameConfig.SCRATCH_PX_PER_M;

    /** 볼록 조각 하나와 그 AABB */
    private record Piece(Convex convex, double minX, double minY, double maxX, double maxY) {
    }

    /** 장치 조각 하나: 몇 번 장치의, 어느 상태(켜짐 true / 꺼짐 false)일 때의 조각인지 */
    private record DevicePiece(int device, boolean whenOn, Piece piece) {
    }

    private final List<Piece> pieces = new ArrayList<>();
    /** 장치 조각들 (켜짐·꺼짐 모양 모두) */
    private final List<DevicePiece> devicePieces = new ArrayList<>();
    /** 장치 id → 번호 */
    private final Map<String, Integer> deviceIndex = new HashMap<>();
    /** 장치마다 지금 켜져 있는지 */
    private final boolean[] deviceOn;
    private final double gridX0, gridY0;
    private final int cols, rows;
    /** 칸마다 걸친 조각 번호들 */
    private final int[][] cells;
    /** 같은 조각을 두 번 검사하지 않게 찍어 두는 도장 */
    private final int[] stamp;
    private int stampNo;

    private final Sat sat = new Sat();
    private final Penetration pen = new Penetration();
    private final Transform terrainXf = new Transform();
    private final Transform shapeXf = new Transform();
    private final Rectangle body = new Rectangle(BODY_R - BODY_L, BODY_T - BODY_B);
    private final double bodyCx = (BODY_L + BODY_R) / 2, bodyCy = (BODY_T + BODY_B) / 2;
    private final Polygon hammer = octagon(HAMMER_HALF, HAMMER_CORNER);

    // 마지막 검사 결과 (원본도 반올림한 위치가 같으면 다시 검사하지 않는다: sensePX / sameHX)
    private double lastBodyX = Double.NaN, lastBodyY = Double.NaN;
    private boolean lastBodyHit;
    private double lastHamX = Double.NaN, lastHamY = Double.NaN;
    private boolean lastHamHit;

    /** 검사 횟수 (성능 확인용) */
    private long checks;

    /** terrain: MapData.terrain() 그대로 (m 단위 닫힌 단순 다각형들). 장치 없음 */
    TerrainCollider(List<Shape> terrain) {
        this(terrain, List.of());
    }

    /**
     * terrain: MapData.terrain(), devices: MapData.devices() (협동 장치, 처음엔 모두 꺼짐 = offShape).
     * 같은 id 가 두 번 나오면 뒤의 것은 무시한다.
     */
    TerrainCollider(List<Shape> terrain, List<MapData.Device> devices) {
        double scale = GameConfig.SCRATCH_PX_PER_M;
        for (Shape s : terrain) {
            for (List<Vector2> ring : rings(s, scale)) {
                for (Convex c : toConvexPieces(ring)) pieces.add(piece(c));
            }
        }
        for (MapData.Device d : devices == null ? List.<MapData.Device>of() : devices) {
            if (d == null || d.id() == null || deviceIndex.containsKey(d.id())) continue;
            int idx = deviceIndex.size();
            deviceIndex.put(d.id(), idx);
            addDeviceShape(idx, false, d.offShape(), scale);
            addDeviceShape(idx, true, d.onShape(), scale);
        }
        deviceOn = new boolean[deviceIndex.size()];
        // 격자 범위 = 모든 조각을 감싸는 상자
        double minX = 0, minY = 0, maxX = CELL, maxY = CELL;
        if (!pieces.isEmpty()) {
            minX = Double.MAX_VALUE;
            minY = Double.MAX_VALUE;
            maxX = -Double.MAX_VALUE;
            maxY = -Double.MAX_VALUE;
            for (Piece p : pieces) {
                minX = Math.min(minX, p.minX);
                minY = Math.min(minY, p.minY);
                maxX = Math.max(maxX, p.maxX);
                maxY = Math.max(maxY, p.maxY);
            }
        }
        gridX0 = Math.floor(minX / CELL) * CELL;
        gridY0 = Math.floor(minY / CELL) * CELL;
        cols = Math.max(1, (int) Math.ceil((maxX - gridX0) / CELL));
        rows = Math.max(1, (int) Math.ceil((maxY - gridY0) / CELL));
        List<List<Integer>> tmp = new ArrayList<>(cols * rows);
        for (int i = 0; i < cols * rows; i++) tmp.add(new ArrayList<>());
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i);
            for (int cy = cellY(p.minY); cy <= cellY(p.maxY); cy++) {
                for (int cx = cellX(p.minX); cx <= cellX(p.maxX); cx++) {
                    tmp.get(cy * cols + cx).add(i);
                }
            }
        }
        cells = new int[cols * rows][];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = tmp.get(i).stream().mapToInt(Integer::intValue).toArray();
        }
        stamp = new int[pieces.size()];
    }

    private void addDeviceShape(int device, boolean whenOn, Shape shape, double scale) {
        if (shape == null) return;
        for (List<Vector2> ring : rings(shape, scale)) {
            for (Convex c : toConvexPieces(ring)) devicePieces.add(new DevicePiece(device, whenOn, piece(c)));
        }
    }

    /** 볼록 조각 개수 (테스트·문서용, 장치 조각은 빼고) */
    int pieceCount() {
        return pieces.size();
    }

    // ------------------------------------------------------------------
    // 협동 장치 상태
    // ------------------------------------------------------------------

    /** 이 맵에 그 id 의 장치가 있는가 */
    boolean hasDevice(String id) {
        return deviceIndex.containsKey(id);
    }

    /** 장치가 지금 켜져 있는가 (모르는 id 면 false) */
    boolean isDeviceOn(String id) {
        Integer idx = deviceIndex.get(id);
        return idx != null && deviceOn[idx];
    }

    /**
     * 장치 상태를 바꾼다. 실제로 바뀌었으면 true (모르는 id 거나 같은 상태면 false).
     * 지형 모양이 바뀌므로 "같은 자리 검사 결과 재사용" 기억을 지운다.
     */
    boolean setDeviceOn(String id, boolean on) {
        Integer idx = deviceIndex.get(id);
        if (idx == null || deviceOn[idx] == on) return false;
        deviceOn[idx] = on;
        forgetLastChecks();
        return true;
    }

    /** 모든 장치를 끈다 (새 판) */
    void resetDevices() {
        java.util.Arrays.fill(deviceOn, false);
        forgetLastChecks();
    }

    private void forgetLastChecks() {
        lastBodyX = lastBodyY = Double.NaN;
        lastHamX = lastHamY = Double.NaN;
    }

    /** 지금까지 SAT 검사를 한 횟수 (성능 확인용) */
    long checkCount() {
        return checks;
    }

    /** 몸 상자를 기준점 (x, y) px 에 놓았을 때 지형과 겹치는가 */
    boolean bodyTouches(double x, double y) {
        if (x == lastBodyX && y == lastBodyY) return lastBodyHit;
        lastBodyX = x;
        lastBodyY = y;
        shapeXf.setTranslation(x + bodyCx, y + bodyCy);
        lastBodyHit = overlaps(body, x + BODY_L, y + BODY_B, x + BODY_R, y + BODY_T);
        return lastBodyHit;
    }

    /** 망치 머리를 가운데 (x, y) px 에 놓았을 때 지형과 겹치는가 */
    boolean hammerTouches(double x, double y) {
        if (x == lastHamX && y == lastHamY) return lastHamHit;
        lastHamX = x;
        lastHamY = y;
        shapeXf.setTranslation(x, y);
        lastHamHit = overlaps(hammer, x - HAMMER_HALF, y - HAMMER_HALF, x + HAMMER_HALF, y + HAMMER_HALF);
        return lastHamHit;
    }

    /** shape(이미 shapeXf 로 옮겨 둔 것)이 지형 조각이나 지금 상태의 장치 조각과 겹치는가 */
    private boolean overlaps(Convex shape, double minX, double minY, double maxX, double maxY) {
        return overlapsTerrain(shape, minX, minY, maxX, maxY) || overlapsDevices(shape, minX, minY, maxX, maxY);
    }

    /** 장치 조각 중 지금 상태의 것만 AABB → SAT */
    private boolean overlapsDevices(Convex shape, double minX, double minY, double maxX, double maxY) {
        for (DevicePiece dp : devicePieces) {
            if (deviceOn[dp.device] != dp.whenOn) continue;
            if (hits(shape, dp.piece, minX, minY, maxX, maxY)) return true;
        }
        return false;
    }

    /** 한 조각: AABB 로 거르고 SAT 로 정확히 */
    private boolean hits(Convex shape, Piece p, double minX, double minY, double maxX, double maxY) {
        if (p.maxX <= minX || p.minX >= maxX || p.maxY <= minY || p.minY >= maxY) return false;
        checks++;
        pen.clear();
        return sat.detect(shape, shapeXf, p.convex, terrainXf, pen) && pen.getDepth() > TOUCH_EPS;
    }

    /** shape(이미 shapeXf 로 옮겨 둔 것)이 AABB 안의 지형 조각 중 하나와 겹치는가 (격자로 후보 고르기) */
    private boolean overlapsTerrain(Convex shape, double minX, double minY, double maxX, double maxY) {
        if (pieces.isEmpty()) return false;
        int cx0 = cellX(minX), cx1 = cellX(maxX), cy0 = cellY(minY), cy1 = cellY(maxY);
        if (maxX < gridX0 || maxY < gridY0 || minX > gridX0 + cols * CELL || minY > gridY0 + rows * CELL) {
            return false; // 지형이 하나도 없는 곳
        }
        stampNo++;
        for (int cy = cy0; cy <= cy1; cy++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                for (int idx : cells[cy * cols + cx]) {
                    if (stamp[idx] == stampNo) continue;
                    stamp[idx] = stampNo;
                    // ④ AABB 로 먼저 거르고 dyn4j SAT 로 정확히
                    if (hits(shape, pieces.get(idx), minX, minY, maxX, maxY)) return true;
                }
            }
        }
        return false;
    }

    private int cellX(double x) {
        return Math.max(0, Math.min(cols - 1, (int) Math.floor((x - gridX0) / CELL)));
    }

    private int cellY(double y) {
        return Math.max(0, Math.min(rows - 1, (int) Math.floor((y - gridY0) / CELL)));
    }

    private static Piece piece(Convex c) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (Vector2 v : ((Polygon) c).getVertices()) {
            minX = Math.min(minX, v.x);
            minY = Math.min(minY, v.y);
            maxX = Math.max(maxX, v.x);
            maxY = Math.max(maxY, v.y);
        }
        return new Piece(c, minX, minY, maxX, maxY);
    }

    // ------------------------------------------------------------------
    // 다각형 준비: Shape → 꼭짓점 고리 → 볼록 조각
    // ------------------------------------------------------------------

    /**
     * Shape 의 닫힌 경로(고리)마다 꼭짓점 목록을 만든다 (×scale). 곡선이 있으면 짧은 선분으로 편다.
     * 이어진 같은 점과 한 줄 위에 놓인 가운데 점은 뺀다(dyn4j 가 싫어함). 반시계 방향으로 맞춘다.
     */
    static List<List<Vector2>> rings(Shape s, double scale) {
        List<List<Vector2>> out = new ArrayList<>();
        List<Vector2> cur = new ArrayList<>();
        double[] c = new double[6];
        for (PathIterator it = s.getPathIterator(null, 0.01); !it.isDone(); it.next()) {
            int type = it.currentSegment(c);
            if (type == PathIterator.SEG_MOVETO) {
                addRing(out, cur);
                cur = new ArrayList<>();
                cur.add(new Vector2(c[0] * scale, c[1] * scale));
            } else if (type == PathIterator.SEG_LINETO) {
                cur.add(new Vector2(c[0] * scale, c[1] * scale));
            } else if (type == PathIterator.SEG_CLOSE) {
                addRing(out, cur);
                cur = new ArrayList<>();
            }
        }
        addRing(out, cur);
        return out;
    }

    private static void addRing(List<List<Vector2>> out, List<Vector2> pts) {
        List<Vector2> p = cleanRing(pts);
        if (p.size() >= 3) out.add(p);
    }

    /** 겹친 점·일직선 점 빼기, 반시계로 맞추기 */
    static List<Vector2> cleanRing(List<Vector2> in) {
        List<Vector2> p = new ArrayList<>();
        for (Vector2 v : in) {
            if (p.isEmpty() || !p.get(p.size() - 1).equals(v, 1e-6)) p.add(v);
        }
        if (p.size() > 1 && p.get(0).equals(p.get(p.size() - 1), 1e-6)) p.remove(p.size() - 1);
        boolean removed = true;
        while (removed && p.size() >= 3) {
            removed = false;
            for (int i = 0; i < p.size(); i++) {
                Vector2 a = p.get((i + p.size() - 1) % p.size()), b = p.get(i), cc = p.get((i + 1) % p.size());
                double cross = (b.x - a.x) * (cc.y - b.y) - (b.y - a.y) * (cc.x - b.x);
                double len = a.distance(b) * b.distance(cc);
                if (Math.abs(cross) <= 1e-9 * Math.max(1, len)) {
                    p.remove(i);
                    removed = true;
                    break;
                }
            }
        }
        if (signedArea2(p) < 0) Collections.reverse(p);
        return p;
    }

    private static double signedArea2(List<Vector2> p) {
        double a = 0;
        for (int i = 0; i < p.size(); i++) {
            Vector2 u = p.get(i), v = p.get((i + 1) % p.size());
            a += u.x * v.y - v.x * u.y;
        }
        return a;
    }

    /** 반시계 고리 하나 → 볼록 조각들. 볼록하면 그대로, 오목하면 dyn4j 로 나눈다 */
    static List<Convex> toConvexPieces(List<Vector2> ring) {
        Vector2[] v = ring.toArray(new Vector2[0]);
        if (isConvex(ring)) {
            return List.of(new Polygon(v));
        }
        RuntimeException last = null;
        for (Decomposer d : new Decomposer[] {new EarClipping(), new Bayazit(), new SweepLine()}) {
            try {
                return d.decompose(v);
            } catch (RuntimeException e) {
                last = e; // 다음 방법으로
            }
        }
        throw new IllegalArgumentException("지형 다각형을 볼록 조각으로 나눌 수 없다 (자기 교차?): " + ring, last);
    }

    static boolean isConvex(List<Vector2> p) {
        for (int i = 0; i < p.size(); i++) {
            Vector2 a = p.get(i), b = p.get((i + 1) % p.size()), c = p.get((i + 2) % p.size());
            if ((b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) <= 0) return false;
        }
        return true;
    }

    /** 가운데가 원점인 반 너비 half 정사각형의 모서리를 corner 만큼 깎은 팔각형 (반시계) */
    static Polygon octagon(double half, double corner) {
        double k = half - corner;
        return new Polygon(
                new Vector2(half, -k), new Vector2(half, k), new Vector2(k, half), new Vector2(-k, half),
                new Vector2(-half, k), new Vector2(-half, -k), new Vector2(-k, -half), new Vector2(k, -half));
    }
}
