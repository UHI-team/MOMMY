package mommy.client.fps;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import javax.imageio.ImageIO;

import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.SpotLight;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Box;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.Cylinder;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.Sphere;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Rotate;

import mommy.common.Role;
import mommy.common.escape.FpsState;

/**
 * 3D 탈출의 작은 물건들 (JavaFX 노드, FX 스레드에서만 만든다). 사람·인형·박사는 model 패키지(Characters).
 *   - flashlight / aimFlashlight : 상대가 든 손전등 빛
 *   - KeyNode : 금빛 열쇠 (둥근 메시)
 *   - DoorNode: 출구 양문 (자물쇠·사슬 → 열리면 밖으로 젖혀짐)
 * 모두 "앞 = FX +z (월드 -z, 북)" 로 만들고 Rotate(yaw, Y) 로 돌린다. FX 는 y 가 아래쪽이라 높이는 음수.
 *
 * 담당: 허윤(화면)
 */
final class Models3D {

    private Models3D() {
    }

    // ==================================================================
    // 재료
    // ==================================================================

    private static final Map<String, Image> SOLID_IMAGES = new HashMap<>();

    /** 한 가지 색 1×1 그림 (스스로 빛나는 색에 씀) */
    static Image solid(Color c) {
        String key = c.toString();
        return SOLID_IMAGES.computeIfAbsent(key, k -> {
            WritableImage img = new WritableImage(1, 1);
            img.getPixelWriter().setColor(0, 0, c);
            return img;
        });
    }

    /** 색 + 어둠 속에서도 glow 만큼 보이는 재료 */
    static PhongMaterial mat(Color diffuse, double glow) {
        PhongMaterial m = new PhongMaterial(diffuse);
        m.setSpecularColor(Color.rgb(25, 25, 25));
        if (glow > 0) m.setSelfIlluminationMap(solid(diffuse.deriveColor(0, 1, glow, 1)));
        return m;
    }

    static Box box(double w, double h, double d, PhongMaterial m) {
        Box b = new Box(w, h, d);
        b.setMaterial(m);
        return b;
    }

    /** 상자 하나를 (x, y, z) 에 (FX 좌표, y 아래) */
    static Box box(double w, double h, double d, PhongMaterial m, double x, double y, double z) {
        Box b = box(w, h, d, m);
        b.setTranslateX(x);
        b.setTranslateY(y);
        b.setTranslateZ(z);
        return b;
    }

    /** 그림 한 장을 붙인 판 (앞 = +z 쪽을 보는 면, 가운데가 원점) */
    static MeshView quad(double w, double h, Image img, double glow) {
        TriangleMesh m = new TriangleMesh();
        float hw = (float) (w / 2), hh = (float) (h / 2);
        // 점: (-x,위) (+x,위) (+x,아래) (-x,아래)  (FX: y 아래)
        m.getPoints().addAll(-hw, -hh, 0, hw, -hh, 0, hw, hh, 0, -hw, hh, 0);
        m.getTexCoords().addAll(1, 0, 0, 0, 0, 1, 1, 1);
        // +z 쪽에 선 사람이 보는 면: (p1-p0)×(p2-p0) 가 +z (JavaFX 는 보는 쪽을 향한 면을 그린다).
        // 그 사람에게는 +x 가 왼쪽이라 그림 u 를 거꾸로 붙여 좌우가 뒤집히지 않게 했다.
        m.getFaces().addAll(0, 0, 1, 1, 2, 2, 0, 0, 2, 2, 3, 3);
        MeshView v = new MeshView(m);
        PhongMaterial mat = new PhongMaterial(Color.WHITE);
        mat.setDiffuseMap(img);
        if (glow > 0) mat.setSelfIlluminationMap(dim(img, glow));
        v.setMaterial(mat);
        v.setCullFace(CullFace.BACK);
        return v;
    }

