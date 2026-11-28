package mommy.client.fps;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javafx.collections.ObservableFloatArray;
import javafx.collections.ObservableIntegerArray;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

import mommy.client.fps.model.MeshKit;
import mommy.common.escape.EscapeMap;

/**
 * 선반·무대·바닥의 장식 인형 수백 개를 둥근 메시로 (상자 모양이 아니게). 인형 하나 = 머리(얼굴 그림)·몸통·팔다리·귀/모자.
 * 그리기 호출을 줄이려고 모든 인형을 메시 몇 개로 합친다 (층마다 하나).
 *
 * 빛: 맵은 전등 빛을 텍스처에 구웠지만 이 메시는 따로라서, 인형마다 머리 자리의 전등 밝기를 재어 4단계로 나누고
 *     단계마다 다른 밝기의 "스스로 빛남" 그림 칸을 쓰게 uv 를 옮긴다 (밝은 방 인형은 밝게, 어두운 구석 인형은 어둡게).
 *
 * 그림 한 장(1024×512): 세로 4칸 = 밝기 단계, 가로 = 얼굴 넷(128px) + 천·도자기 색 칸.
 *
 * 담당: 허윤(화면)
 */
final class DecorDolls {

    private DecorDolls() {
    }

    private static final int ATLAS_W = 1024, ATLAS_H = 512, ROW = 128, FACE = 128, CELL = 32;
    /** 색 칸: 0 분홍 천, 1 파랑 천, 2 갈색 천, 3 크림 천, 4 도자기, 5 검정, 6 노랑, 7 빨강 */
    private static final int[] CELL_COLORS = {0xd88ca8, 0x6a8ac8, 0x7a5236, 0xd8ccae, 0xe6dccc, 0x161616, 0xd8a428, 0xb02828};
    private static final double[] LEVEL_GLOW = {0.05, 0.18, 0.35, 0.55};

    /** 층마다 MeshView 하나 (FX 스레드) */
    static List<MeshView> build(EscapeMap map) {
        BufferedImage diffuse = atlas(false), glow = atlas(true);
        PhongMaterial mat = new PhongMaterial(javafx.scene.paint.Color.WHITE);
        mat.setDiffuseMap(SwingFXUtils.toFXImage(diffuse, null));
        mat.setSelfIlluminationMap(SwingFXUtils.toFXImage(glow, null));
        mat.setSpecularColor(javafx.scene.paint.Color.rgb(20, 20, 20));
        // 몸 부품 원형 (원점 기준, 앞 = +z, FX: y 아래)
        TriangleMesh head = MeshKit.ellipsoid(0.09, 0.095, 0.088, 10);
        TriangleMesh body = MeshKit.lathe(new double[][]{{-0.22, 0.0}, {-0.2, 0.05}, {-0.13, 0.095}, {-0.04, 0.105}, {0.0, 0.08}, {0.01, 0.0}}, 8, 1.0, 0.8);
        TriangleMesh limb = lowLimb(0.15, 0.032, 0.026);
        TriangleMesh ear = MeshKit.ellipsoid(0.022, 0.08, 0.014, 6);
        TriangleMesh hat = MeshKit.lathe(new double[][]{{-0.12, 0.0}, {0.0, 0.06}, {0.005, 0.0}}, 6, 1, 1);
        List<MeshView> out = new ArrayList<>();
        for (int level = 0; level < 2; level++) {
            TriangleMesh m = new TriangleMesh();
            for (EscapeMap.DecorDoll d : map.dolls()) {
                boolean b1 = d.y() < EscapeMap.LEVEL_SPLIT_Y;
                if ((level == EscapeMap.B1) != b1) continue;
                int light = lightLevel(map, d);
                double s = d.scale();
                int v = Math.floorMod(d.variant(), 4);
                int bodyCell = Math.floorMod(d.variant() * 3 + (int) (d.x() * 7), 4);
                // 앉은 몸 (엉덩이가 바닥)
                append(m, body, d, s, 0, -0.0, 0, 0, 0, cellUv(bodyCell, light));
                // 다리 둘: 앞으로 뻗음 (아래로 뻗은 팔다리를 앞으로 90도)
                append(m, limb, d, s, -0.05, -0.03, 0.0, 90, 0, cellUv(bodyCell, light));
                append(m, limb, d, s, 0.05, -0.03, 0.0, 90, 0, cellUv(bodyCell, light));
                // 팔 둘: 옆으로 조금 벌림
                append(m, limb, d, s, -0.11, -0.19, 0.0, 15, 20, cellUv(bodyCell, light));
                append(m, limb, d, s, 0.11, -0.19, 0.0, 15, -20, cellUv(bodyCell, light));
                // 머리: 얼굴 그림 (variant 마다 다른 얼굴)
                append(m, head, d, s, 0, -0.31, 0, 0, 0, faceUv(v, light));
                switch (v) {
                    case 0 -> { // 토끼 귀
                        append(m, ear, d, s, -0.045, -0.46, 0, 0, 10, cellUv(bodyCell, light));
                        append(m, ear, d, s, 0.05, -0.44, 0, 0, -25, cellUv(bodyCell, light));
                    }
                    case 2 -> append(m, hat, d, s, 0, -0.39, 0, 0, 0, cellUv(6, light)); // 고깔모자
                    case 1 -> append(m, MeshKit.ellipsoid(0.095, 0.05, 0.095, 8), d, s, 0, -0.37, -0.01, 0, 0, cellUv(5, light)); // 머리카락
                    default -> { }
                }
            }
            if (m.getPoints().size() == 0) continue;
            MeshView view = new MeshView(m);
            view.setMaterial(mat);
            view.setCullFace(CullFace.BACK);
            out.add(view);
        }
        return out;
    }

