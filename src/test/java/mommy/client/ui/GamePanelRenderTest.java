package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.brightness;
import static mommy.client.ui.UiTestSupport.onEdt;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JPanel;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewClimbGame;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 등반 화면(GamePanel)을 가짜 게임·가짜 상대로 그려서 PNG 로 저장하고 기본 사항을 확인한다.
 * 화면 세로에 9 m 가 보인다 (1024×720 → 1 m = 80 px).
 * 결과: build/ui-preview/game_*.png
 *
 * 담당: 연출·UI팀(그래픽)
 */
class GamePanelRenderTest {

    static final int W = 1024, H = 720;
    static final long T0 = 1_000_000L;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    /** 테스트용 장면: 연습 맵(PreviewData) 위의 나(엄마)와 상대(아빠) */
    private static class Scene {
        final RecordingActions actions = new RecordingActions();
        final AtomicLong now = new AtomicLong(T0);
        final PreviewClimbGame game = new PreviewClimbGame();
        final AtomicReference<PlayerState> opp = new AtomicReference<>();
        final GamePanel panel;

        Scene(PlayerState me, PlayerState opponent, int reached) {
            game.setup(Role.MOM);
            game.setState(me);
            game.setReached(reached);
            opp.set(opponent);
            panel = new GamePanel(actions, SoundManager.silent());
            panel.setClock(now::get);
            panel.setSize(W, H);
            panel.start(game, PreviewData.opponent("이성수", Role.DAD, opp::get), "허윤", Role.MOM);
        }

        BufferedImage draw(long t) {
            now.set(t);
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            panel.render(g, W, H, t);
            g.dispose();
            return img;
        }

        /** 진짜 버튼·입력칸까지 포함해서 그린다 */
        BufferedImage paintAll(long t) {
            now.set(t);
            return UiTestSupport.paint(panel, W, H);
        }
    }

    /** 몸 기준점 높이 = 서 있는 면 + 이 값 */
    private static final double STAND = -GameConfig.BODY_BOTTOM;
    /** 지하 콘크리트 계단 위의 나, 철판 받침 위의 상대 */
    private static final PlayerState ME = new PlayerState(16.7, 3.0 + STAND, 0, 0.55, 1.9, 0, 0);
    private static final PlayerState OPP = new PlayerState(12.4, 6.5 + STAND, 0, 2.4, 1.6, 0, 0);

