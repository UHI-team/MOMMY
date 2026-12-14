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
import mommy.client.api.SummitState;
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
    /** 대개편: 정상 단계 상태 (게임마다 새로 만듦, 정상 단계가 아니면 active() == false) */
    private volatile SummitState summit = new SummitState(-1);
    /** 대개편: 마지막으로 POT_HIT 를 보낸 시각 (보통 게임 루프 스레드, 자동 조종은 EDT 에서도 부름) */
    private volatile long lastPotHitSentAt = Long.MIN_VALUE / 4;
    /** 3D 탈출 (ESCAPE) 내 쪽 상태와 진행 중인지 */
    private final mommy.client.fps.EscapeGame escape = new mommy.client.fps.EscapeGame();
    private boolean escaping;
    /** 경쟁 모드(RACE) 방에 있으면 그 상태, 아니면 null */
    private volatile RaceSession race;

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
            public void keyPickRequested(int keyIndex) {
                net.sendKeyPick(keyIndex);
            }

            @Override
            public void doorOpenRequested() {
                net.sendDoorOpen();
            }

            @Override
            public void swingRequested(String kind, double x, double y, double z) {
                net.sendEscapeSwing(kind, x, y, z);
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

    /** 대개편: 정상 단계 상태 (AutoPilot·디버그용) */
    SummitState summit() {
        return summit;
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
    public void createRaceRoom(String roomName, String password, int minutes, int maxPlayers) {
        String pw = Protocol.cleanPassword(password);
        uiLog("경쟁 방 만들기 " + roomName + " " + minutes + "분 최대 " + maxPlayers + (pw.isEmpty() ? "" : " (비밀번호)"));
        String name = (roomName == null || roomName.isBlank()) ? myNickname + "의 경쟁" : roomName;
        net.createRaceRoom(name, pw, minutes, maxPlayers);
    }

    @Override
    public void restartRace() {
        RaceSession r = race;
        if (r == null || raceFrozen(r.phase())) return;
        uiLog("경쟁 맨 아래에서 다시");
        game.restartRace();
        ui.playGameSound("swing", 0.6);
    }

    @Override
    public void startRaceMatch() {
        RaceSession r = race;
        if (r == null || r.phase() != Protocol.RacePhase.WAIT) return;
        if (!r.amOwner()) {
            ui.showRaceLine("방장(" + r.ownerName() + ")만 시작할 수 있어요");
            return;
        }
        uiLog("경쟁 판 시작 요청");
        net.sendRaceGo();
    }

    /** 3·2·1, 쉬는 시간, 우승 화면 동안은 멈춰 있는다 */
    private static boolean raceFrozen(Protocol.RacePhase p) {
        return p == Protocol.RacePhase.COUNTDOWN || p == Protocol.RacePhase.BREAK || p == Protocol.RacePhase.RESULT;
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
    public void setStartPoint(mommy.common.StartPoint startPoint) {
        if (startPoint == null) return;
        uiLog("시작 지점: " + startPoint.label());
        net.setStartPoint(startPoint);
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
        if (!climbing || summit.active()) return; // 정상 단계에서는 망치를 내밀지 않는다
        net.requestHelp();
        // 서버는 성공해도 손 내민 사람에게 답을 주지 않으므로(조건이 안 맞으면 ERROR 만 옴) 여기서 알린다
        ui.showNotice(opponentView.nickname() + "에게 손을 내밀었다");
    }

    @Override
    public void acceptHelp() {
        if (summit.active()) {
            summitKey(); // 정상 단계에서 F 는 큰 망치 줍기·내려놓기
            return;
        }
        if (climbing) net.acceptHelp();
    }

    /** 대개편: 정상 단계의 [F]. 무엇을 할지는 SummitState 가 정한다 (테스트 모드와 같은 판단) */
    @Override
    public void summitKey() {
        if (!climbing) return;
        PlayerState me = game.getLocalState();
        switch (summit.keyAction(me)) {
            case PICK -> net.sendHammerPick();
            case DROP -> {
                double[] p = summit.dropPoint(me);
                net.sendHammerDrop(p[0], p[1]);
            }
            case BUSY -> ui.showNotice(opponentView.nickname() + "이(가) 망치를 쓰는 중이다");
            case FAR -> ui.showNotice("큰 쇠망치 가까이 가서 [F]");
            case BROKEN -> ui.showNotice("내 항아리는 이미 깼다. 망치는 " + opponentView.nickname() + " 차례");
            case NONE -> {
            }
        }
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
                if (room != null || race != null) net.leaveRoom();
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
        summit = new SummitState(myId); // 대개편: 정상 단계는 판마다 새로
        game.setup(myRole);
    }

    @Override
    public void onScenePlay(SceneId scene) {
        currentScene = scene;
        sceneDoneSent = false;
        endSummitLocally(); // DOOR 컷신이 오면 정상 단계는 끝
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
        if (race != null) { // 경쟁: 한 사람이 나가도 게임은 계속
            net.removeRacer(playerId);
            ui.showRaceLine(nickname + "님이 나갔습니다");
            return;
        }
        boolean wasInGame = inGame;
        endGameLocally();
        opponent = null;
        ui.showPlayerLeft(nickname);
        if (wasInGame && room != null) ui.showRoom(room, myId); // 곧 서버가 새 ROOM_STATE 를 보낸다
    }

    // ---------------- 경쟁 모드 (RACE) ----------------

    /** RACE_START: 경쟁 방에 들어감. 맵은 곧 오는 RACE_PHASE 를 보고 세운다 */
    @Override
    public void onRaceStart(Protocol.RaceStart start) {
        if (start == null) return;
        endGameLocally();
        room = null;
        opponent = null;
        myRole = start.look() != null ? start.look() : Role.MOM;
        net.clearRacers();
        race = new RaceSession(myId, start, net::sampleRacers);
        raceShownMap = null;
        inGame = true;
        climbing = true;
    }

    /** 지금 등반 화면에 세운 경쟁 맵 (null = 아직) */
    private mommy.common.RaceMap raceShownMap;

    /**
     * RACE_PHASE: 대기 → 3·2·1 → 스테이지 → 쉬는 시간 → … → 우승 화면 → 대기.
     * 3·2·1 이 시작될 때, 맵이 바뀔 때, 우승 화면에서 대기로 돌아올 때 그 맵 맨 아래에서 다시 선다.
     */
    @Override
    public void onRacePhase(Protocol.RacePhaseInfo ph) {
        RaceSession r = race;
        if (r == null || ph == null) return;
        Protocol.RacePhase before = raceShownMap == null ? null : r.phase();
        r.setPhase(ph);
        boolean first = raceShownMap == null;
        boolean reset = first || ph.map() != raceShownMap
                || ph.phase() == Protocol.RacePhase.COUNTDOWN
                || (ph.phase() == Protocol.RacePhase.WAIT && before == Protocol.RacePhase.RESULT);
        if (reset) enterRaceMap(r, ph.map());
        if (raceFrozen(ph.phase())) game.pause();
        else game.resume();
        if (first) {
            ui.showRaceLine("'" + r.roomName() + "' 경쟁 방 · " + r.minutes() + "분 · 스테이지마다 맵이 바뀌어요");
            if (ph.phase() == Protocol.RacePhase.WAIT) {
                ui.showRaceLine(r.amOwner() ? "모두 모이면 [G] 로 시작하세요 (그동안 연습)" : "방장이 시작할 때까지 연습하세요");
            }
            if (auto != null) auto.onRaceStart();
        } else if (ph.phase() != before) {
            String stage = "스테이지 " + (ph.stage() + 1) + "/" + ph.stageCount();
            switch (ph.phase()) {
                case COUNTDOWN -> ui.showRaceLine("판 시작! " + ph.stageCount() + "스테이지 · 끝날 때 높이가 점수");
                case PLAY -> {
                    ui.showRaceLine(stage + " · " + ph.map().label() + " · "
                            + mommy.client.game.RaceHazards.describe(ph.map()));
                    ui.playGameSound("gate_open", 1.0);
                }
                case BREAK -> ui.showRaceLine(stage + " 끝!" + (ph.nextMap() != null ? " 다음 맵: " + ph.nextMap().label() : ""));
                case RESULT -> ui.playGameSound("gate_open", 1.0);
                case WAIT -> ui.showRaceLine("다시 대기실 · " + (r.amOwner() ? "[G] 로 새 판 시작" : "방장이 새 판을 시작할 때까지 연습"));
            }
        }
        if (auto != null) auto.onRacePhase(ph);
    }

    /** 경쟁 맵을 (다시) 세우고 맨 아래에서 출발 */
    private void enterRaceMap(RaceSession r, mommy.common.RaceMap map) {
        net.stopStateStream();
        game.shutdown();
        net.clearRacers();
        raceShownMap = map;
        game.setRace(mommy.client.game.GameMaps.race(map), r.start().slot());
        game.setPushSource(() -> net.sampleRacers(System.nanoTime()));
        game.setHazards(map, r::hazardClockMs);
        game.setup(myRole);
        ui.showRace(game, r, myNickname, myRole);
        game.resume();
        net.startStateStream(game::getLocalState);
    }

    @Override
    public void onRacePlayers(List<Protocol.RacePlayer> players) {
        RaceSession r = race;
        if (r != null) r.setPlayers(players);
    }

    @Override
    public void onRaceJoined(int playerId, String nickname) {
        if (race == null || playerId == myId) return;
        ui.showRaceLine(nickname + "님이 들어왔습니다");
        ui.playGameSound("btn_press", 0.5);
    }

    @Override
    public void onRaceRecords(int minutes, List<Protocol.RaceRecord> records) {
        RaceSession r = race;
        if (r != null && minutes == r.minutes()) r.setRecords(records);
    }

    /** 테스트용 */
    RaceSession raceSession() {
        return race;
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
    public void onDollMode(int dollId, String mode) {
        if (inGame) ui.setDollMode(dollId, mode);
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

    // ---------------- 대개편: 정상의 큰 망치 (흐름 팀) ----------------

    /** SUMMIT_START: 큰 망치를 주울 수 있게 한다 (등반 화면 그대로, STATE 도 계속 보냄) */
    @Override
    public void onSummitStart(double hammerX, double hammerY) {
        if (!inGame) return;
        summit.start(hammerX, hammerY, System.currentTimeMillis());
        game.setPotBroken(false);
        game.setBigHammer(false);
        game.setSummitPlay(true);
        ui.showSummit(summit);
        ui.showNotice("정상에 큰 쇠망치가 놓여 있다. 망치로 항아리를 깨고 나가자! 망치는 하나뿐 — 차례로");
        if (auto != null) auto.onSummitStart(hammerX, hammerY);
    }

    /** HAMMER_STATE: 누가 들었는지 (든 사람은 큰 망치가 무겁게 움직임) */
    @Override
    public void onHammerState(int holderId, double x, double y) {
        if (!summit.active()) return;
        int before = summit.hammer(holderId, x, y, System.currentTimeMillis());
        game.setBigHammer(holderId == myId);
        if (before == holderId) return;
        String other = opponentView.nickname();
        if (holderId != 0) {
            ui.playGameSound("hammer_pick", 0.9);
            ui.showNotice(holderId == myId ? "큰 쇠망치를 들었다! 항아리를 세게 내려쳐" : other + "이(가) 큰 쇠망치를 들었다");
        } else {
            ui.playGameSound("hammer_drop", 0.9);
            if (before != myId) ui.showNotice(other + "이(가) 망치를 내려놓았다. 가까이 가서 [F]로 주워");
        }
        if (auto != null) auto.onHammerState(holderId, x, y);
    }

    /** POT_STATE: 금이 가거나 깨짐 (깨진 사람은 그 자리에 서서 항아리 밖으로 나온 모습) */
    @Override
    public void onPotState(int playerId, int hits, boolean broken) {
        if (!summit.active()) return;
        boolean wasBroken = playerId == myId ? summit.myBroken() : summit.oppBroken();
        summit.pot(playerId, hits, broken, System.currentTimeMillis());
        if (broken && !wasBroken) {
            ui.playGameSound("pot_break", 1.0);
            if (playerId == myId) {
                game.setPotBroken(true);
                ui.showNotice(summit.oppBroken() ? "항아리가 깨졌다! 둘 다 나왔다…"
                        : "항아리가 깨졌다! [F]로 망치를 내려놓아 " + opponentView.nickname() + "에게 넘겨줘");
            } else {
                ui.showNotice(opponentView.nickname() + "의 항아리가 깨졌다!");
            }
        } else if (!broken) {
            ui.playGameSound("pot_crack", 0.6 + 0.1 * hits);
        }
        if (auto != null) auto.onPotState(playerId, hits, broken);
    }

    /** 정상 단계를 이 클라이언트에서 끝낸다 (DOOR 컷신, 게임 끝) */
    private void endSummitLocally() {
        if (!summit.active()) return;
        summit.end();
        game.setSummitPlay(false);
        game.setBigHammer(false);
        ui.showSummit(null);
    }

    // ==================================================================
    // ===== 3D 탈출 (ESCAPE) =====  (3D 팀, EDT)
    // ==================================================================

    @Override
    public void onEscapeStart(int keySpot, double startX, double startZ) {
        onEscapeStart(keySpot, startX, startZ, -1);
    }

    @Override
    public void onEscapeStart(int keySpot, double startX, double startZ, int keySpot1) {
        currentScene = null;
        if (climbing) {
            climbing = false;
            game.pause();
            net.stopStateStream();
        }
        escaping = true;
        net.clearEscapeOpponent();
        escape.start(myId, myRole, myNickname, opponentView.role(), opponentView.nickname(),
                () -> net.sampleEscapeOpponent(System.nanoTime()), keySpot, startX, startZ, keySpot1);
        ui.showEscape(escape, myNickname, myRole);
        net.startEscapeStream(escape::localState);
    }

    @Override
    public void onKeyState(int holderPlayerId) {
        onKeyState(holderPlayerId, 0);
    }

    @Override
    public void onKeyState(int holderPlayerId, int keyIndex) {
        escape.setKeyState(holderPlayerId, keyIndex); // 알림·소리·광란 연출은 화면이 상태를 보고 띄운다
    }

    @Override
    public void onKeyMove(int keyIndex, int spot) {
        escape.setKeySpot(keyIndex, spot);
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

    @Override
    public void onEscapeSwing(int playerId, String kind, double x, double y, double z) {
        if (escaping) escape.remoteSwing(playerId, kind, x, y, z);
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
        RaceSession r = race;
        if (r != null) { // 경쟁: 체크포인트는 서버에 알리지 않는다 (점수는 스테이지가 끝날 때 높이)
            if (index == GameConfig.SUMMIT_INDEX) ui.playGameSound("gate_open", 1.0);
            return;
        }
        net.reachCheckpoint(index); // 송신 메서드는 스레드 안전
    }

    @Override
    public void onSwitchChanged(String deviceId, boolean pressed) {
        if (race != null) return; // 경쟁: 장치는 늘 켜져 있다
        net.sendSwitch(deviceId, pressed); // 내 망치·몸이 버튼·발판을 누름/뗌 → 서버가 장치 상태를 정해 둘에게 알린다
        ui.playGameSound(pressed ? "btn_press" : "btn_release", pressed ? 0.85 : 0.5); // 딸깍 (내 화면에서 바로)
    }

    @Override
    public void onFellOut(int savePoint) {
        if (race != null) return;
        net.sendFallOut(savePoint); // 어려운 구간에서 세이브 포인트 아래로 떨어짐 → 서버가 게임오버를 정한다
    }

    /** 대개편: 큰 망치로 내 항아리를 세게 내려침 → POT_HIT (든 사람인지·간격·횟수는 서버가 다시 본다) */
    @Override
    public void onPotSmash(double strength) {
        SummitState s = summit;
        if (!s.active() || s.holder() != SummitState.Holder.ME || s.myBroken()) return;
        long now = System.currentTimeMillis();
        if (now - lastPotHitSentAt < GameConfig.POT_HIT_INTERVAL_MS) return;
        lastPotHitSentAt = now;
        net.sendPotHit();
        ui.playGameSound("hardhit", strength); // 내 화면에서 바로 쿵 (금 가는 소리는 서버 POT_STATE 가 오면)
    }

    // ==================================================================

    /** 게임을 이 클라이언트에서 정리한다 (서버에는 아무것도 보내지 않음) */
    private void endGameLocally() {
        endSummitLocally();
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
        if (race != null) { // 경쟁 모드 정리 → 다음 판은 스토리 맵
            race = null;
            raceShownMap = null;
            net.clearRacers();
        }
        game.setRace(null, 0);
        game.setHazards(null, null);
        game.setPushSource(null);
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
