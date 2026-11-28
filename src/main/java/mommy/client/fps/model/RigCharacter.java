package mommy.client.fps.model;

import java.util.Random;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;

/**
 * 코드로 만든 둥근 메시 캐릭터 (외부 3D 모델이 오기 전 대체 모델). 상자는 쓰지 않는다.
 * 회전체 머리(얼굴 그림)·몸통·옷, 캡슐 팔다리, 관절(엉덩이·무릎·어깨·팔꿈치·목)을 Rotate 로 움직여 걷고 달린다.
 *
 *   엄마: 분홍 원피스(치마), 긴 머리, 오른손 손전등      아빠: 파란 체크 셔츠·짙은 바지, 오른손 손전등
 *   인형(RABBIT·PORCELAIN·SLICE·ROLYPOLY): 아이 키(1.3 m), 큰 머리에 점프스케어 얼굴, 뒤뚱걸음,
 *        오른손에 무기 (RABBIT 식칼, PORCELAIN 가위(벌렸다 닫음), SLICE 쇠스랑, ROLYPOLY 큰 식칼) 를 들고 찌르는 시늉
 *   해피 박사: 2.15 m, 무릎까지 오는 긴 팔, 긴 목, 얼룩진 흰 가운·줄무늬 앞치마, 빛나는 둥근 안경.
 *        움직임은 일부러 덜컥거리게: 자세를 0.06~0.12초마다만 바꾸고(스톱모션), 가끔 목·팔꿈치·허리가 이상한 각도로 꺾인다.
 *
 * 좌표: 발 = 원점, 앞 = FX +z, 위 = FX -y. FX Rotate(X) 는 + 가 아래로 뻗은 팔다리를 앞으로 든다.
 *
 * 담당: 허윤(화면)
 */
public final class RigCharacter implements CharacterView {

    enum Kind { MOM, DAD, DOLL, DOCTOR }

    private final Kind kind;
    private final String dollKind;
    private final Group root = new Group();
    private final Group body = new Group();
    private final Group pelvis = new Group();
    private final Group spine = new Group();
    private final Group neck = new Group();
    private final Group head = new Group();
    private final Group handL = new Group(), handR = new Group();
    private final Rotate yawRot = new Rotate(0, Rotate.Y_AXIS);
    private final Rotate hipL = new Rotate(0, Rotate.X_AXIS), hipR = new Rotate(0, Rotate.X_AXIS);
    private final Rotate kneeL = new Rotate(0, Rotate.X_AXIS), kneeR = new Rotate(0, Rotate.X_AXIS);
    private final Rotate shL = new Rotate(0, Rotate.X_AXIS), shR = new Rotate(0, Rotate.X_AXIS);
    private final Rotate shLz = new Rotate(0, Rotate.Z_AXIS), shRz = new Rotate(0, Rotate.Z_AXIS);
    private final Rotate elL = new Rotate(0, Rotate.X_AXIS), elR = new Rotate(0, Rotate.X_AXIS);
    private final Rotate leanX = new Rotate(0, Rotate.X_AXIS), twistY = new Rotate(0, Rotate.Y_AXIS), rollZ = new Rotate(0, Rotate.Z_AXIS);
    private final Rotate neckX = new Rotate(0, Rotate.X_AXIS), neckY = new Rotate(0, Rotate.Y_AXIS), neckZ = new Rotate(0, Rotate.Z_AXIS);
    /** 가위 날 벌리기 */
    private Rotate scissorOpen;

    // 몸 치수 (m)
    private double hipH, thigh, shin, torsoH;
    private double phase, speed;
    private double lastX = Double.NaN, lastZ;
    private final Random rnd = new Random();
    // 박사 덜컥거림
    private double holdUntil, snapUntil;
    private double snapNeckX, snapNeckY, snapNeckZ, snapElbow, snapTwist, snapArmUp;

