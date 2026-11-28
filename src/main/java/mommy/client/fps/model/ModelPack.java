package mommy.client.fps.model;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 게임용 가벼운 캐릭터 모델 파일 (model.mbin). 영상팀 GLB(캐릭터당 17~20 MB, 프레임마다 텍스처 포함)를
 * "모양만" 담아 캐릭터당 1~3 MB 로 줄인 것. 텍스처는 같은 폴더의 texture.jpg 한 장을 모든 프레임이 같이 쓴다.
 *
 * 형식 (빅 엔디언, DataOutputStream)
 *   "MMDL" · 판 1 · 프레임 수
 *   프레임마다:
 *     종류 (0 서 있기, 1 달리기, 2 걷기)
 *     앞 프레임과 모양(정점 수·면·UV)이 같은지 (1/0) — 같으면 아래 두 줄 생략
 *       정점 수 · 면 수(삼각형) · UV (u16 × 2 × 정점) · 면 (정점 수 < 65536 이면 u16, 아니면 int)
 *     위치 상자 최소 xyz · 최대 xyz (float) · 위치 (상자 안 i16 × 3 × 정점, 0.03 mm 정밀도)
 *     오른손 · 아래팔 점 xyz (float, 무기를 붙일 자리와 방향)
 * 좌표는 원래 파일(glTF: y 위, m, +z 를 봄, 발밑 가운데 원점) 그대로.
 *
 * 담당: 허윤(화면)
 */
public final class ModelPack {

    private ModelPack() {
    }

    public static final int KIND_IDLE = 0, KIND_RUN = 1, KIND_WALK = 2;

    /** 프레임 하나 (읽은 뒤) */
    public static final class Frame {
        public final int kind;
        public final float[] positions;
        public final float[] uvs;
        public final int[] indices;
        public final float[] hand;     // 오른손 (x,y,z)
        public final float[] forearm;  // 아래팔 (손에서 팔꿈치 쪽 점)

        public Frame(int kind, float[] positions, float[] uvs, int[] indices, float[] hand, float[] forearm) {
            this.kind = kind;
            this.positions = positions;
            this.uvs = uvs;
            this.indices = indices;
            this.hand = hand;
            this.forearm = forearm;
        }
    }

    public static void write(OutputStream os, List<Frame> frames) throws IOException {
        DataOutputStream out = new DataOutputStream(os);
        out.writeBytes("MMDL");
        out.writeInt(1);
        out.writeInt(frames.size());
        Frame prev = null;
        for (Frame f : frames) {
            out.writeByte(f.kind);
            boolean same = prev != null && java.util.Arrays.equals(prev.indices, f.indices) && java.util.Arrays.equals(prev.uvs, f.uvs);
            out.writeByte(same ? 1 : 0);
            int n = f.positions.length / 3;
            if (!same) {
                out.writeInt(n);
                out.writeInt(f.indices.length / 3);
                for (float u : f.uvs) out.writeShort(Math.round(Math.max(0, Math.min(1, u)) * 65535) & 0xFFFF);
                for (int ix : f.indices) {
                    if (n < 65536) out.writeShort(ix);
                    else out.writeInt(ix);
                }
            }
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (int i = 0; i < f.positions.length; i++) {
                min[i % 3] = Math.min(min[i % 3], f.positions[i]);
                max[i % 3] = Math.max(max[i % 3], f.positions[i]);
            }
            for (float v : min) out.writeFloat(v);
            for (float v : max) out.writeFloat(v);
            for (int i = 0; i < f.positions.length; i++) {
                float span = Math.max(1e-6f, max[i % 3] - min[i % 3]);
                out.writeShort(Math.round((f.positions[i] - min[i % 3]) / span * 65535) - 32768);
            }
            for (float v : f.hand) out.writeFloat(v);
            for (float v : f.forearm) out.writeFloat(v);
            prev = f;
        }
        out.flush();
    }

