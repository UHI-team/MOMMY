package mommy.client.game.map;

import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

/**
 * 지형 다각형 하나를 꼭짓점 순서대로 적어 만드는 도구.
 * 꼭짓점마다 "둥글리기 반지름"을 줄 수 있어서, 모서리를 원호로 깎아 매끈한 바위·판자 모양을 만든다.
 * <ul>
 *   <li>{@link #p(double, double, double)}: 반지름 r 로 둥글린 꼭짓점 (r = 0 이면 뾰족한 그대로)</li>
 *   <li>{@link #bump}: 선분 위에 반원(반타원) 혹을 얹는다. 혹 밑동은 선분과 직각으로 만나서 좁은 홈이 안 생긴다</li>
 *   <li>{@link #arc}: 원(타원) 호의 꼭짓점들을 그대로 넣는다 (둥근 바위, 둔덕)</li>
 * </ul>
 * 결과는 직선만 쓰는 닫힌 {@link Path2D} 라서 물리팀이 그대로 꼭짓점 배열로 바꿀 수 있다.
 *
 * 담당: 맵팀
 */
final class Outline {

    /** 둥글린 모서리 하나를 몇 조각 직선으로 나눌지 (반지름이 크면 더 잘게) */
    private static final double ARC_STEP = 0.18;

    /** 꼭짓점 {x, y, 둥글리기 반지름} */
    private final List<double[]> pts = new ArrayList<>();

    /** 반지름 r 로 둥글린 꼭짓점 */
    Outline p(double x, double y, double r) {
        pts.add(new double[] {x, y, r});
        return this;
    }

    /** 둥글리지 않는 꼭짓점 (벽·바닥에 딱 붙는 점 등) */
    Outline sharp(double x, double y) {
        return p(x, y, 0);
    }

    /**
     * 타원 호의 꼭짓점들을 넣는다. 각도는 도 단위, 반시계가 + 방향.
     * 시작·끝 점도 들어간다. (둥글리지 않음)
     */
    Outline arc(double cx, double cy, double rx, double ry, double fromDeg, double toDeg, int segments) {
        for (int i = 0; i <= segments; i++) {
            double a = Math.toRadians(fromDeg + (toDeg - fromDeg) * i / segments);
            sharp(cx + rx * Math.cos(a), cy + ry * Math.sin(a));
        }
        return this;
    }

