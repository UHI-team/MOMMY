package mommy.client.app;

import java.io.IOException;
import java.util.List;

import javax.swing.SwingUtilities;

import mommy.client.api.ClientUi;
import mommy.client.api.ClimbGame;
import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.client.api.NetEventListener;
import mommy.client.api.NetworkClient;
import mommy.client.api.OpponentView;
import mommy.client.api.UserActions;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 클라이언트의 "연결 담당". 네트워크·게임·화면 세 모듈을 이어 준다.
 *
 *   UI ──UserActions──▶ 컨트롤러 ──▶ NetworkClient ──▶ 서버
 *   서버 ──▶ NetworkClient ──NetEventListener(EDT)──▶ 컨트롤러 ──▶ ClientUi / ClimbGame
 *   ClimbGame ──ClimbListener(게임 스레드)──▶ 컨트롤러 ──▶ NetworkClient
 *
 * 세 모듈은 서로를 모르고 이 클래스만 셋을 다 안다. 그래서 각 팀이 따로 개발할 수 있다.
 * NetEventListener·UserActions 메서드는 모두 EDT 에서 불린다.
 *
 * 담당: 팀장
 */
public class ClientController implements UserActions, NetEventListener, ClimbListener {

    private final NetworkClient net;
    private final ClimbGame game;
    private final ClientUi ui;
    private final AutoPilot auto; // 자동 테스트용 (보통은 null)

    // ---- 접속·방 상태 (EDT 에서만 바뀜) ----
    private int myId = -1;
    private String myNickname = "";
    private RoomState room;
    private Role myRole;
    private volatile RoomState.Player opponent;

    // ---- 게임 진행 상태 ----
    private boolean inGame;
    private boolean climbing;
    private SceneId currentScene;
    private boolean sceneDoneSent;
    /** 인형 연타 중인지 (12주차) */
    private boolean mashActive;
    /** 3D 탈출 (ESCAPE) 내 쪽 상태와 진행 중인지 */
    private final mommy.client.fps.EscapeGame escape = new mommy.client.fps.EscapeGame();
    private boolean escaping;

    /** UI 가 매 프레임 부르는 상대 정보 */
    private final OpponentView opponentView = new OpponentView() {
        @Override
        public PlayerState sample() {
            return net.sampleOpponent(System.nanoTime());
        }

        @Override
        public String nickname() {
            RoomState.Player p = opponent;
            return p != null ? p.nickname() : "상대";
        }

        @Override
        public Role role() {
            RoomState.Player p = opponent;
            if (p != null && p.role() != null) return p.role();
            return myRole != null ? myRole.other() : Role.DAD;
        }
    };

    public ClientController(NetworkClient net, ClimbGame game, ClientUi ui, AutoPilot auto) {
        this.net = net;
        this.game = game;
        this.ui = ui;
        this.auto = auto;
        net.setListener(this);
        game.setListener(this);
        // 망치가 닿거나 착지할 때 게임에서 오는 소리 신호를 화면 쪽 소리로 바로 넘긴다 (게임 루프 스레드)
        game.setSoundHook((name, strength) -> ui.playGameSound(name, strength));
        // 3D 탈출: E 로 줍기·열기 요청 (JavaFX 스레드에서 불림, 송신은 스레드 안전)
        escape.setListener(new mommy.client.fps.EscapeGame.Listener() {
            @Override
            public void keyPickRequested() {
                net.sendKeyPick();
            }

            @Override
            public void doorOpenRequested() {
                net.sendDoorOpen();
            }
        });
    }

    /** 창을 띄운다 (EDT 에서 호출) */
    public void start(String host, int port, String nickname) {
        ui.init(this, host, port, nickname);
        if (auto != null) auto.attach(this, game, ui);
    }

    // ------------------------------------------------------------------
    // 조회 (AutoPilot·디버그용)
    // ------------------------------------------------------------------
    int myId() {
        return myId;
    }

    RoomState room() {
        return room;
    }

    Role myRole() {
        return myRole;
    }

