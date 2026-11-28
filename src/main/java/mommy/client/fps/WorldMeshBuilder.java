package mommy.client.fps;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeMap.Box;
import mommy.common.escape.EscapeMap.Lamp;
import mommy.common.escape.EscapeMap.Part;
import mommy.common.escape.EscapeMap.Surface;
import mommy.common.escape.EscapeMap.Zone;

/**
 * 탈출 맵 전체(방 바닥·벽·천장·계단·소품·장식 인형)를 사각형 면으로 바꾸고,
 * 고정 전등 빛을 텍스처에 미리 구워(bake) 층마다 메시 하나 + 텍스처 두 장(atlas)으로 만든다.
 *
 * 왜 굽나?
 *   JavaFX 3D(맥 ES2) 는 물체 하나에 실시간 조명을 3개까지만 쓴다. 전등이 스무 개 넘게 있어서
 *   전등 빛은 "스스로 빛나는 그림(selfIlluminationMap)" 으로 미리 그려 넣고, 실시간 조명은 손전등(나·상대)만 쓴다.
 *   diffuseMap(원래 색) 은 손전등·은은한 주변광을 받고, selfIlluminationMap(원래 색 × 구운 빛) 은 늘 더해진다.
 *   면이 수천 개라도 층마다 MeshView 하나라 그리기 호출이 두 번뿐이다(초당 60장 목표).
 *
 * 이 클래스는 JavaFX 를 쓰지 않는다 (배경 스레드에서 돌리고, 결과 숫자 배열만 FX 스레드로 넘긴다).
 * 좌표: 월드 (x 동, y 위, z 남). JavaFX 로는 (x, -y, -z) 로 바꿔 넣는다 (손잡이 방향이 그대로라 감김 방향도 그대로).
 *
 * 담당: 허윤(화면)
 */
final class WorldMeshBuilder {

    /** 텍스처 한 변 (px). 어느 그래픽 카드에서나 되는 크기 */
    static final int ATLAS_W = 2048, ATLAS_MAX_H = 2048;
    static final int PAD = 1;
    /** 구운 빛 전체 세기 */
    static final double LIGHT_GAIN = 1.3;

    enum Kind { FLOOR, CEIL, WALL, PROP }

    /** 사각형 면 하나. p0 에서 eu 로 wu(m), ev 로 wv(m). eu × ev = 바깥 법선 */
    static final class Quad {
        final double[] p0, eu, ev, n;
        final double wu, wv;
        final Kind kind;
        final Zone zone;
        final Surface surface;
        final boolean decal;
        final int level;
        final int variant;
        int tw, th, tx, ty; // 텍스처 안 자리 (px)

        Quad(double[] p0, double[] eu, double[] ev, double wu, double wv, Kind kind, Zone zone, Surface surface,
             boolean decal, int level, int variant) {
            this.p0 = p0;
            this.eu = eu;
            this.ev = ev;
            this.wu = wu;
            this.wv = wv;
            this.n = cross(eu, ev);
            this.kind = kind;
            this.zone = zone;
            this.surface = surface;
            this.decal = decal;
            this.level = level;
            this.variant = variant;
        }

        double[] point(double s, double t) {
            return new double[]{p0[0] + eu[0] * s + ev[0] * t, p0[1] + eu[1] * s + ev[1] * t, p0[2] + eu[2] * s + ev[2] * t};
        }
    }

    /** 층 하나의 결과 (FX 스레드가 TriangleMesh·이미지로 바꾼다) */
    static final class Result {
        float[] points, normals, texCoords;
        int[] faces;
        int atlasW, atlasH;
        int[] diffuse, glow;
        int quadCount;
        double density;
    }

    private static final double[] UP = {0, 1, 0}, DOWN = {0, -1, 0};
    private static final double[] PX = {1, 0, 0}, NX = {-1, 0, 0}, PZ = {0, 0, 1}, NZ = {0, 0, -1};