    /**
     * (x0, y0) → (x1, y1) 로 가는 윗면 위에 혹을 얹는다.
     * 혹 가운데는 선 위의 x = cx 인 점, 선을 따라 반지름 r, 위로 높이 h 인 반타원이다.
     * 꼭짓점은 진행 방향(x0 → x1) 순서로 들어가므로, 윗면을 따라 적는 도중에 부르면 된다.
     * (혹 앞뒤 꼭짓점 x0, x1 자체는 넣지 않는다)
     */
    Outline bump(double x0, double y0, double x1, double y1, double cx, double r, double h, int segments) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        double dx = (x1 - x0) / len, dy = (y1 - y0) / len;
        // 위쪽(y+)을 향하는 법선
        double nx = -dy, ny = dx;
        if (ny < 0) {
            nx = -nx;
            ny = -ny;
        }
        double t = (cx - x0) / (x1 - x0);
        double ccx = x0 + (x1 - x0) * t, ccy = y0 + (y1 - y0) * t;
        for (int i = 0; i <= segments; i++) {
            double a = Math.PI * i / segments;
            double along = -r * Math.cos(a), up = h * Math.sin(a);
            sharp(ccx + dx * along + nx * up, ccy + dy * along + ny * up);
        }
        return this;
    }

    /**
     * (x0, y0) → (x1, y1) 로 가는 아랫면에 아래로 매달린 들보(폭 w, 깊이 depth)를 단다. 가운데 x = cx.
     * 들보 아래 모서리는 r 로 둥글린다. 진행 방향 순서로 꼭짓점이 들어간다.
     */
    Outline hang(double x0, double y0, double x1, double y1, double cx, double w, double depth, double r) {
        double dir = Math.signum(x1 - x0);
        double xa = cx - dir * w / 2, xb = cx + dir * w / 2;
        double ya = y0 + (y1 - y0) * (xa - x0) / (x1 - x0);
        double yb = y0 + (y1 - y0) * (xb - x0) / (x1 - x0);
        double bottom = Math.min(ya, yb) - depth;
        return sharp(xa, ya).p(xa, bottom, r).p(xb, bottom, r).sharp(xb, yb);
    }

    /** 둥글리기를 적용한 최종 꼭짓점 목록 {x, y} */
    List<double[]> vertices() {
        int n = pts.size();
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double[] p = pts.get(i);
            double r = p[2];
            if (r <= 0) {
                out.add(new double[] {p[0], p[1]});
                continue;
            }
            double[] a = pts.get((i + n - 1) % n), b = pts.get((i + 1) % n);
            double lenA = Math.hypot(a[0] - p[0], a[1] - p[1]);
            double lenB = Math.hypot(b[0] - p[0], b[1] - p[1]);
            double ux = (a[0] - p[0]) / lenA, uy = (a[1] - p[1]) / lenA;
            double vx = (b[0] - p[0]) / lenB, vy = (b[1] - p[1]) / lenB;
            double cos = Math.max(-1, Math.min(1, ux * vx + uy * vy));
            double theta = Math.acos(cos); // 두 변 사이 각
            if (theta > Math.toRadians(176) || theta < Math.toRadians(2)) {
                out.add(new double[] {p[0], p[1]});
                continue;
            }
            double t = r / Math.tan(theta / 2);
            double tMax = 0.45 * Math.min(lenA, lenB);
            if (t > tMax) {
                t = tMax;
                r = t * Math.tan(theta / 2);
            }
            // 두 접점과 원의 중심
            double t1x = p[0] + ux * t, t1y = p[1] + uy * t;
            double t2x = p[0] + vx * t, t2y = p[1] + vy * t;
            double bx = ux + vx, by = uy + vy;
            double bl = Math.hypot(bx, by);
            double d = r / Math.sin(theta / 2);
            double cx = p[0] + bx / bl * d, cy = p[1] + by / bl * d;
            double a1 = Math.atan2(t1y - cy, t1x - cx), a2 = Math.atan2(t2y - cy, t2x - cx);
            double sweep = a2 - a1;
            while (sweep > Math.PI) sweep -= 2 * Math.PI;
            while (sweep < -Math.PI) sweep += 2 * Math.PI;
            int seg = Math.max(2, (int) Math.ceil(Math.abs(sweep) * r / ARC_STEP));
            for (int k = 0; k <= seg; k++) {
                double ang = a1 + sweep * k / seg;
                out.add(new double[] {cx + r * Math.cos(ang), cy + r * Math.sin(ang)});
            }
        }
        // 좌표를 0.1 mm 단위로 맞춘다. 서로 떨어진 변이 정확히 한 직선 위에 놓이면
        // dyn4j Bayazit 볼록 분해가 계산 오차로 실패하는 일이 있어서, 끝자리를 정리해 둔다
        for (double[] q : out) {
            q[0] = Math.round(q[0] * 1e4) / 1e4;
            q[1] = Math.round(q[1] * 1e4) / 1e4;
        }
        // 너무 가까운 이웃 점은 합친다 (물리 엔진이 길이 0 인 변을 싫어한다)
        List<double[]> clean = new ArrayList<>();
        for (double[] q : out) {
            if (!clean.isEmpty()) {
                double[] last = clean.get(clean.size() - 1);
                if (Math.hypot(q[0] - last[0], q[1] - last[1]) < 0.02) continue;
            }
            clean.add(q);
        }
        while (clean.size() > 3) {
            double[] f = clean.get(0), l = clean.get(clean.size() - 1);
            if (Math.hypot(f[0] - l[0], f[1] - l[1]) < 0.02) clean.remove(clean.size() - 1);
            else break;
        }
        // 거의 일직선(꺾임 1.5도 미만)인 꼭짓점은 뺀다. dyn4j 볼록 분해(Bayazit)가 이런 점에서 계산이 흔들린다
        boolean removed = true;
        while (removed && clean.size() > 3) {
            removed = false;
            for (int i = 0; i < clean.size() && clean.size() > 3; i++) {
                double[] a = clean.get((i + clean.size() - 1) % clean.size());
                double[] p = clean.get(i);
                double[] b = clean.get((i + 1) % clean.size());
                double e1x = p[0] - a[0], e1y = p[1] - a[1], e2x = b[0] - p[0], e2y = b[1] - p[1];
                double cross = e1x * e2y - e1y * e2x, dot = e1x * e2x + e1y * e2y;
                if (dot > 0 && Math.abs(cross) < Math.sin(Math.toRadians(1.5)) * Math.hypot(e1x, e1y)
                        * Math.hypot(e2x, e2y)) {
                    clean.remove(i);
                    removed = true;
                    i--;
                }
            }
        }
        return clean;
    }

    /** 닫힌 다각형 (직선만) */
    Path2D.Double toPath() {
        List<double[]> v = vertices();
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO, v.size() + 1);
        path.moveTo(v.get(0)[0], v.get(0)[1]);
        for (int i = 1; i < v.size(); i++) path.lineTo(v.get(i)[0], v.get(i)[1]);
        path.closePath();
        return path;
    }

    /** 축에 나란한 직사각형 (모서리 둥글리기 r) */
    static Outline box(double x0, double y0, double x1, double y1, double r) {
        return new Outline().p(x0, y0, r).p(x1, y0, r).p(x1, y1, r).p(x0, y1, r);
    }

    /**
     * 원 가운데 (cx, cy), 반지름 r 인 원에서 y = cutY 보다 위쪽 부분 (활꼴).
     * 띠 위에 반쯤 묻힌 관·바위를 만들 때 cutY 를 띠 속에 두면, 띠 아랫면 밖으로 원이 삐져나오지 않는다.
     */
    static Outline cap(double cx, double cy, double r, double cutY, int segments) {
        double a0 = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, (cutY - cy) / r))));
        return new Outline().arc(cx, cy, r, r, a0, 180 - a0, segments);
    }

    /** 원 (segments 조각 정다각형) */
    static Outline circle(double cx, double cy, double r, int segments) {
        return new Outline().arc(cx, cy, r, r, 0, 360.0 * (segments - 1) / segments, segments - 1);
    }
}
