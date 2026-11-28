package mommy.client.fps.model;

import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

/**
 * 둥근 메시 만들기 도구 (JavaFX TriangleMesh). 캐릭터 대체 모델의 머리·몸통·팔다리·옷·무기를 만든다.
 *
 * 회전체(lathe): 옆모습 곡선 {y, 반지름} 을 Y 축으로 돌려 만든 면. 머리·몸통·치마·팔다리·손잡이 모두 이것으로.
 *   FX 좌표(y 가 아래)에서 profile 은 위 → 아래 순서. 둘레 각도 0(u = 0.5)이 앞(+z)이라 얼굴 그림을 u 0.5 에 그리면 앞에 온다.
 *   sx, sz 로 단면을 납작하게(타원) 만들 수 있다. 법선은 JavaFX 가 매끈하게(같은 smoothing group) 계산한다.
 * 도넛(torus): 가위 손잡이 고리.
 *
 * 담당: 허윤(화면)
 */
public final class MeshKit {

    private MeshKit() {
    }

    /** 회전체. profile[i] = {y, r} (FX 좌표, 위 → 아래). seg = 둘레 나눔 */
    public static TriangleMesh lathe(double[][] profile, int seg, double sx, double sz) {
        TriangleMesh m = new TriangleMesh();
        int n = profile.length;
        for (int i = 0; i < n; i++) {
            double y = profile[i][0], r = profile[i][1];
            for (int j = 0; j <= seg; j++) {
                double a = Math.PI + 2 * Math.PI * j / seg; // j = 0 뒤, seg/2 앞(+z)
                m.getPoints().addAll((float) (r * Math.sin(a) * sx), (float) y, (float) (r * Math.cos(a) * sz));
                m.getTexCoords().addAll((float) j / seg, (float) i / (n - 1));
            }
        }
        int row = seg + 1;
        for (int i = 0; i < n - 1; i++) {
            for (int j = 0; j < seg; j++) {
                int p0 = i * row + j, p1 = (i + 1) * row + j, p2 = (i + 1) * row + j + 1, p3 = i * row + j + 1;
                // 바깥을 보는 감김 (JavaFX: 보는 쪽으로 향한 면이 앞면)
                m.getFaces().addAll(p0, p0, p2, p2, p1, p1);
                m.getFaces().addAll(p0, p0, p3, p3, p2, p2);
            }
        }
        return m;
    }

    /** 타원체 (가운데 원점). rx, ry, rz 반지름 */
    public static TriangleMesh ellipsoid(double rx, double ry, double rz, int seg) {
        int rings = Math.max(6, seg / 2);
        double[][] prof = new double[rings + 1][];
        for (int i = 0; i <= rings; i++) {
            double t = Math.PI * i / rings; // 0 = 꼭대기
            prof[i] = new double[]{-Math.cos(t) * ry, Math.sin(t)};
        }
        return lathe(prof, seg, rx, rz);
    }

    /**
     * 팔다리 (캡슐): 관절(원점)에서 아래(+y)로 len 만큼, 위 반지름 r0 · 아래 반지름 r1, 양 끝은 둥글게.
     */
    public static TriangleMesh limb(double len, double r0, double r1, int seg) {
        int capN = 4;
        double[][] prof = new double[capN * 2 + 2][];
        int k = 0;
        for (int i = 0; i <= capN; i++) { // 위 반구
            double t = Math.PI / 2 * i / capN;
            prof[k++] = new double[]{-Math.cos(t) * r0, Math.sin(t) * r0};
        }
        for (int i = capN; i >= 0; i--) { // 아래 반구
            double t = Math.PI / 2 * i / capN;
            prof[k++] = new double[]{len + Math.cos(t) * r1, Math.sin(t) * r1};
        }
        prof = java.util.Arrays.copyOf(prof, k);
        return lathe(prof, seg, 1, 1);
    }

    /** 도넛 (XY 평면, 가운데 원점, 구멍이 z 방향) */
    public static TriangleMesh torus(double big, double small, int seg, int tube) {
        TriangleMesh m = new TriangleMesh();
        for (int i = 0; i <= seg; i++) {
            double a = 2 * Math.PI * i / seg;
            for (int j = 0; j <= tube; j++) {
                double b = 2 * Math.PI * j / tube;
                double r = big + small * Math.cos(b);
                m.getPoints().addAll((float) (r * Math.cos(a)), (float) (r * Math.sin(a)), (float) (small * Math.sin(b)));
                m.getTexCoords().addAll((float) i / seg, (float) j / tube);
            }
        }
        int row = tube + 1;
        for (int i = 0; i < seg; i++) {
            for (int j = 0; j < tube; j++) {
                int p0 = i * row + j, p1 = (i + 1) * row + j, p2 = (i + 1) * row + j + 1, p3 = i * row + j + 1;
                m.getFaces().addAll(p0, p0, p1, p1, p2, p2);
                m.getFaces().addAll(p0, p0, p2, p2, p3, p3);
            }
        }
        return m;
    }

    // ------------------------------------------------------------------
    // 재료
    // ------------------------------------------------------------------

    /** 한 색 + 어둠 속에서도 glow 만큼 보이는 재료 */
    public static PhongMaterial color(Color c, double glow) {
        PhongMaterial m = new PhongMaterial(c);
        m.setSpecularColor(Color.rgb(30, 30, 30));
        if (glow > 0) m.setSelfIlluminationMap(solid(c.deriveColor(0, 1, glow, 1)));
        return m;
    }

    /** 그림 + 어둠 속 glow */
    public static PhongMaterial textured(Image img, double glow) {
        PhongMaterial m = new PhongMaterial(Color.WHITE);
        m.setDiffuseMap(img);
        m.setSpecularColor(Color.rgb(25, 25, 25));
        if (glow > 0) m.setSelfIlluminationMap(dim(img, glow));
        return m;
    }

    /** 반짝이는 금속 */
    public static PhongMaterial metal(Color c, double glow) {
        PhongMaterial m = color(c, glow);
        m.setSpecularColor(Color.rgb(220, 220, 220));
        m.setSpecularPower(24);
        return m;
    }

    public static MeshView view(TriangleMesh mesh, PhongMaterial mat) {
        MeshView v = new MeshView(mesh);
        v.setMaterial(mat);
        v.setCullFace(CullFace.BACK);
        return v;
    }

    public static Image solid(Color c) {
        WritableImage img = new WritableImage(1, 1);
        img.getPixelWriter().setColor(0, 0, c);
        return img;
    }

    public static Image dim(Image img, double k) {
        int w = (int) img.getWidth(), h = (int) img.getHeight();
        WritableImage out = new WritableImage(w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                Color c = img.getPixelReader().getColor(x, y);
                out.getPixelWriter().setColor(x, y, new Color(c.getRed() * k, c.getGreen() * k, c.getBlue() * k, 1));
            }
        }
        return out;
    }
}
