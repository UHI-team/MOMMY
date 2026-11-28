package mommy.client.app;

import java.awt.Dimension;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Set;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.client.api.SummitState;
import mommy.client.api.UserActions;
import mommy.client.game.PotClimbGame;
import mommy.client.ui.GamePanel;
import mommy.client.ui.SoundManager;
import mommy.client.ui.UiStyle;
import mommy.common.GameConfig;
import mommy.common.Role;

/**
 * 테스트 모드 (12주차): 서버·로비·컷신 없이 바로 진짜 맵(BasementCliffMap)으로 들어가 혼자 오르며 맵을 확인한다.
 *
 *   실행: scripts/test-mode.sh  또는  mommy-client --test [--role DAD]
 *   조작: 마우스 = 망치 · F7 불 켜기/끄기(처음엔 환하게 켜짐) · F9 다음 체크포인트로 · F10 시작 위치로
 *         T 협동 장치 전부 켜기/끄기(혼자 문·승강판·다리 지나가기) · M 소리 · Enter 채팅(혼잣말)
 *   서버가 할 일 흉내: 버튼·발판을 누르는 동안 그 장치를 켜고, 어려운 구간에서 떨어지면 게임오버 화면 뒤 세이브 포인트로 되돌린다.
 *   대개편: 정상에 닿으면(F9 를 네 번) 혼자 정상 단계를 흉내 낸다. [F] 큰 망치 줍기 → 망치로 항아리를 세게 내려치기(5번) →
 *          [F] 내려놓기. 서버 규칙(가까이 있어야 줍기, 0.3초 간격, 든 사람만 깨기)을 GameConfig 값 그대로 흉내 낸다. R = 정상 단계 다시.
 *   진짜 게임과 같은 GamePanel 로 그리므로 그림·성능(잔랙)도 그대로 확인할 수 있다.
 *
 * 담당: 팀장(테스트 도구)
 */
public final class TestMode {

    private TestMode() {
    }

    public static void open(Role role) {
        SwingUtilities.invokeLater(() -> start(role));
    }

