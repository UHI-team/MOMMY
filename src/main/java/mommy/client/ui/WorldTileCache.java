package mommy.client.ui;

import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Shape;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;

/**
 * 움직이지 않는 세상(지형 + 움직이지 않는 장식)을 TILE×TILE 기기 픽셀 조각(타일)으로 미리 그려 두고,
 * 매 프레임에는 화면에 걸친 조각만 drawImage 로 붙인다. (12주차 잔랙 해결)
 *
 * 왜: 지형을 매 프레임 질감·그늘·윤곽선까지 새로 칠하면 레티나(2배) 화면에서 한 장에 100 ms 넘게 걸려
 *     초당 5~8 장밖에 못 그렸다(프로파일러로 재 보니 그리기 시간의 70% 가 TerrainPainter.paintTerrain).
 *     지형은 움직이지 않으니 한 번만 그려 두면 된다.
 *
 * 방법
 *   - 기기 픽셀 배율 S = (1 m 당 화면 px) × (화면 배율, 레티나면 2). 월드 (x, y) 는 기기 좌표 (x·S, −y·S) 의 "큰 그림" 위에 있고,
 *     이 큰 그림을 TILE 칸으로 자른 것이 조각 (tx, ty) 다. 조각끼리는 정수 픽셀만큼만 어긋나서 이음매가 안 보인다.
 *   - 그릴 때는 Graphics2D 의 변환을 기기 픽셀(단위 행렬)로 바꾸고, 월드 원점의 기기 위치를 정수로 반올림해 조각을 붙인다
 *     (늘이거나 줄이지 않으니 흐려지지 않고 빠르다). 캐릭터는 그대로 소수 픽셀 위치로 그리므로 차이는 반 화면 픽셀 이하.
 *   - 화면 둘레 한 칸까지는 뒤에서(일꾼 스레드 하나) 미리 그려 둔다. 그래도 없는 조각은 그 자리에서 바로 그린다.
 *   - 아무것도 없는 조각(빈 하늘)은 그림을 만들지 않는다. 조각은 MAX_TILES 개까지 두고, 화면에서 먼 것부터 버린다.
 *   - 배율이나 맵이 바뀌면(창 크기 변경 등) 모두 버리고 새로 그린다.
 *
 * 변환에 회전·기울임이 있으면(쓰지 않지만) 예전처럼 바로 그린다.
 * 그리기 스레드: paint 는 EDT. 조각 그리기는 EDT 또는 일꾼 스레드에서 각자 자기 BufferedImage 에만 그린다
 *   (TerrainPainter·DecorPainter·MaterialTextures 의 맵별 캐시는 synchronized).
 *
 * 담당: 팀장(성능)
 */
final class WorldTileCache {

    /** 조각 한 변 (기기 px) */
    static final int TILE = 512;
    /** 들고 있을 조각 수 (512×512×4 바이트 = 1 MB 짜리) */
    static final int MAX_TILES = 80;
    /** 지형 그늘·윤곽선이 조각 밖으로 번지는 만큼 더 넓게 본다 (m) */
    private static final double MARGIN_M = 0.6;

