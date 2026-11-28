package mommy.client.fps;

import java.awt.Color;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.function.IntConsumer;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import javafx.embed.swing.JFXPanel;

import mommy.client.api.UserActions;
import mommy.client.ui.SoundManager;
import mommy.client.ui.UiFonts;
import mommy.client.ui.UiStyle;
import mommy.common.GameConfig;

/**
 * 3D 탈출 화면 카드 (SwingClientUi 의 ESCAPE 카드). JFXPanel(3D, EscapeView) 위에 채팅 입력 칸을 겹쳐 둔다.
 *
 * 키 (SwingClientUi 의 KeyEventDispatcher 가 handleKey 로 넘긴다 → 포커스가 어디 있든 먹는다)
 *   WASD 이동 · Shift 달리기 · Space 점프 · E 줍기/열기 · Tab(누르는 동안) 큰 지도 · Enter 채팅(머리 위 말풍선)
 *   1 "여기!" · 2 "기다려!" · Esc 마우스 풀기(채팅 중이면 채팅 닫기) · [ ] 마우스 감도 · ← → 키로 돌기 · M 소리 · F3 fps/좌표
 *   F4 마우스 방식 바꾸기 (가운데 고정 ↔ 가장자리 회전)
 * 마우스: 화면을 클릭하면 잡기(MouseLook: JavaFX Robot 으로 가운데 되돌림, 안 되면 가장자리 회전). 창이 비활성이 되면 풀린다.
 *         잡힌 뒤 좌클릭 = 팔 휘두르기 (0.3초 간격).
 *
 * 왜 채팅만 Swing JTextField 인가? 한글 입력기(IME)를 JFXPanel 안 JavaFX 입력칸보다 Swing 이 안정적으로 받는다.
 * JFXPanel 은 가벼운(lightweight) 부품이라 그 위에 JTextField 를 겹칠 수 있다 (isOptimizedDrawingEnabled = false).
 *
 * 담당: 허윤(화면·조작)
 */
public class EscapePanel extends JPanel {

