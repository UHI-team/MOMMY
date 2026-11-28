package mommy.client.fps.model;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

/**
 * 외부 3D 모델 읽기 (JavaFX 를 쓰지 않는 부분 — 화면 없이 테스트할 수 있다).
 *
 *   GLB (glTF 2.0 바이너리): 메시(POSITION·TEXCOORD_0·indices), 노드 변환(matrix 또는 이동·회전·크기), 재료의
 *        baseColorTexture(파일 안에 넣은 PNG/JPEG) 또는 baseColorFactor. 뼈대·애니메이션 트랙은 읽지 않는다 —
 *        달리기는 프레임마다 구운 파일(run_00.glb …)을 차례로 바꿔 끼운다.
 *   OBJ (+ MTL): v·vt·f(삼각형·사각형·다각형), usemtl·mtllib(Kd, map_Kd 그림).
 *
 * 결과는 Part 목록(재료마다 한 덩어리)이고 좌표는 파일 그대로(y 위). 크기·발 위치 맞추기는 ModelSet 이 한다.
 *
 * 담당: 허윤(화면)
 */
public final class ModelLoader {

    private ModelLoader() {
    }

    /** 재료 하나의 삼각형 묶음. uv 는 JavaFX 식(v 0 = 그림 위) */
    public static final class Part {
        public final float[] positions;   // x,y,z …
        public final float[] uvs;         // u,v … (없으면 길이 0)
        public final int[] indices;       // 삼각형
        public final BufferedImage texture; // 없으면 null
        public final float[] color;       // r,g,b,a (0~1)

        Part(float[] positions, float[] uvs, int[] indices, BufferedImage texture, float[] color) {
            this.positions = positions;
            this.uvs = uvs;
            this.indices = indices;
            this.texture = texture;
            this.color = color;
        }

        public int triangleCount() {
            return indices.length / 3;
        }
    }

    /** url 의 확장자(.glb / .obj)로 골라 읽는다 */
    public static List<Part> load(URL url) throws IOException {
        String name = url.getPath().toLowerCase();
        try (InputStream in = url.openStream()) {
            byte[] bytes = in.readAllBytes();
            if (name.endsWith(".glb")) return readGlb(bytes);
            if (name.endsWith(".obj")) return readObj(new String(bytes, StandardCharsets.UTF_8), url);
        }
        throw new IOException("모르는 모델 형식: " + url);
    }

    // ==================================================================
    // GLB
    // ==================================================================

    public static List<Part> readGlb(byte[] data) throws IOException {
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (bb.getInt(0) != 0x46546C67) throw new IOException("GLB 가 아님");
        int len = bb.getInt(8);
        int off = 12;
        String json = null;
        ByteBuffer bin = null;
        while (off + 8 <= Math.min(len, data.length)) {
            int clen = bb.getInt(off), ctype = bb.getInt(off + 4);
            if (ctype == 0x4E4F534A) json = new String(data, off + 8, clen, StandardCharsets.UTF_8);
            else if (ctype == 0x004E4942) bin = ByteBuffer.wrap(data, off + 8, clen).slice().order(ByteOrder.LITTLE_ENDIAN);
            off += 8 + clen;
        }
        if (json == null) throw new IOException("GLB 에 JSON 이 없음");
        Map<String, Object> gltf = MiniJson.obj(MiniJson.parse(json));
        Gltf g = new Gltf(gltf, bin);
        List<Part> out = new ArrayList<>();
        List<Object> scenes = MiniJson.arr(gltf.get("scenes"));
        List<Object> roots;
        if (!scenes.isEmpty()) {
            roots = MiniJson.arr(MiniJson.obj(scenes.get(MiniJson.num(gltf.get("scene"), 0))).get("nodes"));
        } else {
            roots = new ArrayList<>();
            for (int i = 0; i < MiniJson.arr(gltf.get("nodes")).size(); i++) roots.add((double) i);
        }
        for (Object r : roots) g.node(MiniJson.num(r, 0), identity(), out);
        if (out.isEmpty()) throw new IOException("GLB 에 그릴 메시가 없음");
        return out;
    }

