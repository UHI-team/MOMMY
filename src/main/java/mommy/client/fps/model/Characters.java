package mommy.client.fps.model;

import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Rotate;

/**
 * 캐릭터 만들기: 리소스에 있는 것 중 가장 좋은 것을 고른다 (FX 스레드).
 *   1. 3D 모델  /mommy/client/fps/model/&lt;이름&gt;/idle.glb|obj, run_00..NN.glb|obj, walk_00..NN (선택), model.properties (선택)
 *   2. 스프라이트 /mommy/client/fps/sprite/&lt;종류&gt;_0..2.png (투명 PNG, 정면 달리기 그림, 카메라를 보는 판)
 *   3. 코드로 만든 둥근 모형 (RigCharacter)
 * 이름: MOM DAD RABBIT PORCELAIN SLICE ROLYPOLY DOCTOR.
 * 모델 파일은 처음 한 번만 읽어(cache) 메시·재료를 나눠 쓴다(같은 종류 여럿이어도 가볍게).
 *
 * model.properties: height (m, 기본: 사람 1.65·1.76, 인형 1.3, 박사 2.15), forward (+z 기본 / -z / +x / -x), fps (달리기 프레임 속도, 기본 12)
 *
 * 담당: 허윤(화면)
 */
public final class Characters {

    private Characters() {
    }

    static final String MODEL_ROOT = "/mommy/client/fps/model/";
    static final String SPRITE_ROOT = "/mommy/client/fps/sprite/";
    private static final Map<String, LoadedSet> MODELS = new HashMap<>();
    private static final Map<String, List<Image>> SPRITES = new HashMap<>();

