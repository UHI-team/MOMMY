package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.onEdt;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewClimbGame;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 등반 화면 배경음악 고르기: 구간마다 climb1~4, 인형이 쫓는 동안 chase, 게임오버·정상 화면에서는 끔.
 * (실제 파일이 없으면 SoundManager 가 다음 후보 → 합성 drone 으로 넘어간다)
 *
 * 담당: 팀장 (배경음악 연결)
 */
class BackgroundMusicTest {

    static final double STAND = -GameConfig.BODY_BOTTOM;
    static final PlayerState ME = new PlayerState(16.7, 3.0 + STAND, 0, 0.55, 1.9, 0, 0);
    static final PlayerState OPP = new PlayerState(12.4, 6.5 + STAND, 0, 2.4, 1.6, 0, 0);

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    private static GamePanel startPanel(PreviewClimbGame game, AtomicLong now) {
        GamePanel panel = new GamePanel(new RecordingActions(), SoundManager.silent());
        panel.setClock(now::get);
        panel.setSize(1024, 720);
        panel.start(game, PreviewData.opponent("이성수", Role.DAD, () -> OPP), "허윤", Role.MOM);
        return panel;
    }

    @Test
    void climbMusicFollowsTheSectionAndChaseTakesOverWhileADollIsAfterUs() throws Exception {
        onEdt(() -> {
            AtomicLong now = new AtomicLong(2_000_000L);
            PreviewClimbGame game = new PreviewClimbGame();
            game.setup(Role.MOM);
            game.setState(ME);
            game.setReached(0);
            GamePanel panel = startPanel(game, now);
            assertEquals("climb1", panel.musicWant(), "처음 구간");

            panel.updateDoll(7, "RABBIT", ME.x(), ME.y() - 6, true);
            assertEquals("chase,climb1", panel.musicWant(), "인형이 쫓는 동안은 추격 음악 (없으면 구간 음악 그대로)");

            panel.showFallGameOver("허윤", 2);
            assertEquals("", panel.musicWant(), "게임오버 화면에서는 끔");

            game.setReached(2);
            now.addAndGet(GameConfig.GAMEOVER_SCREEN_MS + 100);
            panel.showRespawn(2);
            assertEquals("climb3", panel.musicWant(), "세이브 포인트 2 로 돌아오면 구간 3 음악, 인형도 사라짐");

            game.setReached(GameConfig.SUMMIT_INDEX);
            panel.showClear(600_000);
            assertEquals("", panel.musicWant(), "정상 화면에서는 끔");

            panel.stop();
            assertEquals(null, panel.musicWant());
        });
    }

    @Test
    void lastSectionUsesClimb4() throws Exception {
        onEdt(() -> {
            AtomicLong now = new AtomicLong(2_000_000L);
            PreviewClimbGame game = new PreviewClimbGame();
            game.setup(Role.MOM);
            game.setState(ME);
            game.setReached(3);
            GamePanel panel = startPanel(game, now);
            assertEquals("climb4", panel.musicWant());
        });
    }
}