    /** 빈 조각 표시 (그림 없음) */
    private static final BufferedImage EMPTY = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);

    private final Map<Long, BufferedImage> tiles = new ConcurrentHashMap<>();
    private final Map<Long, Boolean> pending = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "world-tiles");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** 지금 조각들이 어떤 맵·배율로 그려졌는지. 바뀌면 세대(generation)를 올려 늦게 끝난 옛 조각을 버린다 */
    private volatile MapData map;
    private volatile double scale;
    private volatile int generation;

    /** 지형 + 움직이지 않는 장식을 그린다. g 는 화면 좌표(px)의 Graphics2D */
    void paint(Graphics2D g, MapData map, CameraView cam, int w, int h) {
        if (map == null || cam == null) return;
        AffineTransform base = g.getTransform();
        double ds = base.getScaleX();
        if (base.getShearX() != 0 || base.getShearY() != 0 || ds <= 0 || Math.abs(ds - base.getScaleY()) > 1e-9) {
            DecorPainter.paintStatic(withWorld(g, cam, w, h), map, TerrainPainter.viewRect(cam, w, h, 0.5));
            TerrainPainter.paintTerrain(g, map, cam, w, h);
            return;
        }
        double ppm = cam.pixelsPerMeter();
        double s = ppm * ds;
        if (map != this.map || Math.abs(s - scale) > 1e-6) reset(map, s);

        // 월드 원점의 기기 픽셀 위치 (정수로 맞춰서 조각을 늘이지 않고 붙인다)
        long ox = Math.round(base.getTranslateX() + ds * (w / 2.0 - cam.centerX() * ppm));
        long oy = Math.round(base.getTranslateY() + ds * (h / 2.0 + cam.centerY() * ppm));
        double dx0 = base.getTranslateX(), dy0 = base.getTranslateY();
        double dx1 = dx0 + w * ds, dy1 = dy0 + h * ds;
        int tx0 = (int) Math.floorDiv((long) Math.floor(dx0) - ox, TILE);
        int tx1 = (int) Math.floorDiv((long) Math.ceil(dx1) - 1 - ox, TILE);
        int ty0 = (int) Math.floorDiv((long) Math.floor(dy0) - oy, TILE);
        int ty1 = (int) Math.floorDiv((long) Math.ceil(dy1) - 1 - oy, TILE);

        GraphicsConfiguration gc = g.getDeviceConfiguration();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setTransform(new AffineTransform());
            for (int ty = ty0; ty <= ty1; ty++) {
                for (int tx = tx0; tx <= tx1; tx++) {
                    BufferedImage img = tiles.get(key(tx, ty));
                    if (img == null) img = renderNow(tx, ty, gc);
                    if (img != EMPTY) g2.drawImage(img, (int) (tx * (long) TILE + ox), (int) (ty * (long) TILE + oy), null);
                }
            }
        } finally {
            g2.dispose();
        }
        prefetch(tx0 - 1, tx1 + 1, ty0 - 1, ty1 + 1, gc);
        evict(tx0, tx1, ty0, ty1);
    }

    /** 일꾼 스레드를 멈춘다 (등반 화면을 닫을 때) */
    void clear() {
        reset(null, 0);
    }

    // ------------------------------------------------------------------

    private void reset(MapData m, double s) {
        generation++;
        map = m;
        scale = s;
        tiles.clear();
        pending.clear();
    }

    private static long key(int tx, int ty) {
        return ((long) tx << 32) ^ (ty & 0xffffffffL);
    }

    private BufferedImage renderNow(int tx, int ty, GraphicsConfiguration gc) {
        BufferedImage img = render(map, scale, tx, ty, gc);
        tiles.put(key(tx, ty), img);
        return img;
    }

    private void prefetch(int tx0, int tx1, int ty0, int ty1, GraphicsConfiguration gc) {
        MapData m = map;
        double s = scale;
        int gen = generation;
        // 화면 가운데에 가까운 조각부터
        List<long[]> want = new ArrayList<>();
        double cx = (tx0 + tx1) / 2.0, cy = (ty0 + ty1) / 2.0;
        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                long k = key(tx, ty);
                if (tiles.containsKey(k) || pending.containsKey(k)) continue;
                want.add(new long[]{tx, ty, (long) ((tx - cx) * (tx - cx) + (ty - cy) * (ty - cy))});
            }
        }
        want.sort((a, b) -> Long.compare(a[2], b[2]));
        for (long[] t : want) {
            int tx = (int) t[0], ty = (int) t[1];
            long k = key(tx, ty);
            pending.put(k, Boolean.TRUE);
            worker.execute(() -> {
                try {
                    if (gen != generation) return;
                    BufferedImage img = render(m, s, tx, ty, gc);
                    if (gen == generation) tiles.putIfAbsent(k, img);
                } catch (RuntimeException e) {
                    System.err.println("[tiles] 조각 그리기 오류: " + e);
                } finally {
                    pending.remove(k);
                }
            });
        }
    }

    /** 보이는 범위에서 먼 조각부터 버려 MAX_TILES 개 아래로 */
    private void evict(int tx0, int tx1, int ty0, int ty1) {
        if (tiles.size() <= MAX_TILES) return;
        double cx = (tx0 + tx1) / 2.0, cy = (ty0 + ty1) / 2.0;
        List<Long> keys = new ArrayList<>(tiles.keySet());
        keys.sort((a, b) -> Double.compare(dist(b, cx, cy), dist(a, cx, cy))); // 먼 것 먼저
        for (int i = 0; i < keys.size() && tiles.size() > MAX_TILES; i++) {
            long k = keys.get(i);
            int tx = (int) (k >> 32), ty = (int) k;
            if (tx >= tx0 - 1 && tx <= tx1 + 1 && ty >= ty0 - 1 && ty <= ty1 + 1) continue;
            tiles.remove(k);
        }
    }

    private static double dist(long k, double cx, double cy) {
        int tx = (int) (k >> 32), ty = (int) k;
        return (tx - cx) * (tx - cx) + (ty - cy) * (ty - cy);
    }

    /** 조각 (tx, ty) 하나를 그린다. 아무것도 없으면 EMPTY */
    static BufferedImage render(MapData map, double s, int tx, int ty, GraphicsConfiguration gc) {
        if (map == null || s <= 0) return EMPTY;
        // 이 조각이 덮는 월드 사각형: 기기 x ∈ [tx·T, (tx+1)·T) → 월드 x = 기기 x / S, 기기 y = −월드 y · S
        double x0 = tx * (double) TILE / s, x1 = (tx + 1) * (double) TILE / s;
        double y1 = -ty * (double) TILE / s, y0 = -(ty + 1) * (double) TILE / s;
        Rectangle2D area = new Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0);
        Rectangle2D view = new Rectangle2D.Double(x0 - MARGIN_M, y0 - MARGIN_M, x1 - x0 + 2 * MARGIN_M, y1 - y0 + 2 * MARGIN_M);
        if (!touches(map, view)) return EMPTY;

        BufferedImage img = gc != null ? gc.createCompatibleImage(TILE, TILE, Transparency.TRANSLUCENT)
                : new BufferedImage(TILE, TILE, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D tg = img.createGraphics();
        try {
            UiStyle.smooth(tg);
            AffineTransform wt = new AffineTransform();
            wt.translate(-tx * (double) TILE, -ty * (double) TILE);
            wt.scale(s, -s);
            Graphics2D dg = (Graphics2D) tg.create();
            try {
                dg.transform(wt);
                DecorPainter.paintStatic(dg, map, view);
            } finally {
                dg.dispose();
            }
            TerrainPainter.paintTerrain(tg, map, wt, s, view);
        } finally {
            tg.dispose();
        }
        return img;
    }

    /** 이 월드 사각형에 지형이나 움직이지 않는 장식이 걸치는지 */
    private static boolean touches(MapData map, Rectangle2D view) {
        for (Shape t : map.terrain()) {
            if (t.getBounds2D().intersects(view)) return true;
        }
        for (MapData.Decor d : map.decor()) {
            if (DecorPainter.isAnimated(d.kind())) continue;
            double r = Math.max(d.w(), d.h()) * 0.75 + 0.3;
            if (d.x() + r >= view.getMinX() && d.x() - r <= view.getMaxX()
                    && d.y() + r >= view.getMinY() && d.y() - r <= view.getMaxY()) return true;
        }
        return false;
    }

    private static Graphics2D withWorld(Graphics2D g, CameraView cam, int w, int h) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.transform(cam.worldToScreen(w, h));
        return g2;
    }
}