    private static Image dim(Image img, double k) {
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

    private static Rotate rot(double angle, Point3D axis) {
        return new Rotate(angle, axis);
    }

    // ==================================================================
    // 상대 사람
    // ==================================================================

    static final Color MOM = Color.web("#d76c89"), DAD = Color.web("#5f92da");

    static Color roleColor(Role r) {
        return r == Role.DAD ? DAD : MOM;
    }

    /** 상대가 든 손전등 빛 (맵 그룹에 직접 붙여 aimFlashlight 로 맞춘다) */
    static SpotLight flashlight() {
        SpotLight l = new SpotLight(Color.rgb(255, 238, 205));
        l.setInnerAngle(14);
        l.setOuterAngle(30);
        l.setFalloff(1.1);
        l.setConstantAttenuation(1.0);
        l.setLinearAttenuation(0.03);
        l.setQuadraticAttenuation(0.018);
        l.setMaxRange(26);
        return l;
    }

    /** 손전등을 그 사람의 눈높이 오른쪽에서 시선 방향으로 */
    static void aimFlashlight(SpotLight l, FpsState s) {
        double yawR = Math.toRadians(s.yaw()), pitchR = Math.toRadians(s.pitch());
        double fx = Math.cos(pitchR) * Math.sin(yawR), fy = Math.sin(pitchR), fz = -Math.cos(pitchR) * Math.cos(yawR);
        double rx = Math.cos(yawR), rz = Math.sin(yawR);
        l.setTranslateX(s.x() + rx * 0.25 + fx * 0.3);
        l.setTranslateY(-(s.y() + 1.35));
        l.setTranslateZ(-(s.z() + rz * 0.25 + fz * 0.3));
        l.setDirection(new Point3D(fx, -fy, -fz));
    }

    // ==================================================================
    // 열쇠
    // ==================================================================

    /** 금빛 열쇠 (길이 약 0.2 m). 바닥에 있을 때는 천천히 돌며 반짝인다 */
    static final class KeyNode {
        final Group root = new Group();
        final Group spin = new Group();
        private final Sphere sparkle = new Sphere(0.018, 8);
        /** 반짝이는 별빛 (카메라를 보게 돌림) */
        private final Group glint = new Group();
        private final Rotate glintFace = new Rotate(0, Rotate.Y_AXIS), glintSpin = new Rotate(0, Rotate.Z_AXIS);
        private final PhongMaterial sparkleOn = mat(Color.web("#fff6c8"), 1.0), sparkleOff = mat(Color.web("#806a20"), 0.2);
        /** 바닥에서 도는 회전 (프레임마다 새로 만들지 않고 각도만 바꾼다) */
        private final Rotate spinYaw = new Rotate(0, Rotate.Y_AXIS), spinTilt = new Rotate(70, Rotate.X_AXIS);
        private boolean onSpot;

        KeyNode() {
            PhongMaterial gold = new PhongMaterial(Color.web("#d9b13c"));
            gold.setSpecularColor(Color.web("#fff2b0"));
            gold.setSpecularPower(18);
            gold.setSelfIlluminationMap(solid(Color.web("#4a3a10")));
            // 고리(도넛) + 몸통 + 이 둘 — 모두 둥근 메시
            MeshView bow = mommy.client.fps.model.MeshKit.view(mommy.client.fps.model.MeshKit.torus(0.032, 0.008, 18, 8), gold);
            MeshView shaft = mommy.client.fps.model.MeshKit.view(mommy.client.fps.model.MeshKit.limb(0.13, 0.008, 0.008, 8), gold);
            shaft.getTransforms().add(rot(-90, Rotate.Z_AXIS)); // 아래(+y) → 오른쪽(+x)
            shaft.setTranslateX(0.035);
            MeshView t1 = mommy.client.fps.model.MeshKit.view(mommy.client.fps.model.MeshKit.limb(0.03, 0.007, 0.006, 6), gold);
            t1.setTranslateX(0.15);
            MeshView t2 = mommy.client.fps.model.MeshKit.view(mommy.client.fps.model.MeshKit.limb(0.022, 0.007, 0.006, 6), gold);
            t2.setTranslateX(0.125);
            spin.getChildren().addAll(bow, shaft, t1, t2);
            sparkle.setMaterial(sparkleOff);
            sparkle.setTranslateX(0.03);
            sparkle.setTranslateY(-0.03);
            spin.getChildren().add(sparkle);
            MeshView star = star();
            star.getTransforms().add(glintSpin);
            MeshView star2 = star();
            star2.getTransforms().addAll(glintSpin, new Rotate(45, Rotate.Z_AXIS));
            star2.setScaleX(0.55);
            star2.setScaleY(0.55);
            glint.getChildren().addAll(star, star2);
            glint.getTransforms().add(glintFace);
            glint.setVisible(false);
            root.getChildren().addAll(spin, glint);
        }

        /**
         * 바닥(자리)에 놓인 모습: 비스듬히 누워 천천히 돌고, 1.6초마다 별빛이 반짝 (어두운 데서도 가까이 가면 눈에 띄게).
         * 별빛은 스스로 빛나는 납작한 별(카메라를 봄)이라 벽 너머로는 안 보인다. 12 m 넘게 멀면 숨긴다(지도처럼 쓰지 못하게).
         * @param eyeX eyeY eyeZ 보는 사람 눈 (월드 m)
         */
        void animateOnSpot(double timeSec, double eyeX, double eyeY, double eyeZ) {
            if (!onSpot) {
                onSpot = true;
                spin.getTransforms().setAll(spinYaw, spinTilt);
            }
            spinYaw.setAngle(timeSec * 40 % 360);
            spin.setTranslateY(-0.03 - 0.015 * Math.sin(timeSec * 2.2));
            boolean on = (timeSec % 2.4) < 0.18;
            sparkle.setMaterial(on ? sparkleOn : sparkleOff);
            // 별빛: 카메라 쪽으로 돌리고, 주기마다 커졌다 작아짐 + 늘 작게 빛남
            double kx = root.getTranslateX(), ky = -root.getTranslateY(), kz = -root.getTranslateZ(); // 월드 자리
            double dist = Math.sqrt((eyeX - kx) * (eyeX - kx) + (eyeY - ky) * (eyeY - ky) + (eyeZ - kz) * (eyeZ - kz));
            glint.setVisible(dist < 12);
            double u = timeSec % 1.6;
            double flash = u < 0.45 ? Math.sin(Math.PI * u / 0.45) : 0;
            double size = (0.035 + 0.12 * flash) * Math.max(0.8, Math.min(1.6, 0.7 + dist * 0.08));
            glint.setScaleX(size);
            glint.setScaleY(size);
            glint.setScaleZ(size);
            double fx = eyeX - kx, fz = kz - eyeZ; // FX: z 가 뒤집힘
            glintFace.setAngle(Math.toDegrees(Math.atan2(fx, fz))); // Rotate(a, Y) 는 +z 를 (sin a, 0, cos a) 로
            glintSpin.setAngle(timeSec * 50 % 360);
            glint.setTranslateY(-0.09);
        }

        /** 손에 든 모습 */
        void held() {
            if (!onSpot && !spin.getTransforms().isEmpty()) return; // 이미 든 모습
            onSpot = false;
            spin.getTransforms().setAll(rot(90, Rotate.Z_AXIS));
            spin.setTranslateY(0);
            sparkle.setMaterial(sparkleOff);
            glint.setVisible(false);
        }

        /** 네 갈래 별 (XY 평면, 반지름 1, 앞뒤 다 보임) */
        private static MeshView star() {
            javafx.scene.shape.TriangleMesh m = new javafx.scene.shape.TriangleMesh();
            m.getPoints().addAll(0, 0, 0);
            m.getTexCoords().addAll(0.5f, 0.5f);
            int n = 8;
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n;
                double r = i % 2 == 0 ? 1.0 : 0.22;
                m.getPoints().addAll((float) (Math.sin(a) * r), (float) (-Math.cos(a) * r), 0f);
                m.getTexCoords().addAll(0.5f, 0.5f);
            }
            for (int i = 0; i < n; i++) {
                int p1 = 1 + i, p2 = 1 + (i + 1) % n;
                m.getFaces().addAll(0, 0, p1, 0, p2, 0);
            }
            MeshView v = new MeshView(m);
            v.setMaterial(mat(Color.web("#fff3c4"), 1.0));
            v.setCullFace(javafx.scene.shape.CullFace.NONE);
            return v;
        }
    }