    /** 모델 일곱 개를 배경 스레드에서 미리 읽어 둔다 (박사가 처음 나타날 때 화면이 멈칫하지 않게). 여러 번 불러도 한 번 */
    public static synchronized void preloadAsync() {
        if (preloading) return;
        preloading = true;
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            for (String n : new String[]{"MOM", "DAD", "RABBIT", "PORCELAIN", "SLICE", "ROLYPOLY", "DOCTOR"}) model(n);
            System.out.printf("[3D] 캐릭터 모델 미리 읽기 %.0f ms%n", (System.nanoTime() - t0) / 1e6);
        }, "model-preload");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static boolean preloading;

    /** 이름에 맞는 캐릭터 (가장 좋은 방법으로) */
    public static CharacterView create(String name) {
        LoadedSet set = model(name);
        if (set != null) return new LoadedCharacter(set);
        List<Image> sprites = sprites(name);
        if (!sprites.isEmpty()) return new SpriteCharacter(sprites, defaultHeight(name));
        return switch (name) {
            case "MOM" -> RigCharacter.mom();
            case "DAD" -> RigCharacter.dad();
            case "DOCTOR" -> RigCharacter.doctor();
            default -> RigCharacter.doll(name);
        };
    }

    /** 어떤 방법으로 그릴지 (로그·테스트) */
    public static String sourceOf(String name) {
        if (model(name) != null) return "3D 모델";
        if (!sprites(name).isEmpty()) return "스프라이트";
        return "대체 모형";
    }

    static double defaultHeight(String name) {
        return switch (name) {
            case "MOM" -> 1.65;
            case "DAD" -> 1.76;
            case "DOCTOR" -> 2.15;
            default -> 1.3;
        };
    }

    // ==================================================================
    // 3D 모델 (프레임 바꿔 끼우기)
    // ==================================================================

    /** 읽어 둔 모델 한 벌: 서 있기 + 달리기 프레임 (+ 걷기). 메시·재료는 여기서 한 번 만들어 나눠 쓴다 */
    static final class LoadedSet {
        final List<LoadedFrame> idleParts = new ArrayList<>(), runParts = new ArrayList<>(), walkParts = new ArrayList<>();
        String name;
        double height, fps;
        /** 이 빠르기(m/s)로 움직일 때 달리기 프레임을 fps 로 돌린다 */
        double refSpeed = 5.2;
    }

    /** 프레임 한 장: 재료 덩어리들 + 오른손·아래팔 자리(FX 좌표, 없으면 null → 무기 숨김) */
    record LoadedFrame(FramePart[] parts, float[] hand, float[] forearm) {
    }

    /** 움직일 때 이 빠르기면 달리기 애니메이션이 원래 속도 (사람 달리기, 박사, 인형 쫓기) */
    static double refSpeed(String name) {
        return switch (name) {
            case "MOM", "DAD" -> 5.2;
            case "DOCTOR" -> 4.3;
            default -> 2.9;
        };
    }

    /** 프레임 한 장의 재료 한 덩어리 (나눠 쓰는 메시·재료) */
    record FramePart(TriangleMesh mesh, PhongMaterial material) {
    }

    static synchronized LoadedSet model(String name) {
        if (MODELS.containsKey(name)) return MODELS.get(name);
        LoadedSet set = null;
        try {
            set = loadModel(name);
        } catch (Exception e) {
            System.err.println("[3D] 모델 " + name + " 을 읽지 못해 대체 모형을 씁니다: " + e);
        }
        MODELS.put(name, set);
        if (set != null) System.out.printf("[3D] 모델 %s: 서 있기 %d · 달리기 %d · 걷기 %d 프레임 (키 %.2f m)%n", name, set.idleParts.size(), set.runParts.size(), set.walkParts.size(), set.height);
        return set;
    }

    private static URL find(String dir, String stem) {
        for (String ext : new String[]{".glb", ".obj"}) {
            URL u = Characters.class.getResource(dir + stem + ext);
            if (u != null) return u;
        }
        return null;
    }

    private static LoadedSet loadModel(String name) throws Exception {
        String dir = MODEL_ROOT + name + "/";
        URL packed = Characters.class.getResource(dir + "model.mbin");
        if (packed != null) return loadPacked(name, dir, packed);
        URL idle = find(dir, "idle");
        List<URL> run = new ArrayList<>(), walk = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            URL r = find(dir, String.format("run_%02d", i));
            if (r != null) run.add(r);
            URL w = find(dir, String.format("walk_%02d", i));
            if (w != null) walk.add(w);
        }
        if (idle == null && run.isEmpty()) return null;
        Properties props = new Properties();
        try (InputStream in = Characters.class.getResourceAsStream(dir + "model.properties")) {
            if (in != null) props.load(in);
        }
        double height = Double.parseDouble(props.getProperty("height", String.valueOf(defaultHeight(name))));
        String forward = props.getProperty("forward", "+z").trim();
        LoadedSet set = new LoadedSet();
        set.name = name;
        set.height = height;
        set.refSpeed = refSpeed(name);
        set.fps = Double.parseDouble(props.getProperty("fps", "12"));
        // 첫 프레임으로 크기·발 위치·가운데를 정하고 모든 프레임에 똑같이 쓴다 (프레임마다 맞추면 흔들린다)
        List<ModelLoader.Part> first = ModelLoader.load(idle != null ? idle : run.get(0));
        Norm norm = Norm.of(first, height, forward);
        if (idle != null) set.idleParts.add(new LoadedFrame(frame(first, norm), null, null));
        for (URL u : run) set.runParts.add(new LoadedFrame(frame(u.equals(idle) ? first : ModelLoader.load(u), norm), null, null));
        for (URL u : walk) set.walkParts.add(new LoadedFrame(frame(ModelLoader.load(u), norm), null, null));
        return set;
    }

    /**
     * 게임용으로 줄인 모델 (model.mbin + texture.jpg, ModelPack). 파일 좌표가 이미 m·발밑 원점·+z 앞이라 크기는 그대로,
     * 그림 한 장(재료 하나)을 모든 프레임이 같이 쓴다. 오른손·아래팔 자리도 프레임마다 들어 있다.
     */
    private static LoadedSet loadPacked(String name, String dir, URL packed) throws Exception {
        List<ModelPack.Frame> frames;
        try (InputStream in = packed.openStream()) {
            frames = ModelPack.read(in);
        }
        Image tex = null;
        for (String t : new String[]{"texture.jpg", "texture.png"}) {
            try (InputStream in = Characters.class.getResourceAsStream(dir + t)) {
                if (in != null) {
                    tex = new Image(in);
                    break;
                }
            }
        }
        PhongMaterial mat = tex != null ? MeshKit.textured(tex, 0.2) : MeshKit.color(Color.web("#b0a090"), 0.2);
        Norm norm = new Norm(1, 0, 0, 0, "+z");
        LoadedSet set = new LoadedSet();
        set.name = name;
        set.fps = 25;
        set.refSpeed = refSpeed(name);
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        TriangleMesh lastMesh = null;
        ModelPack.Frame lastFrame = null;
        for (ModelPack.Frame f : frames) {
            for (int i = 1; i < f.positions.length; i += 3) {
                minY = Math.min(minY, f.positions[i]);
                maxY = Math.max(maxY, f.positions[i]);
            }
            TriangleMesh m = new TriangleMesh();
            float[] pts = new float[f.positions.length];
            for (int i = 0; i + 2 < pts.length; i += 3) {
                float[] q = norm.map(f.positions[i], f.positions[i + 1], f.positions[i + 2]);
                pts[i] = q[0];
                pts[i + 1] = q[1];
                pts[i + 2] = q[2];
            }
            m.getPoints().setAll(pts);
            if (lastMesh != null && lastFrame != null && lastFrame.uvs == f.uvs) {
                m.getTexCoords().setAll(lastMesh.getTexCoords()); // 같은 모양 정보면 배열을 다시 만들지 않는다
                m.getFaces().setAll(lastMesh.getFaces());
            } else {
                m.getTexCoords().setAll(f.uvs);
                int[] faces = new int[f.indices.length * 2];
                for (int i = 0; i < f.indices.length; i++) {
                    faces[i * 2] = f.indices[i];
                    faces[i * 2 + 1] = f.indices[i];
                }
                m.getFaces().setAll(faces);
            }
            LoadedFrame lf = new LoadedFrame(new FramePart[]{new FramePart(m, mat)},
                    norm.map(f.hand[0], f.hand[1], f.hand[2]), norm.map(f.forearm[0], f.forearm[1], f.forearm[2]));
            switch (f.kind) {
                case ModelPack.KIND_IDLE -> set.idleParts.add(lf);
                case ModelPack.KIND_WALK -> set.walkParts.add(lf);
                default -> set.runParts.add(lf);
            }
            lastMesh = m;
            lastFrame = f;
        }
        set.height = maxY - minY;
        return set;
    }

    /** 파일 좌표(y 위) → FX 좌표(발 = 원점, y 아래, 앞 = +z) */
    record Norm(double scale, double cx, double minY, double cz, String forward) {
        static Norm of(List<ModelLoader.Part> parts, double height, String forward) {
            double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9, minZ = 1e9, maxZ = -1e9;
            for (ModelLoader.Part p : parts) {
                for (int i = 0; i + 2 < p.positions.length; i += 3) {
                    minX = Math.min(minX, p.positions[i]);
                    maxX = Math.max(maxX, p.positions[i]);
                    minY = Math.min(minY, p.positions[i + 1]);
                    maxY = Math.max(maxY, p.positions[i + 1]);
                    minZ = Math.min(minZ, p.positions[i + 2]);
                    maxZ = Math.max(maxZ, p.positions[i + 2]);
                }
            }
            double scale = height / Math.max(1e-6, maxY - minY);
            return new Norm(scale, (minX + maxX) / 2, minY, (minZ + maxZ) / 2, forward);
        }

        /** (x, y, z) 파일 → FX. 파일의 "앞" 을 FX +z 로 돌리고 (-x, -y) 로 뒤집는다(회전이라 감김이 그대로) */
        float[] map(float x, float y, float z) {
            double px = (x - cx) * scale, py = (y - minY) * scale, pz = (z - cz) * scale;
            double rx, rz;
            switch (forward) {
                case "-z" -> { rx = -px; rz = -pz; }
                case "+x" -> { rx = -pz; rz = px; }
                case "-x" -> { rx = pz; rz = -px; }
                default -> { rx = px; rz = pz; }
            }
            return new float[]{(float) -rx, (float) -py, (float) rz};
        }
    }

    private static FramePart[] frame(List<ModelLoader.Part> parts, Norm n) {
        FramePart[] out = new FramePart[parts.size()];
        for (int k = 0; k < parts.size(); k++) {
            ModelLoader.Part p = parts.get(k);
            TriangleMesh m = new TriangleMesh();
            float[] pts = new float[p.positions.length];
            for (int i = 0; i + 2 < p.positions.length; i += 3) {
                float[] q = n.map(p.positions[i], p.positions[i + 1], p.positions[i + 2]);
                pts[i] = q[0];
                pts[i + 1] = q[1];
                pts[i + 2] = q[2];
            }
            m.getPoints().setAll(pts);
            boolean hasUv = p.uvs.length >= p.positions.length / 3 * 2;
            if (hasUv) m.getTexCoords().setAll(p.uvs);
            else m.getTexCoords().setAll(0, 0);
            int[] faces = new int[p.indices.length * 2];
            for (int i = 0; i < p.indices.length; i++) {
                faces[i * 2] = p.indices[i];
                faces[i * 2 + 1] = hasUv ? p.indices[i] : 0;
            }
            m.getFaces().setAll(faces);
            PhongMaterial mat;
            if (p.texture != null) {
                Image img = SwingFXUtils.toFXImage(p.texture, null);
                mat = MeshKit.textured(img, 0.25);
            } else {
                mat = MeshKit.color(new Color(clamp(p.color[0]), clamp(p.color[1]), clamp(p.color[2]), 1), 0.2);
            }
            out[k] = new FramePart(m, mat);
        }
        return out;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** 불러온 모델로 그리는 캐릭터: 움직이면 달리기(걷기) 프레임을 차례로 바꿔 끼운다 */
    static final class LoadedCharacter implements CharacterView {
        private final LoadedSet set;
        private final Group root = new Group(), body = new Group(), frames = new Group(), hold = new Group();
        private final Rotate yawRot = new Rotate(0, Rotate.Y_AXIS), hopRoll = new Rotate(0, Rotate.Z_AXIS);
        private final List<Group> idle = new ArrayList<>(), run = new ArrayList<>(), walk = new ArrayList<>();
        private final Map<Group, LoadedFrame> frameOf = new HashMap<>();
        /** 손에 든 것 (무기·손전등). 손 자리가 없는 모델이면 숨김 */
        private final Weapons.Held weapon;
        private final Rotate weaponAim = new Rotate(0, Rotate.Z_AXIS);
        /** 휘두르기 (손 자리를 축으로 몸 좌우 축 둘레로 내려침) */
        private final Rotate weaponSwing = new Rotate(0, Rotate.X_AXIS);
        private double swingStart = -10;
        private Group shown;
        private double phase, speed, lastX = Double.NaN, lastZ;

        LoadedCharacter(LoadedSet set) {
            this.set = set;
            for (LoadedFrame f : set.idleParts) idle.add(nodes(f));
            for (LoadedFrame f : set.runParts) run.add(nodes(f));
            for (LoadedFrame f : set.walkParts) walk.add(nodes(f));
            for (List<Group> l : List.of(idle, run, walk)) {
                for (Group g : l) {
                    g.setVisible(false);
                    frames.getChildren().add(g);
                }
            }
            hold.setTranslateY(-set.height * 0.55);
            hold.setTranslateZ(0.25);
            weapon = set.name != null ? Weapons.create(set.name) : null;
            body.getChildren().addAll(frames, hold);
            if (weapon != null) {
                weapon.node.getTransforms().addAll(weaponSwing, weaponAim, new Rotate(weapon.tilt, Rotate.X_AXIS)); // 먼저 앞으로 기울이고, 그다음 팔 방향으로
                weapon.node.setVisible(false);
                body.getChildren().add(weapon.node);
            }
            body.getTransforms().add(hopRoll);
            root.getChildren().add(body);
            root.getTransforms().add(yawRot);
        }

        private Group nodes(LoadedFrame f) {
            Group g = nodes(f.parts());
            frameOf.put(g, f);
            return g;
        }

        /** 무기를 이 프레임의 오른손에, 아래팔 방향(손 쪽)으로 */
        private void placeWeapon(LoadedFrame f, double timeSec) {
            if (weapon == null) return;
            if (f == null || f.hand() == null) {
                weapon.node.setVisible(false);
                return;
            }
            float[] h = f.hand(), fa = f.forearm();
            double dx = h[0] - fa[0], dy = h[1] - fa[1], dz = h[2] - fa[2], len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            weapon.node.setTranslateX(h[0]);
            weapon.node.setTranslateY(h[1]);
            weapon.node.setTranslateZ(h[2]);
            if (len > 1e-4) {
                dx /= len;
                dy /= len;
                dz /= len;
                // (0,1,0) 을 (dx,dy,dz) 로 돌리는 축 = (0,1,0) × d = (dz, 0, -dx)
                double ax = dz, az = -dx, al = Math.hypot(ax, az);
                double angle = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dy))));
                if (al > 1e-5) {
                    weaponAim.setAxis(new javafx.geometry.Point3D(ax / al, 0, az / al));
                    weaponAim.setAngle(angle);
                } else {
                    weaponAim.setAxis(Rotate.X_AXIS);
                    weaponAim.setAngle(dy > 0 ? 0 : 180);
                }
            }
            double p = (timeSec - swingStart) / 0.3;
            weaponSwing.setAngle(p >= 0 && p < 1 ? -70 * Math.sin(Math.PI * Math.pow(p, 0.65)) : 0);
            weapon.node.setVisible(true);
            weapon.animate(timeSec, speed);
        }

        @Override
        public void swing(double timeSec) {
            swingStart = timeSec;
        }

        private static Group nodes(FramePart[] f) {
            Group g = new Group();
            for (FramePart p : f) {
                MeshView v = new MeshView(p.mesh());
                v.setMaterial(p.material());
                v.setCullFace(CullFace.BACK);
                g.getChildren().add(v);
            }
            return g;
        }

        @Override
        public Group root() {
            return root;
        }

        @Override
        public Group holdPoint() {
            return hold;
        }

        @Override
        public void update(double x, double y, double z, double yaw, double pitch, double dt, double timeSec) {
            if (!Double.isNaN(lastX) && dt > 0) {
                double v = Math.hypot(x - lastX, z - lastZ) / dt;
                if (v > 12) v = 0;
                speed += (Math.min(7, v) - speed) * Math.min(1, dt * 7);
            }
            lastX = x;
            lastZ = z;
            root.setTranslateX(x);
            root.setTranslateY(-y);
            root.setTranslateZ(-z);
            yawRot.setAngle(yaw);
            List<Group> seq;
            double rate;
            if (speed < 0.35 && !idle.isEmpty()) {
                seq = idle;
                rate = 0;
            } else if (speed < 3.6 && !walk.isEmpty()) {
                seq = walk;
                rate = set.fps * speed / 3.0;
            } else {
                seq = run.isEmpty() ? idle : run;
                rate = set.fps * Math.max(0.3, speed / set.refSpeed);
            }
            phase += dt * rate;
            Group next = seq.get((int) Math.floor(phase) % seq.size());
            if (next != shown) {
                if (shown != null) shown.setVisible(false);
                next.setVisible(true);
                shown = next;
            }
            // 달리기 프레임이 없는 모델(오뚝이): 통통 튀며 좌우로 기우뚱
            if (run.isEmpty() && walk.isEmpty()) {
                double move = Math.min(1, speed / 1.5);
                double hop = Math.abs(Math.sin(timeSec * 7.5)) * 0.22 * move;
                body.setTranslateY(-hop);
                hopRoll.setAngle(Math.sin(timeSec * 7.5) * 14 * move + Math.sin(timeSec * 1.3) * 4);
            }
            placeWeapon(frameOf.get(next), timeSec);
        }
    }

    // ==================================================================
    // 스프라이트 (카메라를 보는 판)
    // ==================================================================

    static synchronized List<Image> sprites(String kind) {
        return SPRITES.computeIfAbsent(kind, k -> {
            List<Image> list = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                try (InputStream in = Characters.class.getResourceAsStream(SPRITE_ROOT + k + "_" + i + ".png")) {
                    if (in == null) break;
                    list.add(new Image(in));
                } catch (Exception e) {
                    break;
                }
            }
            return list;
        });
    }

    /** 스프라이트 캐릭터: 투명 PNG 판이 늘 카메라를 본다. 움직이면 그림을 차례로 바꾼다 */
    static final class SpriteCharacter implements CharacterView {
        private final Group root = new Group(), hold = new Group();
        private final List<MeshView> frames = new ArrayList<>();
        private final Rotate face = new Rotate(0, Rotate.Y_AXIS);
        private int shown = -1;
        private double phase, speed, lastX = Double.NaN, lastZ;
        private double viewerX, viewerZ;

        SpriteCharacter(List<Image> images, double height) {
            for (Image img : images) {
                double w = height * img.getWidth() / Math.max(1, img.getHeight());
                TriangleMesh m = new TriangleMesh();
                float hw = (float) (w / 2), h = (float) height;
                m.getPoints().addAll(-hw, -h, 0, hw, -h, 0, hw, 0, 0, -hw, 0, 0);
                m.getTexCoords().addAll(1, 0, 0, 0, 0, 1, 1, 1);
                m.getFaces().addAll(0, 0, 1, 1, 2, 2, 0, 0, 2, 2, 3, 3);
                MeshView v = new MeshView(m);
                PhongMaterial mat = MeshKit.textured(img, 0.3);
                v.setMaterial(mat);
                v.setCullFace(CullFace.NONE);
                v.setVisible(false);
                frames.add(v);
                root.getChildren().add(v);
            }
            hold.setTranslateY(-height * 0.55);
            root.getChildren().add(hold);
            root.getTransforms().add(face);
        }

        @Override
        public Group root() {
            return root;
        }

        @Override
        public Group holdPoint() {
            return hold;
        }

        @Override
        public void setViewer(double x, double z) {
            viewerX = x;
            viewerZ = z;
        }

        @Override
        public void update(double x, double y, double z, double yaw, double pitch, double dt, double timeSec) {
            if (!Double.isNaN(lastX) && dt > 0) {
                double v = Math.hypot(x - lastX, z - lastZ) / dt;
                if (v > 12) v = 0;
                speed += (Math.min(7, v) - speed) * Math.min(1, dt * 7);
            }
            lastX = x;
            lastZ = z;
            root.setTranslateX(x);
            root.setTranslateY(-y);
            root.setTranslateZ(-z);
            // 판의 앞(+z)이 보는 사람을 향하게: 월드에서 나 → 보는 사람 방향의 yaw
            face.setAngle(Math.toDegrees(Math.atan2(viewerX - x, -(viewerZ - z))));
            phase += dt * (speed > 0.35 ? 6 * Math.max(0.5, speed / 4) : 0);
            int i = frames.isEmpty() ? -1 : (int) Math.floor(phase) % frames.size();
            if (i != shown && i >= 0) {
                if (shown >= 0) frames.get(shown).setVisible(false);
                frames.get(i).setVisible(true);
                shown = i;
            }
        }
    }
}
