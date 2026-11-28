package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.onEdt;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.CameraView;
import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewClimbGame;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 대개편: 박사의 인형이 한 번에 여러 마리(구간 3 은 세 마리) 나올 때의 등반 화면.
 *   - 세 마리를 동시에 그린다 (화면 안 하나, 화면 밖 위·아래 둘 → 가장자리 경고가 서로 겹치지 않음)
 *   - 한꺼번에 나타난 인형은 bornWithin 으로 묶여 소리·알림을 한 번만 낸다
 *   - 연타 화면의 얼굴은 "붙잡은 인형"(잡힌 사람에게 가장 가까운 것)
 * 결과: build/ui-preview/game_doll_three.png
 *
 * 담당: 연출·UI팀(그래픽)
 */
class MultiDollChaseTest {

    static final int W = 1024, H = 720;
    static final long T0 = 3_000_000L;
    static final double STAND = -GameConfig.BODY_BOTTOM;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    private static final PlayerState ME = new PlayerState(16.7, 3.0 + STAND, 0, 0.55, 1.9, 0, 0);
    private static final PlayerState OPP = new PlayerState(12.4, 6.5 + STAND, 0, 2.4, 1.6, 0, 0);

    @Test
    void threeDollsAtOnceAreAllDrawnAndWarningsDoNotOverlap() {
        onEdt(() -> {
            RecordingActions actions = new RecordingActions();
            AtomicLong now = new AtomicLong(T0);
            PreviewClimbGame game = new PreviewClimbGame();
            game.setup(Role.MOM);
            game.setState(ME);
            game.setReached(3);
            GamePanel panel = new GamePanel(actions, SoundManager.silent());
            panel.setClock(now::get);
            panel.setSize(W, H);
            panel.start(game, PreviewData.opponent("이성수", Role.DAD, () -> OPP), "허윤", Role.MOM);

            // 구간 3: 나에게 둘(아래 8m 는 화면 밖, 위쪽 비스듬히 하나), 상대에게 하나 (화면 밖 아래)
            panel.updateDoll(11, "RABBIT", ME.x(), ME.y() - GameConfig.DOLL_SPAWN_BELOW_M, true);
            panel.updateDoll(12, "SLICE", ME.x() + GameConfig.DOLL_SPAWN_SIDE_M, ME.y() + GameConfig.DOLL_SPAWN_ABOVE_M, true);
            panel.updateDoll(13, "PORCELAIN", OPP.x(), OPP.y() - GameConfig.DOLL_SPAWN_BELOW_M - 2, false);
            assertEquals(3, panel.chase().count());
            assertEquals(3, panel.chase().bornWithin(T0, 800), "한꺼번에 나타난 세 마리");

            long t = T0;
            BufferedImage img = null;
            for (int k = 0; k < 30; k++) {
                now.set(t += 16);
                img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                panel.render(g, W, H, t);
                g.dispose();
            }
            save(img, "game_doll_three");
            assertTrue(panel.chase().hasActive());
            panel.stop();
        });
    }

    @Test
    void edgeWarningsOfDollsOnTheSameSideAreSpreadOut() {
        DollChase chase = new DollChase();
        // 둘 다 화면 아래 밖, 거의 같은 x → 경고 원이 같은 자리에 놓일 뻔함
        chase.update(1, "RABBIT", 10.0, -20.0, true, "나", Color.RED, 0);
        chase.update(2, "SLICE", 10.3, -21.0, true, "나", Color.RED, 0);
        chase.step(0);
        chase.step(600);
        CameraView cam = new CameraView(10, 0, 40);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        List<Rectangle2D> avoid = new ArrayList<>();
        chase.paintOverDark(g, cam, W, H, 600, ME, OPP, avoid);
        g.dispose();
        // 경고 상자를 직접 확인할 수는 없으니 그림에서 붉은 경고 원(빨강이 강한 점) 무리가 둘로 나뉘었는지 본다
        int left = -1, right = -1;
        for (int x = 0; x < W; x++) {
            for (int y = H - 200; y < H; y++) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 255, gg = (rgb >> 8) & 255, b = rgb & 255;
                if (r > 150 && gg < 110 && b < 110) {
                    if (left < 0) left = x;
                    right = x;
                }
            }
        }
        assertTrue(left >= 0, "경고가 그려져야 함");
        assertTrue(right - left > 120, "두 경고가 옆으로 비켜 놓여야 함 (붉은 영역 폭 " + (right - left) + "px)");
    }

    @Test
    void catcherIsTheDollClosestToTheCaughtPlayer() {
        DollChase chase = new DollChase();
        chase.update(1, "RABBIT", 5, 5, true, "나", Color.RED, 0);
        chase.update(2, "SLICE", 9, 9, true, "나", Color.RED, 0);
        chase.update(3, "ROLYPOLY", 20, 5, false, "상대", Color.BLUE, 0);
        // 서버는 붙잡은 인형을 잡힌 사람 자리에 붙인다 → 나(9, 9.2)에게 가장 가까운 2번
        DollChase.Doll c = chase.catcherOf(true, 9, 9.2);
        assertEquals(2, c.id);
        assertSame(CreepyDollArt.Kind.SLICE, c.kind);
        assertEquals(3, chase.catcherOf(false, 20, 5).id, "상대가 잡히면 상대를 쫓던 인형");
        chase.remove(3, "PUSHED", 9, 20, 10);
        assertFalse(chase.catcherOf(false, 20, 5).id == 3, "사라지는 중인 인형은 고르지 않음");
        assertEquals(0, chase.bornWithin(5_000, 800), "오래전에 나타난 인형은 새 무리로 치지 않음");
    }
}
