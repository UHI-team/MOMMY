package mommy.client.fps.model;

import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;

/**
 * 손에 드는 것 (둥근 메시). 손에서 팔 방향(+y, FX)으로 뻗게 만든다 → 손 자리에 붙이고 +y 를 아래팔 방향으로 돌리면 된다.
 *   쇠스랑(토끼), 식칼(도자기 아기·조각), 큰 재단 가위(해피 박사, 벌렸다 닫음), 손전등(엄마·아빠). 오뚝이는 없음.
 * (영상팀 추격 그림의 무기와 맞춤)
 *
 * 담당: 허윤(화면)
 */
public final class Weapons {

    private Weapons() {
    }

    /** 무기 하나: 노드 + 가위면 벌리기 회전 */
    public static final class Held {
        public final Group node = new Group();
        Rotate scissorOpen;
        /** 팔 방향에서 앞으로 기울여 쥐는 각도 (도). 팔을 내리고 있어도 날·자루가 앞을 향하게 */
        public double tilt;

        /** 가위 벌렸다 닫기 (시간에 따라) */
        public void animate(double timeSec, double speed) {
            if (scissorOpen != null) scissorOpen.setAngle(8 + 22 * (0.5 + 0.5 * Math.sin(timeSec * (speed > 0.5 ? 11 : 3))));
        }
    }

    /** 이름에 맞는 무기 (없으면 null) */
    public static Held create(String name) {
        Held h = new Held();
        switch (name) {
            case "RABBIT" -> {
                pitchfork(h.node, 1.0);
                h.tilt = 80;
            }
            case "PORCELAIN" -> {
                knife(h.node, 0.8);
                h.tilt = 70;
            }
            case "SLICE" -> {
                knife(h.node, 1.1);
                h.tilt = 70;
            }
            case "DOCTOR" -> {
                scissors(h, 1.9);
                h.tilt = 60;
            }
            case "MOM", "DAD" -> {
                flashlight(h.node);
                h.tilt = 80;
            }
            default -> {
                return null;
            }
        }
        return h;
    }

    static PhongMaterial steel() {
        return MeshKit.metal(Color.web("#b8bcc4"), 0.14);
    }

    static PhongMaterial wood() {
        return MeshKit.color(Color.web("#4a2e1a"), 0.08);
    }

    /** 쇠스랑: 손에서 뒤로 조금, 앞으로 길게 뻗은 자루 + 가로대 + 날 셋 */
    static void pitchfork(Group w, double k) {
        MeshView shaft = MeshKit.view(MeshKit.limb(1.2 * k, 0.016 * k, 0.016 * k, 8), wood());
        shaft.setTranslateY(-0.35 * k);
        MeshView bar = MeshKit.view(MeshKit.limb(0.24 * k, 0.011 * k, 0.011 * k, 8), steel());
        bar.getTransforms().add(new Rotate(90, Rotate.Z_AXIS));
        bar.setTranslateX(0.12 * k);
        bar.setTranslateY(0.85 * k);
        w.getChildren().addAll(shaft, bar);
        for (int i = -1; i <= 1; i++) {
            MeshView tine = MeshKit.view(MeshKit.limb(0.26 * k, 0.009 * k, 0.003 * k, 8), steel());
            tine.setTranslateX(i * 0.1 * k);
            tine.setTranslateY(0.85 * k);
            w.getChildren().add(tine);
        }
    }

    /** 식칼: 나무 손잡이 + 넓은 날 */
    static void knife(Group w, double k) {
        MeshView handle = MeshKit.view(MeshKit.limb(0.11 * k, 0.018 * k, 0.016 * k, 8), wood());
        handle.setTranslateY(-0.03 * k);
        MeshView blade = MeshKit.view(MeshKit.lathe(new double[][]{{0.0, 0.0}, {0.02, 0.05 * k}, {0.18 * k, 0.045 * k}, {0.27 * k, 0.0}},
                16, 0.12, 1.0), steel());
        blade.setTranslateY(0.08 * k);
        w.getChildren().addAll(handle, blade);
    }

    /** 큰 재단 가위: 고리 둘 + 긴 날 둘 (한쪽 날이 벌어졌다 닫힌다) */
    static void scissors(Held h, double k) {
        h.scissorOpen = new Rotate(0, Rotate.Z_AXIS);
        for (int s = -1; s <= 1; s += 2) {
            Group one = new Group();
            MeshView ring = MeshKit.view(MeshKit.torus(0.035 * k, 0.009 * k, 16, 8), MeshKit.color(Color.web("#2a2a2a"), 0.1));
            ring.setTranslateX(s * 0.03 * k);
            MeshView blade = MeshKit.view(MeshKit.ellipsoid(0.013 * k, 0.15 * k, 0.004 * k, 10), steel());
            blade.setTranslateY(0.17 * k);
            one.getChildren().addAll(ring, blade);
            if (s > 0) one.getTransforms().add(h.scissorOpen);
            else one.getTransforms().add(new Rotate(-6, Rotate.Z_AXIS));
            h.node.getChildren().add(one);
        }
    }

    /** 손전등 (앞을 비추는 쪽에 빛나는 렌즈) */
    static void flashlight(Group w) {
        MeshView body = MeshKit.view(MeshKit.limb(0.16, 0.022, 0.03, 10), MeshKit.color(Color.web("#2a2a2a"), 0.05));
        MeshView lens = MeshKit.view(MeshKit.ellipsoid(0.026, 0.008, 0.026, 10), MeshKit.color(Color.web("#fff6d8"), 1.0));
        lens.setTranslateY(0.19);
        w.getChildren().addAll(body, lens);
    }
}
