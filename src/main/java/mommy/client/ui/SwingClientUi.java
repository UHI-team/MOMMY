package mommy.client.ui;

import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import mommy.client.api.ClientUi;
import mommy.client.api.ClimbGame;
import mommy.client.api.OpponentView;
import mommy.client.api.UserActions;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 클라이언트 화면 전체 (ClientUi 구현). 창 하나(JFrame)에 CardLayout 으로 화면 다섯 개를 겹쳐 두고
 * 컨트롤러가 부르는 메서드에 따라 보이는 화면(카드)만 바꾼다.
 *
 *   접속(CONNECT) ─로그인 성공→ 로비(LOBBY) ─방 입장→ 대기실(ROOM)
 *        ▲                                              │ 두 명 준비
 *        └──── 연결 끊김 ────                            ▼
 *                               대기실 ◀─게임 끝─ 컷신(CUTSCENE) ⇄ 등반(CLIMB)
 *
 * 오류·알림은 모달 대화상자 대신 화면 안 토스트로 보여 준다(자동 테스트가 멈추지 않게).
 * 등반 화면에서는 GamePanel 이 알림을 직접 그리고, 다른 화면에서는 glassPane 의 ToastOverlay 가 그린다.
 *
 * 키 입력: KeyEventDispatcher 를 하나 걸어 두고, 등반 화면이 보일 때만 GamePanel.handleKey 로 넘긴다.
 * 그래서 포커스가 어느 부품에 있든 E·F·1·2·Enter·M 이 먹는다.
 *
 * 모든 메서드는 EDT 에서 불린다.
 *
 * 담당: 연출·UI팀
 */
public class SwingClientUi implements ClientUi {

    static final String CONNECT = "connect";
    static final String LOBBY = "lobby";
    static final String ROOM = "room";
    static final String CUTSCENE = "cutscene";
    static final String CLIMB = "climb";

    private JFrame frame;
    private final CardLayout cards = new CardLayout();
    private JPanel root;
    private volatile String current = CONNECT; // 게임 루프 스레드(playGameSound)도 읽는다

    private SoundManager sound;
    private ToastOverlay toast;
    private ConnectPanel connectPanel;
    private LobbyPanel lobbyPanel;
    private RoomPanel roomPanel;
    private CutscenePanel cutscenePanel;
    private GamePanel gamePanel;