    private RigCharacter(Kind kind, String dollKind) {
        this.kind = kind;
        this.dollKind = dollKind;
        root.getChildren().add(body);
        root.getTransforms().add(yawRot);
        switch (kind) {
            case MOM -> buildHuman(true);
            case DAD -> buildHuman(false);
            case DOLL -> buildDoll();
            default -> buildDoctor();
        }
    }

    public static RigCharacter mom() {
        return new RigCharacter(Kind.MOM, null);
    }

    public static RigCharacter dad() {
        return new RigCharacter(Kind.DAD, null);
    }

    public static RigCharacter doll(String kind) {
        return new RigCharacter(Kind.DOLL, kind);
    }

    public static RigCharacter doctor() {
        return new RigCharacter(Kind.DOCTOR, null);
    }

    @Override
    public Group root() {
        return root;
    }

    @Override
    public Group holdPoint() {
        return handL;
    }

    // ==================================================================
    // 만들기
    // ==================================================================

    /** 다리 하나: 엉덩이 Group (hip 회전) → 허벅지, 무릎 Group → 정강이, 발 */
    private Group leg(double x, Rotate hip, Rotate knee, double r0, double rKnee, double rAnkle, PhongMaterial upper,
                      PhongMaterial lower, PhongMaterial shoe, double footLen) {
        Group hipG = new Group(), kneeG = new Group();
        hipG.setTranslateX(x);
        hipG.getTransforms().add(hip);
        hipG.getChildren().add(MeshKit.view(MeshKit.limb(thigh, r0, rKnee, 14), upper));
        kneeG.setTranslateY(thigh);
        kneeG.getTransforms().add(knee);
        kneeG.getChildren().add(MeshKit.view(MeshKit.limb(shin, rKnee, rAnkle, 14), lower));
        MeshView foot = MeshKit.view(MeshKit.ellipsoid(rAnkle * 1.25, rAnkle * 0.9, footLen / 2, 12), shoe);
        foot.setTranslateY(shin + rAnkle * 0.4);
        foot.setTranslateZ(footLen * 0.28);
        kneeG.getChildren().add(foot);
        hipG.getChildren().add(kneeG);
        return hipG;
    }

    /** 팔 하나: 어깨 Group (앞뒤·벌림 회전) → 위팔, 팔꿈치 Group → 아래팔, 손 */
    private Group arm(double x, double y, Rotate sh, Rotate shz, Rotate el, double upper, double fore, double r,
                      PhongMaterial sleeve, PhongMaterial skin, Group hand) {
        Group shG = new Group(), elG = new Group();
        shG.setTranslateX(x);
        shG.setTranslateY(y);
        shG.getTransforms().addAll(shz, sh);
        shG.getChildren().add(MeshKit.view(MeshKit.limb(upper, r, r * 0.85, 12), sleeve));
        elG.setTranslateY(upper);
        elG.getTransforms().add(el);
        elG.getChildren().add(MeshKit.view(MeshKit.limb(fore, r * 0.85, r * 0.65, 12), sleeve));
        MeshView palm = MeshKit.view(MeshKit.ellipsoid(r * 0.75, r * 1.2, r * 0.55, 10), skin);
        palm.setTranslateY(fore + r * 0.9);
        hand.setTranslateY(fore + r * 1.2);
        elG.getChildren().addAll(palm, hand);
        shG.getChildren().add(elG);
        return shG;
    }

