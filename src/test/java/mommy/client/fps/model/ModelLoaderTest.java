package mommy.client.fps.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/**
 * 외부 모델 읽기: 테스트 안에서 만든 작은 GLB(노드 이동·크기, 그림 포함)와 OBJ(사각형·uv·MTL) 를 읽어 본다.
 * 그리고 크기·발 위치·앞 방향 맞추기(Characters.Norm)가 거울 없이 맞는지. (담당: 허윤)
 */
class ModelLoaderTest {

    /** 삼각형 둘(사각형) GLB: 노드 이동 (0, 2, 0) · 크기 2, 빨간 2x2 그림 */
    static byte[] tinyGlb() throws Exception {
        float[] pos = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};
        float[] uv = {0, 1, 1, 1, 1, 0, 0, 0};
        short[] idx = {0, 1, 2, 0, 2, 3};
        BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) img.setRGB(x, y, 0xff0000);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(img, "png", png);
        byte[] pngBytes = png.toByteArray();
        int posLen = pos.length * 4, uvLen = uv.length * 4, idxLen = idx.length * 2;
        int pngOff = posLen + uvLen + idxLen + 0;
        int binLen = pngOff + pngBytes.length;
        int binPad = (4 - binLen % 4) % 4;
        ByteBuffer bin = ByteBuffer.allocate(binLen + binPad).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : pos) bin.putFloat(f);
        for (float f : uv) bin.putFloat(f);
        for (short s : idx) bin.putShort(s);
        bin.put(pngBytes);
        String json = "{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],"
                + "\"nodes\":[{\"mesh\":0,\"translation\":[0,2,0],\"scale\":[2,2,2]}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"TEXCOORD_0\":1},\"indices\":2,\"material\":0}]}],"
                + "\"materials\":[{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0},\"baseColorFactor\":[1,1,1,1]}}],"
                + "\"textures\":[{\"source\":0}],\"images\":[{\"bufferView\":3,\"mimeType\":\"image/png\"}],"
                + "\"buffers\":[{\"byteLength\":" + (binLen + binPad) + "}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteOffset\":0,\"byteLength\":" + posLen + "},"
                + "{\"buffer\":0,\"byteOffset\":" + posLen + ",\"byteLength\":" + uvLen + "},"
                + "{\"buffer\":0,\"byteOffset\":" + (posLen + uvLen) + ",\"byteLength\":" + idxLen + "},"
                + "{\"buffer\":0,\"byteOffset\":" + pngOff + ",\"byteLength\":" + pngBytes.length + "}],"
                + "\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":4,\"type\":\"VEC3\"},"
                + "{\"bufferView\":1,\"componentType\":5126,\"count\":4,\"type\":\"VEC2\"},"
                + "{\"bufferView\":2,\"componentType\":5123,\"count\":6,\"type\":\"SCALAR\"}]}";
        byte[] j = json.getBytes(StandardCharsets.UTF_8);
        int jPad = (4 - j.length % 4) % 4;
        int total = 12 + 8 + j.length + jPad + 8 + bin.capacity();
        ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(0x46546C67).putInt(2).putInt(total);
        out.putInt(j.length + jPad).putInt(0x4E4F534A).put(j);
        for (int i = 0; i < jPad; i++) out.put((byte) ' ');
        out.putInt(bin.capacity()).putInt(0x004E4942).put(bin.array());
        return out.array();
    }

    @Test
    void readsGlbWithNodeTransformAndTexture() throws Exception {
        List<ModelLoader.Part> parts = ModelLoader.readGlb(tinyGlb());
        assertEquals(1, parts.size());
        ModelLoader.Part p = parts.get(0);
        assertEquals(2, p.triangleCount());
        // 꼭짓점 2 = (1,1,0) → 크기 2, 이동 (0,2,0) → (2, 4, 0)
        assertEquals(2, p.positions[6], 1e-6);
        assertEquals(4, p.positions[7], 1e-6);
        assertEquals(8, p.uvs.length);
        assertNotNull(p.texture);
        assertEquals(0xff0000, p.texture.getRGB(0, 0) & 0xffffff);
    }

    @Test
    void readsObjQuadWithUvFlipAndMaterial() throws Exception {
        File dir = Files.createTempDirectory("obj").toFile();
        File mtl = new File(dir, "m.mtl");
        Files.writeString(mtl.toPath(), "newmtl skin\nKd 0.5 0.25 1.0\n");
        String obj = "mtllib m.mtl\nv 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\nusemtl skin\nf 1/1 2/2 3/3 4/4\n";
        List<ModelLoader.Part> parts = ModelLoader.readObj(obj, new File(dir, "a.obj").toURI().toURL());
        assertEquals(1, parts.size());
        ModelLoader.Part p = parts.get(0);
        assertEquals(2, p.triangleCount(), "사각형 → 삼각형 둘");
        assertEquals(1f, p.uvs[1], 1e-6, "OBJ 의 v 0(아래) → JavaFX v 1");
        assertEquals(0.25f, p.color[1], 1e-6);
    }

    @Test
    void normalizeScalesToHeightPutsFeetOnFloorAndDoesNotMirror() throws Exception {
        List<ModelLoader.Part> parts = ModelLoader.readGlb(tinyGlb()); // y 2 ~ 4, x 0 ~ 2
        Characters.Norm n = Characters.Norm.of(parts, 1.5, "+z");
        float[] bottomLeft = n.map(0, 2, 0), topRight = n.map(2, 4, 0);
        assertEquals(0, bottomLeft[1], 1e-6, "발 = 바닥");
        assertEquals(-1.5, topRight[1], 1e-6, "키 1.5 m (FX 는 위가 -y)");
        assertEquals(0.75, bottomLeft[0], 1e-6, "가운데 맞춤, x 는 뒤집혀 (-x, -y) = 180도 회전");
        // 회전이라 감김(앞면)이 그대로: (p1-p0)×(p2-p0) 의 z 부호가 원래와 같다
        float[] a = n.map(0, 2, 0), b = n.map(2, 2, 0), c = n.map(2, 4, 0);
        double crossZ = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        assertTrue(crossZ > 0, "원래 +z 를 보던 면이 FX 에서도 +z 쪽을 본다");
        float[] back = Characters.Norm.of(parts, 1.5, "-z").map(0, 2, 1);
        assertTrue(back[2] < 0, "forward=-z 면 파일의 +z 가 뒤(FX -z)로");
    }

    @Test
    void miniJsonReadsNestedValues() {
        Object o = MiniJson.parse("{\"a\":[1,2.5,{\"b\":\"x\\\"y\"}],\"t\":true,\"n\":null}");
        assertEquals(2.5, MiniJson.dbl(MiniJson.arr(MiniJson.obj(o).get("a")).get(1), 0), 1e-9);
        assertEquals("x\"y", MiniJson.obj(MiniJson.arr(MiniJson.obj(o).get("a")).get(2)).get("b"));
        assertEquals(Boolean.TRUE, MiniJson.obj(o).get("t"));
    }

    @Test
    void packedModelsInResourcesAreUsedForAllSeven() throws Exception {
        // 영상팀 모델을 줄여 넣은 model.mbin 이 일곱 종 모두 있고, 프레임·손 자리가 들어 있다
        for (String n : new String[]{"MOM", "DAD", "RABBIT", "PORCELAIN", "SLICE", "ROLYPOLY", "DOCTOR"}) {
            try (java.io.InputStream in = Characters.class.getResourceAsStream(Characters.MODEL_ROOT + n + "/model.mbin")) {
                assertNotNull(in, n);
                List<ModelPack.Frame> frames = ModelPack.read(in);
                assertEquals(ModelPack.KIND_IDLE, frames.get(0).kind, n);
                assertEquals("ROLYPOLY".equals(n) ? 1 : 13, frames.size(), n + " 서 있기 + 달리기 12");
                float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                for (int i = 1; i < frames.get(0).positions.length; i += 3) {
                    minY = Math.min(minY, frames.get(0).positions[i]);
                    maxY = Math.max(maxY, frames.get(0).positions[i]);
                }
                assertEquals(0, minY, 0.03, n + " 발이 바닥");
                assertTrue(maxY > 0.9 && maxY < 2.0, n + " 키 " + maxY);
                float[] hand = frames.get(0).hand;
                assertTrue(hand[0] < 0, n + " 오른손은 -x 쪽 (모델이 +z 를 봄)");
                assertTrue(hand[1] > 0.15 * maxY && hand[1] < 0.75 * maxY, n + " 손 높이");
            }
            assertNotNull(Characters.class.getResource(Characters.MODEL_ROOT + n + "/texture.jpg"), n + " 텍스처");
        }
    }

    @Test
    void packRoundTripKeepsShapeWithinQuantization() throws Exception {
        List<ModelLoader.Part> parts = ModelLoader.readGlb(tinyGlb());
        ModelLoader.Part p = parts.get(0);
        float[] uvA = ModelPack.handUv(p.positions, p.uvs);
        ModelPack.Frame idle = new ModelPack.Frame(ModelPack.KIND_IDLE, p.positions, p.uvs, p.indices,
                ModelPack.pointAtUv(p.positions, p.uvs, uvA[0], uvA[1]), ModelPack.pointAtUv(p.positions, p.uvs, uvA[2], uvA[3]));
        float[] moved = p.positions.clone();
        for (int i = 0; i < moved.length; i += 3) moved[i] += 0.5f;
        ModelPack.Frame run = new ModelPack.Frame(ModelPack.KIND_RUN, moved, p.uvs, p.indices, idle.hand, idle.forearm);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        ModelPack.write(bytes, List.of(idle, run));
        List<ModelPack.Frame> back = ModelPack.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(2, back.size());
        assertEquals(ModelPack.KIND_RUN, back.get(1).kind);
        for (int i = 0; i < p.positions.length; i++) {
            assertEquals(p.positions[i], back.get(0).positions[i], 1e-3);
            assertEquals(moved[i], back.get(1).positions[i], 1e-3);
        }
        assertTrue(java.util.Arrays.equals(p.indices, back.get(1).indices), "두 번째 프레임은 같은 면을 다시 쓴다");
        assertEquals(p.uvs[2], back.get(0).uvs[2], 1e-4);
    }
}