    // ==================================================================
    // 출구 문
    // ==================================================================

    /** 출구 양문 (x = 문 칸 서쪽 면, z 11~13). 열리면 밖(+x)으로 젖혀진다 */
    static final class DoorNode {
        final Group root = new Group();
        private final Group leafN = new Group(), leafS = new Group();
        private final Group lock = new Group();
        /** 자물쇠 둘 (열쇠가 꽂히면 초록으로 빛난다) */
        private final Box[] pads = new Box[2];
        private final PhongMaterial padLocked = mat(Color.web("#8a2a20"), 0.45), padOpen = mat(Color.web("#5fe070"), 0.9);
        private int padsIn = -1, padsTotal = -1;
        private double open;      // 0 닫힘 ~ 1 다 열림
        private boolean opening;

        DoorNode(double doorX, double z0, double z1, double height) {
            BufferedImage art = SurfaceArt.decal(mommy.common.escape.EscapeMap.Surface.DOOR_WOOD, 256, 300, 0);
            Image tex = SwingFXUtils.toFXImage(art, null);
            PhongMaterial wood = new PhongMaterial(Color.WHITE);
            wood.setDiffuseMap(tex);
            wood.setSelfIlluminationMap(SwingFXUtils.toFXImage(darken(art, 0.5), null)); // 손전등 밖에서도 문짝 모양은 보이게
            PhongMaterial metal = mat(Color.web("#8a9096"), 0.05);
            double w = (z1 - z0) / 2, th = 0.07;
            // 북쪽 문짝: 경첩 z0, 남쪽 문짝: 경첩 z1. 문짝 판은 경첩에서 가운데 쪽으로
            Box nb = box(th, height, w, wood, 0, -height / 2, -w / 2);
            Box sb = box(th, height, w, wood, 0, -height / 2, w / 2);
            leafN.getChildren().addAll(nb, box(0.04, 0.05, w * 0.7, metal, -0.05, -1.05, -w / 2));
            leafS.getChildren().addAll(sb, box(0.04, 0.05, w * 0.7, metal, -0.05, -1.05, w / 2));
            leafN.setTranslateX(doorX + th / 2);
            leafN.setTranslateZ(-z0);
            leafS.setTranslateX(doorX + th / 2);
            leafS.setTranslateZ(-z1);
            // 자물쇠와 사슬 (손잡이 사이)
            PhongMaterial chain = mat(Color.web("#6a6a6a"), 0.05);
            PhongMaterial brass = mat(Color.web("#b8902a"), 0.2);
            double zc = -(z0 + z1) / 2;
            lock.getChildren().addAll(box(0.03, 0.03, 0.9, chain, doorX - 0.08, -1.05, zc),
                    box(0.03, 0.03, 0.9, chain, doorX - 0.08, -1.45, zc));
            // 자물쇠 둘: 위·아래 사슬에 하나씩. 몸통(놋쇠) + 열쇠 구멍 빛(빨강 → 꽂히면 초록)
            for (int i = 0; i < pads.length; i++) {
                double y = i == 0 ? -0.97 : -1.37;
                lock.getChildren().add(box(0.06, 0.12, 0.1, brass, doorX - 0.11, y, zc));
                pads[i] = box(0.012, 0.035, 0.035, padLocked, doorX - 0.145, y + 0.01, zc);
                lock.getChildren().add(pads[i]);
            }
            root.getChildren().addAll(leafN, leafS, lock);
        }