    /** 원형 부품을 인형 자리에 놓아 합친다. (ox, oy, oz) = 인형 기준 위치(FX, 크기 1), pitchX·rollZ = 도 */
    private static void append(TriangleMesh dst, TriangleMesh src, EscapeMap.DecorDoll d, double s,
                               double ox, double oy, double oz, double pitchX, double rollZ, float[] uvRect) {
        ObservableFloatArray sp = src.getPoints(), st = src.getTexCoords();
        ObservableIntegerArray sf = src.getFaces();
        int baseP = dst.getPoints().size() / 3, baseT = dst.getTexCoords().size() / 2;
        double cp = Math.cos(Math.toRadians(pitchX)), spn = Math.sin(Math.toRadians(pitchX));
        double cr = Math.cos(Math.toRadians(rollZ)), sr = Math.sin(Math.toRadians(rollZ));
        // 인형이 보는 방향 (facing 0 북 → FX +z, 1 동 → FX +x, 2 남 → FX -z, 3 서 → FX -x)
        int f = Math.floorMod(d.facing(), 4);
        float[] pts = new float[sp.size()];
        for (int i = 0; i + 2 < sp.size(); i += 3) {
            double x = sp.get(i), y = sp.get(i + 1), z = sp.get(i + 2);
            // 부품 회전: X 축(앞으로 듦), Z 축(옆으로 벌림)
            double y1 = y * cp - z * spn, z1 = y * spn + z * cp;
            double x2 = x * cr - y1 * sr, y2 = x * sr + y1 * cr;
            double px = (x2 + ox) * s, py = (y2 + oy) * s, pz = (z1 + oz) * s;
            double rx, rz;
            switch (f) {
                case 1 -> { rx = pz; rz = -px; }
                case 2 -> { rx = -px; rz = -pz; }
                case 3 -> { rx = -pz; rz = px; }
                default -> { rx = px; rz = pz; }
            }
            pts[i] = (float) (d.x() + rx);
            pts[i + 1] = (float) (-d.y() + py);
            pts[i + 2] = (float) (-d.z() + rz);
        }
        dst.getPoints().addAll(pts);
        float[] uv = new float[st.size()];
        for (int i = 0; i + 1 < st.size(); i += 2) {
            uv[i] = uvRect[0] + st.get(i) * (uvRect[2] - uvRect[0]);
            uv[i + 1] = uvRect[1] + st.get(i + 1) * (uvRect[3] - uvRect[1]);
        }
        dst.getTexCoords().addAll(uv);
        int[] faces = new int[sf.size()];
        for (int i = 0; i + 1 < sf.size(); i += 2) {
            faces[i] = sf.get(i) + baseP;
            faces[i + 1] = sf.get(i + 1) + baseT;
        }
        dst.getFaces().addAll(faces);
    }

