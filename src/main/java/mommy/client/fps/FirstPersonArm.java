package mommy.client.fps;

import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Translate;

import mommy.client.fps.model.MeshKit;
import mommy.common.Role;
import mommy.common.escape.EscapeRules;

/**
 * 1인칭 화면 오른쪽 아래의 내 팔 (마인크래프트처럼): 소매(엄마 분홍 · 아빠 남색) + 주먹. 열쇠를 들면 주먹에 열쇠가 보인다.
 *
 * 카메라 묶음(camRig)에 그대로 붙인다 — 따로 SubScene 을 두면 큰 창에서 초당 장수가 몇 장씩 떨어져서.
 * 대신 팔 전체를 눈에서 0.25 m 안(수평으로는 몸 반지름 0.3 m 안)에 작게 두어서, 몸이 들어갈 수 없는 벽·소품에 파묻히지 않는다.
 * 빛은 맵과 같다 (어두운 주변광 + 내 손전등. 손전등이 깜빡이면 팔도 같이 어두워진다). 어둠 속에서도 윤곽은 보이게 조금 스스로 빛난다.
 *
 * 몸짓: 숨쉬기, 걸을 때 출렁(걸음 위상), 공중에서 살짝 올라감, 착지 때 출렁,
 *       좌클릭 휘두르기(0.3초 동안 화면 가운데 쪽으로 호를 그리며 앞으로), 맞았으면 끝에서 살짝 튕김.
 * 좌표: 카메라 기준 FX (+x 오른쪽, +y 아래, +z 앞). 팔 모양은 "1 = 팔 길이 약 0.5" 단위로 만들고 UNIT 배로 줄여 붙인다.
 * 어깨는 화면 오른쪽 아래 밖, 주먹은 화면 가로 70%·세로 81% 쯤 (오른쪽 아래 미니맵 왼쪽).
 *
 * 담당: 허윤(화면·조작)
 */
final class FirstPersonArm {

    static final Color MOM_SLEEVE = Color.web("#d9718f"), DAD_SLEEVE = Color.web("#2c4676");
    static final Color SKIN = Color.web("#d8b298");
    /** 팔 모양 단위 → 카메라 공간 (m) */
    static final double UNIT = 0.45;
    /** 휘두르기 몸짓 시간 (초) */
    static final double SWING_TIME = EscapeRules.SWING_COOLDOWN_MS / 1000.0;

    /** camRig 에 붙일 노드 */
    final Group root = new Group();
    private final Group shoulder = new Group();
    private final Translate base = new Translate();
    private final Rotate yawRot = new Rotate(0, Rotate.Y_AXIS), pitchRot = new Rotate(0, Rotate.X_AXIS), rollRot = new Rotate(0, Rotate.Z_AXIS);
    private final PhongMaterial sleeve = new PhongMaterial(), cuff = new PhongMaterial();
    private final Group keyHold = new Group();
    private final Models3D.KeyNode key = new Models3D.KeyNode();
    private Role role;

    FirstPersonArm() {
        // 팔: 소매(어깨→손목) + 소맷부리 + 주먹(손등 + 말아 쥔 손가락 + 엄지). 어깨 관절에서 +z 로 뻗는다
        MeshView arm = MeshKit.view(MeshKit.limb(0.44, 0.054, 0.045, 18), sleeve);
        arm.getTransforms().add(new Rotate(90, Rotate.X_AXIS)); // +y → +z (앞으로 뻗음)
        MeshView ring = MeshKit.view(MeshKit.torus(0.045, 0.01, 20, 8), cuff);
        ring.setTranslateZ(0.445);
        PhongMaterial skin = MeshKit.color(SKIN, 0.22);
        skin.setSpecularColor(Color.rgb(30, 26, 22));
        MeshView back = MeshKit.view(MeshKit.ellipsoid(0.036, 0.031, 0.045, 18), skin);
        back.setTranslateZ(0.49);
        MeshView fingers = MeshKit.view(MeshKit.ellipsoid(0.034, 0.024, 0.022, 16), skin);
        fingers.setTranslateY(0.008);
        fingers.setTranslateZ(0.528);
        MeshView thumb = MeshKit.view(MeshKit.ellipsoid(0.012, 0.011, 0.026, 10), skin);
        thumb.setTranslateX(-0.031);
        thumb.setTranslateY(0.004);
        thumb.setTranslateZ(0.508);
        thumb.getTransforms().add(new Rotate(-20, Rotate.Y_AXIS));
        Group fist = new Group(back, fingers, thumb);

        // 열쇠: 주먹 위로 고리가 삐져나오게
        key.held();
        // 든 모양(held)은 고리에서 아래(+y)로 몸통이 늘어진다 → 고리는 주먹 위로 삐져나오고 몸통은 주먹을 지나 아래로
        key.root.setScaleX(1.1);
        key.root.setScaleY(1.1);
        key.root.setScaleZ(1.1);
        key.root.getTransforms().setAll(new Rotate(-15, Rotate.Z_AXIS));
        keyHold.getChildren().add(key.root);
        keyHold.setTranslateX(0.0);
        keyHold.setTranslateY(-0.06);
        keyHold.setTranslateZ(0.5);
        keyHold.setVisible(false);

        shoulder.getChildren().addAll(arm, ring, fist, keyHold);
        shoulder.getTransforms().setAll(base, yawRot, pitchRot, rollRot);
        root.getChildren().add(shoulder);
        root.getTransforms().add(new Scale(UNIT, UNIT, UNIT));
        setRole(Role.MOM);
    }