    private void buildHuman(boolean mom) {
        double height = mom ? 1.62 : 1.76;
        thigh = mom ? 0.42 : 0.45;
        shin = mom ? 0.4 : 0.43;
        hipH = thigh + shin + 0.05;
        torsoH = mom ? 0.5 : 0.56;
        PhongMaterial skin = MeshKit.color(Color.web("#e3b99c"), 0.2);
        PhongMaterial top = mom ? MeshKit.textured(FaceArt.cloth("MOM_DRESS", new java.awt.Color(0xd7708e), 0), 0.3)
                : MeshKit.textured(FaceArt.cloth("DAD_SHIRT", new java.awt.Color(0x5f8ed6), 1), 0.3);
        PhongMaterial pants = mom ? skin : MeshKit.textured(FaceArt.cloth("DAD_PANTS", new java.awt.Color(0x2e3440), 0), 0.15);
        PhongMaterial shoe = MeshKit.color(Color.web("#1a1414"), 0.06);
        PhongMaterial hair = MeshKit.color(Color.web(mom ? "#3a2216" : "#1e1916"), 0.12);

        pelvis.setTranslateY(-hipH);
        double hw = mom ? 0.09 : 0.1;
        pelvis.getChildren().add(leg(-hw, hipL, kneeL, mom ? 0.07 : 0.085, mom ? 0.05 : 0.06, 0.045, pants, pants, shoe, 0.24));
        pelvis.getChildren().add(leg(hw, hipR, kneeR, mom ? 0.07 : 0.085, mom ? 0.05 : 0.06, 0.045, pants, pants, shoe, 0.24));
        if (mom) { // 치마
            MeshView skirt = MeshKit.view(MeshKit.lathe(new double[][]{{-0.08, 0.15}, {0.05, 0.19}, {0.25, 0.25}, {0.42, 0.29}, {0.44, 0.0}},
                    20, 1.0, 0.85), top);
            pelvis.getChildren().add(skirt);
        }
        spine.getTransforms().addAll(leanX, twistY, rollZ);
        double t = torsoH;
        MeshView torso = MeshKit.view(MeshKit.lathe(new double[][]{
                {-t - 0.02, 0.0}, {-t, 0.06}, {-t + 0.04, mom ? 0.16 : 0.19}, {-t + 0.14, mom ? 0.17 : 0.2},
                {-t * 0.45, mom ? 0.13 : 0.17}, {-0.06, mom ? 0.15 : 0.17}, {0.06, mom ? 0.15 : 0.16}, {0.1, 0.0}},
                20, 1.0, 0.62), mom ? top : top);
        spine.getChildren().add(torso);
        if (!mom) { // 허리띠
            MeshView belt = MeshKit.view(MeshKit.lathe(new double[][]{{0.0, 0.172}, {0.045, 0.172}}, 20, 1.0, 0.64),
                    MeshKit.color(Color.web("#3a2a1a"), 0.08));
            spine.getChildren().add(belt);
        }
        double sw = mom ? 0.19 : 0.22;
        spine.getChildren().add(arm(-sw, -t + 0.07, shL, shLz, elL, mom ? 0.28 : 0.31, mom ? 0.26 : 0.29, mom ? 0.045 : 0.052, top, skin, handL));
        spine.getChildren().add(arm(sw, -t + 0.07, shR, shRz, elR, mom ? 0.28 : 0.31, mom ? 0.26 : 0.29, mom ? 0.045 : 0.052, top, skin, handR));
        // 손전등 (오른손, 앞으로)
        // 팔을 앞으로 든 자세(어깨 55° + 팔꿈치 20°)에서 손전등이 앞을 보도록 팔 방향에서 15° 만 앞으로 꺾는다
        MeshView torch = MeshKit.view(MeshKit.limb(0.16, 0.022, 0.03, 10), MeshKit.color(Color.web("#2a2a2a"), 0.05));
        torch.getTransforms().add(new Rotate(15, Rotate.X_AXIS));
        MeshView lens = MeshKit.view(MeshKit.ellipsoid(0.026, 0.008, 0.026, 10), MeshKit.color(Color.web("#fff6d8"), 1.0));
        lens.setTranslateY(0.16 * Math.cos(Math.toRadians(15)) + 0.02);
        lens.setTranslateZ(0.16 * Math.sin(Math.toRadians(15)));
        handR.getChildren().addAll(torch, lens);
        // 목·머리
        neck.setTranslateY(-t);
        neck.getTransforms().addAll(neckY, neckX, neckZ);
        MeshView nk = MeshKit.view(MeshKit.limb(0.07, 0.045, 0.05, 10), skin);
        nk.setTranslateY(-0.07);
        neck.getChildren().add(nk);
        head.setTranslateY(-0.07 - 0.12);
        MeshView skull = MeshKit.view(MeshKit.ellipsoid(0.105, 0.13, 0.115, 24), MeshKit.textured(FaceArt.human(mom), 0.25));
        head.getChildren().add(skull);
        if (mom) { // 긴 머리 (뒤로 어깨까지)
            MeshView back = MeshKit.view(MeshKit.lathe(new double[][]{{-0.14, 0.0}, {-0.12, 0.09}, {0.0, 0.125}, {0.18, 0.13}, {0.26, 0.11}, {0.27, 0.0}},
                    18, 1.0, 0.95), hair);
            back.setTranslateZ(-0.035);
            back.setScaleZ(0.8);
            head.getChildren().add(back);
        } else {
            MeshView cap = MeshKit.view(MeshKit.ellipsoid(0.112, 0.07, 0.122, 18), hair);
            cap.setTranslateY(-0.075);
            cap.setTranslateZ(-0.01);
            head.getChildren().add(cap);
        }
        neck.getChildren().add(head);
        spine.getChildren().add(neck);
        pelvis.getChildren().add(spine);
        body.getChildren().add(pelvis);
        shLz.setAngle(8);
        shRz.setAngle(-8);
    }

