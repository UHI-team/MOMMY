package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 손맛 조정(Tuning, 슬라이더 창) 확인. 기본값 = 원본 숫자.
 *
 * 담당: 게임플레이팀(조작)
 */
class TuningTest {

    @Test
    void defaultsAreTheOriginalNumbers() {
        Tuning t = new Tuning();
        assertEquals(0.4, t.get(Tuning.Param.FOLLOW), 0);
        assertEquals(40, t.get(Tuning.Param.MAX_CHANGE), 0);
        assertEquals(50, t.get(Tuning.Param.MAX_SPEED), 0);
        assertEquals(0.5, t.get(Tuning.Param.PUSH_BACK), 0);
        assertEquals(0.55, t.get(Tuning.Param.MOMENTUM), 0);
        assertEquals(0.77, t.get(Tuning.Param.MOMENTUM_BLEND), 0);
        assertEquals(1.0, t.get(Tuning.Param.MOMENTUM_BLEND_DOWN), 0);
        assertEquals(0.3, t.get(Tuning.Param.IMPACT), 0);
        assertEquals(1.3, t.get(Tuning.Param.GRAVITY), 0);
        assertEquals(64, t.get(Tuning.Param.MAX_FALL), 0);
        assertEquals(0.7, t.get(Tuning.Param.SLIDE), 0);
        for (Tuning.Param p : Tuning.Param.values()) {
            assertTrue(p.defaultValue >= p.min && p.defaultValue <= p.max, p.name() + " 기본값이 슬라이더 범위 안");
            assertEquals(p.defaultValue, p.clamp(p.defaultValue), 1e-9, p.name() + " 기본값이 슬라이더 칸에 맞음");
        }
    }

    @Test
    void changingAValueAppliesFromTheNextFrame() {
        Tuning t = new Tuning();
        ScratchClimber c = new ScratchClimber(new TerrainCollider(List.of()), t, 1000, 5000, 5000);
        c.frame(60, -40);
        assertEquals(-1.3, c.speedY(), 1e-9);
        t.set(Tuning.Param.GRAVITY, 2.6);
        c.frame(60, -40);
        assertEquals(-1.3 - 2.6, c.speedY(), 1e-9, "슬라이더를 바꾸면 다음 프레임부터 그 값");
        t.set(Tuning.Param.MAX_FALL, 10);
        for (int i = 0; i < 10; i++) c.frame(60, -40);
        assertEquals(-10, c.speedY(), 1e-9, "최대 낙하 속도도 바로 바뀜");
    }

    @Test
    void sliderValuesAreClampedToRangeAndStep() {
        Tuning t = new Tuning();
        t.set(Tuning.Param.MAX_CHANGE, 999);
        assertEquals(Tuning.Param.MAX_CHANGE.max, t.get(Tuning.Param.MAX_CHANGE), 1e-9);
        t.set(Tuning.Param.FOLLOW, 0.4567);
        assertEquals(0.46, t.get(Tuning.Param.FOLLOW), 1e-9);
        int v = t.version();
        t.set(Tuning.Param.FOLLOW, 0.46); // 같은 값이면 버전이 안 오름
        assertEquals(v, t.version());
    }

    @Test
    void originalPresetPutsEverythingBack() {
        Tuning t = new Tuning();
        t.set(Tuning.Param.GRAVITY, 3);
        t.set(Tuning.Param.MOMENTUM, 1.1);
        t.applyPreset(Tuning.Preset.ORIGINAL);
        for (Tuning.Param p : Tuning.Param.values()) assertEquals(p.defaultValue, t.get(p), 0, p.name());
        assertEquals("원본 그대로", Tuning.Preset.ORIGINAL.label);
    }

    @Test
    void saveAndLoadRoundTripAndIgnoreOldKeys(@TempDir Path dir) throws Exception {
        Tuning a = new Tuning();
        a.set(Tuning.Param.FOLLOW, 0.55);
        a.set(Tuning.Param.MOMENTUM, 0.8);
        a.set(Tuning.Param.GRAVITY, 2.05);
        Path file = dir.resolve(Tuning.FILE_NAME);
        a.save(file);
        // 예전 버전(dyn4j 힘 방식) 값이 남아 있어도 무시하고 읽는다
        Files.writeString(file, Files.readString(file) + "HEAD_MASS=3.000\nAIM_GAIN=10\n");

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
        panel.moveSlider(Tuning.Param.FOLLOW, 0.6);
        assertEquals(0.6, t.get(Tuning.Param.FOLLOW), 1e-9);
        panel.moveSlider(Tuning.Param.GRAVITY, 2.0); // 그림에서 빨간 값(원본과 다름)으로 보여야 함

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
