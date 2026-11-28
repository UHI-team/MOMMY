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
 *   → 체크포인트마다 기억 조각 컷신 → 정상 → 닫힌 문(DOOR) → (3D 탈출은 미리보기에 없음) → CLEAR → 슬픈 엔딩 → 대기실
 * 12주차 흉내: 박사의 인형 추격(초당 10번 위치) → 붙잡힘 → 스페이스 연타(상대도 초당 6번쯤 같이 누름)
 *   → 성공(밀어냄) / 실패(PUSHED 컷신 → 맨 처음으로), 떨어져서 게임오버 → 3초 뒤 리스폰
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

    // ---- 12주차 흉내: 인형 추격·연타 ----
    private int nextDollId = 1;
    private int dollId = -1;
    private boolean dollChasesMe;
    private double dollX, dollY;
    private Timer dollTimer;
    private boolean mashActive;
    private int mashCount, mashRequired;
    private Timer mashTimer;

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
                case PUSHED -> {
                    game.respawnAt(0);
                    ui.showRespawn(0);
                    climb();
                }
                case DOOR -> { // 대개편: 진짜 게임은 여기서 3D 탈출. 미리보기는 탈출한 셈 치고 바로 엔딩
                    ui.showClear(System.currentTimeMillis() - climbStart);
                    later(1500, () -> play(SceneId.ENDING));
                }
                case ENDING -> {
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

    @Override
    public void mash() {
        if (!mashActive) return;
        mashCount++;
        ui.updateMash(mashCount, mashRequired);
        if (mashCount >= mashRequired) finishMash(true);
    }

    // ------------------------------------------------------------------
    // 12주차 흉내 (미리보기 조종판 버튼이 부름)
    // ------------------------------------------------------------------

    /** 박사의 인형이 쫓는 사람 8 m 아래에서 나타나 초당 10번 위치를 보낸다. 0.9 m 안에 들면 연타 시작 */
    public void startDollChase(boolean chaseMe) {
        stopDoll(null);
        PlayerState target = chaseMe ? game.getLocalState() : opponentState();
        if (target == null) return;
        dollId = nextDollId++;
        dollChasesMe = chaseMe;
        dollX = target.x() - 1.5;
        dollY = target.y() - GameConfig.DOLL_SPAWN_BELOW_M;
        int section = Math.min(GameConfig.DOLL_KINDS.length - 1, game.getReachedCheckpoint());
        String kind = GameConfig.DOLL_KINDS[section];
        double speed = GameConfig.DOLL_SPEED_BASE + GameConfig.DOLL_SPEED_PER_SECTION * section + 1.5; // 미리보기는 조금 빠르게
        dollTimer = new Timer(1000 / GameConfig.DOLL_UPDATE_HZ, e -> {
            PlayerState t = dollChasesMe ? game.getLocalState() : opponentState();
            if (t == null) return;
            double dx = t.x() - dollX, dy = t.y() - dollY, d = Math.hypot(dx, dy);
            double step = speed / GameConfig.DOLL_UPDATE_HZ;
            if (d <= GameConfig.DOLL_CATCH_RADIUS) {
                dollTimer.stop();
                startMash();
                return;
            }
            dollX += dx / d * Math.min(step, d);
            dollY += dy / d * Math.min(step, d);
            ui.updateDoll(dollId, kind, dollX, dollY, dollChasesMe ? ME : OTHER);
        });
        dollTimer.start();
        ui.updateDoll(dollId, kind, dollX, dollY, dollChasesMe ? ME : OTHER);
    }

    /** 쫓던 인형을 없앤다 (reason = PUSHED / ESCAPED / RESET, null 이면 알리지 않음) */
    public void stopDoll(String reason) {
        if (dollTimer != null) dollTimer.stop();
        dollTimer = null;
        if (dollId >= 0 && reason != null) ui.removeDoll(dollId, reason);
        if (reason != null) dollId = -1;
    }

    /** 붙잡힘 → 두 사람 합으로 연타. 상대(가짜)도 초당 6번쯤 같이 누른다 */
    public void startMash() {
        if (dollId < 0) startDollChase(true);
        if (dollTimer != null) dollTimer.stop();
        int section = Math.min(3, game.getReachedCheckpoint());
        mashRequired = GameConfig.MASH_BASE + GameConfig.MASH_PER_SECTION * section;
        mashCount = 0;
        mashActive = true;
        ui.showMash(dollChasesMe ? myNick : OTHER_NICK, dollChasesMe, mashRequired, GameConfig.MASH_DURATION_MS);
        long start = System.currentTimeMillis();
        mashTimer = new Timer(160, e -> {
            if (!mashActive) return;
            if (System.currentTimeMillis() - start > GameConfig.MASH_DURATION_MS) {
                finishMash(false);
                return;
            }
            mashCount++;
            ui.updateMash(mashCount, mashRequired);
            if (mashCount >= mashRequired) finishMash(true);
        });
        mashTimer.start();
    }

    private void finishMash(boolean success) {
        if (!mashActive) return;
        mashActive = false;
        if (mashTimer != null) mashTimer.stop();
        ui.endMash(success);
        if (success) {
            stopDoll("PUSHED");
        } else {
            later(1400, () -> {
                stopDoll("RESET");
                play(SceneId.PUSHED);
            });
        }
    }

    /** 어려운 구간에서 떨어진 것처럼: 게임오버 화면 3초 → 지금 도착한 세이브 포인트에서 리스폰 */
    public void fallGameOver() {
        int cp = Math.min(GameConfig.STORY_CHECKPOINTS, game.getReachedCheckpoint());
        stopDoll("RESET");
        game.pause();
        ui.showFallGameOver(myNick, cp);
        later(GameConfig.GAMEOVER_SCREEN_MS, () -> {
            game.respawnAt(cp);
            ui.showRespawn(cp);
            climb();
        });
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
                game.pause(); // 대개편: 진짜 게임은 정상에서 큰 망치로 항아리를 깬다 (미리보기는 바로 문으로)
                later(3500, () -> play(SceneId.DOOR));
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
