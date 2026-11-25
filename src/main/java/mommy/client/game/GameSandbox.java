package mommy.client.game;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Point2D;
import java.util.function.Supplier;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 서버·UI 없이 항아리 조작만 해 보는 단독 실행 창 (개발·튜닝용).
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 *   실행: ./gradlew runSandbox  (--args="DAD" 면 아빠 자리에서, --args="devices" 면 장치 연습 맵 DevicePracticeMap)
 *   조작: 마우스로 망치 · F8 손맛 조정 창 · F9 다음 체크포인트로 · F10 시작 위치로 · R 처음부터 · Esc 끝내기
 *         F 장치 전부 켜기/끄기(혼자서 문·다리·승강판 지나가 보기) · 0~3 그 세이브 포인트로 되돌리기(respawnAt)
 *   켜면 손맛 조정 슬라이더 창(TuningWindow)이 옆에 같이 뜬다.
 *   흰 동그라미 = 망치 목표(망치 쥔 점 + 마우스, 원본 Cursor 스프라이트 자리). 몸은 충돌 상자 그대로 그린다.
 *
 * 12주차: 서버 없이 협동 장치·게임오버를 해 보려고 서버가 할 일을 여기서 흉내 낸다.
 *   - 내 망치·몸이 버튼·발판을 누르는 동안(onSwitchChanged) 그 장치를 켠다 (서버는 두 사람 중 하나라도 누르면 켬)
 *   - 어려운 구간에서 떨어지면(onFellOut) "게임오버"를 1.5 초 보여 주고 그 세이브 포인트로 되돌린다(RESPAWN 흉내)
 *   - 그림: 장치(지금 모양은 칠하고 다른 상태는 점선), 버튼·발판(누르면 초록), 어려운 구간(반투명 빨강, 떨어짐 선 점선)
 *
 * 담당: 게임플레이팀(조작)
 */
public class GameSandbox {

    /** 게임오버 글자를 보여 주는 시간 (ms). 그 뒤 세이브 포인트로 되돌린다 */
    static final int GAMEOVER_MS = 1500;

    public static void main(String[] args) {
        Role role = Role.MOM;
        boolean practice = false;
        for (String a : args) {
            if (Role.parse(a) != null) role = Role.parse(a);
            if (a.equalsIgnoreCase("devices") || a.equals("장치")) practice = true;
        }
        Role r = role;
        Supplier<MapData> maps = practice ? DevicePracticeMap::create : GameMaps::current;
        SwingUtilities.invokeLater(() -> open(r, maps));
    }

