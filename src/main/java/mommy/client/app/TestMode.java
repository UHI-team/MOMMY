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
        UserActions actions = (UserActions) Proxy.newProxyInstance(UserActions.class.getClassLoader(),
                new Class<?>[]{UserActions.class}, (proxy, m, args) -> {
                    if (m.getName().equals("sendChat") && args != null && args.length == 1 && panelRef[0] != null) {
                        panelRef[0].addChat("나", String.valueOf(args[0]));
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

    /** T 키를 가로채는 게임 (나머지 키는 그대로: F9·F10) */
    private static final class TestGame extends PotClimbGame {
        Runnable onToggleAll;

        @Override
        public void keyPressed(int keyCode) {
            if (keyCode == KeyEvent.VK_T) {
                if (onToggleAll != null) onToggleAll.run();
                return;
            }
            super.keyPressed(keyCode);
        }
    }
}
