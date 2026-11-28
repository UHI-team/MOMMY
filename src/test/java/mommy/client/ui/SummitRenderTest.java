package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.onEdt;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.imageio.ImageIO;
import javax.swing.JPanel;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.client.api.SummitState;
import mommy.client.game.map.BasementCliffMap;
import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewClimbGame;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 대개편: 정상 단계 화면 (진짜 맵의 정상 평지 위). 큰 망치가 바닥에 놓인 모습 → 든 모습 → 금 간 항아리 → 깨진 모습을
 * GamePanel 로 그려 PNG 로 남기고, 단계마다 그림이 실제로 달라지는지 확인한다. 캐릭터만 크게 그린 단계표도 남긴다.
 * 결과: build/summit/*.png  (사람이 눈으로 확인)
 *
 * 담당: 클라이언트팀(허윤) — 대개편 흐름 팀
 */
class SummitRenderTest {

    static final int W = 1280, H = 720;
    static final long T0 = 5_000_000L;
    static final File OUT = new File("build/summit");
    private static final int ME = 1, OPP = 2;
    private static final double HX = GameConfig.SUMMIT_HAMMER_X, HY = GameConfig.SUMMIT_HAMMER_Y;
    private static final double STAND = HY - GameConfig.BODY_BOTTOM;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    /** 진짜 맵(BasementCliffMap)을 쓰는 가짜 게임: 상태는 테스트가 정한다 */
    private static final class RealMapGame extends PreviewClimbGame {
        private final MapData real = BasementCliffMap.create();

        @Override
        public MapData getMap() {
            return real;
        }

        @Override
        public int getReachedCheckpoint() {
            return GameConfig.SUMMIT_INDEX;
        }

        @Override
        public boolean isAtSummit() {
            return true;
        }
    }

    private static final class Scene {
        final RecordingActions actions = new RecordingActions();
        final AtomicLong now = new AtomicLong(T0);
        final RealMapGame game = new RealMapGame();
        final AtomicReference<PlayerState> opp = new AtomicReference<>();
        final SummitState summit = new SummitState(ME);
        final GamePanel panel;

        Scene(PlayerState me, PlayerState opponent) {
            game.setup(Role.MOM);
            game.setState(me);
            opp.set(opponent);
            panel = new GamePanel(actions, SoundManager.silent());
            panel.setClock(now::get);
            panel.setSize(W, H);
            panel.start(game, PreviewData.opponent("이성수", Role.DAD, opp::get), "허윤", Role.MOM);
            summit.start(HX, HY, T0);
            panel.setSummit(summit);
        }

        BufferedImage draw(long t) {
            now.set(t);
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            panel.render(g, W, H, t);
            g.dispose();
            return img;
        }
    }

    private static PlayerState me(double x, double hammerAngle, double len) {
        return new PlayerState(x, STAND, 0, hammerAngle, len, 0, 0);
    }