    private void buildDoll() {
        thigh = 0.2;
        shin = 0.19;
        hipH = thigh + shin + 0.06;
        torsoH = "ROLYPOLY".equals(dollKind) ? 0.5 : 0.4;
        java.awt.Color c = switch (dollKind) {
            case "RABBIT" -> new java.awt.Color(0x7a5c66);
            case "PORCELAIN" -> new java.awt.Color(0x5a3048);
            case "SLICE" -> new java.awt.Color(0xc0802c);
            default -> new java.awt.Color(0x5a74b8);
        };
        PhongMaterial cloth = MeshKit.textured(FaceArt.cloth("DOLL_" + dollKind, c, 3), 0.22);
        PhongMaterial skin = MeshKit.color(Color.web("#ded2c0"), 0.2);
        PhongMaterial dark = MeshKit.color(Color.web("#2a2024"), 0.06);
        pelvis.setTranslateY(-hipH);
        pelvis.getChildren().add(leg(-0.1, hipL, kneeL, 0.07, 0.06, 0.055, cloth, cloth, dark, 0.17));
        pelvis.getChildren().add(leg(0.1, hipR, kneeR, 0.07, 0.06, 0.055, cloth, cloth, dark, 0.17));
        spine.getTransforms().addAll(leanX, twistY, rollZ);
        double t = torsoH;
        double belly = "ROLYPOLY".equals(dollKind) ? 0.3 : 0.2;
        spine.getChildren().add(MeshKit.view(MeshKit.lathe(new double[][]{{-t - 0.02, 0.0}, {-t, 0.1}, {-t * 0.7, belly * 0.9},
                {-t * 0.35, belly}, {0.0, belly * 0.9}, {0.08, belly * 0.6}, {0.12, 0.0}}, 20, 1.0, 0.9), cloth));
        if ("PORCELAIN".equals(dollKind)) { // 레이스 치마
            spine.getChildren().add(MeshKit.view(MeshKit.lathe(new double[][]{{-0.05, 0.18}, {0.12, 0.27}, {0.2, 0.3}, {0.21, 0.0}}, 20, 1, 1),
                    MeshKit.textured(FaceArt.cloth("DOLL_LACE", new java.awt.Color(0xe8dccc), 3), 0.25)));
        }
        spine.getChildren().add(arm(-0.2, -t + 0.08, shL, shLz, elL, 0.2, 0.18, 0.05, cloth, skin, handL));
        spine.getChildren().add(arm(0.2, -t + 0.08, shR, shRz, elR, 0.2, 0.18, 0.05, cloth, skin, handR));
        handR.getChildren().add(weapon(dollKind));
        neck.setTranslateY(-t);
        neck.getTransforms().addAll(neckY, neckX, neckZ);
        head.setTranslateY(-0.25);
        head.getChildren().add(MeshKit.view(MeshKit.ellipsoid(0.24, 0.25, 0.23, 28), MeshKit.textured(FaceArt.doll(dollKind), 0.38)));
        switch (dollKind) {
            case "RABBIT" -> {
                for (int s = -1; s <= 1; s += 2) {
                    MeshView ear = MeshKit.view(MeshKit.ellipsoid(0.05, 0.2, 0.03, 12), cloth);
                    ear.setTranslateX(s * 0.11);
                    ear.setTranslateY(-0.38);
                    ear.getTransforms().add(new Rotate(s * (s < 0 ? 12 : 28), Rotate.Z_AXIS)); // 한쪽 귀는 꺾여 있다
                    head.getChildren().add(ear);
                }
            }
            case "PORCELAIN" -> { // 곱슬머리 덩어리
                Random r = new Random(3);
                for (int i = 0; i < 14; i++) {
                    double a = Math.PI * 0.55 + r.nextDouble() * Math.PI * 0.9;
                    MeshView curl = MeshKit.view(MeshKit.ellipsoid(0.07, 0.09, 0.07, 10), dark);
                    curl.setTranslateX(Math.sin(a) * 0.2);
                    curl.setTranslateZ(Math.cos(a) * 0.2);
                    curl.setTranslateY(-0.12 + r.nextDouble() * 0.22);
                    head.getChildren().add(curl);
                }
                MeshView top = MeshKit.view(MeshKit.ellipsoid(0.23, 0.1, 0.22, 16), dark);
                top.setTranslateY(-0.18);
                top.setTranslateZ(-0.02);
                head.getChildren().add(top);
            }
            case "SLICE" -> { // 고깔 피자 모자
                MeshView hat = MeshKit.view(MeshKit.lathe(new double[][]{{-0.26, 0.0}, {0.0, 0.17}, {0.01, 0.0}}, 3, 1, 1),
                        MeshKit.color(Color.web("#e8c040"), 0.25));
                hat.setTranslateY(-0.24);
                head.getChildren().add(hat);
            }
            default -> { // 오뚝이: 둥근 고깔
                MeshView hat = MeshKit.view(MeshKit.ellipsoid(0.12, 0.08, 0.12, 14), MeshKit.color(Color.web("#c83a2a"), 0.2));
                hat.setTranslateY(-0.25);
                head.getChildren().add(hat);
            }
        }
        neck.getChildren().add(head);
        spine.getChildren().add(neck);
        pelvis.getChildren().add(spine);
        body.getChildren().add(pelvis);
        shLz.setAngle(14);
        shRz.setAngle(-10);
    }