    /** 소매 색 (엄마 분홍, 아빠 남색) */
    void setRole(Role r) {
        if (r == role) return;
        role = r;
        Color c = r == Role.DAD ? DAD_SLEEVE : MOM_SLEEVE;
        sleeve.setDiffuseColor(c);
        sleeve.setSpecularColor(Color.rgb(25, 25, 25));
        sleeve.setSelfIlluminationMap(MeshKit.solid(c.deriveColor(0, 1, 0.22, 1)));
        cuff.setDiffuseColor(c.darker());
        cuff.setSpecularColor(Color.rgb(20, 20, 20));
        cuff.setSelfIlluminationMap(MeshKit.solid(c.darker().deriveColor(0, 1, 0.22, 1)));
    }

    /**
     * 한 프레임.
     * @param timeSec    지금 시각 (초)
     * @param speed      걷는 빠르기 (m/s)
     * @param bobPhase   걸음 위상
     * @param airborne   공중인지
     * @param swingAge   마지막 휘두르기부터 흐른 시간 (초, 없으면 음수)
     * @param swingHit   그 휘두르기가 맞았는지
     * @param landAge    마지막 착지부터 (초, 없으면 음수)
     * @param landSpeed  그때 떨어지던 빠르기 (m/s)
     * @param holdingKey 열쇠를 들고 있는지
     */
    void update(double timeSec, double speed, double bobPhase, boolean airborne, double swingAge, boolean swingHit,
                double landAge, double landSpeed, boolean holdingKey) {
        double walk = Math.min(1.3, speed / EscapeRules.WALK_SPEED);
        // 어깨는 화면 오른쪽 아래 밖, 팔은 앞·안쪽·조금 위로 (팔 단위 좌표: 카메라 공간 ÷ UNIT)
        double x = 0.356, y = 0.289, z = 0.0;
        double yaw = -14.3, pitch = 9.5, roll = 0;
        // 숨쉬기 + 걸음 출렁임
        y += 0.006 * Math.sin(timeSec * 1.7);
        x += 0.025 * Math.sin(bobPhase) * walk;
        y += 0.03 * Math.abs(Math.cos(bobPhase)) * walk;
        roll += 2.5 * Math.sin(bobPhase) * walk;
        if (airborne) y -= 0.04;
        if (landAge >= 0 && landAge < 0.4) {
            double k = Math.min(1, landSpeed / 6.0);
            y += 0.09 * k * Math.sin(Math.PI * Math.min(1, landAge / 0.4)) * Math.exp(-landAge * 4);
        }
        // 휘두르기: 화면 가운데 쪽으로 호를 그렸다 돌아옴 (맞았으면 끝에서 살짝 뒤로 튕김)
        if (swingAge >= 0 && swingAge < SWING_TIME) {
            double p = swingAge / SWING_TIME;
            double s = Math.sin(Math.PI * Math.pow(p, 0.65));
            yaw -= 26 * s;
            pitch += 22 * s;
            roll -= 22 * s;
            z += 0.05 * s;
            if (swingHit && p > 0.35 && p < 0.7) z -= 0.04 * Math.sin(Math.PI * (p - 0.35) / 0.35);
        }
        base.setX(x);
        base.setY(y);
        base.setZ(z);
        yawRot.setAngle(yaw);
        pitchRot.setAngle(pitch);
        rollRot.setAngle(roll);
        keyHold.setVisible(holdingKey);
        if (holdingKey) key.root.setTranslateY(Math.sin(timeSec * 2) * 0.002);
    }

    void setVisible(boolean v) {
        root.setVisible(v);
    }
}