    @Test
    void summitStagesOnTheRealMap() {
        onEdt(() -> {
            PlayerState oppState = new PlayerState(HX - 2.6, STAND, 0, 2.6, 1.1, 0, 0);
            Scene s = new Scene(me(HX - 0.8, -0.5, 1.0), oppState);
            s.draw(T0);

            // 1) 정상 단계 시작: 바닥에 놓인 큰 쇠망치 (가까워서 금빛) + "[F] 큰 망치 줍기"
            BufferedImage ground = s.draw(T0 + 1500);
            save(ground, "summit_1_hammer_on_ground");
            assertTrue(s.summit.prompt(s.game.getLocalState()).startsWith("[F]"));

            // [F] 를 누르면 컨트롤러의 summitKey 로 (정상 단계에서는 F 가 큰 망치)
            s.panel.handleKey(new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 1, 0, KeyEvent.VK_F, 'f'));
            assertTrue(s.actions.calls.contains("summitKey"), "F → summitKey: " + s.actions.calls);

            // 2) 내가 큰 망치를 들어 올림
            s.summit.hammer(ME, HX, HY, T0 + 1600);
            s.game.setState(me(HX - 0.8, 1.25, 1.85));
            BufferedImage holding = s.draw(T0 + 2600);
            save(holding, "summit_2_holding_big_hammer");

            // 3) 세 번 내려침: 금 간 항아리 + 흙먼지 고리
            s.game.setState(me(HX - 0.8, -1.2, 0.95));
            BufferedImage clean = s.draw(T0 + 3000);
            s.summit.pot(ME, 3, false, T0 + 3480);
            BufferedImage cracked = s.draw(T0 + 3600);
            save(cracked, "summit_3_cracked_3_hits");
            assertTrue(diff(clean, cracked, potBox(s)) > 1.5, "금이 그려져야 함");

            // 4) 네 번: 이가 빠지고 금이 온몸에
            s.summit.pot(ME, 4, false, T0 + 3900);
            save(s.draw(T0 + 4500), "summit_4_cracked_4_hits");

            // 5) 다섯 번 → 깨짐: 옹기 조각이 튀고(0.2초), 바닥에 흩어지고(2초), 항아리 밖으로 나온 두 다리
            s.summit.pot(ME, 5, true, T0 + 5000);
            save(s.draw(T0 + 5200), "summit_5_breaking");
            BufferedImage broken = s.draw(T0 + 7000);
            save(broken, "summit_5_broken_holding");
            assertTrue(diff(cracked, broken, potBox(s)) > 3, "깨진 모습이 금 간 모습과 달라야 함");
            assertTrue(s.summit.prompt(s.game.getLocalState()).contains("내려놓기"));

            // 6) 내려놓고 상대 차례: 상대가 큰 망치를 들고 두 번 침
            s.summit.hammer(0, HX - 0.3, HY, T0 + 7500);
            s.summit.hammer(OPP, HX - 0.3, HY, T0 + 8500);
            s.summit.pot(OPP, 2, false, T0 + 9200);
            s.opp.set(new PlayerState(HX - 1.6, STAND, 0, 1.2, 1.8, 0, 0));
            save(s.draw(T0 + 9500), "summit_6_opponent_turn");

            // 7) 둘 다 깸 → 망치는 바닥에, "문이 열린다…"
            s.summit.pot(OPP, 5, true, T0 + 10_000);
            s.summit.hammer(0, HX - 1.0, HY, T0 + 11_000);
            save(s.draw(T0 + 12_500), "summit_7_both_broken");
            assertTrue(s.summit.prompt(s.game.getLocalState()).startsWith("문이 열린다"));
            s.panel.stop();
        });
    }

    /** 캐릭터만 크게: 위 줄은 엄마(등반 망치 → 큰 망치 → 금 1~4 → 깨짐), 아래 줄은 아빠 */
    @Test
    void potStageSheet() {
        int cell = 220, cols = 7;
        BufferedImage img = new BufferedImage(cell * cols, cell * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new Color(0x2a2630));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        SummitArt.Look[] looks = {
                SummitArt.Look.NONE,
                new SummitArt.Look(true, 0, false),
                new SummitArt.Look(true, 1, false),
                new SummitArt.Look(true, 2, false),
                new SummitArt.Look(true, 3, false),
                new SummitArt.Look(true, 4, false),
                new SummitArt.Look(true, 5, true)};
        for (int row = 0; row < 2; row++) {
            Role role = row == 0 ? Role.MOM : Role.DAD;
            for (int col = 0; col < cols; col++) {
                Graphics2D c = (Graphics2D) g.create();
                AffineTransform t = new AffineTransform();
                t.translate(col * cell + cell * 0.42, row * cell + cell * 0.9);
                t.scale(90, -90); // 1 m = 90 px, y 위쪽 +
                c.transform(t);
                c.setColor(new Color(0x4a4038));
                c.fill(new java.awt.geom.Rectangle2D.Double(-1.2, -0.3, 2.4, 0.3));
                PlayerState st = new PlayerState(0, -GameConfig.BODY_BOTTOM, 0, col == 0 ? -0.4 : 1.1, col == 0 ? 1.2 : 1.5, 0, 0);
                CharacterAnimator a = CharacterAnimator.settled(st, role);
                a.setSummitLook(looks[col]);
                if (looks[col].broken()) SummitArt.paintShards(c, 0, 0, 5 + row, 5000);
                CharacterPainter.paint(c, a, 1f);
                c.dispose();
            }
        }
        g.setColor(new Color(0xe8dcc0));
        g.setFont(UiFonts.bold(14));
        String[] labels = {"등반 망치", "큰 망치", "금 1", "금 2", "금 3", "금 4", "깨짐"};
        for (int col = 0; col < cols; col++) g.drawString(labels[col], col * cell + 10, 20);
        g.dispose();
        save(img, "summit_pot_stages");
        // 깨진 칸은 항아리 몸(갈색)이 대부분 사라진다 → 금 4 칸과 달라야 함
        assertTrue(region(img, 5 * cell + 60, 110, 5 * cell + 140, 190) != region(img, 6 * cell + 60, 110, 6 * cell + 140, 190));
    }

    /** DOOR·새 ENDING 대체 슬라이드 그림 (영상이 없을 때 보임) */
    @Test
    void doorAndSadEndingSlides() {
        for (SceneArt.Art art : new SceneArt.Art[]{SceneArt.Art.DOOR_OPEN, SceneArt.Art.DOOR_SLAM, SceneArt.Art.DOOR_DARK,
                SceneArt.Art.DOOR_RUSH, SceneArt.Art.END_OUTSIDE, SceneArt.Art.END_MOM, SceneArt.Art.END_DAD, SceneArt.Art.END_TEAR}) {
            save(SceneArt.render(art, 1280, 720), "slide_" + art.name().toLowerCase(Locale.ROOT));
        }
    }

    // ------------------------------------------------------------------

    /** 내 항아리 둘레 (화면 가운데 근처) */
    private static int[] potBox(Scene s) {
        return new int[]{W / 2 - 70, H / 2 - 10, W / 2 + 40, H / 2 + 90};
    }

    private static double diff(BufferedImage a, BufferedImage b, int[] box) {
        return diff(a, b, box[0], box[1], box[2], box[3]);
    }

    /** 두 그림의 영역 평균 픽셀 차 (0~255) */
    private static double diff(BufferedImage a, BufferedImage b, int x0, int y0, int x1, int y1) {
        long sum = 0;
        int n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int p = a.getRGB(x, y), q = b.getRGB(x, y);
                sum += Math.abs(((p >> 16) & 0xff) - ((q >> 16) & 0xff)) + Math.abs(((p >> 8) & 0xff) - ((q >> 8) & 0xff))
                        + Math.abs((p & 0xff) - (q & 0xff));
                n++;
            }
        }
        return n == 0 ? 0 : sum / (3.0 * n);
    }

    /** 영역 색 합 (같은지 비교용) */
    private static long region(BufferedImage img, int x0, int y0, int x1, int y1) {
        long sum = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) sum += img.getRGB(x, y) & 0xffffff;
        }
        return sum;
    }

    private static void save(BufferedImage img, String name) {
        OUT.mkdirs();
        try {
            ImageIO.write(img, "png", new File(OUT, name + ".png"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