    private static void open(Role role, Supplier<MapData> maps) {
        PotClimbGame game = new PotClimbGame(Tuning.shared(), maps);
        long[] startMs = {System.currentTimeMillis()}; // R 로 다시 시작하면 바꾼다
        boolean[] forceOn = {false};                    // F 키: 장치 전부 켜 두기
        String[] banner = {null};                       // 화면 가운데 큰 글자 (게임오버)

        JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0;
                PlayerState s = game.getLocalState();
                Point2D.Double target = null;
                if (s != null) {
                    double[] m = game.currentStageMouse(); // 원본 무대 좌표(px) → m
                    target = new Point2D.Double(s.x() + m[0] / GameConfig.SCRATCH_PX_PER_M,
                            s.y() + GameConfig.HAMMER_PIVOT_DY + m[1] / GameConfig.SCRATCH_PX_PER_M);
                }
                DebugRenderer.drawScene(g, game, getWidth(), getHeight(), target, true);
                DebugRenderer.drawHud(g, game, (System.currentTimeMillis() - startMs[0]) / 1000);
                String b = banner[0];
                if (b != null) {
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 48));
                    int w = g.getFontMetrics().stringWidth(b);
                    g.setColor(new Color(0, 0, 0, 160));
                    g.fillRect(0, getHeight() / 2 - 50, getWidth(), 80);
                    g.setColor(new Color(255, 90, 90));
                    g.drawString(b, (getWidth() - w) / 2, getHeight() / 2 + 8);
                }
            }
        };
        panel.setPreferredSize(new Dimension(1100, 760));
        panel.setFocusable(true);

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                game.setMouseScreenPosition(e.getX(), e.getY());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                game.setMouseScreenPosition(e.getX(), e.getY());
            }
        };
        panel.addMouseListener(mouse);
        panel.addMouseMotionListener(mouse);
        panel.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_ESCAPE -> System.exit(0);
                    case KeyEvent.VK_R -> {
                        game.setup(role);
                        applyForce(game, forceOn[0]);
                        game.resume();
                        startMs[0] = System.currentTimeMillis();
                    }
                    case KeyEvent.VK_F -> {
                        forceOn[0] = !forceOn[0];
                        applyForce(game, forceOn[0]);
                        System.out.println(forceOn[0] ? "장치 전부 켬 (F)" : "장치 전부 켜기 풀림 (F) — 누르는 동안만 켜짐");
                    }
                    case KeyEvent.VK_0, KeyEvent.VK_1, KeyEvent.VK_2, KeyEvent.VK_3 -> {
                        int cp = e.getKeyCode() - KeyEvent.VK_0;
                        System.out.println("세이브 포인트 " + cp + " 로 되돌리기");
                        game.respawnAt(cp);
                    }
                    default -> game.keyPressed(e.getKeyCode());
                }
            }
        });
        panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                game.setViewportSize(panel.getWidth(), panel.getHeight());
            }
        });

        game.setListener(new ClimbListener() {
            @Override
            public void onCheckpointReached(int index) {
                System.out.println("체크포인트 도착: " + index);
            }

            @Override
            public void onSwitchChanged(String deviceId, boolean pressed) {
                // 서버 대신: 누르는 동안 켜짐 (F 로 전부 켜 두었으면 계속 켜짐)
                System.out.println((pressed ? "누름: " : "뗌: ") + deviceId);
                game.setDeviceState(deviceId, forceOn[0] || pressed);
            }

            @Override
            public void onFellOut(int savePoint) {
                // 서버 대신: 게임오버 → 잠깐 보여 주고 → RESPAWN → 다시 등반
                System.out.println("게임오버! 어려운 구간에서 떨어짐 → 세이브 포인트 " + savePoint + " 로");
                game.pause();
                SwingUtilities.invokeLater(() -> {
                    banner[0] = "게임오버 — 세이브 포인트 " + savePoint + " 로";
                    panel.repaint();
                    Timer t = new Timer(GAMEOVER_MS, ev -> {
                        banner[0] = null;
                        game.respawnAt(savePoint);
                        game.resume();
                    });
                    t.setRepeats(false);
                    t.start();
                });
            }
        });
        // 조작 소리: 실제 게임과 같은 SoundManager 로 낸다 (손맛을 소리까지 같이 확인하려고 개발용 창에서만 ui 패키지를 씀)
        mommy.client.ui.SoundManager sfx = new mommy.client.ui.SoundManager();
        game.setSoundHook((name, strength) -> {
            sfx.playGame(name, strength);
            if (ClimbSounds.FALL.equals(name)) System.out.printf("떨어짐! (세기 %.2f)%n", strength);
        });
        game.setRepaintHook(panel::repaint);

        JFrame frame = new JFrame("MOMMY - 항아리 조작 연습 (" + role.label() + ")");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.add(panel);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                game.shutdown();
            }
        });
        frame.setVisible(true);

        game.setViewportSize(panel.getWidth(), panel.getHeight());
        game.setup(role);
        game.resume();
        MapData map = game.getMap();
        System.out.printf("맵: 장치 %d 개, 버튼·발판 %d 개, 어려운 구간 %d 개%n",
                map.devices().size(), map.triggers().size(), map.hardZones().size());
        // 손맛 조정 슬라이더 창을 옆에 같이 띄운다 (닫았으면 F8 로 다시)
        TuningWindow.open(game.tuning(), frame);
        frame.toFront();
        panel.requestFocusInWindow();
    }

    /** F 키: 장치를 전부 켜 두거나, 풀면 지금 누르고 있는 것만 켠다 */
    static void applyForce(PotClimbGame game, boolean forceOn) {
        MapData map = game.getMap();
        if (map == null) return;
        for (MapData.Device d : map.devices()) {
            game.setDeviceState(d.id(), forceOn || game.pressedDevices().contains(d.id()));
        }
    }
}
