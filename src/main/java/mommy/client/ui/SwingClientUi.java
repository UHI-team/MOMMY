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
 * 그래서 포커스가 어느 부품에 있든 E·F·1·2·Enter·M·Space(인형 연타) 가 먹는다.
 *
 * 12주차: 인형 추격·연타·게임오버·리스폰은 모두 등반 화면(GamePanel) 위에 그린다.
 * 인형이 누구를 쫓는지는 로비·대기실에서 받은 내 플레이어 번호와 DOLL 의 쫓는 playerId 를 비교해 정한다.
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
    /** 3D 탈출 (3D 팀) */
    static final String ESCAPE = "escape";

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
    /** 3D 탈출 화면 (JFXPanel 안 JavaFX 3D) */
    private mommy.client.fps.EscapePanel escapePanel;
    private String myNickname = "";
    /** 내 플레이어 번호 (로비·대기실에서 받음). 인형이 누구를 쫓는지 가릴 때 쓴다 */
    private int myPlayerId = -1;

    @Override
    public void init(UserActions actions, String defaultHost, int defaultPort, String defaultNickname) {
        UiStyle.installDefaults();
        // --bot 으로 켠 창(같이 놀 봇)은 소리를 내지 않는다 (사람 창 음악과 겹치지 않게)
        sound = Boolean.getBoolean("mommy.bot") ? SoundManager.silent() : new SoundManager();

        connectPanel = new ConnectPanel(actions, defaultHost, defaultPort, defaultNickname);
        lobbyPanel = new LobbyPanel(actions);
        roomPanel = new RoomPanel(actions);
        cutscenePanel = new CutscenePanel(actions, sound, true);
        gamePanel = new GamePanel(actions, sound);
        try {
            escapePanel = new mommy.client.fps.EscapePanel(actions, sound);
        } catch (Throwable e) { // JavaFX 를 못 쓰는 PC: 창은 띄우고 탈출 화면만 못 씀
            System.err.println("[UI] 3D 탈출 화면을 만들 수 없습니다: " + e);
            escapePanel = null;
        }

        root = new JPanel(cards);
        root.add(connectPanel, CONNECT);
        root.add(lobbyPanel, LOBBY);
        root.add(roomPanel, ROOM);
        root.add(cutscenePanel, CUTSCENE);
        root.add(gamePanel, CLIMB);
        if (escapePanel != null) root.add(escapePanel, ESCAPE);

        frame = new JFrame("MOMMY");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                actions.quit();
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                if (escapePanel != null) escapePanel.windowDeactivated(); // 3D: 마우스 놓기·키 떼기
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
        if (Boolean.getBoolean("mommy.bot")) frame.setExtendedState(java.awt.Frame.ICONIFIED); // 봇 창은 Dock 으로
    }

    /** 등반 화면이 보일 때 창 안의 모든 키 입력을 GamePanel 에 먼저 보여 준다 */
    private void installKeyDispatcher() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (ESCAPE.equals(current) && escapePanel != null && frame != null && frame.isActive()
                    && (e.getID() == KeyEvent.KEY_PRESSED || e.getID() == KeyEvent.KEY_RELEASED)) {
                return escapePanel.handleKey(e); // 3D 탈출 화면
            }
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
        if (!ESCAPE.equals(name) && escapePanel != null) escapePanel.stop();
        current = name;
        cards.show(root, name);
        if (frame != null) frame.setTitle("MOMMY - " + title);
        // 배경음악: 접속·로비·대기실은 lobby.wav (없으면 조용히), 컷신은 영상 소리만, 등반은 GamePanel 이 구간마다 고른다
        if (sound != null) {
            if (CONNECT.equals(name) || LOBBY.equals(name) || ROOM.equals(name)) sound.music(null, "lobby");
            else if (CUTSCENE.equals(name)) sound.stopMusic();
        }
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
        roomPanel.leftRoom();
        connectPanel.reset(message);
        showCard(CONNECT, "접속");
    }

    @Override
    public void showLobby(int myPlayerId, String myNickname) {
        this.myPlayerId = myPlayerId;
        gamePanel.resetForNewGame();
        roomPanel.leftRoom(); // 방을 나왔으니 대기실 채팅 기록을 비운다
        lobbyPanel.setMe(myNickname);
        showCard(LOBBY, "로비");
    }

    @Override
    public void updateRoomList(List<RoomSummary> rooms) {
        lobbyPanel.setRooms(rooms);
    }

    @Override
    public void showRoom(RoomState room, int myPlayerId) {
        this.myPlayerId = myPlayerId;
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
    public void showEscape(mommy.client.fps.EscapeGame game, String myNickname, Role myRole) {
        this.myNickname = myNickname != null ? myNickname : "";
        if (escapePanel == null) {
            toast.show("이 PC 에서는 3D 탈출 화면(JavaFX)을 띄울 수 없습니다", true);
            return;
        }
        showCard(ESCAPE, "탈출");
        escapePanel.start(game, false);
    }

    @Override
    public void showClimb(ClimbGame game, OpponentView opponent, String myNickname, Role myRole) {
        showCard(CLIMB, "등반");
        gamePanel.start(game, opponent, myNickname, myRole);
    }

    @Override
    public void showRace(ClimbGame game, mommy.client.api.RaceView race, String myNickname, Role look) {
        showCard(CLIMB, "경쟁");
        gamePanel.startRace(game, race, myNickname, look);
    }

    @Override
    public void showRaceLine(String text) {
        if (CLIMB.equals(current)) gamePanel.addSystemLine(text);
        else toast.show(text, false);
    }

    @Override
    public void showNotice(String text) {
        if (ESCAPE.equals(current) && escapePanel != null) escapePanel.addNotice(text);
        else if (CLIMB.equals(current)) gamePanel.addNotice(text, false);
        else toast.show(text, false);
    }

    @Override
    public void showError(String message) {
        if (ESCAPE.equals(current) && escapePanel != null) escapePanel.addNotice(message);
        else if (CLIMB.equals(current)) gamePanel.addNotice(message, true);
        else toast.show(message, true);
    }

    @Override
    public void showHelpState(boolean meHelper, boolean meTarget, String state, String reason) {
        if (CLIMB.equals(current)) gamePanel.setHelpState(meHelper, meTarget, state, reason);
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
        if (ESCAPE.equals(current) && escapePanel != null) escapePanel.addChat(nickname, text, nickname != null && nickname.equals(myNickname)); // 상대 말은 머리 위 말풍선
        else if (CLIMB.equals(current)) gamePanel.addChat(nickname, text);
        else if (ROOM.equals(current)) roomPanel.addChat(nickname, text); // 대기실: 카드 아래 채팅 칸에 쌓는다
        else toast.show(nickname + ": " + text, false);
    }

    @Override
    public void showClear(long elapsedMs) {
        if (CLIMB.equals(current)) gamePanel.showClear(elapsedMs);
        else toast.show("탈출! 걸린 시간 " + HudPainter.clock(elapsedMs), false); // 대개편: CLEAR 는 3D 탈출을 마친 때 온다
    }

    @Override
    public void showSummit(mommy.client.api.SummitState summit) {
        gamePanel.setSummit(summit); // 대개편: 정상의 큰 망치 (그림은 GamePanel·SummitArt)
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

    // ------------------------------------------------------------------
    // 12주차: 박사의 인형·연타·게임오버 (그림은 모두 등반 화면 GamePanel 이 그린다)
    // ------------------------------------------------------------------

    @Override
    public void updateDoll(int dollId, String kind, double x, double y, int targetPlayerId) {
        // 등반 화면이 아니면 GamePanel 이 무시한다 (돌아오면 서버가 다시 보내 줌)
        gamePanel.updateDoll(dollId, kind, x, y, targetPlayerId == myPlayerId);
    }

    @Override
    public void setDollMode(int dollId, String mode) {
        gamePanel.setDollMode(dollId, mode);
    }

    @Override
    public void removeDoll(int dollId, String reason) {
        gamePanel.removeDoll(dollId, reason);
    }

    @Override
    public void showMash(String targetNickname, boolean targetIsMe, int required, int durationMs) {
        if (CLIMB.equals(current)) gamePanel.showMash(targetNickname, targetIsMe, required, durationMs);
    }

    @Override
    public void updateMash(int count, int required) {
        gamePanel.updateMash(count, required);
    }

    @Override
    public void endMash(boolean success) {
        gamePanel.endMash(success);
    }

    @Override
    public void showFallGameOver(String fallenNickname, int respawnCheckpoint) {
        if (CLIMB.equals(current)) {
            gamePanel.showFallGameOver(fallenNickname, respawnCheckpoint);
        } else {
            toast.show("게임오버 — " + GameOverOverlay.placeText(respawnCheckpoint) + " 다시", true);
        }
    }

    @Override
    public void showRespawn(int checkpointIndex) {
        // PUSHED 컷신 중이면 등반 화면이 다시 보일 때 안내가 나온다
        gamePanel.showRespawn(checkpointIndex);
    }

    /** 테스트용 */
    GamePanel gamePanel() {
        return gamePanel;
    }
}
