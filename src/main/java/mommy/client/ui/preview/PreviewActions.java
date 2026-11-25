package mommy.client.ui.preview;

import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import mommy.client.api.ClientUi;
import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.client.api.OpponentView;
import mommy.client.api.UserActions;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.SceneId;

/**
 * 미리보기용 가짜 컨트롤러. 서버 없이 화면 흐름 전체를 눌러 볼 수 있게
 * 서버가 했을 법한 응답을 흉내 낸다.
 *   접속 → 로비 → 방 만들기(상대 "이성수"가 1.5초 뒤 들어와 아빠를 고름) → 준비 → 컷신 3개 → 등반
 *   → 체크포인트마다 기억 조각 컷신 → 정상 → CLEAR → 엔딩·에필로그 → 대기실
 * 진짜 게임에서는 팀장의 ClientController 가 이 역할을 한다.
 *
 * 담당: 연출·UI팀
 */
public class PreviewActions implements UserActions, ClimbListener {

    private static final int ME = 1, OTHER = 2;
    private static final String OTHER_NICK = "이성수";

    private ClientUi ui;
    private final PreviewClimbGame game = new PreviewClimbGame();
    private String myNick = "허윤";
    private String roomName = "";
    private Role myRole;
    private Role otherRole;
    private boolean myReady;
    private boolean otherJoined;
    private SceneId currentScene;
    private boolean inGame;
    private long climbStart;

    /** 상대 캐릭터: 내 근처에서 천천히 흔들리며 따라온다 */
    private final OpponentView opponent = PreviewData.opponent(OTHER_NICK, Role.DAD, this::opponentState);

    public PreviewActions() {
        game.setListener(this);
    }

    public void attach(ClientUi ui) {
        this.ui = ui;
    }

    public PreviewClimbGame game() {
        return game;
    }

    public OpponentView opponent() {
        return opponent;
    }

    private PlayerState opponentState() {
        PlayerState me = game.getLocalState();
        if (me == null) return null;
        double t = System.currentTimeMillis() / 1000.0;
        // 새 조작은 몸이 돌지 않는다(bodyAngle 0). 속도도 같이 넣어 상대 애니메이션(휘날림)이 보이게
        return new PlayerState(me.x() + 3.5 + Math.sin(t * 0.7) * 0.8, me.y() + 2.5 + Math.sin(t * 0.4),
                0, 2.3 + Math.sin(t * 1.3) * 0.5, 1.6, Math.cos(t * 0.7) * 0.56, Math.cos(t * 0.4) * 0.4);
    }

    // ------------------------------------------------------------------
    // UserActions
    // ------------------------------------------------------------------

    @Override
    public void connect(String host, int port, String nickname) {
        myNick = nickname;
        later(500, () -> {
            ui.showLobby(ME, myNick);
            ui.updateRoomList(PreviewData.rooms());
        });
    }

    @Override
    public void refreshRooms() {
        ui.updateRoomList(PreviewData.rooms());
        ui.showNotice("방 목록을 새로 받았습니다");
    }

    @Override
    public void createRoom(String name) {
        roomName = (name == null || name.isBlank()) ? myNick + "의 방" : name;
        enterRoom(false);
        later(1500, () -> {
            otherJoined = true;
            sendRoom();
            ui.showNotice(OTHER_NICK + " 님이 들어왔습니다");
        });
        later(2600, () -> {
            otherRole = myRole == Role.DAD ? Role.MOM : Role.DAD;
            sendRoom();
        });
    }

    @Override
    public void joinRoom(int roomId) {
        roomName = "허윤의 방";
        otherJoined = true;
        otherRole = Role.DAD;
        enterRoom(true);
    }

    private void enterRoom(boolean withOther) {
        myRole = null;
        myReady = false;
        otherJoined = withOther;
        if (!withOther) otherRole = null;
        sendRoom();
    }

    @Override
    public void leaveRoom() {
        inGame = false;
        game.shutdown();
        ui.showLobby(ME, myNick);
        ui.updateRoomList(PreviewData.rooms());
    }