    private static void start(Role role) {
        UiStyle.installDefaults();
        SoundManager sound = new SoundManager();
        GamePanel[] panelRef = new GamePanel[1];
        LocalSummit[] summitRef = new LocalSummit[1];
        UserActions actions = (UserActions) Proxy.newProxyInstance(UserActions.class.getClassLoader(),
                new Class<?>[]{UserActions.class}, (proxy, m, args) -> {
                    if (m.getName().equals("sendChat") && args != null && args.length == 1 && panelRef[0] != null) {
                        panelRef[0].addChat("나", String.valueOf(args[0]));
                    }
                    if (m.getName().equals("summitKey") && summitRef[0] != null) {
                        summitRef[0].key(); // 대개편: 정상 단계의 [F]
                    }
                    if (m.getDeclaringClass() == Object.class) {
                        return switch (m.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> "TestModeActions";
                        };
                    }
                    return null;
                });

        Set<String> pressed = new HashSet<>();
        boolean[] allOn = {false};
        TestGame game = new TestGame();
        GamePanel panel = new GamePanel(actions, sound);
        panelRef[0] = panel;
        panel.setTestMode(true);
        LocalSummit summit = new LocalSummit(game, panel, sound);
        summitRef[0] = summit;
        game.onRestartSummit = () -> SwingUtilities.invokeLater(summit::start);

        game.onToggleAll = () -> SwingUtilities.invokeLater(() -> {
            allOn[0] = !allOn[0];
            MapData map = game.getMap();
            if (map != null) {
                for (MapData.Device d : map.devices()) game.setDeviceState(d.id(), allOn[0] || pressed.contains(d.id()));
            }
            panel.addNotice(allOn[0] ? "협동 장치를 모두 켰다 (T)" : "협동 장치를 껐다 (T)", false);
        });
        game.setListener(new ClimbListener() {
            @Override
            public void onCheckpointReached(int index) {
                SwingUtilities.invokeLater(() -> panel.addNotice(index >= GameConfig.SUMMIT_INDEX
                        ? "정상 도착!" : "체크포인트 " + index + " 도착", false));
                if (index >= GameConfig.SUMMIT_INDEX) {
                    // 대개편: 진짜 게임은 둘 다 정상이면 서버가 SUMMIT_START. 테스트 모드는 혼자라 바로
                    Timer t = new Timer(800, e -> summit.start());
                    t.setRepeats(false);
                    t.start();
                }
            }

            @Override
            public void onPotSmash(double strength) {
                SwingUtilities.invokeLater(() -> summit.smash(strength));
            }

            @Override
            public void onSwitchChanged(String deviceId, boolean on) {
                SwingUtilities.invokeLater(() -> {
                    if (on) pressed.add(deviceId);
                    else pressed.remove(deviceId);
                    game.setDeviceState(deviceId, on || allOn[0]);
                });
            }

            @Override
            public void onFellOut(int savePoint) {
                SwingUtilities.invokeLater(() -> {
                    panel.showFallGameOver("나", savePoint);
                    Timer t = new Timer(GameConfig.GAMEOVER_SCREEN_MS, e -> {
                        game.respawnAt(savePoint);
                        panel.showRespawn(savePoint);
                    });
                    t.setRepeats(false);
                    t.start();
                });
            }
        });

        JFrame f = new JFrame("MOMMY - 테스트 모드 (서버 없이 혼자, F7 불 켜기/끄기)");
        f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        f.setContentPane(panel);
        f.setPreferredSize(new Dimension(1280, 760));
        f.pack();
        f.setLocationRelativeTo(null);
        f.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                panel.stop();
                game.shutdown();
                System.exit(0);
            }
        });
        f.setVisible(true);

        game.setup(role);
        panel.start(game, null, "나", role);
        game.resume();
        panel.addNotice("테스트 모드: F7 불 켜기/끄기 · F9 다음 체크포인트 · T 장치 전부 켜기", false);
        panel.requestFocusInWindow();
    }

    /** T·R 키를 가로채는 게임 (나머지 키는 그대로: F9·F10) */
    private static final class TestGame extends PotClimbGame {
        Runnable onToggleAll;
        Runnable onRestartSummit;

        @Override
        public void keyPressed(int keyCode) {
            if (keyCode == KeyEvent.VK_T) {
                if (onToggleAll != null) onToggleAll.run();
                return;
            }
            if (keyCode == KeyEvent.VK_R && isAtSummit()) {
                if (onRestartSummit != null) onRestartSummit.run();
                return;
            }
            super.keyPressed(keyCode);
        }
    }

    /**
     * 대개편: 혼자 하는 정상 단계 (서버의 SummitPhase 규칙을 흉내). 모두 EDT 에서 불린다.
     * 줍기 = 항아리 바닥이 망치에서 SUMMIT_PICK_RADIUS 안, 내려치기 = 든 채로 POT_HIT_INTERVAL_MS 간격, POT_HITS_TO_BREAK 번이면 깨짐.
     */
    private static final class LocalSummit {
        private static final int ME = 1;
        private final PotClimbGame game;
        private final GamePanel panel;
        private final SoundManager sound;
        private final SummitState state = new SummitState(ME);
        private int hits;
        private long lastHitAt;

        LocalSummit(PotClimbGame game, GamePanel panel, SoundManager sound) {
            this.game = game;
            this.panel = panel;
            this.sound = sound;
        }

        void start() {
            hits = 0;
            lastHitAt = 0;
            state.start(GameConfig.SUMMIT_HAMMER_X, GameConfig.SUMMIT_HAMMER_Y, System.currentTimeMillis());
            game.setPotBroken(false);
            game.setBigHammer(false);
            game.setSummitPlay(true);
            panel.setSummit(state);
            panel.addNotice("정상 단계 (혼자): 큰 쇠망치로 가서 [F] → 항아리를 세게 내려쳐 → [F] 내려놓기 · R 다시", false);
        }

        void key() {
            switch (state.keyAction(game.getLocalState())) {
                case PICK -> {
                    state.hammer(ME, state.hammerX(), state.hammerY(), System.currentTimeMillis());
                    game.setBigHammer(true);
                    sound.playGame("hammer_pick", 0.9);
                }
                case DROP -> {
                    double[] p = state.dropPoint(game.getLocalState());
                    state.hammer(0, p[0], p[1], System.currentTimeMillis());
                    game.setBigHammer(false);
                    sound.playGame("hammer_drop", 0.9);
                }
                case FAR -> panel.addNotice("큰 쇠망치 가까이 가서 [F]", false);
                case BROKEN -> panel.addNotice("항아리는 이미 깼다 (R 로 다시)", false);
                default -> {
                }
            }
        }

        void smash(double strength) {
            long now = System.currentTimeMillis();
            if (state.holder() != SummitState.Holder.ME || state.myBroken() || now - lastHitAt < GameConfig.POT_HIT_INTERVAL_MS) {
                return;
            }
            lastHitAt = now;
            hits++;
            boolean broken = hits >= GameConfig.POT_HITS_TO_BREAK;
            state.pot(ME, hits, broken, now);
            sound.playGame("hardhit", strength);
            sound.playGame(broken ? "pot_break" : "pot_crack", broken ? 1.0 : 0.6 + 0.1 * hits);
            if (broken) {
                game.setPotBroken(true);
                panel.addNotice("항아리가 깨졌다! 진짜 게임은 둘 다 깨면 DOOR 컷신 → 3D 탈출 ([F] 내려놓기, R 다시)", false);
            }
        }
    }
}