    /** 인형 무기 (손에서 아래(+y = 팔 방향)로 뻗는다) */
    private Node weapon(String dollKind) {
        PhongMaterial steel = MeshKit.metal(Color.web("#b8bcc4"), 0.12);
        PhongMaterial wood = MeshKit.color(Color.web("#4a2e1a"), 0.08);
        Group w = new Group();
        switch (dollKind) {
            case "PORCELAIN" -> { // 가위: 고리 둘 + 날 둘 (벌렸다 닫음)
                Group blades = new Group();
                scissorOpen = new Rotate(0, Rotate.Z_AXIS);
                for (int s = -1; s <= 1; s += 2) {
                    Group one = new Group();
                    MeshView ring = MeshKit.view(MeshKit.torus(0.035, 0.009, 16, 8), MeshKit.color(Color.web("#c83a3a"), 0.2));
                    ring.setTranslateX(s * 0.03);
                    MeshView blade = MeshKit.view(MeshKit.ellipsoid(0.012, 0.13, 0.004, 10), steel);
                    blade.setTranslateY(0.15);
                    one.getChildren().addAll(ring, blade);
                    if (s > 0) one.getTransforms().add(scissorOpen);
                    else one.getTransforms().add(new Rotate(-6, Rotate.Z_AXIS));
                    blades.getChildren().add(one);
                }
                w.getChildren().add(blades);
            }
            case "SLICE" -> { // 쇠스랑: 긴 자루 + 가로대 + 날 셋
                MeshView shaft = MeshKit.view(MeshKit.limb(1.1, 0.014, 0.014, 8), wood);
                shaft.setTranslateY(-0.35);
                MeshView bar = MeshKit.view(MeshKit.limb(0.22, 0.01, 0.01, 8), steel);
                bar.getTransforms().add(new Rotate(90, Rotate.Z_AXIS));
                bar.setTranslateX(0.11);
                bar.setTranslateY(0.75);
                w.getChildren().addAll(shaft, bar);
                for (int i = -1; i <= 1; i++) {
                    MeshView tine = MeshKit.view(MeshKit.limb(0.22, 0.008, 0.003, 8), steel);
                    tine.setTranslateX(i * 0.09);
                    tine.setTranslateY(0.75);
                    w.getChildren().add(tine);
                }
            }
            default -> { // 식칼 (오뚝이는 더 큰 칼)
                double k = "ROLYPOLY".equals(dollKind) ? 1.5 : 1.0;
                MeshView handle = MeshKit.view(MeshKit.limb(0.1 * k, 0.018 * k, 0.016 * k, 8), wood);
                handle.setTranslateY(-0.03);
                MeshView blade = MeshKit.view(MeshKit.lathe(new double[][]{{0.0, 0.0}, {0.02, 0.045 * k}, {0.16 * k, 0.04 * k}, {0.24 * k, 0.0}},
                        16, 0.12, 1.0), steel);
                blade.setTranslateY(0.07 * k);
                w.getChildren().addAll(handle, blade);
            }
        }
        return w;
    }