    @Override
    public void selectRole(Role role) {
        if (role == otherRole) {
            ui.showError("상대가 이미 고른 역할입니다 (ROLE_TAKEN)");
            return;
        }
        myRole = role;
        myReady = false;
        sendRoom();
    }

    @Override
    public void setReady(boolean ready) {
        if (myRole == null) {
            ui.showError("역할을 먼저 고르세요 (ROLE_REQUIRED)");
            return;
        }
        myReady = ready;
        sendRoom();
        if (ready && otherJoined) later(1000, this::startGame);
    }

    private void startGame() {
        if (!myReady || inGame) return;
        inGame = true;
        game.setup(myRole);
        play(SceneId.PROLOGUE);
    }

    @Override
    public void cutsceneFinished(SceneId scene) {
        if (scene != currentScene) return;
        ui.updateSceneProgress(scene, 1, 2);
        later(1500, () -> {
            ui.updateSceneProgress(scene, 2, 2);
            switch (scene) {
                case PROLOGUE -> play(SceneId.PIZZERIA);
                case PIZZERIA -> play(SceneId.FALL);
                case FALL -> {
                    climbStart = System.currentTimeMillis();
                    climb();
                }
                case STORY_1, STORY_2, STORY_3 -> climb();
                case ENDING -> play(SceneId.EPILOGUE);
                case EPILOGUE -> {
                    inGame = false;
                    myReady = false;
                    game.shutdown();
                    sendRoom();
                }
            }
        });
    }

    private void play(SceneId scene) {
        currentScene = scene;
        game.pause();
        ui.playCutscene(scene, myRole);
    }

    private void climb() {
        currentScene = null;
        ui.showClimb(game, opponent, myNick, myRole);
        game.resume();
    }

    @Override
    public void requestHelp() {
        later(700, () -> ui.showNotice(OTHER_NICK + "은(는) 지금 위에 있어서 잡을 수 없다 (미리보기)"));
    }

    @Override
    public void acceptHelp() {
        PlayerState o = opponentState();
        if (o != null) game.teleport(o.x(), o.y() + GameConfig.HELP_LIFT_OFFSET_Y);
        ui.showNotice(OTHER_NICK + "이(가) 끌어올려 주었다");
    }

    @Override
    public void sendChat(String text) {
        ui.showChat(myNick, text);
        if ("여기!".equals(text)) later(900, () -> ui.showChat(OTHER_NICK, "어디? 등불 쪽?"));
    }

    @Override
    public void quit() {
        System.exit(0);
    }

    // ------------------------------------------------------------------
    // ClimbListener (게임 스레드 → EDT 로 넘김)
    // ------------------------------------------------------------------

    @Override
    public void onCheckpointReached(int index) {
        SwingUtilities.invokeLater(() -> {
            MapData map = game.getMap();
            MapData.Checkpoint cp = map != null ? map.checkpoint(index) : null;
            ui.showNotice("내가 " + (cp != null ? cp.label() : "체크포인트 " + index) + "에 도착했다");
            if (index == GameConfig.SUMMIT_INDEX) {
                game.pause();
                ui.showClear(System.currentTimeMillis() - climbStart);
                later(3500, () -> play(SceneId.ENDING));
            } else if (SceneId.storyFor(index) != null) {
                later(1200, () -> play(SceneId.storyFor(index)));
            }
        });
    }

    // ------------------------------------------------------------------

    private void sendRoom() {
        List<RoomState.Player> players = new ArrayList<>();
        players.add(new RoomState.Player(ME, myNick, myRole, myReady));
        if (otherJoined) players.add(new RoomState.Player(OTHER, OTHER_NICK, otherRole, otherRole != null && myReady)); // 상대는 내가 준비하면 따라 준비
        ui.showRoom(new RoomState(9, roomName, players), ME);
    }

    private static void later(int ms, Runnable r) {
        Timer t = new Timer(ms, e -> r.run());
        t.setRepeats(false);
        t.start();
    }
}