    @Override
    public void init(UserActions actions, String defaultHost, int defaultPort, String defaultNickname) {
        UiStyle.installDefaults();
        sound = new SoundManager();

        connectPanel = new ConnectPanel(actions, defaultHost, defaultPort, defaultNickname);
        lobbyPanel = new LobbyPanel(actions);
        roomPanel = new RoomPanel(actions);
        cutscenePanel = new CutscenePanel(actions, sound, true);
        gamePanel = new GamePanel(actions, sound);

        root = new JPanel(cards);
        root.add(connectPanel, CONNECT);
        root.add(lobbyPanel, LOBBY);
        root.add(roomPanel, ROOM);
        root.add(cutscenePanel, CUTSCENE);
        root.add(gamePanel, CLIMB);

        frame = new JFrame("MOMMY");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                actions.quit();
            }
        });
        frame.setContentPane(root);
        toast = new ToastOverlay();
        frame.setGlassPane(toast);
        frame.setMinimumSize(new Dimension(800, 600));
        frame.setSize(1024, 720);
        frame.setLocationRelativeTo(null);
        installKeyDispatcher();

        showCard(CONNECT, "접속");
        frame.setVisible(true);
    }

    /** 등반 화면이 보일 때 창 안의 모든 키 입력을 GamePanel 에 먼저 보여 준다 */
    private void installKeyDispatcher() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (!CLIMB.equals(current) || frame == null) return false;
            Component src = e.getComponent();
            Window w = src instanceof Window win ? win : (src != null ? SwingUtilities.getWindowAncestor(src) : null);
            if (w != frame) return false;
            if (e.getID() != KeyEvent.KEY_PRESSED && e.getID() != KeyEvent.KEY_RELEASED) return false;
            return gamePanel.handleKey(e);
        });
    }

    @Override
    public Window getWindow() {
        return frame;
    }

    /** 보이는 화면 바꾸기 (등반·컷신에서 나가면 정리) */
    private void showCard(String name, String title) {
        if (!CLIMB.equals(name) && gamePanel != null) gamePanel.stop();
        if (!CUTSCENE.equals(name) && cutscenePanel != null) cutscenePanel.stop();
        current = name;
        cards.show(root, name);
        if (frame != null) frame.setTitle("MOMMY - " + title);
    }

    /** 지금 보이는 화면 이름 (테스트·디버그용) */
    String currentCard() {
        return current;
    }

    // ------------------------------------------------------------------
    // 로비 쪽
    // ------------------------------------------------------------------

    @Override
    public void showConnectScreen(String message) {
        gamePanel.resetForNewGame();
        connectPanel.reset(message);
        showCard(CONNECT, "접속");
    }

    @Override
    public void showLobby(int myPlayerId, String myNickname) {
        gamePanel.resetForNewGame();
        lobbyPanel.setMe(myNickname);
        showCard(LOBBY, "로비");
    }

    @Override
    public void updateRoomList(List<RoomSummary> rooms) {
        lobbyPanel.setRooms(rooms);
    }

    @Override
    public void showRoom(RoomState room, int myPlayerId) {
        if (!ROOM.equals(current)) gamePanel.resetForNewGame();
        roomPanel.update(room, myPlayerId);
        showCard(ROOM, "대기실");
    }

    // ------------------------------------------------------------------
    // 컷신·등반
    // ------------------------------------------------------------------

    @Override
    public void playCutscene(SceneId scene, Role myRole) {
        showCard(CUTSCENE, "컷신");
        cutscenePanel.play(scene, myRole);
    }

    @Override
    public void updateSceneProgress(SceneId scene, int done, int total) {
        cutscenePanel.updateProgress(scene, done, total);
    }

    @Override
    public void showClimb(ClimbGame game, OpponentView opponent, String myNickname, Role myRole) {
        showCard(CLIMB, "등반");
        gamePanel.start(game, opponent, myNickname, myRole);
    }

    @Override
    public void showNotice(String text) {
        if (CLIMB.equals(current)) gamePanel.addNotice(text, false);
        else toast.show(text, false);
    }

    @Override
    public void showError(String message) {
        if (CLIMB.equals(current)) gamePanel.addNotice(message, true);
        else toast.show(message, true);
    }

    @Override
    public void showHelpRequest(String fromNickname) {
        if (CLIMB.equals(current)) gamePanel.showHelpRequest(fromNickname);
    }

    @Override
    public void showThreat(String kind, double x, double y, int durationMs) {
        if (CLIMB.equals(current)) gamePanel.showThreat(kind, x, y, durationMs);
    }

    @Override
    public void showChat(String nickname, String text) {
        if (CLIMB.equals(current)) gamePanel.addChat(nickname, text);
        else toast.show(nickname + ": " + text, false);
    }

    @Override
    public void showClear(long elapsedMs) {
        if (CLIMB.equals(current)) gamePanel.showClear(elapsedMs);
        else toast.show("CLEAR! 걸린 시간 " + HudPainter.clock(elapsedMs), false);
    }

    @Override
    public void playGameSound(String name, double strength) {
        // 등반 화면에서만 (컷신·대기실에서 늦게 온 신호는 무시). SoundManager 는 큐에 넣고 바로 돌아온다
        if (sound != null && CLIMB.equals(current)) sound.playGame(name, strength);
    }

    @Override
    public void showPlayerLeft(String nickname) {
        // 게임 중이었으면 컨트롤러가 곧 대기실을 띄우므로, 화면이 바뀌어도 남는 토스트로 보여 준다
        toast.show(nickname + " 님이 나갔습니다.", true);
    }
}