        /** 꽂힌 열쇠 수 / 자물쇠 수 (자물쇠 하나짜리 판이면 아래 것은 숨김) */
        void setLocks(int in, int total) {
            if (in == padsIn && total == padsTotal) return;
            padsIn = in;
            padsTotal = total;
            for (int i = 0; i < pads.length; i++) {
                pads[i].setVisible(i < total);
                pads[i].setMaterial(i < in ? padOpen : padLocked);
            }
        }

        void setOpen(boolean on) {
            if (on && !opening && open < 1) opening = true;
            if (!on) {
                opening = false;
                open = 0;
                apply();
            }
            lock.setVisible(!on);
        }

        void animate(double dt) {
            if (opening && open < 1) {
                open = Math.min(1, open + dt / 1.1);
                apply();
            }
        }

        private void apply() {
            double e = 1 - Math.pow(1 - open, 3);
            leafN.setRotationAxis(Rotate.Y_AXIS);
            leafS.setRotationAxis(Rotate.Y_AXIS);
            leafN.setRotate(e * 100);   // 밖(+x)으로
            leafS.setRotate(-e * 100);
        }
    }

    // ==================================================================
    // 추격자 (인형·해피 박사)
    // ==================================================================

    private static final Map<String, Image> FACES = new HashMap<>();