    /** glTF 해석 상태 */
    private static final class Gltf {
        final Map<String, Object> root;
        final ByteBuffer bin;
        final Map<Integer, BufferedImage> images = new HashMap<>();

        Gltf(Map<String, Object> root, ByteBuffer bin) {
            this.root = root;
            this.bin = bin;
        }

        List<Object> list(String k) {
            return MiniJson.arr(root.get(k));
        }

        void node(int index, double[] parent, List<Part> out) throws IOException {
            Map<String, Object> n = MiniJson.obj(list("nodes").get(index));
            double[] m = mul(parent, local(n));
            if (n.containsKey("mesh")) mesh(MiniJson.num(n.get("mesh"), 0), m, out);
            for (Object c : MiniJson.arr(n.get("children"))) node(MiniJson.num(c, 0), m, out);
        }

        void mesh(int index, double[] m, List<Part> out) throws IOException {
            Map<String, Object> mesh = MiniJson.obj(list("meshes").get(index));
            for (Object po : MiniJson.arr(mesh.get("primitives"))) {
                Map<String, Object> p = MiniJson.obj(po);
                if (MiniJson.num(p.get("mode"), 4) != 4) continue; // 삼각형만
                Map<String, Object> attr = MiniJson.obj(p.get("attributes"));
                if (!attr.containsKey("POSITION")) continue;
                float[] pos = floats(MiniJson.num(attr.get("POSITION"), 0));
                for (int i = 0; i + 2 < pos.length; i += 3) {
                    double x = pos[i], y = pos[i + 1], z = pos[i + 2];
                    pos[i] = (float) (m[0] * x + m[4] * y + m[8] * z + m[12]);
                    pos[i + 1] = (float) (m[1] * x + m[5] * y + m[9] * z + m[13]);
                    pos[i + 2] = (float) (m[2] * x + m[6] * y + m[10] * z + m[14]);
                }
                float[] uv = attr.containsKey("TEXCOORD_0") ? floats(MiniJson.num(attr.get("TEXCOORD_0"), 0)) : new float[0];
                int[] idx;
                if (p.containsKey("indices")) {
                    idx = ints(MiniJson.num(p.get("indices"), 0));
                } else {
                    idx = new int[pos.length / 3];
                    for (int i = 0; i < idx.length; i++) idx[i] = i;
                }
                if (det3(m) < 0) { // 거울 변환이면 감김을 뒤집는다
                    for (int i = 0; i + 2 < idx.length; i += 3) {
                        int t = idx[i + 1];
                        idx[i + 1] = idx[i + 2];
                        idx[i + 2] = t;
                    }
                }
                BufferedImage tex = null;
                float[] color = {1, 1, 1, 1};
                if (p.containsKey("material")) {
                    Map<String, Object> mat = MiniJson.obj(list("materials").get(MiniJson.num(p.get("material"), 0)));
                    Map<String, Object> pbr = MiniJson.obj(mat.get("pbrMetallicRoughness"));
                    List<Object> f = MiniJson.arr(pbr.get("baseColorFactor"));
                    if (f.size() >= 3) {
                        for (int i = 0; i < Math.min(4, f.size()); i++) color[i] = (float) MiniJson.dbl(f.get(i), 1);
                    }
                    Map<String, Object> bct = MiniJson.obj(pbr.get("baseColorTexture"));
                    if (bct.containsKey("index")) tex = texture(MiniJson.num(bct.get("index"), 0));
                }
                out.add(new Part(pos, uv, idx, tex, color));
            }
        }