    private void buildDoctor() {
        thigh = 0.54;
        shin = 0.52;
        hipH = thigh + shin + 0.05;
        torsoH = 0.66;
        PhongMaterial coat = MeshKit.textured(FaceArt.cloth("DOCTOR_COAT", new java.awt.Color(0xd8d2c4), 2), 0.28);
        PhongMaterial sleeve = MeshKit.textured(FaceArt.cloth("DOCTOR_SLEEVE", new java.awt.Color(0xd0c8b8), 3), 0.25);
        PhongMaterial pants = MeshKit.color(Color.web("#2e2a30"), 0.05);
        PhongMaterial skin = MeshKit.color(Color.web("#d9c3a5"), 0.22);
        PhongMaterial shoe = MeshKit.color(Color.web("#101010"), 0.04);
        pelvis.setTranslateY(-hipH);
        pelvis.getChildren().add(leg(-0.1, hipL, kneeL, 0.06, 0.045, 0.04, pants, pants, shoe, 0.3));
        pelvis.getChildren().add(leg(0.1, hipR, kneeR, 0.06, 0.045, 0.04, pants, pants, shoe, 0.3));
        spine.getTransforms().addAll(leanX, twistY, rollZ);
        double t = torsoH;
        // 가운: 어깨에서 무릎까지 (앞에 줄무늬 앞치마·줄자가 그림으로)
        spine.getChildren().add(MeshKit.view(MeshKit.lathe(new double[][]{{-t - 0.02, 0.0}, {-t, 0.08}, {-t + 0.04, 0.2},
                {-t * 0.5, 0.17}, {0.0, 0.19}, {0.35, 0.25}, {0.55, 0.29}, {0.56, 0.0}}, 22, 1.0, 0.7), coat));
        spine.getChildren().add(arm(-0.23, -t + 0.06, shL, shLz, elL, 0.5, 0.48, 0.045, sleeve, skin, handL));
        spine.getChildren().add(arm(0.23, -t + 0.06, shR, shRz, elR, 0.5, 0.48, 0.045, sleeve, skin, handR));
        // 길고 앙상한 손가락
        for (Group hand : new Group[]{handL, handR}) {
            for (int i = 0; i < 4; i++) {
                MeshView f = MeshKit.view(MeshKit.limb(0.13, 0.008, 0.005, 6), skin);
                f.setTranslateX(-0.03 + i * 0.02);
                f.getTransforms().add(new Rotate(10 + i * 4, Rotate.X_AXIS));
                hand.getChildren().add(f);
            }
        }
        neck.setTranslateY(-t);
        neck.getTransforms().addAll(neckY, neckX, neckZ);
        MeshView nk = MeshKit.view(MeshKit.limb(0.17, 0.035, 0.04, 10), skin);
        nk.setTranslateY(-0.17);
        neck.getChildren().add(nk);
        head.setTranslateY(-0.17 - 0.15);
        head.getChildren().add(MeshKit.view(MeshKit.ellipsoid(0.135, 0.165, 0.15, 28), MeshKit.textured(FaceArt.doctor(), 0.3)));
        // 빛나는 둥근 안경 (눈은 절대 안 보인다)
        PhongMaterial lens = MeshKit.color(Color.web("#f4f1e6"), 1.0);
        PhongMaterial rim = MeshKit.color(Color.web("#1a1210"), 0.05);
        for (int s = -1; s <= 1; s += 2) {
            MeshView glass = MeshKit.view(MeshKit.ellipsoid(0.045, 0.045, 0.012, 16), lens);
            glass.setTranslateX(s * 0.058);
            glass.setTranslateY(-0.015);
            glass.setTranslateZ(0.142);
            MeshView frame = MeshKit.view(MeshKit.torus(0.047, 0.006, 18, 6), rim);
            frame.setTranslateX(s * 0.058);
            frame.setTranslateY(-0.015);
            frame.setTranslateZ(0.146);
            head.getChildren().addAll(glass, frame);
        }
        neck.getChildren().add(head);
        spine.getChildren().add(neck);
        pelvis.getChildren().add(spine);
        body.getChildren().add(pelvis);
        shLz.setAngle(6);
        shRz.setAngle(-6);
    }