    /** 인형 얼굴: 점프스케어 그림(scare/종류.jpg)의 가운데를 잘라 쓴다. 없으면 직접 그린 단추 얼굴 */
    static Image dollFace(String kind) {
        return FACES.computeIfAbsent(kind, k -> {
            BufferedImage src = null;
            try (InputStream in = Models3D.class.getResourceAsStream("/mommy/client/ui/scare/" + k + ".jpg")) {
                if (in != null) src = ImageIO.read(in);
            } catch (Exception e) {
                src = null;
            }
            BufferedImage face;
            if (src != null) {
                int side = Math.min(src.getWidth(), src.getHeight());
                int x0 = (src.getWidth() - side) / 2;
                face = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = face.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(src, 0, 0, 256, 256, x0, 0, x0 + side, side, null);
                g.dispose();
            } else {
                face = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = face.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                SurfaceArt.paintDollFace(g, 128, 128, Math.abs(k.hashCode()) % 4);
                g.dispose();
            }
            return SwingFXUtils.toFXImage(face, null);
        });
    }

    /** 박사 가면 같은 얼굴: 창백한 얼굴, 빛나는 둥근 안경, 귀까지 찢어진 고른 이의 웃음 (DoctorArt 와 같은 생김새) */
    static Image doctorFace() {
        return FACES.computeIfAbsent("DOCTOR", k -> {
            BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new java.awt.Color(0xd9c3a5));
            g.fillRect(0, 0, 256, 256);
            g.setColor(new java.awt.Color(0xb09878));
            g.fill(new Ellipse2D.Double(20, 150, 216, 90));
            // 안경 (흰 동그라미 둘 — 눈은 안 보인다)
            g.setColor(new java.awt.Color(0x1a1210));
            g.fill(new Ellipse2D.Double(36, 58, 80, 80));
            g.fill(new Ellipse2D.Double(140, 58, 80, 80));
            g.fillRect(110, 92, 36, 8);
            g.setColor(new java.awt.Color(0xf4f1e6));
            g.fill(new Ellipse2D.Double(44, 66, 64, 64));
            g.fill(new Ellipse2D.Double(148, 66, 64, 64));
            // 웃음
            Path2D smile = new Path2D.Double();
            smile.moveTo(18, 160);
            smile.quadTo(128, 262, 238, 160);
            smile.quadTo(128, 205, 18, 160);
            g.setColor(new java.awt.Color(0x1a0a08));
            g.fill(smile);
            g.setColor(new java.awt.Color(0xece4d0));
            for (int i = 0; i < 14; i++) {
                double x = 34 + i * 14;
                double y = 168 + Math.sin(i / 13.0 * Math.PI) * 26;
                g.fillRect((int) x, (int) y, 11, 13);
            }
            g.dispose();
            return SwingFXUtils.toFXImage(img, null);
        });
    }

    /** 그림을 k 배로 어둡게 (스스로 빛남 그림용) */
    static BufferedImage darken(BufferedImage src, double k) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int c = src.getRGB(x, y);
                int r = (int) (((c >> 16) & 255) * k), g = (int) (((c >> 8) & 255) * k), b = (int) ((c & 255) * k);
                out.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        return out;
    }

    /** 노드 여럿을 그룹으로 */
    static Group group(Node... nodes) {
        return new Group(nodes);
    }
}
