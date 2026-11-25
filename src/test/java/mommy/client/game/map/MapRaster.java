package mommy.client.game.map;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import mommy.client.api.MapData;

/**
 * 맵을 작은 칸(격자)으로 나눠 "땅인 칸 / 빈 칸"을 표시하고, 거리 변환으로 좁은 틈과 얇은 조각을 찾는다 (테스트 전용).
 *
 * <p><b>망치 끼임 틈 찾기</b> (지름 d 원판으로 빈 공간을 "열기" 하는 방법):
 * <ol>
 *   <li>빈 공간 중에서 지름 0.15 m 원판이 들어가는 곳 A, 지름 0.6 m 원판이 들어가는 곳 B 를 구한다.</li>
 *   <li>A 에는 있고 B 에는 없는 칸 = 망치 머리(0.2 m)는 들어가는데 넓지는 않은 좁은 곳.</li>
 *   <li>그 칸에서 가장 가까운 B 칸까지 거리 = 틈의 깊이. 이 값이 0.5 m 를 넘으면 "깊은 틈"(망치가 낄 수 있음).</li>
 * </ol>
 * 넓은 각(60도 이상) 모서리는 깊이가 0.3 m 이하로 나와서 걸리지 않고, 좁은 V 자 홈·좁은 굴뚝·딱 붙지 않은 조각 사이 틈은 걸린다.
 *
 * <p><b>얇은 조각 찾기</b>: 땅 칸을 지름 0.1 m 원판으로 "열기" 해서 사라지는 부분이 0.1 m 넘게 이어지면 얇은 가시다.
 *
 * <p>거리 변환은 Felzenszwalb-Huttenlocher 의 정확한 유클리드 거리 변환(1차원 포물선 아래 껍질)을 가로·세로로 두 번 쓴다.
 *
 * 담당: 맵팀
 */
final class MapRaster {

    /** 칸 크기 (m) */
    final double res;
    final int nx, ny;
    /** 땅인 칸. 번호 = j * nx + i, j = 0 이 맨 아래 줄 */
    final boolean[] solid;