    // ==================================================================
    // 움직임
    // ==================================================================

    @Override
    public void update(double x, double y, double z, double yaw, double pitch, double dt, double timeSec) {
        if (!Double.isNaN(lastX) && dt > 0) {
            double v = Math.hypot(x - lastX, z - lastZ) / dt;
            if (v > 12) v = 0; // 순간이동
            speed += (Math.min(7, v) - speed) * Math.min(1, dt * 7);
        }
        lastX = x;
        lastZ = z;
        root.setTranslateX(x);
        root.setTranslateY(-y);
        root.setTranslateZ(-z);
        yawRot.setAngle(yaw);
        double stride = kind == Kind.DOLL ? 0.75 : kind == Kind.DOCTOR ? 1.9 : 1.5;
        phase += speed * dt / stride * Math.PI * 2 * (speed > 4 ? 0.85 : 1);
        if (kind == Kind.DOCTOR) {
            doctorPose(timeSec, pitch);
            return;
        }
        double run = Math.max(0, Math.min(1, (speed - 2.6) / 2.2));
        double walk = Math.min(1, speed / 1.5);
        double s = Math.sin(phase), c = Math.cos(phase);
        double hipA = walk * (24 + 26 * run), kneeA = walk * (35 + 55 * run);
        hipL.setAngle(hipA * s);
        hipR.setAngle(-hipA * s);
        kneeL.setAngle(-(6 * walk + kneeA * Math.max(0, c)));
        kneeR.setAngle(-(6 * walk + kneeA * Math.max(0, -c)));
        double bob = walk * (0.025 + 0.05 * run) * Math.abs(s);
        body.setTranslateY(-bob);
        leanX.setAngle(-(3 + 10 * run) * walk);
        neckX.setAngle(Math.max(-35, Math.min(35, -pitch * 0.6)) + 4 * run);
        if (kind == Kind.DOLL) {
            rollZ.setAngle(Math.sin(phase) * (5 + 6 * walk));      // 뒤뚱뒤뚱
            neckZ.setAngle(Math.sin(timeSec * 1.3) * 12);           // 고개 갸웃
            shL.setAngle(70 + Math.sin(timeSec * 2) * 8);           // 왼팔은 붙잡으려 앞으로
            elL.setAngle(10);
            double stab = walk > 0.3 ? Math.max(0, Math.sin(timeSec * 7)) * 35 : 0;
            shR.setAngle(95 - stab);                                // 무기 든 팔을 들었다 찌름
            elR.setAngle(25 + stab * 0.6);
            if (scissorOpen != null) scissorOpen.setAngle(10 + 18 * (0.5 + 0.5 * Math.sin(timeSec * 9)));
        } else {
            double armA = walk * (18 + 40 * run);
            shL.setAngle(-armA * s);
            elL.setAngle(15 + 50 * run * walk);
            shR.setAngle(55 + armA * 0.25 * s); // 손전등을 앞으로 들고 있다
            elR.setAngle(20);
            twistY.setAngle(s * 6 * walk);
        }
    }

