package mommy.client.fps;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Box;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;

import mommy.client.fps.model.MeshKit;
import mommy.common.escape.EscapeMap;

/**
 * 주먹이 닿았을 때 내 화면에만 보이는 작은 연출 (게임 판정과 상관없음).
 *   - 먼지·부스러기: 맞은 자리에서 작은 알갱이 몇 개가 튀었다 떨어진다 (재질 색)
 *   - 종이 상자 흔들림: 맵 그림은 한 덩어리로 구워져 있어서, 맞은 상자와 같은 크기의 상자를 살짝 크게 겹쳐 0.45초 동안 흔든다
 *
 * 담당: 허윤(화면)
 */
final class PunchEffects {

    final Group root = new Group();
    private final Random rnd = new Random();
    private final List<Bit> bits = new ArrayList<>();
    private Box wobble;
    private Rotate wobbleRot;
    private double wobbleAge = -1;
    private PhongMaterial cardboard;

    private static final class Bit {
        final MeshView node;
        double x, y, z, vx, vy, vz, age;
        final double life;

        Bit(MeshView node, double life) {
            this.node = node;
            this.life = life;
        }
    }

    /** 맞은 자리 (월드 m) 에 그 분류 색의 부스러기 */
    void dust(double x, double y, double z, String kind, double dirX, double dirZ) {
        Color c = switch (kind) {
            case "box" -> Color.web("#b08a58");
            case "wood" -> Color.web("#6a4628");
            case "soft" -> Color.web("#d8c8c0");
            case "plastic" -> Color.web("#c84a3a");
            case "metal" -> Color.web("#ffd27a"); // 쇠: 불똥 몇 개
            default -> Color.web("#9a948a");      // 벽: 회반죽 가루
        };
        int n = kind.equals("metal") ? 4 : 7;
        PhongMaterial m = MeshKit.color(c, kind.equals("metal") ? 1.0 : 0.35);
        for (int i = 0; i < n; i++) {
            double r = 0.008 + rnd.nextDouble() * 0.01;
            MeshView v = MeshKit.view(MeshKit.ellipsoid(r, r, r, 6), m);
            Bit b = new Bit(v, 0.45 + rnd.nextDouble() * 0.3);
            b.x = x;
            b.y = y;
            b.z = z;
            // 맞은 면에서 나를 향해 튀어나온다 (dir = 내가 친 방향)
            b.vx = -dirX * (0.6 + rnd.nextDouble()) + (rnd.nextDouble() - 0.5) * 1.2;
            b.vz = -dirZ * (0.6 + rnd.nextDouble()) + (rnd.nextDouble() - 0.5) * 1.2;
            b.vy = 0.4 + rnd.nextDouble() * 1.4;
            bits.add(b);
            root.getChildren().add(v);
            place(b);
        }
    }

    /** 종이 상자를 잠깐 흔든다 */
    void wobble(EscapeMap.Box box) {
        if (cardboard == null) {
            Image tex = SwingFXUtils.toFXImage(SurfaceArt.decal(EscapeMap.Surface.CARDBOARD, 128, 128, 0), null);
            cardboard = new PhongMaterial(Color.WHITE);
            cardboard.setDiffuseMap(tex);
            cardboard.setSelfIlluminationMap(MeshKit.dim(tex, 0.3));
            cardboard.setSpecularColor(Color.rgb(15, 15, 15));
        }
        if (wobble != null) root.getChildren().remove(wobble);
        double w = box.x1() - box.x0(), h = box.y1() - box.y0(), d = box.z1() - box.z0();
        wobble = new Box(w * 1.015, h * 1.01, d * 1.015);
        wobble.setMaterial(cardboard);
        wobble.setTranslateX(box.centerX());
        wobble.setTranslateY(-box.centerY());
        wobble.setTranslateZ(-box.centerZ());
        // 바닥 가운데를 축으로 기우뚱
        wobbleRot = new Rotate(0, 0, h / 2, 0, rnd.nextBoolean() ? Rotate.X_AXIS : Rotate.Z_AXIS);
        wobble.getTransforms().add(wobbleRot);
        root.getChildren().add(wobble);
        wobbleAge = 0;
    }

    /** 프레임마다 */
    void update(double dt) {
        Iterator<Bit> it = bits.iterator();
        while (it.hasNext()) {
            Bit b = it.next();
            b.age += dt;
            if (b.age >= b.life) {
                root.getChildren().remove(b.node);
                it.remove();
                continue;
            }
            b.vy -= 9.8 * dt;
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            b.z += b.vz * dt;
            double k = 1 - b.age / b.life;
            b.node.setScaleX(k);
            b.node.setScaleY(k);
            b.node.setScaleZ(k);
            place(b);
        }
        if (wobbleAge >= 0) {
            wobbleAge += dt;
            double T = 0.45;
            if (wobbleAge >= T) {
                root.getChildren().remove(wobble);
                wobble = null;
                wobbleAge = -1;
            } else {
                wobbleRot.setAngle(4.5 * Math.sin(wobbleAge * 38) * (1 - wobbleAge / T));
            }
        }
    }

    private static void place(Bit b) {
        b.node.setTranslateX(b.x);
        b.node.setTranslateY(-b.y);
        b.node.setTranslateZ(-b.z);
    }

    void clear() {
        root.getChildren().clear();
        bits.clear();
        wobble = null;
        wobbleAge = -1;
    }
}