    /** 팔다리 (모서리가 적은 캡슐, 관절에서 아래(+y)로 len) */
    private static TriangleMesh lowLimb(double len, double r0, double r1) {
        return MeshKit.lathe(new double[][]{{-r0, 0.0}, {-r0 * 0.4, r0 * 0.9}, {0, r0}, {len, r1}, {len + r1 * 0.5, r1 * 0.8}, {len + r1, 0.0}}, 6, 1, 1);
    }

    private static float[] cellUv(int cell, int light) {
        int x0 = FACE * 4 + (cell % 4) * CELL * 2, y0 = light * ROW + (cell / 4) * CELL * 2;
        // 칸 가운데만 써서 가장자리 번짐을 피한다
        return new float[]{(x0 + 8f) / ATLAS_W, (y0 + 8f) / ATLAS_H, (x0 + CELL * 2 - 8f) / ATLAS_W, (y0 + CELL * 2 - 8f) / ATLAS_H};
    }

    private static float[] faceUv(int variant, int light) {
        int x0 = variant * FACE, y0 = light * ROW;
        return new float[]{(x0 + 1f) / ATLAS_W, (y0 + 1f) / ATLAS_H, (x0 + FACE - 1f) / ATLAS_W, (y0 + ROW - 1f) / ATLAS_H};
    }

    /** 그림 한 장: glow = true 면 밝기 단계만큼 어둡게 (스스로 빛남) */
    private static BufferedImage atlas(boolean glow) {
        BufferedImage img = new BufferedImage(ATLAS_W, ATLAS_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (int light = 0; light < 4; light++) {
            int y0 = light * ROW;
            for (int v = 0; v < 4; v++) {
                // 머리 둘레 그림: 도자기 바탕, 앞(가운데 40%)에 단추 눈·꿰맨 입 얼굴
                g.setColor(new Color(0xe6dccc));
                g.fillRect(v * FACE, y0, FACE, ROW);
                SurfaceArt.paintDollFaceAt(g, v * FACE + (int) (FACE * 0.3), y0 + (int) (ROW * 0.2), (int) (FACE * 0.4), (int) (ROW * 0.65), v);
            }
            for (int c = 0; c < CELL_COLORS.length; c++) {
                int x0 = FACE * 4 + (c % 4) * CELL * 2, cy = y0 + (c / 4) * CELL * 2;
                g.setColor(new Color(CELL_COLORS[c]));
                g.fillRect(x0, cy, CELL * 2, CELL * 2);
            }
            if (glow) {
                float k = (float) LEVEL_GLOW[light];
                for (int y = y0; y < y0 + ROW; y++) {
                    for (int x = 0; x < ATLAS_W; x++) {
                        int c = img.getRGB(x, y);
                        int r = (int) (((c >> 16) & 255) * k), gg = (int) (((c >> 8) & 255) * k), b = (int) ((c & 255) * k);
                        img.setRGB(x, y, (r << 16) | (gg << 8) | b);
                    }
                }
            }
        }
        g.dispose();
        return img;
    }

    /** 인형 머리 자리에 닿는 전등 빛 → 0~3 단계 */
    private static int lightLevel(EscapeMap map, EscapeMap.DecorDoll d) {
        double px = d.x(), py = d.y() + 0.35 * d.scale(), pz = d.z();
        int level = d.y() < EscapeMap.LEVEL_SPLIT_Y ? EscapeMap.B1 : EscapeMap.F1;
        double sum = 0;
        for (EscapeMap.Lamp L : map.lamps()) {
            if (L.level() != level) continue;
            double dx = L.x() - px, dy = L.y() - py, dz = L.z() - pz, dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > L.radius()) continue;
            if (!map.lineOfSight(level, L.x(), L.z(), px, pz, false)) continue;
            double win = 1 - (dist / L.radius()) * (dist / L.radius());
            sum += L.intensity() * win * win / (1 + (dist / 2.2) * (dist / 2.2));
        }
        sum *= WorldMeshBuilder.LIGHT_GAIN;
        return sum < 0.06 ? 0 : sum < 0.18 ? 1 : sum < 0.38 ? 2 : 3;
    }
}