    private final EscapeMap map;

    WorldMeshBuilder(EscapeMap map) {
        this.map = map;
    }

    /** 덩어리마다 만든다: 층 둘 × 동·서 둘 = 넷 (덩어리마다 텍스처 한 장, 맵이 커도 그림이 흐려지지 않게) */
    Result[] build() {
        List<Quad> all = new ArrayList<>();
        addRooms(all);
        addStairs(all);
        for (Part p : map.parts()) addBox(all, p, 0);
        // 장식 인형은 상자 대신 둥근 메시로 따로 그린다 (DecorDolls)
        List<List<Quad>> chunks = new ArrayList<>();
        for (int i = 0; i < 4; i++) chunks.add(new ArrayList<>());
        double split = EscapeMap.W / 2.0;
        for (Quad q : all) {
            double cx = q.p0[0] + q.eu[0] * q.wu / 2 + q.ev[0] * q.wv / 2;
            chunks.get(q.level * 2 + (cx < split ? 0 : 1)).add(q);
        }
        Result[] out = new Result[4];
        for (int i = 0; i < 4; i++) out[i] = bake(chunks.get(i));
        return out;
    }

    // ==================================================================
    // 면 만들기
    // ==================================================================

    private void addRooms(List<Quad> out) {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int cz = 0; cz < EscapeMap.H; cz++) {
            for (int cx = 0; cx < EscapeMap.W; cx++) {
                double[][] open = map.openIntervals(cx, cz);
                if (open.length == 0) continue;
                boolean stairCell = map.zone(EscapeMap.F1, cx, cz) == Zone.STAIR;
                for (double[] iv : open) {
                    int level = stairCell ? EscapeMap.F1 : (iv[0] < EscapeMap.LEVEL_SPLIT_Y ? EscapeMap.B1 : EscapeMap.F1);
                    Zone zone = map.zone(level, cx, cz);
                    if (!stairCell) {
                        // 바닥 (위를 봄): eu = +x, ev = -z, p0 = 남서 모서리
                        out.add(new Quad(new double[]{cx, iv[0], cz + 1}, PX, NZ, 1, 1, Kind.FLOOR, zone, null, false, level, 0));
                    }
                    if (zone != Zone.OUTSIDE) {
                        // 천장 (아래를 봄): eu = +x, ev = +z, p0 = 북서 모서리
                        out.add(new Quad(new double[]{cx, iv[1], cz}, PX, PZ, 1, 1, Kind.CEIL, stairCell ? Zone.STAIR : zone, null, false,
                                stairCell ? EscapeMap.F1 : level, 0));
                    }
                }
                // 벽: 이웃 칸과 비교해 이 칸은 열렸는데 이웃은 막힌 높이 구간
                for (int[] d : dirs) {
                    double[][] other = map.openIntervals(cx + d[0], cz + d[1]);
                    for (double[] iv : open) {
                        for (double[] seg : subtract(iv, other)) {
                            for (double[] piece : splitAt(seg, EscapeMap.LEVEL_SPLIT_Y)) addWall(out, cx, cz, d, piece, stairCell);
                        }
                    }
                }
            }
        }
    }

    /** 칸 (cx,cz) 의 d 쪽 경계에 안쪽을 보는 벽 */
    private void addWall(List<Quad> out, int cx, int cz, int[] d, double[] seg, boolean stairCell) {
        double y0 = seg[0], h = seg[1] - seg[0];
        if (h < 1e-6) return;
        int level = stairCell ? EscapeMap.levelOf((seg[0] + seg[1]) / 2) : (y0 < EscapeMap.LEVEL_SPLIT_Y ? EscapeMap.B1 : EscapeMap.F1);
        Zone zone = map.zone(level, cx, cz);
        if (zone == Zone.SOLID) zone = Zone.STAIR;
        double[] p0;
        double[] eu;
        if (d[0] == 1) {        // 동쪽 경계 (x = cx+1), 서쪽(-x)을 봄 → eu = +z
            p0 = new double[]{cx + 1, y0, cz};
            eu = PZ;
        } else if (d[0] == -1) { // 서쪽 경계, 동쪽(+x)을 봄 → eu = -z
            p0 = new double[]{cx, y0, cz + 1};
            eu = NZ;
        } else if (d[1] == 1) {  // 남쪽 경계 (z = cz+1), 북쪽(-z)을 봄 → eu = -x
            p0 = new double[]{cx + 1, y0, cz + 1};
            eu = NX;
        } else {                 // 북쪽 경계, 남쪽(+z)을 봄 → eu = +x
            p0 = new double[]{cx, y0, cz};
            eu = PX;
        }
        out.add(new Quad(p0, eu, UP, 1, h, Kind.WALL, zone, null, false, level, 0));
    }

    /** 계단: 디딤판(위를 봄) + 챌판(아래쪽 = 남쪽을 봄) */
    private void addStairs(List<Quad> out) {
        EscapeMap.Stair s = map.stair();
        int n = s.steps();
        double run = s.length() / n, rise = (s.topY() - s.bottomY()) / n;
        double x0 = s.x0(), w = s.x1() + 1 - s.x0();
        double prevTop = s.topY();
        for (int i = 0; i < n; i++) {
            double top = s.topY() - (i + 0.5) * rise;
            double z0 = s.z0() + i * run;
            int level = EscapeMap.levelOf(top);
            // 디딤판: p0 = 남서, eu = +x, ev = -z
            out.add(new Quad(new double[]{x0, top, z0 + run}, PX, NZ, w, run, Kind.FLOOR, Zone.STAIR, null, false, level, 0));
            // 챌판: z = z0 에서 남쪽(+z)을 봄, 높이 top ~ prevTop. eu = +x
            out.add(new Quad(new double[]{x0, top, z0}, PX, UP, w, prevTop - top, Kind.WALL, Zone.STAIR, null, false, level, 0));
            prevTop = top;
        }
        // 맨 아래 챌판 (마지막 디딤판 ~ 지하 바닥)
        out.add(new Quad(new double[]{x0, s.bottomY(), s.z1() + 1}, PX, UP, w, prevTop - s.bottomY(), Kind.WALL, Zone.STAIR, null, false,
                EscapeMap.B1, 0));
    }

    /** 소품 상자 하나 → 면 다섯~여섯 개 (바닥에 닿은 밑면은 뺀다) */
    private void addBox(List<Quad> out, Part p, int variant) {
        Box b = p.box();
        int level = b.y0() + 0.01 < EscapeMap.LEVEL_SPLIT_Y ? EscapeMap.B1 : EscapeMap.F1;
        double dx = b.x1() - b.x0(), dy = b.y1() - b.y0(), dz = b.z1() - b.z0();
        if (dx < 1e-4 || dy < 1e-4 || dz < 1e-4) return;
        boolean deco = SurfaceArt.hasDecal(p.surface()) && p.facing() >= 0;
        // 윗면
        out.add(prop(new double[]{b.x0(), b.y1(), b.z1()}, PX, NZ, dx, dz, p, false, level, variant));
        // 밑면 (바닥에 붙어 있지 않을 때만)
        boolean onFloor = Math.abs(b.y0() - EscapeMap.F1_FLOOR) < 0.005 || Math.abs(b.y0() - EscapeMap.B1_FLOOR) < 0.005;
        if (!onFloor) out.add(prop(new double[]{b.x0(), b.y0(), b.z0()}, PX, PZ, dx, dz, p, false, level, variant));
        // 북(-z) / 남(+z) / 동(+x) / 서(-x)
        out.add(prop(new double[]{b.x1(), b.y0(), b.z0()}, NX, UP, dx, dy, p, deco && p.facing() == 0, level, variant));
        out.add(prop(new double[]{b.x0(), b.y0(), b.z1()}, PX, UP, dx, dy, p, deco && p.facing() == 2, level, variant));
        out.add(prop(new double[]{b.x1(), b.y0(), b.z1()}, NZ, UP, dz, dy, p, deco && p.facing() == 1, level, variant));
        out.add(prop(new double[]{b.x0(), b.y0(), b.z0()}, PZ, UP, dz, dy, p, deco && p.facing() == 3, level, variant));
    }

    private static Quad prop(double[] p0, double[] eu, double[] ev, double wu, double wv, Part p, boolean decal, int level, int variant) {
        return new Quad(p0, eu, ev, wu, wv, Kind.PROP, null, p.surface(), decal, level, variant);
    }

    // ==================================================================
    // 굽기: 텍스처 자리 잡기 → 텍셀마다 색과 빛 → 메시 숫자 배열
    // ==================================================================

    private Result bake(List<Quad> quads) {
        double density = 28;
        int height = 0;
        for (int attempt = 0; attempt < 8; attempt++) {
            height = pack(quads, density);
            if (height <= ATLAS_MAX_H) break;
            density *= 0.85;
        }
        Result r = new Result();
        r.density = density;
        r.atlasW = ATLAS_W;
        r.atlasH = Math.max(4, height);
        r.diffuse = new int[r.atlasW * r.atlasH];
        r.glow = new int[r.atlasW * r.atlasH];
        r.quadCount = quads.size();
        List<Lamp> lamps = map.lamps();
        IntStream.range(0, quads.size()).parallel().forEach(i -> paint(quads.get(i), r, lamps));
        buildMesh(quads, r);
        return r;
    }

    /** 선반 쌓기로 텍스처 자리를 정한다. 전체 높이(px)를 돌려준다 */
    private static int pack(List<Quad> quads, double density) {
        for (Quad q : quads) {
            double d = switch (q.kind) {
                case CEIL -> density * 0.5;
                case PROP -> q.decal ? 128 : density * 1.3;
                default -> density;
            };
            int max = q.decal ? 512 : 256;
            q.tw = Math.max(2, Math.min(max, (int) Math.ceil(q.wu * d)));
            q.th = Math.max(2, Math.min(max, (int) Math.ceil(q.wv * d)));
        }
        List<Quad> sorted = new ArrayList<>(quads);
        sorted.sort(Comparator.comparingInt((Quad q) -> q.th).reversed());
        int x = 0, y = 0, rowH = 0;
        for (Quad q : sorted) {
            int w = q.tw + 2 * PAD, h = q.th + 2 * PAD;
            if (x + w > ATLAS_W) {
                x = 0;
                y += rowH;
                rowH = 0;
            }
            q.tx = x + PAD;
            q.ty = y + PAD;
            x += w;
            rowH = Math.max(rowH, h);
        }
        return y + rowH;
    }

    /** 한 면의 텍셀을 채운다 (병렬: 면마다 자기 자리만 쓰므로 안전) */
    private void paint(Quad q, Result r, List<Lamp> lamps) {
        // 이 면을 비출 수 있는 전등 (같은 층, 벽에 안 가림, 거리 안)
        double[] c = q.point(q.wu / 2, q.wv / 2);
        double[] probe = {c[0] + q.n[0] * 0.08, c[1] + q.n[1] * 0.08, c[2] + q.n[2] * 0.08};
        List<Lamp> lit = new ArrayList<>();
        double reach = Math.hypot(q.wu, q.wv) / 2;
        for (Lamp L : lamps) {
            double d = dist(L.x(), L.y(), L.z(), c);
            if (d > L.radius() + reach) continue;
            if (!lampSees(L, probe, q.level)) continue;
            lit.add(L);
        }
        BufferedImage decal = null;
        if (q.decal) {
            int variant = Math.floorMod((int) (q.p0[0] * 13 + q.p0[2] * 7), 4);
            decal = SurfaceArt.decal(q.surface, q.tw, q.th, q.surface == Surface.DOLL_FACE ? variant : q.variant);
        }
        double emission = q.surface != null ? SurfaceArt.emission(q.surface) : 0;
        boolean horizontal = Math.abs(q.n[1]) > 0.5;
        for (int row = -PAD; row < q.th + PAD; row++) {
            int rr = Math.max(0, Math.min(q.th - 1, row));
            double t = (q.th - 1 - rr + 0.5) / q.th * q.wv;   // 아래 → 위
            for (int col = -PAD; col < q.tw + PAD; col++) {
                int cc = Math.max(0, Math.min(q.tw - 1, col));
                double s = (cc + 0.5) / q.tw * q.wu;
                double[] p = q.point(s, t);
                int base;
                if (decal != null) {
                    base = decal.getRGB(cc, rr) & 0xFFFFFF;
                } else if (q.kind == Kind.FLOOR) {
                    base = SurfaceArt.floor(q.zone, p[0], p[2]);
                } else if (q.kind == Kind.CEIL) {
                    base = SurfaceArt.ceiling(q.zone, p[0], p[2]);
                } else if (q.kind == Kind.WALL) {
                    double along = Math.abs(q.eu[0]) > 0.5 ? p[0] : p[2];
                    double h = p[1] - (q.level == EscapeMap.F1 ? EscapeMap.F1_FLOOR : EscapeMap.B1_FLOOR);
                    if (q.zone == Zone.STAIR) h = p[1] - map.stair().floorAt(p[2]);
                    base = SurfaceArt.wall(q.zone, along, p[1], h);
                } else {
                    double u = horizontal ? p[0] : (Math.abs(q.eu[0]) > 0.5 ? p[0] : p[2]);
                    double v = horizontal ? p[2] : p[1];
                    base = SurfaceArt.surface(q.surface, u, v);
                }
                double lr = 0, lg = 0, lb = 0;
                for (Lamp L : lit) {
                    double vx = L.x() - p[0], vy = L.y() - p[1], vz = L.z() - p[2];
                    double d = Math.sqrt(vx * vx + vy * vy + vz * vz);
                    if (d > L.radius()) continue;
                    double ndl = (vx * q.n[0] + vy * q.n[1] + vz * q.n[2]) / Math.max(1e-6, d);
                    if (ndl <= -0.05) continue;
                    double win = 1 - (d / L.radius()) * (d / L.radius());
                    double att = L.intensity() * win * win / (1 + (d / 2.2) * (d / 2.2)) * (0.25 + 0.75 * Math.max(0, ndl));
                    lr += ((L.rgb() >> 16) & 255) / 255.0 * att;
                    lg += ((L.rgb() >> 8) & 255) / 255.0 * att;
                    lb += (L.rgb() & 255) / 255.0 * att;
                }
                lr = tone(lr * LIGHT_GAIN);
                lg = tone(lg * LIGHT_GAIN);
                lb = tone(lb * LIGHT_GAIN);
                int br = (base >> 16) & 255, bg = (base >> 8) & 255, bb = base & 255;
                int gr = SurfaceArt.clamp255(br * (lr + emission)), gg = SurfaceArt.clamp255(bg * (lg + emission)), gb = SurfaceArt.clamp255(bb * (lb + emission));
                int idx = (q.ty + row) * r.atlasW + (q.tx + col);
                r.diffuse[idx] = 0xFF000000 | base;
                r.glow[idx] = 0xFF000000 | (gr << 16) | (gg << 8) | gb;
            }
        }
    }

    /** 밝은 곳이 하얗게 날아가지 않게 부드럽게 누른다 */
    private static double tone(double v) {
        return v <= 0 ? 0 : 1.15 * v / (1 + 0.6 * v);
    }

    /** 전등이 이 점을 비추는지: 같은 층(계단 안은 서로 통함) 이고 격자 벽에 안 가림 */
    private boolean lampSees(Lamp L, double[] p, int faceLevel) {
        int lampLevel = L.level();
        boolean inStairs = inStairWell(L.x(), L.z()) && inStairWell(p[0], p[2]);
        if (lampLevel != faceLevel && !inStairs) return false;
        int level = inStairs ? EscapeMap.F1 : faceLevel;
        // 전등보다 위에 있는 다른 층 천장 쪽은 이미 층으로 걸렀다. 격자 시야만 본다 (문은 닫힌 것으로)
        return map.lineOfSight(level, L.x(), L.z(), p[0], p[2], false);
    }

    private boolean inStairWell(double x, double z) {
        EscapeMap.Stair s = map.stair();
        return x >= s.x0() - 0.2 && x <= s.x1() + 1.2 && z >= s.z0() - 0.5 && z <= s.z1() + 1.5;
    }

    /** POINT_NORMAL_TEXCOORD 메시 배열 만들기 (JavaFX 좌표: x, -y, -z) */
    private static void buildMesh(List<Quad> quads, Result r) {
        int nq = quads.size();
        r.points = new float[nq * 4 * 3];
        r.normals = new float[nq * 3];
        r.texCoords = new float[nq * 4 * 2];
        r.faces = new int[nq * 2 * 9];
        for (int i = 0; i < nq; i++) {
            Quad q = quads.get(i);
            double[][] corners = {q.point(0, 0), q.point(q.wu, 0), q.point(q.wu, q.wv), q.point(0, q.wv)};
            for (int k = 0; k < 4; k++) {
                r.points[(i * 4 + k) * 3] = (float) corners[k][0];
                r.points[(i * 4 + k) * 3 + 1] = (float) -corners[k][1];
                r.points[(i * 4 + k) * 3 + 2] = (float) -corners[k][2];
            }
            r.normals[i * 3] = (float) q.n[0];
            r.normals[i * 3 + 1] = (float) -q.n[1];
            r.normals[i * 3 + 2] = (float) -q.n[2];
            float u0 = (float) q.tx / r.atlasW, u1 = (float) (q.tx + q.tw) / r.atlasW;
            float vTop = (float) q.ty / r.atlasH, vBottom = (float) (q.ty + q.th) / r.atlasH;
            float[] uv = {u0, vBottom, u1, vBottom, u1, vTop, u0, vTop};
            System.arraycopy(uv, 0, r.texCoords, i * 8, 8);
            int p = i * 4, t = i * 4, f = i * 18;
            int[] tri = {p, i, t, p + 1, i, t + 1, p + 2, i, t + 2, p, i, t, p + 2, i, t + 2, p + 3, i, t + 3};
            System.arraycopy(tri, 0, r.faces, f, 18);
        }
    }

    // ==================================================================
    // 작은 도구
    // ==================================================================

    /** 구간 a 에서 구간 목록 bs 를 뺀 나머지 */
    static List<double[]> subtract(double[] a, double[][] bs) {
        List<double[]> cur = new ArrayList<>();
        cur.add(new double[]{a[0], a[1]});
        for (double[] b : bs) {
            List<double[]> next = new ArrayList<>();
            for (double[] c : cur) {
                if (b[1] <= c[0] || b[0] >= c[1]) {
                    next.add(c);
                    continue;
                }
                if (b[0] > c[0]) next.add(new double[]{c[0], b[0]});
                if (b[1] < c[1]) next.add(new double[]{b[1], c[1]});
            }
            cur = next;
        }
        cur.removeIf(c -> c[1] - c[0] < 1e-6);
        return cur;
    }

    private static List<double[]> splitAt(double[] seg, double y) {
        if (seg[0] < y && seg[1] > y) return List.of(new double[]{seg[0], y}, new double[]{y, seg[1]});
        return List.of(seg);
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double dist(double x, double y, double z, double[] p) {
        return Math.sqrt((x - p[0]) * (x - p[0]) + (y - p[1]) * (y - p[1]) + (z - p[2]) * (z - p[2]));
    }
}