    /** 박사: 덜컥거리는 스톱모션 + 가끔 관절이 꺾인다 */
    private void doctorPose(double t, double pitch) {
        if (t < holdUntil) return; // 자세 그대로 멈춤 (덜컥)
        holdUntil = t + 0.06 + rnd.nextDouble() * 0.06;
        if (t > snapUntil) {
            snapUntil = t + 0.35 + rnd.nextDouble() * 0.8;
            snapNeckZ = (rnd.nextDouble() - 0.5) * 140;   // 목이 옆으로 꺾임
            snapNeckX = (rnd.nextDouble() - 0.3) * 60;
            snapNeckY = (rnd.nextDouble() - 0.5) * 80;
            snapElbow = -10 - rnd.nextDouble() * 25;       // 팔꿈치가 반대로
            snapTwist = (rnd.nextDouble() - 0.5) * 40;
            snapArmUp = rnd.nextDouble() < 0.5 ? 100 + rnd.nextDouble() * 40 : 20;
        }
        double walk = Math.min(1, speed / 1.5), run = Math.max(0, Math.min(1, (speed - 2.6) / 2.0));
        double s = Math.sin(phase), c = Math.cos(phase);
        double hipA = walk * (30 + 25 * run), kneeA = walk * (40 + 60 * run);
        hipL.setAngle(hipA * s);
        hipR.setAngle(-hipA * s);
        kneeL.setAngle(-(10 + kneeA * Math.max(0, c)));
        kneeR.setAngle(-(10 + kneeA * Math.max(0, -c)));
        body.setTranslateY(-walk * 0.06 * Math.abs(s));
        leanX.setAngle(-(14 + 12 * run));                      // 구부정하게 앞으로
        twistY.setAngle(snapTwist + s * 10 * walk);
        rollZ.setAngle((rnd.nextDouble() - 0.5) * 6);
        neckX.setAngle(snapNeckX);
        neckY.setAngle(snapNeckY);
        neckZ.setAngle(snapNeckZ);
        shL.setAngle(snapArmUp + (rnd.nextDouble() - 0.5) * 20);  // 한 팔은 붙잡으려 높이
        elL.setAngle(snapElbow);
        shR.setAngle(40 + 50 * Math.abs(c) * walk);
        elR.setAngle(60 + rnd.nextDouble() * 30);
        shLz.setAngle(6 + rnd.nextDouble() * 12);
        shRz.setAngle(-6 - rnd.nextDouble() * 12);
    }
}
