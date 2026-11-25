package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.util.List;

import org.dyn4j.geometry.Vector2;
import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.PlayerState;

/**
 * 마우스 직결(항아리 게임식 조작) 확인.
 * 공중 선반 윗면에 망치를 걸고 매달린 상태에서 마우스를 내리면 몸이 올라가야 한다.
 *   - 천천히 내리면 내린 만큼(1:1), 빨리 내리면 그보다 높이 튕긴다
 *   - 마우스를 가만히 두면 매달린 채 거의 처지지 않는다
 *   - 몸이 움직여도 마우스를 안 움직이면 망치가 스스로 따라 움직이지 않는다(되먹임 없음)
 *
 * 담당: 게임플레이팀
 */
class DirectControlTest {

    /** 바닥(윗면 y=0) + 공중 선반(x 6~9, 윗면 y=6.5) */
    private static final List<Shape> TERRAIN = List.of(
            new Rectangle2D.Double(0, -1, 20, 1),
            new Rectangle2D.Double(6, 6, 3, 0.5));

    @Test
    void defaultIsSnappierAndFlingsMoreThanTheOldFeel() {
        Tuning old = preset(Tuning.Preset.OLD);
        Tuning def = preset(Tuning.Preset.DEFAULT);
        double oldFling = pull(old, 0.15), defFling = pull(def, 0.15);
        double oldResp = response(old), defResp = response(def);
        System.out.printf("[DirectControlTest] 빨리 1m 당김: 예전 %.2f m → 기본 %.2f m, 반응: 예전 %.2f s → 기본 %.2f s%n",
                oldFling, defFling, oldResp, defResp);
        assertTrue(defFling > oldFling + 0.2, "빨리 당기면 예전보다 더 튕겨야 함");
        assertTrue(defResp < oldResp - 0.05, "망치가 예전보다 빨리 따라와야 함");
        assertTrue(pull(def, 1.0) > 0.85, "천천히 1m 당기면 거의 1m 올라가야 함");
    }

    @Test
    void stiffPresetIsOneToOneAndHangsFirm() {
        Tuning stiff = preset(Tuning.Preset.STIFF);
        double slow = pull(stiff, 1.0), sag = hangSag(stiff);
        System.out.printf("[DirectControlTest] 단단하게: 천천히 1m 당김 → %.2f m, 2초 매달림 처짐 %.2f m%n", slow, sag);
        assertTrue(slow > 0.95 && slow < 1.15, "단단하게는 당긴 만큼(1:1) 올라가야 함: " + slow);
        assertTrue(sag < 0.12, "매달려 있으면 거의 안 처져야 함: " + sag);
    }

    @Test
    void bodyMovingAloneDoesNotMoveTheHammerByItself() {
        // 마우스 속도 0 으로 2초 매달려 있기: 몸이 흔들려도 망치가 스스로 따라 움직이며 커지는 일이 없어야 한다
        for (Tuning.Preset p : Tuning.Preset.values()) {
            double sag = hangSag(preset(p));
            assertTrue(Math.abs(sag) < 0.3, p.label + ": 가만히 매달린 몸이 크게 움직이면 안 됨: " + sag);
        }
    }

    // ------------------------------------------------------------------

    private static Tuning preset(Tuning.Preset p) {
        Tuning t = new Tuning();
        t.applyPreset(p);
        return t;
    }

    /** 선반 왼쪽 아래에 매달린 상태 (망치는 선반 윗면, 몸은 허공) */
    private static ClimbWorld hanging(Tuning t) {
        ClimbWorld w = new ClimbWorld(TERRAIN, 5.2, 5.6, t);
        w.placeHammer(6.4, 6.5 + 0.18);
        PlayerState p = w.snapshot();
        double ox = p.hammerHeadX() - p.x(), oy = p.hammerHeadY() - p.y();
        for (int i = 0; i < 30; i++) {
            Vector2 c = w.potCenter();
            w.step(c.x + ox, c.y + oy);
        }
        return w;
    }

    /** 매달린 채 마우스를 sec 초 동안 1m 내리고 0.5초 둠 → 몸이 가장 높이 오른 만큼 */
    private static double pull(Tuning t, double sec) {
        ClimbWorld w = hanging(t);
        PlayerState p = w.snapshot();
        double ox = p.hammerHeadX() - p.x(), oy = p.hammerHeadY() - p.y();
        double y0 = p.y(), best = y0;
        int n = Math.max(1, (int) Math.round(sec / ClimbWorld.DT));
        for (int i = 1; i <= n; i++) {
            Vector2 c = w.potCenter();
            w.step(c.x + ox, c.y + oy - 1.0 * i / n, 0, -1.0 / n / ClimbWorld.DT);
            best = Math.max(best, w.snapshot().y());
        }
        for (int i = 0; i < 30; i++) {
            Vector2 c = w.potCenter();
            w.step(c.x + ox, c.y + oy - 1.0);
            best = Math.max(best, w.snapshot().y());
        }
        return best - y0;
    }

    /** 매달린 채 마우스를 2초 그대로 둠 → 몸이 처진 만큼 */
    private static double hangSag(Tuning t) {
        ClimbWorld w = hanging(t);
        PlayerState p = w.snapshot();
        double ox = p.hammerHeadX() - p.x(), oy = p.hammerHeadY() - p.y();
        double y0 = p.y();
        for (int i = 0; i < 120; i++) {
            Vector2 c = w.potCenter();
            w.step(c.x + ox, c.y + oy);
        }
        return y0 - w.snapshot().y();
    }

    /** 바닥에서 마우스를 0.2초 동안 몸 옆 → 머리 위 2m 로 옮길 때, 망치가 목표 10cm 안에 드는 시각 */
    private static double response(Tuning t) {
        MapData map = PizzeriaMap.create();
        ClimbWorld w = new ClimbWorld(map.terrain(), 3.5, map.spawnY(), t);
        for (int i = 0; i < 60; i++) {
            Vector2 c = w.potCenter();
            w.step(c.x + 1.0, c.y + 0.6);
        }
        for (int i = 1; i <= 90; i++) {
            Vector2 c = w.potCenter();
            double k = Math.min(1, i / 12.0);
            double vx = i <= 12 ? -1.0 / 12 / ClimbWorld.DT : 0, vy = i <= 12 ? 1.4 / 12 / ClimbWorld.DT : 0;
            w.step(c.x + 1.0 * (1 - k), c.y + 0.6 + 1.4 * k, vx, vy);
            PlayerState p = w.snapshot();
            if (k >= 1 && Math.hypot(p.hammerHeadX() - p.x(), p.hammerHeadY() - (p.y() + 2.0)) < 0.1) return i / 60.0;
        }
        return 9.99;
    }
}
