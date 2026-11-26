package mommy.client.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.preview.PreviewClimbGame;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;

/**
 * 망치 내밀어 끌어올리기 그림 (12주차 후반): 내민 망치 머리 빛·잡는 원, 매달린 팔, 글자.
 * 결과 그림: build/ui-preview/game_help_offer.png, game_help_offer_far.png, game_help_hold.png
 *
 * 담당: 허윤(클라이언트·화면)
 */
class HelpGrabArtTest {

    static final int W = 1280, H = 720;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    /** 아빠(위)가 망치를 아래로 내밀어 머리가 엄마 손 가까이 */
    private static PlayerState dadReaching(double headX, double headY) {
        double x = 14.0, y = 6.2;
        double dx = headX - x, dy = headY - y;
        return new PlayerState(x, y, 0, Math.atan2(dy, dx), Math.hypot(dx, dy), 0, 0);
    }

    @Test
    void offerAndHoldScreens() {
        UiTestSupport.onEdt(() -> {
            AtomicLong now = new AtomicLong(1_000_000L);
            PreviewClimbGame game = new PreviewClimbGame();
            game.setup(Role.MOM);
            PlayerState me = new PlayerState(12.6, 3.95, 0, -0.6, 0.9, 0, 0);
            game.setState(me);
            PlayerState[] opp = {dadReaching(12.75, 3.95 + GameConfig.HAMMER_PIVOT_DY + 0.25)};
            GamePanel panel = new GamePanel(new UiTestSupport.RecordingActions(), SoundManager.silent());
            panel.setClock(now::get);
            panel.setSize(W, H);
            panel.start(game, PreviewData.opponent("이성수", Role.DAD, () -> opp[0]), "허윤", Role.MOM);

            assertTrue(HelpGrabArt.inReach(opp[0], me), "손이 망치 머리에 닿는 거리");
            panel.setHelpState(false, true, Protocol.HELP_OFFER, "");
            UiTestSupport.save(draw(panel, now.addAndGet(400)), "game_help_offer");

            opp[0] = dadReaching(14.0, 4.2); // 아직 멀다
            assertFalse(HelpGrabArt.inReach(opp[0], me));
            UiTestSupport.save(draw(panel, now.addAndGet(400)), "game_help_offer_far");

            // 잡음: 엄마가 망치 머리에 매달려 끌려 올라가는 중
            opp[0] = dadReaching(13.2, 5.2);
            game.setState(new PlayerState(13.2, 5.2 - GameConfig.HAMMER_PIVOT_DY - 0.05, 0, -1.4, 0.8, 0, 0));
            panel.setHelpState(false, true, Protocol.HELP_HOLD, "");
            UiTestSupport.save(draw(panel, now.addAndGet(400)), "game_help_hold");

            panel.setHelpState(false, true, Protocol.HELP_NONE, "놓음");
            draw(panel, now.addAndGet(100));
            panel.stop();
        });
    }

    private static BufferedImage draw(GamePanel p, long t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        p.render(g, W, H, t);
        g.dispose();
        return img;
    }
}
