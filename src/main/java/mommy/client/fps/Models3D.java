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
 * 3D 탈출에서 움직이는 것들의 모양 (JavaFX 노드, FX 스레드에서만 만든다).
 *   - Avatar  : 상대 사람 (엄마 분홍 / 아빠 파랑), 손전등 빛, 걷는 몸짓
 *   - Chaser  : 추격자 (인형 넷 / 해피 박사)
 *   - KeyNode : 금빛 열쇠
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

    /** 상대 사람: 발 = 원점. 손전등 빛(SpotLight)을 들고 있다 */
    static final class Avatar {
        final Group root = new Group();
        final Group body = new Group();
        final Group legL = new Group(), legR = new Group(), armL = new Group(), armR = new Group(), head = new Group();
        final Group keyHand = new Group();
        final SpotLight flashlight;
        private double phase;
        private double lastX = Double.NaN, lastZ;
        private double speed;
        private final Rotate yawRot = new Rotate(0, Rotate.Y_AXIS);
        private final Rotate headPitch = new Rotate(0, Rotate.X_AXIS);
        // 엉덩이·어깨(그룹 원점)를 축으로 흔든다
        private final Rotate legLRot = new Rotate(0, Rotate.X_AXIS), legRRot = new Rotate(0, Rotate.X_AXIS), armLRot = new Rotate(0, Rotate.X_AXIS);

        Avatar(Role role) {
            Color shirt = roleColor(role);
            PhongMaterial shirtM = mat(shirt, 0.28);
            PhongMaterial pants = mat(Color.web(role == Role.DAD ? "#2a2f3a" : "#3a2a35"), 0.12);
            PhongMaterial skin = mat(Color.web("#e0b8a0"), 0.18);
            PhongMaterial hair = mat(Color.web(role == Role.DAD ? "#1e1a18" : "#3a2418"), 0.1);
            PhongMaterial shoe = mat(Color.web("#141414"), 0.05);

            legL.getChildren().addAll(box(0.15, 0.82, 0.17, pants, 0, 0.41, 0), box(0.16, 0.08, 0.26, shoe, 0, 0.82, 0.04));
            legR.getChildren().addAll(box(0.15, 0.82, 0.17, pants, 0, 0.41, 0), box(0.16, 0.08, 0.26, shoe, 0, 0.82, 0.04));
            legL.setTranslateX(-0.1);
            legR.setTranslateX(0.1);
            legL.setTranslateY(-0.86);
            legR.setTranslateY(-0.86);
            armL.getChildren().add(box(0.11, 0.62, 0.12, shirtM, 0, 0.31, 0));
            armL.getChildren().add(box(0.1, 0.1, 0.1, skin, 0, 0.66, 0));
            armR.getChildren().add(box(0.11, 0.62, 0.12, shirtM, 0, 0.31, 0));
            armR.getChildren().add(box(0.1, 0.1, 0.1, skin, 0, 0.66, 0));
            armL.setTranslateX(-0.28);
            armR.setTranslateX(0.28);
            armL.setTranslateY(-1.42);
            armR.setTranslateY(-1.42);
            // 오른손: 손전등 (앞으로 들고 있음)
            Cylinder torch = new Cylinder(0.035, 0.2);
            torch.setMaterial(mat(Color.web("#2a2a2a"), 0.05));
            torch.getTransforms().add(rot(90, Rotate.X_AXIS));
            torch.setTranslateY(0.66);
            torch.setTranslateZ(0.1);
            armR.getChildren().add(torch);
            armR.getTransforms().add(rot(55, Rotate.X_AXIS)); // 손전등을 앞으로 (+ 가 앞으로 듦)
            legL.getTransforms().add(legLRot);
            legR.getTransforms().add(legRRot);
            armL.getTransforms().add(armLRot);
            keyHand.setTranslateY(0.68);
            armL.getChildren().add(keyHand);

            Box torso = box(0.44, 0.62, 0.25, shirtM, 0, -1.16, 0);
            Sphere h = new Sphere(0.135, 16);
            h.setMaterial(skin);
            head.getChildren().add(h);
            if (role == Role.MOM) {
                head.getChildren().add(box(0.3, 0.42, 0.1, hair, 0, 0.08, -0.1)); // 긴 머리 (뒤)
                head.getChildren().add(box(0.29, 0.08, 0.27, hair, 0, -0.12, -0.01));
            } else {
                head.getChildren().add(box(0.28, 0.08, 0.27, hair, 0, -0.12, -0.02));
                head.getChildren().add(box(0.28, 0.12, 0.06, hair, 0, -0.05, -0.12));
            }
            // 눈 (어둠 속에서도 사람인 걸 알게 작은 흰 점)
            PhongMaterial eye = mat(Color.web("#f0f0f0"), 0.6);
            head.getChildren().addAll(box(0.035, 0.025, 0.01, eye, -0.05, -0.01, 0.137), box(0.035, 0.025, 0.01, eye, 0.05, -0.01, 0.137));
            head.setTranslateY(-1.62);
            head.getTransforms().add(headPitch);

            body.getChildren().addAll(legL, legR, torso, armL, armR, head);
            root.getChildren().add(body);
            root.getTransforms().add(yawRot);

            flashlight = new SpotLight(Color.rgb(255, 238, 205));
            flashlight.setInnerAngle(14);
            flashlight.setOuterAngle(30);
            flashlight.setFalloff(1.1);
            flashlight.setConstantAttenuation(1.0);
            flashlight.setLinearAttenuation(0.03);
            flashlight.setQuadraticAttenuation(0.018);
            flashlight.setMaxRange(26);
        }

        /** 위치·시선 맞추기 (FX 스레드, 프레임마다). 손전등 빛은 시선 방향 */
        void update(FpsState s, double dt) {
            if (!Double.isNaN(lastX) && dt > 0) {
                double v = Math.hypot(s.x() - lastX, s.z() - lastZ) / dt;
                speed += (Math.min(6, v) - speed) * Math.min(1, dt * 8);
            }
            lastX = s.x();
            lastZ = s.z();
            root.setTranslateX(s.x());
            root.setTranslateY(-s.y());
            root.setTranslateZ(-s.z());
            yawRot.setAngle(s.yaw());
            headPitch.setAngle(Math.max(-40, Math.min(40, s.pitch())));
            phase += speed * dt * 2.6;
            double swing = Math.sin(phase) * Math.min(35, speed * 11);
            legLRot.setAngle(swing);
            legRRot.setAngle(-swing);
            armLRot.setAngle(-swing * 0.8);
            body.setTranslateY(-Math.abs(Math.sin(phase)) * Math.min(0.05, speed * 0.012));
            // 손전등: 눈높이에서 시선 방향으로
            double yawR = Math.toRadians(s.yaw()), pitchR = Math.toRadians(s.pitch());
            double fx = Math.cos(pitchR) * Math.sin(yawR), fy = Math.sin(pitchR), fz = -Math.cos(pitchR) * Math.cos(yawR);
            double rx = Math.cos(yawR), rz = Math.sin(yawR);
            flashlight.setTranslateX(s.x() + rx * 0.25 + fx * 0.3);
            flashlight.setTranslateY(-(s.y() + 1.35));
            flashlight.setTranslateZ(-(s.z() + rz * 0.25 + fz * 0.3));
            flashlight.setDirection(new Point3D(fx, -fy, -fz));
        }
    }

    // ==================================================================
    // 열쇠
    // ==================================================================

    /** 금빛 열쇠 (길이 약 0.2 m). 바닥에 있을 때는 천천히 돌며 반짝인다 */
    static final class KeyNode {
        final Group root = new Group();
        final Group spin = new Group();
        private final Sphere sparkle = new Sphere(0.018, 8);
        private final PhongMaterial sparkleOn = mat(Color.web("#fff6c8"), 1.0), sparkleOff = mat(Color.web("#806a20"), 0.2);

        KeyNode() {
            PhongMaterial gold = new PhongMaterial(Color.web("#d9b13c"));
            gold.setSpecularColor(Color.web("#fff2b0"));
            gold.setSpecularPower(18);
            gold.setSelfIlluminationMap(solid(Color.web("#4a3a10")));
            double t = 0.016;
            // 고리 (네모난 테)
            spin.getChildren().addAll(box(0.07, t, t, gold, 0, -0.035, 0), box(0.07, t, t, gold, 0, 0.035, 0),
                    box(t, 0.07, t, gold, -0.035, 0, 0), box(t, 0.07, t, gold, 0.035, 0, 0));
            // 몸통과 이
            spin.getChildren().addAll(box(0.13, t, t, gold, 0.1, 0, 0), box(t, 0.035, t, gold, 0.14, 0.017, 0),
                    box(t, 0.025, t, gold, 0.115, 0.012, 0));
            sparkle.setMaterial(sparkleOff);
            sparkle.setTranslateX(0.035);
            sparkle.setTranslateY(-0.035);
            spin.getChildren().add(sparkle);
            root.getChildren().add(spin);
        }

        /** 바닥(자리)에 놓인 모습: 비스듬히 누워 천천히 돈다 */
        void animateOnSpot(double timeSec) {
            spin.getTransforms().setAll(rot(timeSec * 40 % 360, Rotate.Y_AXIS), rot(70, Rotate.X_AXIS));
            spin.setTranslateY(-0.03 - 0.015 * Math.sin(timeSec * 2.2));
            boolean on = (timeSec % 2.4) < 0.18;
            sparkle.setMaterial(on ? sparkleOn : sparkleOff);
        }

        /** 손에 든 모습 */
        void held() {
            spin.getTransforms().setAll(rot(90, Rotate.Z_AXIS));
            spin.setTranslateY(0);
            sparkle.setMaterial(sparkleOff);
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
        private double open;      // 0 닫힘 ~ 1 다 열림
        private boolean opening;

        DoorNode(double doorX, double z0, double z1, double height) {
            BufferedImage art = SurfaceArt.decal(mommy.common.escape.EscapeMap.Surface.DOOR_WOOD, 256, 300, 0);
            Image tex = SwingFXUtils.toFXImage(art, null);
            PhongMaterial wood = new PhongMaterial(Color.WHITE);
            wood.setDiffuseMap(tex);
            wood.setSelfIlluminationMap(SwingFXUtils.toFXImage(darken(art, 0.22), null)); // 손전등 밖에서도 문짝 모양은 보이게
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
                    box(0.06, 0.12, 0.1, brass, doorX - 0.11, -0.97, zc));
            root.getChildren().addAll(leafN, leafS, lock);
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

    /** 추격자 하나: 발 = 원점 */
    static final class ChaserModel {
        final Group root = new Group();
        final Group body = new Group();
        final Group head = new Group();
        final Group armL = new Group(), armR = new Group();
        final boolean doctor;
        private final Rotate yawRot = new Rotate(0, Rotate.Y_AXIS);
        private final Rotate armLRot = new Rotate(0, Rotate.X_AXIS), armRRot = new Rotate(0, Rotate.X_AXIS);
        private final Random rnd = new Random();
        private double phase;
        private double twitchYaw, twitchRoll, twitchUntil;
        private double lastX = Double.NaN, lastZ, speed;
        String kind;

        ChaserModel(String kind) {
            this.kind = kind;
            this.doctor = "DOCTOR".equals(kind);
            if (doctor) buildDoctor();
            else buildDoll(kind);
            root.getChildren().add(body);
            root.getTransforms().add(yawRot);
            armL.getTransforms().add(armLRot);
            armR.getTransforms().add(armRRot);
        }

        private void buildDoll(String kind) {
            Color fabric = switch (kind) {
                case "RABBIT" -> Color.web("#8a6a7a");
                case "PORCELAIN" -> Color.web("#e8dccc");
                case "SLICE" -> Color.web("#d8a038");
                default -> Color.web("#6a8ac8");
            };
            PhongMaterial cloth = mat(fabric, 0.12);
            PhongMaterial dark = mat(Color.web("#2a2024"), 0.05);
            // 짧은 다리, 큰 머리 (아이 키 1.3 m)
            body.getChildren().addAll(box(0.13, 0.36, 0.13, dark, -0.11, -0.18, 0), box(0.13, 0.36, 0.13, dark, 0.11, -0.18, 0));
            if ("ROLYPOLY".equals(kind)) {
                Sphere belly = new Sphere(0.32, 16);
                belly.setMaterial(cloth);
                belly.setTranslateY(-0.62);
                body.getChildren().add(belly);
            } else {
                body.getChildren().add(box(0.44, 0.48, 0.3, cloth, 0, -0.6, 0));
            }
            // 팔: 앞으로 뻗음 (붙잡으려는 듯)
            armL.getChildren().add(box(0.09, 0.09, 0.5, cloth, 0, 0, 0.25));
            armR.getChildren().add(box(0.09, 0.09, 0.5, cloth, 0, 0, 0.25));
            armL.setTranslateX(-0.28);
            armR.setTranslateX(0.28);
            armL.setTranslateY(-0.78);
            armR.setTranslateY(-0.78);
            body.getChildren().addAll(armL, armR);
            PhongMaterial headM = mat(Color.web("#ded2c0"), 0.12);
            head.getChildren().add(box(0.44, 0.42, 0.4, headM));
            MeshView face = quad(0.42, 0.4, dollFace(kind), 0.35);
            face.setTranslateZ(0.205);
            head.getChildren().add(face);
            switch (kind) {
                case "RABBIT" -> head.getChildren().addAll(box(0.08, 0.38, 0.06, cloth, -0.12, -0.38, 0), box(0.08, 0.3, 0.06, cloth, 0.13, -0.34, 0));
                case "PORCELAIN" -> head.getChildren().addAll(box(0.47, 0.08, 0.43, dark, 0, -0.23, -0.01), box(0.47, 0.42, 0.06, dark, 0, -0.02, -0.21));
                case "SLICE" -> head.getChildren().addAll(box(0.3, 0.12, 0.3, mat(Color.web("#e8c040"), 0.2), 0, -0.27, 0), box(0.16, 0.12, 0.16, mat(Color.web("#c83a2a"), 0.2), 0, -0.38, 0));
                default -> { }
            }
            head.setTranslateY(-1.06);
            body.getChildren().add(head);
        }

        private void buildDoctor() {
            PhongMaterial coat = mat(Color.web("#d8d2c4"), 0.16);
            PhongMaterial apronR = mat(Color.web("#a8423a"), 0.12);
            PhongMaterial pants = mat(Color.web("#2e2a30"), 0.04);
            PhongMaterial skin = mat(Color.web("#d9c3a5"), 0.15);
            PhongMaterial hair = mat(Color.web("#9a9a9a"), 0.15);
            PhongMaterial tape = mat(Color.web("#e2b04a"), 0.2);
            // 길고 가는 다리
            body.getChildren().addAll(box(0.11, 1.0, 0.13, pants, -0.1, -0.5, 0), box(0.11, 1.0, 0.13, pants, 0.1, -0.5, 0));
            // 가운 + 앞치마 + 줄자
            body.getChildren().add(box(0.5, 1.0, 0.3, coat, 0, -1.4, 0));
            body.getChildren().add(box(0.54, 0.45, 0.32, coat, 0, -0.98, 0)); // 가운 자락
            body.getChildren().add(box(0.28, 0.75, 0.02, apronR, 0, -1.28, 0.16));
            body.getChildren().addAll(box(0.04, 0.6, 0.02, tape, -0.1, -1.55, 0.165), box(0.04, 0.6, 0.02, tape, 0.1, -1.55, 0.165));
            // 무릎까지 오는 긴 팔
            armL.getChildren().addAll(box(0.09, 1.05, 0.1, coat, 0, 0.52, 0), box(0.1, 0.18, 0.05, skin, 0, 1.12, 0.02));
            armR.getChildren().addAll(box(0.09, 1.05, 0.1, coat, 0, 0.52, 0), box(0.1, 0.18, 0.05, skin, 0, 1.12, 0.02));
            armL.setTranslateX(-0.31);
            armR.setTranslateX(0.31);
            armL.setTranslateY(-1.86);
            armR.setTranslateY(-1.86);
            body.getChildren().addAll(armL, armR);
            // 긴 목, 대머리, 부스스한 옆머리, 빛나는 안경
            body.getChildren().add(box(0.08, 0.16, 0.08, skin, 0, -1.96, 0.02));
            Sphere skull = new Sphere(0.17, 20);
            skull.setMaterial(skin);
            head.getChildren().add(skull);
            MeshView face = quad(0.3, 0.3, doctorFace(), 0.45);
            face.setTranslateZ(0.165);
            head.getChildren().add(face);
            head.getChildren().addAll(box(0.08, 0.14, 0.16, hair, -0.18, -0.02, -0.02), box(0.08, 0.14, 0.16, hair, 0.18, -0.02, -0.02));
            PhongMaterial lens = mat(Color.web("#f4f1e6"), 1.0);
            Cylinder l1 = new Cylinder(0.05, 0.01, 16), l2 = new Cylinder(0.05, 0.01, 16);
            l1.setMaterial(lens);
            l2.setMaterial(lens);
            for (Cylinder l : new Cylinder[]{l1, l2}) {
                l.getTransforms().add(rot(90, Rotate.X_AXIS));
                l.setTranslateY(-0.035);
                l.setTranslateZ(0.18);
            }
            l1.setTranslateX(-0.065);
            l2.setTranslateX(0.065);
            head.getChildren().addAll(l1, l2);
            head.setTranslateY(-2.16);
            body.getChildren().add(head);
        }

        /** 위치 맞추고 몸짓 (FX 스레드) */
        void update(double x, double y, double z, double yaw, double dt, double timeSec) {
            if (!Double.isNaN(lastX) && dt > 0) {
                double v = Math.hypot(x - lastX, z - lastZ) / dt;
                speed += (Math.min(6, v) - speed) * Math.min(1, dt * 6);
            }
            lastX = x;
            lastZ = z;
            root.setTranslateX(x);
            root.setTranslateY(-y);
            root.setTranslateZ(-z);
            yawRot.setAngle(yaw);
            phase += dt * (2 + speed * 3);
            if (doctor) {
                // 기괴하게: 고개가 가끔 홱 꺾이고, 긴 팔이 제멋대로 흔들린다
                if (timeSec > twitchUntil) {
                    twitchYaw = (rnd.nextDouble() - 0.5) * 70;
                    twitchRoll = (rnd.nextDouble() - 0.5) * 60;
                    twitchUntil = timeSec + 0.08 + rnd.nextDouble() * 0.5;
                }
                head.getTransforms().setAll(rot(twitchYaw, Rotate.Y_AXIS), rot(twitchRoll, Rotate.Z_AXIS));
                // + 가 앞으로 듦 (어깨가 그룹 원점)
                armLRot.setAngle(25 + Math.sin(phase * 1.7) * 35 * Math.min(1, speed / 2));
                armRRot.setAngle(25 - Math.sin(phase * 1.3 + 1) * 35 * Math.min(1, speed / 2));
                body.setRotationAxis(Rotate.X_AXIS);
                body.setRotate(-8 - Math.sin(phase * 0.7) * 3); // 앞으로 구부정 (- 가 앞으로 숙임)
            } else {
                // 뒤뚱뒤뚱
                body.setRotationAxis(Rotate.Z_AXIS);
                body.setRotate(Math.sin(phase) * (4 + speed * 4));
                head.getTransforms().setAll(rot(Math.sin(phase * 0.5) * 10, Rotate.Z_AXIS));
                armLRot.setAngle(Math.sin(phase) * 12);
                armRRot.setAngle(-Math.sin(phase) * 12);
            }
        }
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