        BufferedImage texture(int index) throws IOException {
            Map<String, Object> t = MiniJson.obj(list("textures").get(index));
            int src = MiniJson.num(t.get("source"), -1);
            if (src < 0) return null;
            if (images.containsKey(src)) return images.get(src);
            Map<String, Object> im = MiniJson.obj(list("images").get(src));
            BufferedImage img = null;
            if (im.containsKey("bufferView")) {
                ByteBuffer v = view(MiniJson.num(im.get("bufferView"), 0));
                byte[] b = new byte[v.remaining()];
                v.get(b);
                img = ImageIO.read(new ByteArrayInputStream(b));
            }
            images.put(src, img);
            return img;
        }

        ByteBuffer view(int index) throws IOException {
            if (bin == null) throw new IOException("GLB 에 BIN 덩어리가 없음");
            Map<String, Object> v = MiniJson.obj(list("bufferViews").get(index));
            int off = MiniJson.num(v.get("byteOffset"), 0), len = MiniJson.num(v.get("byteLength"), 0);
            ByteBuffer b = bin.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            b.position(off);
            b.limit(off + len);
            return b.slice().order(ByteOrder.LITTLE_ENDIAN);
        }

        /** 접근자 → float (정규화된 정수형도 0~1 로) */
        float[] floats(int accessor) throws IOException {
            Map<String, Object> a = MiniJson.obj(list("accessors").get(accessor));
            int count = MiniJson.num(a.get("count"), 0), comps = comps(String.valueOf(a.get("type")));
            int ct = MiniJson.num(a.get("componentType"), 5126);
            boolean norm = Boolean.TRUE.equals(a.get("normalized"));
            ByteBuffer v = view(MiniJson.num(a.get("bufferView"), 0));
            Map<String, Object> bv = MiniJson.obj(list("bufferViews").get(MiniJson.num(a.get("bufferView"), 0)));
            int size = compSize(ct), stride = MiniJson.num(bv.get("byteStride"), comps * size);
            int base = MiniJson.num(a.get("byteOffset"), 0);
            float[] out = new float[count * comps];
            for (int i = 0; i < count; i++) {
                for (int c = 0; c < comps; c++) {
                    int at = base + i * stride + c * size;
                    out[i * comps + c] = switch (ct) {
                        case 5126 -> v.getFloat(at);
                        case 5121 -> norm ? (v.get(at) & 0xFF) / 255f : (v.get(at) & 0xFF);
                        case 5123 -> norm ? (v.getShort(at) & 0xFFFF) / 65535f : (v.getShort(at) & 0xFFFF);
                        case 5120 -> norm ? Math.max(-1, v.get(at) / 127f) : v.get(at);
                        case 5122 -> norm ? Math.max(-1, v.getShort(at) / 32767f) : v.getShort(at);
                        default -> v.getInt(at);
                    };
                }
            }
            return out;
        }

        int[] ints(int accessor) throws IOException {
            Map<String, Object> a = MiniJson.obj(list("accessors").get(accessor));
            int count = MiniJson.num(a.get("count"), 0), ct = MiniJson.num(a.get("componentType"), 5125);
            ByteBuffer v = view(MiniJson.num(a.get("bufferView"), 0));
            int base = MiniJson.num(a.get("byteOffset"), 0), size = compSize(ct);
            int[] out = new int[count];
            for (int i = 0; i < count; i++) {
                int at = base + i * size;
                out[i] = switch (ct) {
                    case 5121 -> v.get(at) & 0xFF;
                    case 5123 -> v.getShort(at) & 0xFFFF;
                    default -> v.getInt(at);
                };
            }
            return out;
        }
    }

    private static int comps(String type) {
        return switch (type) {
            case "SCALAR" -> 1;
            case "VEC2" -> 2;
            case "VEC3" -> 3;
            case "VEC4" -> 4;
            case "MAT4" -> 16;
            default -> 1;
        };
    }

    private static int compSize(int ct) {
        return switch (ct) {
            case 5120, 5121 -> 1;
            case 5122, 5123 -> 2;
            default -> 4;
        };
    }