    /** Swing 쪽에 실제로 그려진 장수 (JavaFX 가 그린 그림을 받아 창에 붙인 횟수) */
    private final java.util.concurrent.atomic.AtomicInteger swingPaints = new java.util.concurrent.atomic.AtomicInteger();
    private final JFXPanel fx = new JFXPanel() {
        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            swingPaints.incrementAndGet();
        }
    };
    private final EscapeView view = new EscapeView(fx);
    private final JTextField chatField = UiStyle.field("", 30);
    private final MouseLook look;
    private final UserActions actions;
    private final SoundManager sound;
    private EscapeGame game;
    private boolean active;
    private boolean testMode;
    private final Set<Integer> held = new HashSet<>();
    /** 테스트 모드에서 F 키를 받을 곳 (F6~F10) */
    private IntConsumer testKeys;
    /** ← → 로 돌기 (DRAG 모드에서도 쉽게) */
    private final Timer arrowTurn;

    public EscapePanel(UserActions actions, SoundManager sound) {
        super(null);
        this.actions = actions;
        this.sound = sound;
        setBackground(Color.BLACK);
        setOpaque(true);
        setFocusable(true);
        WorldAssets.prepare(); // 맵 굽기를 미리 (1초 남짓, 배경 스레드)
        mommy.client.fps.model.Characters.preloadAsync(); // 캐릭터 3D 모델도 미리

        chatField.setVisible(false);
        chatField.setFont(UiFonts.plain(15));
        chatField.addActionListener(e -> sendChat());
        chatField.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        chatField.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                closeChat();
            }
        });
        add(chatField); // 먼저 넣은 부품이 위에 그려진다
        add(fx);

        look = new MouseLook(fx, (dyaw, dpitch) -> {
            if (game != null) game.addLook(dyaw, dpitch);
        });
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                look.moved(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                look.moved(e);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!active) return;
                if (chatField.isVisible()) closeChat();
                if (!look.isCaptured()) {
                    look.capture();
                    view.setMouseState(look.isCaptured(), look.mode());
                } else if (SwingUtilities.isLeftMouseButton(e) && game != null) {
                    game.requestSwing(); // 마우스가 잡힌 뒤 좌클릭 = 팔 휘두르기
                }
                requestFocusInWindow();
            }
        };
        look.setOnModeChange(() -> {
            view.setMouseState(look.isCaptured(), look.mode());
            view.addNotice("마우스를 가운데로 붙잡을 수 없어서, 화면 가장자리에 커서를 대면 계속 돌게 했어요");
        });
        fx.addMouseListener(mouse);
        fx.addMouseMotionListener(mouse);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                doLayout();
            }
        });
        arrowTurn = new Timer(16, e -> {
            if (game == null || chatField.isVisible()) return;
            look.edgeTick(0.016); // 가장자리 회전 모드일 때만 동작
            double d = 0;
            if (held.contains(KeyEvent.VK_LEFT)) d -= 2.4;
            if (held.contains(KeyEvent.VK_RIGHT)) d += 2.4;
            double p = 0;
            if (held.contains(KeyEvent.VK_UP)) p += 1.6;
            if (held.contains(KeyEvent.VK_DOWN)) p -= 1.6;
            if (d != 0 || p != 0) game.addLook(d, p);
        });
    }

    @Override
    public boolean isOptimizedDrawingEnabled() {
        return false; // 채팅 칸이 3D 위에 겹친다
    }

    @Override
    public void doLayout() {
        int w = getWidth(), h = getHeight();
        fx.setBounds(0, 0, w, h);
        int fw = Math.min(460, w - 32);
        chatField.setBounds(16, h - 92, fw, 36);
    }

    // ==================================================================
    // 시작·끝 (EDT)
    // ==================================================================

    /** 탈출 화면 시작 */
    public void start(EscapeGame g, boolean test) {
        this.game = g;
        this.testMode = test;
        active = true;
        held.clear();
        g.setSoundSink((name, strength, volume, pan) -> {
            if (sound != null) sound.playGame(name, strength, volume, pan);
        });
        view.start(g, sound, test);
        view.setMouseState(false, look.mode());
        arrowTurn.start();
        requestFocusInWindow();
    }

    /** 화면을 떠남 (컷신·대기실로) */
    public void stop() {
        if (!active) return;
        active = false;
        closeChat();
        look.release();
        held.clear();
        if (game != null) game.setMoveKeys(false, false, false, false, false);
        arrowTurn.stop();
        view.stop();
    }

    public boolean isActive() {
        return active;
    }

    public void addNotice(String text) {
        view.addNotice(text);
    }

    public void addChat(String nickname, String text, boolean mine) {
        view.addChat(nickname, text, mine);
    }

    /** 창이 비활성이 되면 마우스를 놓고 키를 뗀 것으로 */
    public void windowDeactivated() {
        look.release();
        view.setMouseState(false, look.mode());
        view.setBigMap(false);
        held.clear();
        pushMoveKeys();
    }

    public void setTestKeys(IntConsumer keys) {
        this.testKeys = keys;
    }

    /** 화면 PNG 저장 (개발용) */
    public void snapshot(File file, Runnable done) {
        view.snapshot(file, done);
    }

    EscapeView view() {
        return view;
    }

    /** 개발용: 클릭 없이 마우스 잡기 (확인 모드) */
    void captureForTest() {
        look.capture();
        view.setMouseState(look.isCaptured(), look.mode());
    }

    MouseLook mouseLook() {
        return look;
    }

    java.awt.Component lookArea() {
        return fx;
    }

    /** 지금까지 Swing 에 그려진 장수를 꺼내고 0 으로 (초당 장수 재기용) */
    int takeSwingPaints() {
        return swingPaints.getAndSet(0);
    }

    // ==================================================================
    // 키
    // ==================================================================

    /** 키 하나 처리. 이 화면이 쓴 키면 true */
    public boolean handleKey(KeyEvent e) {
        if (!active || game == null) return false;
        int code = e.getKeyCode();
        if (chatField.isVisible()) {
            if (e.getID() == KeyEvent.KEY_PRESSED && code == KeyEvent.VK_ESCAPE) {
                closeChat();
                return true;
            }
            return false; // 글자는 입력칸으로
        }
        if (e.getID() == KeyEvent.KEY_RELEASED) {
            held.remove(code);
            pushMoveKeys();
            if (code == KeyEvent.VK_TAB) view.setBigMap(false);
            return isGameKey(code);
        }
        if (e.getID() != KeyEvent.KEY_PRESSED) return false;
        boolean repeat = !held.add(code);
        pushMoveKeys();
        switch (code) {
            case KeyEvent.VK_E -> {
                if (!repeat) game.requestInteract();
                return true;
            }
            case KeyEvent.VK_SPACE -> {
                game.requestJump(); // 누르고 있으면 착지할 때마다 다시 뛴다
                return true;
            }
            case KeyEvent.VK_TAB -> {
                if (!repeat) view.setBigMap(true);
                return true;
            }
            case KeyEvent.VK_ENTER -> {
                openChat();
                return true;
            }
            case KeyEvent.VK_ESCAPE -> {
                look.release();
                view.setMouseState(false, look.mode());
                return true;
            }
            case KeyEvent.VK_1, KeyEvent.VK_NUMPAD1 -> {
                if (!repeat) actions.sendChat("여기!");
                return true;
            }
            case KeyEvent.VK_2, KeyEvent.VK_NUMPAD2 -> {
                if (!repeat) actions.sendChat("기다려!");
                return true;
            }
            case KeyEvent.VK_OPEN_BRACKET, KeyEvent.VK_CLOSE_BRACKET -> {
                if (!repeat) {
                    look.setSensitivity(look.sensitivity() * (code == KeyEvent.VK_CLOSE_BRACKET ? 1.2 : 1 / 1.2));
                    view.addNotice(String.format("마우스 감도 %.2f", look.sensitivity() / MouseLook.DEFAULT_SENSITIVITY));
                }
                return true;
            }
            case KeyEvent.VK_M -> {
                if (!repeat && sound != null) view.addNotice(sound.toggleMute() ? "소리를 껐다" : "소리를 켰다");
                return true;
            }
            case KeyEvent.VK_F3 -> {
                if (!repeat) view.toggleDebug();
                return true;
            }
            case KeyEvent.VK_F4 -> {
                if (!repeat) {
                    look.toggleMode();
                    view.setMouseState(look.isCaptured(), look.mode());
                    view.addNotice(look.mode() == MouseLook.Mode.EDGE
                            ? "마우스: 가장자리 회전 (커서를 화면 끝에 대면 계속 돈다)" : "마우스: 가운데 고정 (오버워치처럼)");
                }
                return true;
            }
            default -> {
                if (testMode && testKeys != null && code >= KeyEvent.VK_F5 && code <= KeyEvent.VK_F12) {
                    if (!repeat) testKeys.accept(code);
                    return true;
                }
                return isGameKey(code);
            }
        }
    }

    private static boolean isGameKey(int code) {
        return switch (code) {
            case KeyEvent.VK_W, KeyEvent.VK_A, KeyEvent.VK_S, KeyEvent.VK_D, KeyEvent.VK_SHIFT,
                 KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_SPACE, KeyEvent.VK_TAB -> true;
            default -> false;
        };
    }

    private void pushMoveKeys() {
        if (game == null) return;
        game.setMoveKeys(held.contains(KeyEvent.VK_W), held.contains(KeyEvent.VK_S), held.contains(KeyEvent.VK_A),
                held.contains(KeyEvent.VK_D), held.contains(KeyEvent.VK_SHIFT));
    }

    // ==================================================================
    // 채팅
    // ==================================================================

    private void openChat() {
        held.clear();
        pushMoveKeys();
        view.setBigMap(false);
        look.release();
        view.setMouseState(false, look.mode());
        chatField.setText("");
        chatField.setVisible(true);
        doLayout();
        chatField.requestFocusInWindow();
        repaint();
    }

    private void closeChat() {
        if (!chatField.isVisible()) return;
        chatField.setVisible(false);
        requestFocusInWindow();
        repaint();
    }

    private void sendChat() {
        String text = chatField.getText().trim();
        if (!text.isEmpty()) {
            if (text.length() > GameConfig.CHAT_MAX) text = text.substring(0, GameConfig.CHAT_MAX);
            actions.sendChat(text);
        }
        closeChat();
        // 채팅을 보내고 나면 바로 다시 둘러볼 수 있게
        SwingUtilities.invokeLater(() -> {
            if (active && fx.isShowing()) {
                look.capture();
                view.setMouseState(look.isCaptured(), look.mode());
            }
        });
    }
}