    public static List<Frame> read(InputStream is) throws IOException {
        DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(is));
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (!"MMDL".equals(new String(magic, java.nio.charset.StandardCharsets.US_ASCII))) throw new IOException("model.mbin 이 아님");
        int version = in.readInt();
        if (version != 1) throw new IOException("모르는 판: " + version);
        int count = in.readInt();
        List<Frame> out = new ArrayList<>(count);
        float[] uvs = null;
        int[] indices = null;
        int n = 0;
        for (int k = 0; k < count; k++) {
            int kind = in.readByte();
            boolean same = in.readByte() != 0;
            if (!same) {
                n = in.readInt();
                int tris = in.readInt();
                uvs = new float[n * 2];
                for (int i = 0; i < uvs.length; i++) uvs[i] = in.readUnsignedShort() / 65535f;
                indices = new int[tris * 3];
                for (int i = 0; i < indices.length; i++) indices[i] = n < 65536 ? in.readUnsignedShort() : in.readInt();
            } else if (uvs == null) {
                throw new IOException("첫 프레임에 모양 정보가 없음");
            }
            float[] min = {in.readFloat(), in.readFloat(), in.readFloat()}, max = {in.readFloat(), in.readFloat(), in.readFloat()};
            float[] pos = new float[n * 3];
            for (int i = 0; i < pos.length; i++) {
                int q = in.readShort() + 32768;
                pos[i] = min[i % 3] + q / 65535f * (max[i % 3] - min[i % 3]);
            }
            float[] hand = {in.readFloat(), in.readFloat(), in.readFloat()};
            float[] fore = {in.readFloat(), in.readFloat(), in.readFloat()};
            out.add(new Frame(kind, pos, uvs, indices, hand, fore));
        }
        return out;
    }

    /**
     * 오른손·아래팔 자리 찾기 (모델이 +z 를 보면 오른쪽은 -x).
     * 서 있기 프레임에서 키의 20~72% 높이 중 가장 오른쪽(-x) 점을 손으로, 그 위 0.2 m 쯤 팔 쪽 점을 아래팔로 고르고,
     * 그 두 점의 UV 를 돌려준다 {손u, 손v, 팔u, 팔v}. 모든 프레임이 같은 UV 라서 UV 로 다른 프레임의 같은 자리를 찾는다.
     */
    public static float[] handUv(float[] pos, float[] uv) {
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 1; i < pos.length; i += 3) {
            minY = Math.min(minY, pos[i]);
            maxY = Math.max(maxY, pos[i]);
        }
        float h = maxY - minY;
        int hand = -1;
        for (int i = 0; i < pos.length / 3; i++) {
            float y = pos[i * 3 + 1] - minY;
            if (y < h * 0.2f || y > h * 0.72f) continue;
            if (hand < 0 || pos[i * 3] < pos[hand * 3]) hand = i;
        }
        if (hand < 0) hand = 0;
        float hx = pos[hand * 3], hy = pos[hand * 3 + 1], hz = pos[hand * 3 + 2];
        // 아래팔: 손에서 위로 0.2 m, 안쪽으로 0.04 m 쯤에 가장 가까운 점
        float tx = hx + 0.04f, ty = hy + 0.2f, tz = hz;
        int fore = hand;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < pos.length / 3; i++) {
            float dx = pos[i * 3] - tx, dy = pos[i * 3 + 1] - ty, dz = pos[i * 3 + 2] - tz, d = dx * dx + dy * dy + dz * dz;
            if (d < best) {
                best = d;
                fore = i;
            }
        }
        return new float[]{uv[hand * 2], uv[hand * 2 + 1], uv[fore * 2], uv[fore * 2 + 1]};
    }

    /** uv (u, v) 에 가장 가까운 정점의 위치 */
    public static float[] pointAtUv(float[] pos, float[] uv, float u, float v) {
        int best = 0;
        float bd = Float.MAX_VALUE;
        for (int i = 0; i < uv.length / 2; i++) {
            float du = uv[i * 2] - u, dv = uv[i * 2 + 1] - v, d = du * du + dv * dv;
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return new float[]{pos[best * 3], pos[best * 3 + 1], pos[best * 3 + 2]};
    }
}