    /** glTF 노드의 지역 변환 (열 우선 4x4) */
    static double[] local(Map<String, Object> n) {
        List<Object> mat = MiniJson.arr(n.get("matrix"));
        if (mat.size() == 16) {
            double[] m = new double[16];
            for (int i = 0; i < 16; i++) m[i] = MiniJson.dbl(mat.get(i), 0);
            return m;
        }
        List<Object> t = MiniJson.arr(n.get("translation")), r = MiniJson.arr(n.get("rotation")), s = MiniJson.arr(n.get("scale"));
        double tx = t.size() == 3 ? MiniJson.dbl(t.get(0), 0) : 0, ty = t.size() == 3 ? MiniJson.dbl(t.get(1), 0) : 0, tz = t.size() == 3 ? MiniJson.dbl(t.get(2), 0) : 0;
        double qx = r.size() == 4 ? MiniJson.dbl(r.get(0), 0) : 0, qy = r.size() == 4 ? MiniJson.dbl(r.get(1), 0) : 0;
        double qz = r.size() == 4 ? MiniJson.dbl(r.get(2), 0) : 0, qw = r.size() == 4 ? MiniJson.dbl(r.get(3), 1) : 1;
        double sx = s.size() == 3 ? MiniJson.dbl(s.get(0), 1) : 1, sy = s.size() == 3 ? MiniJson.dbl(s.get(1), 1) : 1, sz = s.size() == 3 ? MiniJson.dbl(s.get(2), 1) : 1;
        double[] m = new double[16];
        m[0] = (1 - 2 * (qy * qy + qz * qz)) * sx;
        m[1] = (2 * (qx * qy + qz * qw)) * sx;
        m[2] = (2 * (qx * qz - qy * qw)) * sx;
        m[4] = (2 * (qx * qy - qz * qw)) * sy;
        m[5] = (1 - 2 * (qx * qx + qz * qz)) * sy;
        m[6] = (2 * (qy * qz + qx * qw)) * sy;
        m[8] = (2 * (qx * qz + qy * qw)) * sz;
        m[9] = (2 * (qy * qz - qx * qw)) * sz;
        m[10] = (1 - 2 * (qx * qx + qy * qy)) * sz;
        m[12] = tx;
        m[13] = ty;
        m[14] = tz;
        m[15] = 1;
        return m;
    }

