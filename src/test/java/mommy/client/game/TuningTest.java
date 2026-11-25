package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import mommy.client.api.MapData;
import mommy.common.Role;

/**
 * 손맛 조정(Tuning, 슬라이더 창) 확인.
 *
 * 담당: 게임플레이팀
 */
class TuningTest {

    @Test
    void defaultsAreTheOldConstants() {
        // 슬라이더를 하나도 안 만지면 예전 상수와 똑같은 무게로 움직여야 한다
        MapData map = PizzeriaMap.create();
        ClimbWorld w = new ClimbWorld(map.terrain(), map.spawnX(Role.MOM), map.spawnY());
        assertEquals(ClimbWorld.HEAD_DENSITY * Tuning.HEAD_AREA, w.headMass(), 1e-6);
        assertEquals(Tuning.defaultPotMass(), w.potMass(), 1e-6);
        assertEquals(26.0, w.potMass(), 0.1);
        assertEquals(3.05, w.headMass(), 0.01);
    }

    @Test
    void changingValueWhileRunningAppliesNextTick() {
        MapData map = PizzeriaMap.create();
        Tuning t = new Tuning();
        ClimbWorld w = new ClimbWorld(map.terrain(), map.spawnX(Role.MOM), map.spawnY(), t);
        for (int i = 0; i < 30; i++) w.step(0, 0);

        t.set(Tuning.Param.HEAD_MASS, 6.0);
        t.set(Tuning.Param.POT_MASS, 40);
        w.step(0, 0);
        assertEquals(6.0, w.headMass(), 1e-6);
        assertEquals(40.0, w.potMass(), 1e-6);
    }

    @Test
    void gravitySliderChangesFallSpeed() {
        double strong = fallSpeedAfterQuarterSecond(20);
        double weak = fallSpeedAfterQuarterSecond(2);
        // 0.25 초 자유낙하면 v = g·t → 약 -5 m/s 와 -0.5 m/s.
        // 망치를 머리 위로 드는 힘의 반작용이 몸을 조금 더 아래로 밀어서 정확히 g·t 는 아니므로 크게 비교한다
        System.out.printf("[TuningTest] 0.25초 뒤 낙하 속도: 중력 20 → %.2f m/s, 중력 2 → %.2f m/s%n", strong, weak);
        assertTrue(strong < -4.0, "중력 20 이면 빨리 떨어져야 함: " + strong);
        assertTrue(weak > -2.0, "중력 2 면 천천히 떨어져야 함: " + weak);
        assertTrue(strong < weak * 3, "중력에 따라 확실히 달라야 함");
    }

    private static double fallSpeedAfterQuarterSecond(double g) {
        MapData map = PizzeriaMap.create();
        Tuning t = new Tuning();
        t.set(Tuning.Param.GRAVITY, g);
        ClimbWorld w = new ClimbWorld(map.terrain(), 3.5, 7.0, t); // 바닥 위 허공
        double headY = 7.0 + 1.0;
        for (int i = 0; i < 15; i++) w.step(3.5, headY - i * 0.0); // 망치는 머리 위로
        return w.snapshot().vy();
    }

    @Test
    void sliderValuesAreClampedToRangeAndStep() {
        Tuning t = new Tuning();
        t.set(Tuning.Param.AIM_GAIN, 999);
        assertEquals(Tuning.Param.AIM_GAIN.max, t.get(Tuning.Param.AIM_GAIN), 1e-9);
        t.set(Tuning.Param.HEAD_MASS, 2.345);
        assertEquals(2.3, t.get(Tuning.Param.HEAD_MASS), 1e-9);
        int v = t.version();
        t.set(Tuning.Param.HEAD_MASS, 2.3); // 같은 값이면 버전이 안 오름
        assertEquals(v, t.version());
    }

    @Test
    void saveAndLoadRoundTrip(@TempDir Path dir) throws Exception {
        Tuning a = new Tuning();
        a.set(Tuning.Param.HEAD_MASS, 4.5);
        a.set(Tuning.Param.GRIP_STRENGTH, 0.85);
        a.set(Tuning.Param.GRAVITY, 12.3);
        Path file = dir.resolve(Tuning.FILE_NAME);
        a.save(file);

        Tuning b = new Tuning();
        b.load(file);
        for (Tuning.Param p : Tuning.Param.values()) {
            assertEquals(a.get(p), b.get(p), 1e-3, p.name());
        }
    }

    @Test
    void panelMovesTuningAndRendersWithoutWindow() throws Exception {
        Tuning t = new Tuning();
        TuningPanel panel = new TuningPanel(t);
        panel.moveSlider(Tuning.Param.AIM_GAIN, 6.0);
        assertEquals(6.0, t.get(Tuning.Param.AIM_GAIN), 1e-9);
        panel.moveSlider(Tuning.Param.HEAD_MASS, 4.5); // 그림에서 빨간 값(기본과 다름)으로 보여야 함

        // 창 없이 그림으로 그려서 build/gameplay/tuning_panel.png 로 저장 (모양 확인용)
        Dimension d = panel.getPreferredSize();
        panel.setSize(d);
        layoutAll(panel);
        BufferedImage img = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        panel.paint(g);
        g.dispose();
        File out = new File("build/gameplay/tuning_panel.png");
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        assertTrue(d.width > 300 && d.height > 300, "패널 크기: " + d);
    }

    private static void layoutAll(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component child : c.getComponents()) {
            if (child instanceof java.awt.Container cc) layoutAll(cc);
        }
    }
}
