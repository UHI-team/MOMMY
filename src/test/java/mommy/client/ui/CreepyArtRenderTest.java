package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.brightness;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.CreepyDollArt.Kind;
import mommy.client.ui.CreepyDollArt.Pose;
import mommy.common.GameConfig;

/**
 * 박사의 인형 4종·박사 그림 확인 (Grok 에셋 팀 프롬프트 디자인을 Java2D 로 옮긴 것).
 * 결과: build/ui-preview/creepy_dolls.png, creepy_dolls_dark.png, creepy_dolls_scare.png(연타 화면처럼 얼굴 확대), doctor.png
 *
 * 담당: 연출·UI팀(그래픽)
 */
class CreepyArtRenderTest {

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    /** DOLL 메시지의 종류 이름이 GameConfig.DOLL_KINDS 와 같은 순서로 맞는지 */
    @Test
    void kindNamesMatchGameConfig() {
        assertEquals(GameConfig.DOLL_KINDS.length, Kind.values().length);
        for (int i = 0; i < GameConfig.DOLL_KINDS.length; i++) {
            assertEquals(Kind.values()[i], Kind.of(GameConfig.DOLL_KINDS[i]));
        }
        assertEquals(Kind.RABBIT, Kind.of("모르는이름"));
        assertEquals(Kind.SLICE, Kind.of(" slice "));
    }

    /** 4종 × (선 자세, 기어오르기 두 순간, "우왁") 밝은 곳에서 */
    @Test
    void fourDollsInLight() {
        int cell = 230, W = cell * 4, H = cell * 4 + 30;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x4a4650));
        g.fillRect(0, 0, W, H);
        Pose[] poses = {Pose.stand(), Pose.climb(0.0), Pose.climb(Math.PI / 2), Pose.lunge(1)};
        for (int k = 0; k < 4; k++) {
            Kind kind = Kind.values()[k];
            for (int i = 0; i < poses.length; i++) {
                double cx = cell * i + cell / 2.0, cy = 30 + cell * k + cell / 2.0;
                CreepyDollArt.draw(g, kind, cx, cy, cell * 0.86, 1.0, i == 3 ? 1.0 : 0.0, poses[i]);
            }
            g.setFont(UiFonts.bold(13));
            g.setColor(Color.WHITE);
            g.drawString(kind.name(), 6, 30 + cell * k + 16);
        }
        g.setFont(UiFonts.plain(13));
        g.drawString("선 자세 / 기어오르기 0 / 기어오르기 π/2 / 우왁(눈 빛)", 6, 18);
        g.dispose();
        save(img, "creepy_dolls");
        // 인형이 실제로 그려졌는지 (배경과 다른 밝기)
        assertTrue(Math.abs(brightness(img, cell / 2 - 40, 30 + cell / 2 - 60, cell / 2 + 40, 30 + cell / 2 + 60) - 72) > 5);
    }

    /** 어둠 속 실루엣 + 빛나는 눈 (등반 화면에서 멀리 있을 때) */
    @Test
    void fourDollsInDark() {
        int cell = 200, W = cell * 4, H = cell + 20;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x0a090e));
        g.fillRect(0, 0, W, H);
        for (int k = 0; k < 4; k++) {
            Kind kind = Kind.values()[k];
            double cx = cell * k + cell / 2.0, cy = 10 + cell / 2.0;
            Pose p = Pose.climb(k * 0.8);
            CreepyDollArt.draw(g, kind, cx, cy, cell * 0.85, 0.12, 0.6, p);
            CreepyDollArt.drawEyes(g, kind, cx, cy, cell * 0.85, 1.0, p);
        }
        g.dispose();
        save(img, "creepy_dolls_dark");
        // 인형마다 어둠 속에서 빛나는 눈(밝은 점)이 하나 이상 있다
        for (int k = 0; k < 4; k++) {
            int max = 0;
            for (int y = 0; y < H; y++) {
                for (int x = k * cell; x < (k + 1) * cell; x++) {
                    int rgb = img.getRGB(x, y);
                    max = Math.max(max, ((rgb >> 16) & 0xff) + ((rgb >> 8) & 0xff) + (rgb & 0xff));
                }
            }
            assertTrue(max > 540, Kind.values()[k] + " 눈이 어둠 속에서 빛나야 함: " + max);
        }
    }

    /** 연타 화면처럼 얼굴을 화면 가운데에 크게 ("우왁" 자세, 눈 빛) — 얼굴이 제대로 무서운지 확대해서 본다 */
    @Test
    void jumpscareCloseUps() {
        int cw = 480, ch = 360;
        BufferedImage img = new BufferedImage(cw * 2, ch * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        for (int k = 0; k < 4; k++) {
            Kind kind = Kind.values()[k];
            int ox = (k % 2) * cw, oy = (k / 2) * ch;
            Graphics2D c = (Graphics2D) g.create();
            c.clipRect(ox, oy, cw, ch);
            c.setColor(new Color(0x0a0608));
            c.fillRect(ox, oy, cw, ch);
            double size = ch * 1.9;
            double cy = oy + ch * 0.45 - CreepyDollArt.faceY(kind) * size;
            CreepyDollArt.draw(c, kind, ox + cw / 2.0, cy, size, 0.8, 1.0, Pose.lunge(1));
            c.dispose();
        }
        g.dispose();
        save(img, "creepy_dolls_scare");
    }

    /** 박사: 밝은 곳 전신 / 고개 기울임 / 어둠 속 실루엣(안경만 빛남) / 안경만 */
    @Test
    void doctor() {
        int W = 900, H = 520;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x4a4650));
        g.fillRect(0, 0, 450, H);
        g.setColor(new Color(0x07060a));
        g.fillRect(450, 0, 450, H);
        DoctorArt.draw(g, 120, 500, 470, 1.0, 0.6, 0);
        DoctorArt.draw(g, 330, 500, 470, 1.0, 0.9, 0.22);
        DoctorArt.draw(g, 560, 500, 470, 0.05, 1.0, -0.15);
        DoctorArt.glasses(g, 780, 160, 9, 1.0);
        DoctorArt.glasses(g, 780, 260, 5, 0.6);
        g.dispose();
        save(img, "doctor");
        assertTrue(brightness(img, 760, 150, 800, 170) > 60, "안경이 빛나야 함");
    }
}