    static double[] identity() {
        return new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    /** 열 우선 4x4 곱 a·b */
    static double[] mul(double[] a, double[] b) {
        double[] r = new double[16];
        for (int c = 0; c < 4; c++) {
            for (int row = 0; row < 4; row++) {
                double v = 0;
                for (int k = 0; k < 4; k++) v += a[k * 4 + row] * b[c * 4 + k];
                r[c * 4 + row] = v;
            }
        }
        return r;
    }

    private static double det3(double[] m) {
        return m[0] * (m[5] * m[10] - m[9] * m[6]) - m[4] * (m[1] * m[10] - m[9] * m[2]) + m[8] * (m[1] * m[6] - m[5] * m[2]);
    }

    // ==================================================================
    // OBJ
    // ==================================================================

    /** OBJ 글. base = 같은 폴더의 MTL·그림을 찾을 기준 (null 이면 재료 없음) */
    public static List<Part> readObj(String text, URL base) throws IOException {
        List<float[]> v = new ArrayList<>(), vt = new ArrayList<>();
        Map<String, Object[]> materials = new HashMap<>(); // 이름 → {Kd float[], 그림}
        Map<String, Builder> byMat = new java.util.LinkedHashMap<>();
        String cur = "";
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] t = line.split("\\s+");
            switch (t[0]) {
                case "v" -> v.add(new float[]{Float.parseFloat(t[1]), Float.parseFloat(t[2]), Float.parseFloat(t[3])});
                case "vt" -> vt.add(new float[]{Float.parseFloat(t[1]), t.length > 2 ? Float.parseFloat(t[2]) : 0});
                case "usemtl" -> cur = t.length > 1 ? t[1] : "";
                case "mtllib" -> {
                    if (base != null && t.length > 1) readMtl(new URL(base, line.substring(7).trim()), materials);
                }
                case "f" -> {
                    Builder b = byMat.computeIfAbsent(cur, k -> new Builder());
                    int[] corner = new int[t.length - 1];
                    for (int i = 1; i < t.length; i++) {
                        String[] ix = t[i].split("/");
                        int pi = idx(ix[0], v.size());
                        int ti = ix.length > 1 && !ix[1].isEmpty() ? idx(ix[1], vt.size()) : -1;
                        corner[i - 1] = b.vertex(v.get(pi), ti >= 0 ? vt.get(ti) : null);
                    }
                    for (int i = 1; i + 1 < corner.length; i++) { // 다각형 → 부채꼴 삼각형
                        b.idx.add(corner[0]);
                        b.idx.add(corner[i]);
                        b.idx.add(corner[i + 1]);
                    }
                }
                default -> { }
            }
        }
        List<Part> out = new ArrayList<>();
        for (Map.Entry<String, Builder> e : byMat.entrySet()) {
            Object[] m = materials.get(e.getKey());
            float[] kd = m != null && m[0] != null ? (float[]) m[0] : new float[]{0.8f, 0.8f, 0.8f, 1};
            BufferedImage img = m != null ? (BufferedImage) m[1] : null;
            out.add(e.getValue().build(img, kd));
        }
        if (out.isEmpty()) throw new IOException("OBJ 에 면이 없음");
        return out;
    }

    private static int idx(String s, int size) {
        int i = Integer.parseInt(s);
        return i < 0 ? size + i : i - 1;
    }

    private static void readMtl(URL url, Map<String, Object[]> out) {
        try (InputStream in = url.openStream()) {
            String cur = null;
            for (String raw : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                String line = raw.trim();
                String[] t = line.split("\\s+");
                if (t[0].equals("newmtl") && t.length > 1) {
                    cur = t[1];
                    out.put(cur, new Object[2]);
                } else if (cur != null && t[0].equals("Kd") && t.length >= 4) {
                    out.get(cur)[0] = new float[]{Float.parseFloat(t[1]), Float.parseFloat(t[2]), Float.parseFloat(t[3]), 1};
                } else if (cur != null && t[0].equals("map_Kd") && t.length > 1) {
                    try (InputStream img = new URL(url, t[t.length - 1]).openStream()) {
                        out.get(cur)[1] = ImageIO.read(img);
                    } catch (IOException e) {
                        System.err.println("[3D] 모델 그림을 못 읽음: " + t[t.length - 1]);
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("[3D] MTL 을 못 읽음: " + url);
        }
    }

    /** OBJ 꼭짓점 모으기 (같은 (위치, uv) 짝은 한 번만) */
    private static final class Builder {
        final List<Float> pos = new ArrayList<>(), uv = new ArrayList<>();
        final List<Integer> idx = new ArrayList<>();
        final Map<String, Integer> seen = new HashMap<>();

        int vertex(float[] p, float[] t) {
            String key = p[0] + "," + p[1] + "," + p[2] + "|" + (t == null ? "" : t[0] + "," + t[1]);
            Integer at = seen.get(key);
            if (at != null) return at;
            int n = pos.size() / 3;
            pos.add(p[0]);
            pos.add(p[1]);
            pos.add(p[2]);
            uv.add(t == null ? 0f : t[0]);
            uv.add(t == null ? 0f : 1 - t[1]); // OBJ 는 v 0 이 아래
            seen.put(key, n);
            return n;
        }

        Part build(BufferedImage img, float[] kd) {
            float[] p = new float[pos.size()], u = new float[uv.size()];
            for (int i = 0; i < p.length; i++) p[i] = pos.get(i);
            for (int i = 0; i < u.length; i++) u[i] = uv.get(i);
            int[] ix = idx.stream().mapToInt(Integer::intValue).toArray();
            return new Part(p, u, ix, img, kd);
        }
    }
}