    MapRaster(MapData map, double res) {
        this.res = res;
        this.nx = (int) Math.ceil(map.width() / res);
        this.ny = (int) Math.ceil(map.height() / res);
        BufferedImage img = new BufferedImage(nx, ny, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, nx, ny);
        // 월드(m, y 위로) → 이미지(칸, y 아래로)
        AffineTransform tf = new AffineTransform();
        tf.translate(0, ny);
        tf.scale(1 / res, -1 / res);
        g.setTransform(tf);
        g.setColor(Color.WHITE);
        for (Shape s : map.terrain()) g.fill(s);
        g.dispose();
        solid = new boolean[nx * ny];
        var raster = img.getRaster();
        int[] px = new int[1];
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                raster.getPixel(i, ny - 1 - j, px);
                solid[j * nx + i] = px[0] > 127;
            }
        }
    }

    double cellX(int idx) {
        return ((idx % nx) + 0.5) * res;
    }

    double cellY(int idx) {
        return ((idx / nx) + 0.5) * res;
    }

    // ------------------------------------------------------------------
    // 거리 변환
    // ------------------------------------------------------------------

    private static final double INF = 1e20;

    /**
     * feature 칸까지의 거리 제곱(칸 단위)을 모든 칸에 대해 구한다.
     * outsideIsFeature 면 격자 바깥 한 줄을 feature 로 본다 (바깥은 벽이라고 볼 때).
     */
    float[] distSq(boolean[] feature, boolean outsideIsFeature) {
        int w = nx + 2, h = ny + 2;
        double[] f = new double[w * h];
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                boolean feat;
                if (i == 0 || j == 0 || i == w - 1 || j == h - 1) feat = outsideIsFeature;
                else feat = feature[(j - 1) * nx + (i - 1)];
                f[j * w + i] = feat ? 0 : INF;
            }
        }
        int n = Math.max(w, h);
        double[] col = new double[n], out = new double[n], z = new double[n + 1];
        int[] v = new int[n];
        // 세로
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < h; j++) col[j] = f[j * w + i];
            edt1d(col, h, out, v, z);
            for (int j = 0; j < h; j++) f[j * w + i] = out[j];
        }
        // 가로
        for (int j = 0; j < h; j++) {
            System.arraycopy(f, j * w, col, 0, w);
            edt1d(col, w, out, v, z);
            System.arraycopy(out, 0, f, j * w, w);
        }
        float[] res2 = new float[nx * ny];
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) res2[j * nx + i] = (float) f[(j + 1) * w + (i + 1)];
        }
        return res2;
    }

    private static void edt1d(double[] f, int n, double[] d, int[] v, double[] z) {
        int k = 0;
        v[0] = 0;
        z[0] = -INF;
        z[1] = INF;
        for (int q = 1; q < n; q++) {
            double s = ((f[q] + (double) q * q) - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k]);
            while (s <= z[k]) {
                k--;
                s = ((f[q] + (double) q * q) - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k]);
            }
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = INF;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) k++;
            double dq = q - v[k];
            d[q] = dq * dq + f[v[k]];
        }
    }

    /** set 안에서 반지름 r 원판의 중심이 될 수 있는 칸 (원판이 set 밖에 닿지 않음) */
    boolean[] erode(boolean[] set, double r, boolean outsideInSet) {
        boolean[] notSet = new boolean[set.length];
        for (int k = 0; k < set.length; k++) notSet[k] = !set[k];
        float[] d2 = distSq(notSet, !outsideInSet);
        double lim = r / res + 0.5;
        boolean[] out = new boolean[set.length];
        for (int k = 0; k < set.length; k++) out[k] = set[k] && d2[k] > lim * lim;
        return out;
    }

    /** set 에서 반지름 r 안쪽인 칸 */
    boolean[] dilate(boolean[] set, double r) {
        float[] d2 = distSq(set, false);
        double lim = r / res + 0.5;
        boolean[] out = new boolean[set.length];
        for (int k = 0; k < set.length; k++) out[k] = d2[k] <= lim * lim;
        return out;
    }

    /** 반지름 r 원판으로 "열기" = 그 원판이 set 안에서 닿을 수 있는 모든 칸 */
    boolean[] open(boolean[] set, double r, boolean outsideInSet) {
        boolean[] o = dilate(erode(set, r, outsideInSet), r);
        for (int k = 0; k < o.length; k++) o[k] &= set[k];
        return o;
    }

    boolean[] free() {
        boolean[] f = new boolean[solid.length];
        for (int k = 0; k < f.length; k++) f[k] = !solid[k];
        return f;
    }

    // ------------------------------------------------------------------
    // 검사 결과
    // ------------------------------------------------------------------

    /** 문제 칸 덩어리 하나 (월드 좌표 상자와 가장 깊은 값) */
    record Blob(double x0, double y0, double x1, double y1, double maxDepth, int cells) {
        @Override
        public String toString() {
            return String.format("x %.2f~%.2f, y %.2f~%.2f (깊이 %.2f m, %d칸)", x0, x1, y0, y1, maxDepth, cells);
        }
    }

    /**
     * 좁은 틈 검사. 망치 머리가 들어가는 좁은 곳(minWidth~maxWidth) 중 넓은 곳에서 maxDepth 보다 깊이 들어간 칸들.
     * 결과 배열: 칸마다 깊이(m), 좁지 않은 칸은 0.
     */
    float[] narrowDepth(double minWidth, double maxWidth) {
        boolean[] free = free();
        boolean[] small = open(free, minWidth / 2, false);
        boolean[] big = open(free, maxWidth / 2, false);
        float[] d2 = distSq(big, false);
        float[] depth = new float[free.length];
        for (int k = 0; k < free.length; k++) {
            if (small[k] && !big[k]) depth[k] = (float) (Math.sqrt(d2[k]) * res);
        }
        return depth;
    }

    /** 얇은 조각 검사: 두께 minThick 보다 얇은 땅이 얼마나 길게 이어지는지(m). 얇지 않은 칸은 0 */
    float[] thinDepth(double minThick) {
        boolean[] opened = open(solid, minThick / 2, true);
        float[] d2 = distSq(opened, false);
        float[] depth = new float[solid.length];
        for (int k = 0; k < solid.length; k++) {
            if (solid[k] && !opened[k]) depth[k] = (float) (Math.sqrt(d2[k]) * res);
        }
        return depth;
    }

    /** depth > limit 인 칸을 8방향으로 이어 덩어리로 묶는다 */
    List<Blob> blobs(float[] depth, double limit) {
        boolean[] seen = new boolean[depth.length];
        List<Blob> out = new ArrayList<>();
        int[] stack = new int[depth.length];
        for (int s = 0; s < depth.length; s++) {
            if (seen[s] || depth[s] <= limit) continue;
            int top = 0;
            stack[top++] = s;
            seen[s] = true;
            int i0 = Integer.MAX_VALUE, j0 = Integer.MAX_VALUE, i1 = -1, j1 = -1, cells = 0;
            double maxD = 0;
            while (top > 0) {
                int c = stack[--top];
                int ci = c % nx, cj = c / nx;
                i0 = Math.min(i0, ci);
                i1 = Math.max(i1, ci);
                j0 = Math.min(j0, cj);
                j1 = Math.max(j1, cj);
                cells++;
                maxD = Math.max(maxD, depth[c]);
                for (int dj = -1; dj <= 1; dj++) {
                    for (int di = -1; di <= 1; di++) {
                        int ni = ci + di, nj = cj + dj;
                        if (ni < 0 || nj < 0 || ni >= nx || nj >= ny) continue;
                        int nk = nj * nx + ni;
                        if (!seen[nk] && depth[nk] > limit) {
                            seen[nk] = true;
                            stack[top++] = nk;
                        }
                    }
                }
            }
            out.add(new Blob(i0 * res, j0 * res, (i1 + 1) * res, (j1 + 1) * res, maxD, cells));
        }
        return out;
    }
}