    @Test
    void normalClimb() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            s.draw(T0); // 처음 높이 기록
            BufferedImage img = s.draw(T0 + 12_400);
            save(img, "game_normal");
            // 내 캐릭터 주변(화면 가운데 근처)은 밝고, 구석은 거의 검다
            double center = brightness(img, W / 2 - 60, H / 2 - 20, W / 2 + 60, H / 2 + 100);
            double corner = brightness(img, 40, 60, 200, 200);
            assertTrue(center > corner + 15, "가운데 " + center + " / 구석 " + corner);
            assertTrue(corner < 25, "구석은 어두워야 함: " + corner);
            // 한 장 그리는 시간 (초당 60번 그리려면 16ms 보다 충분히 작아야 함)
            for (int i = 0; i < 40; i++) s.draw(T0 + 12_400 + i * 16); // 몸풀기 (JIT)
            long t = System.nanoTime();
            for (int i = 0; i < 60; i++) s.draw(T0 + 13_100 + i * 16);
            double ms = (System.nanoTime() - t) / 1e6 / 60;
            System.out.println("[perf] GamePanel.render 평균 " + String.format("%.1f", ms) + "ms");
            s.panel.stop();
        });
    }

    @Test
    void threatDoll() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            s.draw(T0);
            s.panel.showThreat("DOLL", 16.0, 6.0, 4000);
            save(s.draw(T0 + 900), "game_threat");
            save(s.draw(T0 + 160), "game_threat_flash");
            s.panel.stop();
        });
    }

    @Test
    void helpRequestChatAndNotice() {
        onEdt(() -> {
            Scene s = new Scene(new PlayerState(5.0, 14.0 + STAND, 0, 1.2, 1.4, 0, 0), new PlayerState(8.5, 14.0 + STAND, 0, 2.0, 1.5, 0, 0), 1);
            s.draw(T0);
            s.panel.addChat("이성수", "여기!");
            s.panel.addChat("허윤", "기다려!");
            s.panel.addChat("이성수", "위에 등불 보여? 그쪽으로 와");
            s.panel.addNotice("이성수(아빠)이(가) 깨진 무대에 도착했다", false);
            s.panel.addNotice("끌어올리기 실패: 너무 멀어요 (HELP_INVALID)", true);
            s.panel.showHelpRequest("이성수");
            BufferedImage img = s.paintAll(T0 + 2500);
            save(img, "game_help_chat");
            assertTrue(s.panel.isHelpShown());
            // F 로 수락 → acceptHelp 한 번
            s.panel.handleKey(key(KeyEvent.VK_F));
            assertEquals(1, s.actions.calls.stream().filter("accept"::equals).count());
            assertFalse(s.panel.isHelpShown());
            s.panel.stop();
        });
    }

    @Test
    void clear() {
        onEdt(() -> {
            Scene s = new Scene(new PlayerState(11.0, 54.1 + STAND, 0, 0.4, 1.5, 0, 0), new PlayerState(13.5, 54.1 + STAND, 0, 2.6, 1.5, 0, 0), 4);
            s.draw(T0);
            s.panel.showClear(312_000);
            save(s.draw(T0 + 3000), "game_clear");
            s.panel.stop();
        });
    }

    @Test
    void opponentOffscreenAndStart() {
        onEdt(() -> {
            Scene s = new Scene(new PlayerState(5.0, 40.6 + STAND, 0, 0.9, 1.6, 0, 0), new PlayerState(18.0, 10.6 + STAND, 0, 1.5, 1.5, 0, 0), 3);
            s.draw(T0);
            save(s.draw(T0 + 38_000), "game_offscreen");

            Scene start = new Scene(new PlayerState(10, 1 + STAND, 0, 0.9, 1.6, 0, 0), new PlayerState(12, 1 + STAND, 0, 2.2, 1.6, 0, 0), 0);
            save(start.draw(T0), "game_start");
            s.panel.stop();
            start.panel.stop();
        });
    }

    /** 구역마다 한 장 (어둠 포함): 창고(상자 계단), 환풍구(U자 통풍구), 정상 근처(새벽) + 링 커서 */
    @Test
    void zonesWithDarknessAndRingCursor() {
        onEdt(() -> {
            Object[][] scenes = {
                    {"game_storage", new PlayerState(20.0, 19.2 + STAND, 0, 2.3, 1.4, 0, 0), new PlayerState(15.0, 17.4 + STAND, 0, 0.3, 1.8, 0, 0), 1},
                    {"game_vent", new PlayerState(8.0, 36.5 + STAND, 0, 0.2, 2.2, 0, 0), new PlayerState(16.0, 33.5 + STAND, 0, 2.9, 1.2, 0, 0), 2},
                    {"game_summit", new PlayerState(16.5, 50.5 + STAND, 0, 1.0, 1.9, 0, 0), new PlayerState(11.0, 54.1 + STAND, 0, -0.6, 1.3, 0, 0), 3}};
            for (Object[] sc : scenes) {
                Scene s = new Scene((PlayerState) sc[1], (PlayerState) sc[2], (Integer) sc[3]);
                s.draw(T0);
                PlayerState me = (PlayerState) sc[1];
                // 마우스: 화면 가운데 기준으로 망치 목표 쪽 (망치 머리와 딱 겹치지 않음)
                s.panel.pointerMoved(W / 2.0 + Math.cos(me.hammerAngle()) * 150, H / 2.0 - Math.sin(me.hammerAngle()) * 150 + 40);
                for (int i = 1; i <= 30; i++) s.draw(T0 + i * 16); // 머리카락 등이 자리 잡게 0.5초
                save(s.draw(T0 + 31 * 16), (String) sc[0]);
                s.panel.stop();
            }
        });
    }

    /** 점프해서 날아가는 중 + 착지 직후 (게임 화면에서 애니메이션이 실제로 도는지) */
    @Test
    void jumpAndLandInPanel() {
        onEdt(() -> {
            PlayerState start = new PlayerState(12, 1 + STAND, 0, 2.6, 1.6, 0, 0);
            Scene s = new Scene(start, new PlayerState(15.5, 2.0 + STAND, 0, 2.0, 1.5, 0, 0), 0);
            long t = T0;
            s.draw(t);
            double x = 12, y = start.y(), vx = 3, vy = 7;
            int frame = 0;
            while (true) {
                vy -= 9.8 / 60;
                x += vx / 60;
                y += vy / 60;
                boolean landed = y <= start.y() && vy < 0;
                if (landed) y = start.y();
                s.game.setState(new PlayerState(x, y, 0, 2.6, 1.6, landed ? 0 : vx, landed ? 0 : vy));
                t += 16;
                BufferedImage img = s.draw(t);
                if (frame == 40) save(img, "game_jump_flying");
                frame++;
                if (landed) break;
            }
            s.draw(t += 16);
            save(s.draw(t += 50), "game_jump_landed");
            s.panel.stop();
        });
    }

    @Test
    void notReadyGameDoesNotCrash() {
        onEdt(() -> {
            GamePanel p = new GamePanel(new RecordingActions(), SoundManager.silent());
            p.setSize(W, H);
            p.start(new PreviewClimbGame(), PreviewData.opponent("상대", Role.DAD, () -> null), "나", Role.MOM);
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            p.render(g, W, H, T0); // 맵·카메라·상태 모두 null
            p.start(null, null, null, null); // game 자체가 null 이어도
            p.render(g, W, H, T0);
            g.dispose();
            save(img, "game_not_ready");
            p.stop();
        });
    }

    @Test
    void keysGoToActionsOrGame() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            s.panel.handleKey(key(KeyEvent.VK_1));
            s.panel.handleKey(key(KeyEvent.VK_1)); // 꾹 누른 반복 입력은 무시
            s.panel.handleKey(release(KeyEvent.VK_1));
            s.panel.handleKey(key(KeyEvent.VK_2));
            s.panel.handleKey(key(KeyEvent.VK_E));
            assertEquals(1, s.actions.calls.stream().filter("chat 여기!"::equals).count());
            assertEquals(1, s.actions.calls.stream().filter("chat 기다려!"::equals).count());
            assertEquals(1, s.actions.calls.stream().filter("help"::equals).count());
            // Enter → 채팅 입력칸 열림, 그동안 1 은 입력칸으로 (액션 아님)
            s.panel.handleKey(key(KeyEvent.VK_ENTER));
            assertTrue(s.panel.isChatOpen());
            assertFalse(s.panel.handleKey(key(KeyEvent.VK_3)));
            s.panel.handleKey(key(KeyEvent.VK_ESCAPE));
            assertFalse(s.panel.isChatOpen());
            // 나머지 키는 게임으로 (F9 → 다음 체크포인트로 순간이동)
            double before = s.game.getLocalState().y();
            s.panel.handleKey(key(KeyEvent.VK_F9));
            assertTrue(s.game.getLocalState().y() > before);
            s.panel.stop();
        });
    }

    /** 캐릭터를 크게 그려서 모양 확인 (엄마·아빠, 여러 각도) */
    @Test
    void characterCloseUp() {
        BufferedImage img = new BufferedImage(900, 340, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        g.setColor(new java.awt.Color(0x2a2630));
        g.fillRect(0, 0, 900, 340);
        AffineTransform t = new AffineTransform();
        t.translate(0, 300);
        t.scale(90, -90);
        g.transform(t);
        CharacterPainter.paint(g, new PlayerState(1.2, 1.0, 0, 0.7, 1.8, 0, 0), Role.MOM, 1f);
        CharacterPainter.paint(g, new PlayerState(4.0, 1.0, 0, 2.5, 1.5, 0, 0), Role.DAD, 1f);
        CharacterPainter.paint(g, new PlayerState(6.3, 1.2, 0.6, -0.4, 1.2, 0, 0), Role.MOM, 1f);
        CharacterPainter.paint(g, new PlayerState(8.6, 1.0, -0.4, -1.4, 0.9, 0, 0), Role.DAD, 0.85f);
        g.dispose();
        save(img, "characters");
    }

    private static KeyEvent key(int code) {
        return new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, 0, code, KeyEvent.CHAR_UNDEFINED);
    }

    private static KeyEvent release(int code) {
        return new KeyEvent(new JPanel(), KeyEvent.KEY_RELEASED, 0, 0, code, KeyEvent.CHAR_UNDEFINED);
    }
}