    boolean isClimbing() {
        return climbing;
    }

    // ==================================================================
    // UserActions (UI → 컨트롤러, EDT)
    // ==================================================================

    @Override
    public void connect(String host, int port, String nickname) {
        uiLog("접속 " + host + ":" + port + " " + nickname);
        myNickname = nickname;
        // connect() 는 블로킹이므로 EDT 가 멈추지 않게 별도 스레드에서
        Thread t = new Thread(() -> {
            try {
                if (net.isConnected()) net.disconnect();
                net.connect(host, port);
                net.login(nickname);
            } catch (IOException e) {
                SwingUtilities.invokeLater(() ->
                        ui.showConnectScreen("접속 실패: " + host + ":" + port + " (" + e.getMessage() + ")"));
            }
        }, "connect");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void refreshRooms() {
        uiLog("새로고침");
        net.requestRoomList();
    }

    @Override
    public void createRoom(String roomName) {
        createRoom(roomName, "");
    }

    @Override
    public void createRoom(String roomName, String password) {
        String pw = Protocol.cleanPassword(password);
        uiLog("방 만들기 " + roomName + (pw.isEmpty() ? "" : " (비밀번호)"));
        String name = (roomName == null || roomName.isBlank()) ? myNickname + "의 방" : roomName;
        net.createRoom(name, pw);
    }

    @Override
    public void joinRoom(int roomId) {
        joinRoom(roomId, "");
    }

    @Override
    public void joinRoom(int roomId, String password) {
        String pw = Protocol.cleanPassword(password);
        uiLog("입장 " + roomId + (pw.isEmpty() ? "" : " (비밀번호)"));
        net.joinRoom(roomId, pw);
    }

    @Override
    public void setRoomPassword(String password) {
        String pw = Protocol.cleanPassword(password);
        uiLog(pw.isEmpty() ? "비밀번호 풀기" : "비밀번호 걸기");
        net.setRoomPassword(pw);
    }

    @Override
    public void leaveRoom() {
        net.leaveRoom();
        endGameLocally();
        room = null;
        myRole = null;
        ui.showLobby(myId, myNickname);
        net.requestRoomList();
    }

    @Override
    public void selectRole(Role role) {
        uiLog("역할 " + role);
        net.selectRole(role);
    }

    @Override
    public void setReady(boolean ready) {
        uiLog("준비 " + ready);
        net.setReady(ready);
    }

    @Override
    public void cutsceneFinished(SceneId scene) {
        // 같은 장면에 대해 한 번만 보낸다 (UI 와 자동 테스트가 둘 다 불러도 안전)
        if (scene != null && scene == currentScene && !sceneDoneSent) {
            sceneDoneSent = true;
            net.sceneDone(scene);
        }
    }

    @Override
    public void requestHelp() {
        if (!climbing) return;
        net.requestHelp();
        // 서버는 성공해도 손 내민 사람에게 답을 주지 않으므로(조건이 안 맞으면 ERROR 만 옴) 여기서 알린다
        ui.showNotice(opponentView.nickname() + "에게 손을 내밀었다");
    }

    @Override
    public void acceptHelp() {
        if (climbing) net.acceptHelp();
    }

    @Override
    public void sendChat(String text) {
        uiLog("채팅 " + text);
        if (text != null && !text.isBlank()) net.sendChat(text);
    }

    @Override
    public void mash() {
        if (mashActive) net.sendMash();
    }

    @Override
    public void quit() {
        try {
            if (net.isConnected()) {
                if (room != null) net.leaveRoom();
                net.disconnect();
            }
            game.shutdown();
        } finally {
            System.exit(0);
        }
    }

    // ==================================================================
    // NetEventListener (서버 → 컨트롤러, EDT)
    // ==================================================================

    @Override
    public void onLoginOk(int myPlayerId, String nickname) {
        myId = myPlayerId;
        myNickname = nickname;
        ui.showLobby(myId, myNickname);
        net.requestRoomList();
        if (auto != null) auto.onLobby();
    }

    @Override
    public void onLoginFail(String reason) {
        net.disconnect();
        ui.showConnectScreen("로그인 실패: " + reason);
    }

    @Override
    public void onRoomList(List<RoomSummary> rooms) {
        ui.updateRoomList(rooms);
        if (auto != null) auto.onRoomList(rooms);
    }

    @Override
    public void onRoomState(RoomState newRoom) {
        room = newRoom;
        RoomState.Player me = newRoom.find(myId);
        myRole = me != null ? me.role() : null;
        opponent = newRoom.opponentOf(myId);
        if (!inGame) {
            ui.showRoom(newRoom, myId);
            if (auto != null) auto.onRoomState(newRoom);
        }
    }

    @Override
    public void onGameStart(int roomId) {
        inGame = true;
        climbing = false;
        if (room != null) {
            RoomState.Player me = room.find(myId);
            if (me != null) myRole = me.role();
            opponent = room.opponentOf(myId);
        }
        if (myRole == null) myRole = Role.MOM; // 서버가 막지만 혹시 몰라서
        net.clearOpponent();
        game.setup(myRole);
    }

    @Override
    public void onScenePlay(SceneId scene) {
        currentScene = scene;
        sceneDoneSent = false;
        stopEscape(); // 탈출 끝 → ENDING 컷신
        if (climbing) {
            climbing = false;
            game.pause();
            net.stopStateStream();
        }
        ui.playCutscene(scene, myRole);
        if (auto != null) auto.onScenePlay(scene);
    }

    @Override
    public void onSceneProgress(SceneId scene, int done, int total) {
        ui.updateSceneProgress(scene, done, total);
    }

    @Override
    public void onClimbStart() {
        currentScene = null;
        climbing = true;
        ui.showClimb(game, opponentView, myNickname, myRole);
        game.resume();
        net.startStateStream(game::getLocalState);
        if (auto != null) auto.onClimbStart();
    }

    @Override
    public void onCheckpoint(int playerId, int index) {
        String who = (playerId == myId) ? "내가" : opponentView.nickname() + "(" + opponentView.role().label() + ")이(가)";
        ui.showNotice(who + " " + checkpointLabel(index) + "에 도착했다");
    }

    @Override
    public void onClear(long elapsedMs) {
        climbing = false;
        game.pause();
        net.stopStateStream();
        ui.showClear(elapsedMs);
    }

    @Override
    public void onGameOver() {
        endGameLocally();
        if (room != null) ui.showRoom(room, myId); // 곧 서버가 새 ROOM_STATE 를 보낸다
    }

    @Override
    public void onHelpRequest(int fromPlayerId, String fromNickname) {
        if (climbing) ui.showHelpRequest(fromNickname);
    }

    /** 12주차 후반: 망치 내밀어 끌어올리기 (OFFER → HOLD → NONE) */
    @Override
    public void onHelpState(int helperId, int targetId, String state, String reason) {
        if (!inGame) return;
        boolean meHelper = helperId == myId, meTarget = targetId == myId;
        switch (state) {
            case Protocol.HELP_OFFER -> {
                game.setHelpReach(meHelper ? GameConfig.HELP_REACH_SCALE : 1, false); // 내 망치가 길게 닿는다
                game.setHangAnchor(null);
            }
            case Protocol.HELP_HOLD -> {
                if (meHelper) game.setHelpReach(GameConfig.HELP_REACH_SCALE, true); // 누가 매달려 무겁다
                if (meTarget) game.setHangAnchor(this::hangAnchor);                // 상대 망치 머리에 매달려 따라감
            }
            default -> {
                game.setHelpReach(1, false);
                game.setHangAnchor(null);
            }
        }
        ui.showHelpState(meHelper, meTarget, state, reason);
    }

    /** 매달린 내 몸 기준점이 가야 할 곳 (m): 상대 망치 머리에 손(망치 쥔 점)을 댄 자리. 게임 루프 스레드에서 불림 */
    private double[] hangAnchor() {
        PlayerState o = net.sampleOpponent(System.nanoTime());
        if (o == null) return null;
        return new double[]{o.hammerHeadX(), o.hammerHeadY() - GameConfig.HAMMER_PIVOT_DY - 0.05};
    }

    @Override
    public void onHelpResult(int targetPlayerId, boolean ok, double x, double y, String reason) {
        if (!ok) {
            ui.showNotice("끌어올리기 실패: " + reason);
            return;
        }
        if (targetPlayerId == myId) {
            game.teleport(x, y);
            ui.showNotice(opponentView.nickname() + "이(가) 끌어올려 주었다");
        } else {
            ui.showNotice(opponentView.nickname() + "을(를) 끌어올렸다");
        }
    }

    @Override
    public void onThreat(String kind, double x, double y, int durationMs) {
        if (inGame) ui.showThreat(kind, x, y, durationMs);
    }

    @Override
    public void onChat(int playerId, String nickname, String text) {
        ui.showChat(nickname, text);
    }

    @Override
    public void onPlayerLeft(int playerId, String nickname) {
        if (playerId == myId) return;
        boolean wasInGame = inGame;
        endGameLocally();
        opponent = null;
        ui.showPlayerLeft(nickname);
        if (wasInGame && room != null) ui.showRoom(room, myId); // 곧 서버가 새 ROOM_STATE 를 보낸다
    }

    // ---------------- 12주차: 협동 장치·박사의 인형·게임오버 ----------------

    @Override
    public void onDeviceState(String deviceId, boolean on) {
        game.setDeviceState(deviceId, on); // 다음 틱부터 문·승강판·다리 충돌 모양이 바뀐다
        // 장치 소리 (12주차): 상태가 정말 바뀔 때만 (CLIMB_START 직후 처음 알려 주는 상태는 소리 없이)
        Boolean before = deviceStates.put(deviceId, on);
        if (inGame && before != null && before != on) {
            MapData map = game.getMap();
            MapData.Device d = map != null ? map.device(deviceId) : null;
            String kind = d != null ? d.kind() : MapData.DEVICE_GATE;
            String name = switch (kind) {
                case MapData.DEVICE_LIFT -> "lift_move";
                case MapData.DEVICE_BRIDGE -> "bridge_move";
                default -> on ? "gate_open" : "gate_close";
            };
            ui.playGameSound(name, on ? 0.95 : 0.8);
        }
    }

    /** 장치마다 마지막으로 받은 상태 (소리를 바뀔 때만 내려고) */
    private final java.util.Map<String, Boolean> deviceStates = new java.util.HashMap<>();

    @Override
    public void onDoll(int dollId, String kind, double x, double y, int targetPlayerId) {
        if (inGame) ui.updateDoll(dollId, kind, x, y, targetPlayerId);
    }

    @Override
    public void onDollGone(int dollId, String reason) {
        ui.removeDoll(dollId, reason);
    }

    @Override
    public void onMashStart(int dollId, int targetPlayerId, int required, int durationMs) {
        mashActive = true;
        boolean me = targetPlayerId == myId;
        ui.showMash(me ? myNickname : opponentView.nickname(), me, required, durationMs);
        if (auto != null) auto.onMashStart(durationMs);
    }

    @Override
    public void onMashProgress(int count, int required) {
        ui.updateMash(count, required);
    }

    @Override
    public void onMashResult(boolean success) {
        mashActive = false;
        ui.endMash(success); // 실패면 곧 SCENE_PLAY|PUSHED → RESPAWN|0 → CLIMB_START 가 온다
        if (auto != null) auto.onMashEnd(success);
    }

    @Override
    public void onFallGameOver(int playerId, int respawnCheckpoint) {
        mashActive = false;
        if (climbing) {
            climbing = false;
            game.pause();
            net.stopStateStream();
        }
        String who = playerId == myId ? myNickname : opponentView.nickname();
        ui.showFallGameOver(who, respawnCheckpoint); // 곧 RESPAWN → CLIMB_START 가 온다
    }

    @Override
    public void onRespawn(int checkpointIndex) {
        mashActive = false;
        game.respawnAt(checkpointIndex); // 둘 다 그 세이브 포인트(0 = 맨 처음) 위로
        ui.showRespawn(checkpointIndex);
    }

    @Override
    public void onError(String code, String description) {
        ui.showError(description + " (" + code + ")");
        if (auto != null) auto.onError(code);
    }

    @Override
    public void onDisconnected(String reason) {
        endGameLocally();
        room = null;
        myRole = null;
        myId = -1;
        ui.showConnectScreen("서버와 연결이 끊겼습니다: " + reason);
    }

    // ==================================================================
    // ===== 3D 탈출 (ESCAPE) =====  (3D 팀, EDT)
    // ==================================================================

    @Override
    public void onEscapeStart(int keySpot, double startX, double startZ) {
        currentScene = null;
        if (climbing) {
            climbing = false;
            game.pause();
            net.stopStateStream();
        }
        escaping = true;
        net.clearEscapeOpponent();
        escape.start(myId, myRole, myNickname, opponentView.role(), opponentView.nickname(),
                () -> net.sampleEscapeOpponent(System.nanoTime()), keySpot, startX, startZ);
        ui.showEscape(escape, myNickname, myRole);
        net.startEscapeStream(escape::localState);
    }

    @Override
    public void onKeyState(int holderPlayerId) {
        escape.setKeyHolder(holderPlayerId); // 알림·소리·광란 연출은 화면이 상태를 보고 띄운다
    }

    @Override
    public void onExitState(boolean open) {
        escape.setExitOpen(open);
    }

    @Override
    public void onFDoll(int id, String kind, double x, double z, double yaw) {
        if (escaping) escape.updateChaser(id, kind, x, z, yaw);
    }

    @Override
    public void onEscapeCaught(int playerId) {
        if (escaping) escape.caught(playerId);
    }

    /** 탈출 화면·송신 정리 (컷신으로 넘어갈 때, 게임 끝) */
    private void stopEscape() {
        if (!escaping) return;
        escaping = false;
        escape.stop();
        net.stopEscapeStream();
        net.clearEscapeOpponent();
    }

    boolean isEscaping() {
        return escaping;
    }

    // ==================================================================
    // ClimbListener (게임 루프 스레드)
    // ==================================================================

    @Override
    public void onCheckpointReached(int index) {
        net.reachCheckpoint(index); // 송신 메서드는 스레드 안전
    }

    @Override
    public void onSwitchChanged(String deviceId, boolean pressed) {
        net.sendSwitch(deviceId, pressed); // 내 망치·몸이 버튼·발판을 누름/뗌 → 서버가 장치 상태를 정해 둘에게 알린다
        ui.playGameSound(pressed ? "btn_press" : "btn_release", pressed ? 0.85 : 0.5); // 딸깍 (내 화면에서 바로)
    }

    @Override
    public void onFellOut(int savePoint) {
        net.sendFallOut(savePoint); // 어려운 구간에서 세이브 포인트 아래로 떨어짐 → 서버가 게임오버를 정한다
    }

    // ==================================================================

    /** 게임을 이 클라이언트에서 정리한다 (서버에는 아무것도 보내지 않음) */
    private void endGameLocally() {
        stopEscape();
        deviceStates.clear();
        game.setHelpReach(1, false);
        game.setHangAnchor(null);
        inGame = false;
        climbing = false;
        mashActive = false;
        currentScene = null;
        net.stopStateStream();
        net.clearOpponent();
        game.shutdown();
    }

    private String checkpointLabel(int index) {
        if (index == GameConfig.SUMMIT_INDEX) return "정상";
        MapData map = game.getMap();
        MapData.Checkpoint cp = map != null ? map.checkpoint(index) : null;
        return cp != null ? cp.label() : "체크포인트 " + index;
    }

    /** 화면에서 누른 것을 콘솔에 남긴다 (12주차: "로비 버튼이 안 눌린다" 보고를 확인하려고) */
    private static void uiLog(String what) {
        System.out.println("[ui] 누름: " + what);
    }
}
