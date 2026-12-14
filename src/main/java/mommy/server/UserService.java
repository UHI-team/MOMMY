package mommy.server;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.SceneId;
import mommy.common.StartPoint;

/**
 * 클라이언트 한 명을 맡는 스레드 (수업 예제의 UserService 와 같은 역할).
 *
 * 하는 일
 *   1. readUTF() 로 한 줄씩 받아 Message.parse() 로 나누고, 명령별로 처리한다.
 *   2. 잘못된 메시지 하나로 스레드가 죽지 않게 예외를 잡아 ERROR|BAD_REQUEST 로 답한다.
 *   3. 연결이 끊기면 LEAVE 와 똑같이 방에서 빼고 닉네임을 풀어 준다.
 *
 * 보내기(send)는 synchronized 로 한 번에 하나씩만 한다. 내 스레드뿐 아니라 상대 스레드(STATE 중계),
 * 타이머 스레드(DOLL 위치, RESPAWN)도 나에게 보내기 때문에, 동시에 writeUTF 하면 두 메시지의 바이트가 섞일 수 있다.
 *
 * 담당: 서버팀
 */
public class UserService extends Thread {

    private final GameServer server;
    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final String address;

    // 아래 값은 이 스레드만 바꾸지만 다른 스레드(서버 로비 방송, 방)가 읽으므로 volatile
    /** LOGIN_OK 때 받은 번호. 0 이면 아직 로그인 전 */
    private volatile int playerId;
    private volatile String nickname = "";
    /** 들어가 있는 방. null 이면 로비 */
    private volatile Room room;
    /** 들어가 있는 경쟁 방. null 이면 경쟁 방에 없음 (room 과 둘 중 하나만) */
    private volatile RaceRoom race;
    /** 클라이언트 프로토콜 판 (LOGIN 세 번째 값, 없으면 1). 2 부터 경쟁 모드를 안다 */
    private volatile int protocolVersion = 1;

    private volatile boolean closed;

    /**
     * 보내기 전용 락. 이 클래스는 Thread 를 상속하는데, Thread 객체 자체는 JVM 이 join()·스레드 종료 때
     * 락으로 쓰므로 synchronized(this) 대신 따로 만든 객체로 잠근다.
     */
    private final Object sendLock = new Object();

    UserService(GameServer server, Socket socket) throws IOException {
        super("UserService-" + socket.getRemoteSocketAddress());
        this.server = server;
        this.socket = socket;
        this.address = String.valueOf(socket.getRemoteSocketAddress());
        this.in = new DataInputStream(socket.getInputStream());
        this.out = new DataOutputStream(socket.getOutputStream());
        setDaemon(true);
    }

    // ==================================================================
    // 조회
    // ==================================================================

    public int playerId() {
        return playerId;
    }

    public String nickname() {
        return nickname;
    }

    /** 로그인했는지 (LOGIN_OK 를 받은 사람만 플레이어로 센다) */
    public boolean isLoggedIn() {
        return playerId != 0;
    }

    /** 들어가 있는 방 (로비면 null) */
    public Room room() {
        return room;
    }

    /** 들어가 있는 경쟁 방 (없으면 null) */
    public RaceRoom race() {
        return race;
    }

    /** 로그에 쓸 이름. 예) "#1 허윤", 로그인 전이면 접속 주소 */
    public String label() {
        return isLoggedIn() ? "#" + playerId + " " + nickname : address;
    }

    /** GameServer.login 이 서버 락 안에서 부른다 */
    void setLogin(int id, String nick) {
        this.nickname = nick;
        this.playerId = id;
        setName("UserService-" + nick);
    }

    // ==================================================================
    // 받기 (이 스레드)
    // ==================================================================

    @Override
    public void run() {
        server.log("접속: " + address);
        String reason = "연결 끊김";
        try {
            while (true) {
                String line = in.readUTF(); // 메시지 하나가 올 때까지 여기서 기다린다
                handleLine(line);
            }
        } catch (EOFException e) {
            reason = "상대가 연결을 닫음";
        } catch (IOException e) {
            reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        } finally {
            cleanup(reason);
        }
    }

    /** 한 줄 처리. 어떤 예외가 나도 이 스레드는 계속 다음 메시지를 받는다. */
    private void handleLine(String line) {
        Message m;
        try {
            m = Message.parse(line);
        } catch (IllegalArgumentException e) {
            sendError(Protocol.ERR_BAD_REQUEST, "빈 메시지");
            return;
        }
        // STATE 는 초당 30번이라 방에서 몇 초마다 개수만 요약, MASH 는 연타라 방에서 결과 때 횟수만 찍는다.
        // 대개편: 3D 탈출의 FSTATE 도 초당 20~30번이라 찍지 않는다
        if (!m.is(Protocol.STATE) && !m.is(Protocol.MASH) && !m.is("FSTATE") && !m.is("FSWING")) {
            server.log(label() + " → " + line);
        }
        try {
            dispatch(m);
        } catch (IllegalArgumentException e) {
            // 값이 모자라거나 숫자가 아닌 경우 (Message.intArg 등이 던짐)
            sendError(Protocol.ERR_BAD_REQUEST, e.getMessage());
        } catch (RuntimeException e) {
            server.log(label() + " 메시지 처리 중 오류: " + e);
            sendError(Protocol.ERR_BAD_REQUEST, "서버가 처리하지 못한 메시지입니다");
        }
    }

    /** 명령별로 나눠 처리한다 */
    private void dispatch(Message m) {
        String cmd = m.command();
        if (!isLoggedIn() && !cmd.equals(Protocol.LOGIN)) {
            sendError(Protocol.ERR_NOT_LOGGED_IN, "먼저 로그인하세요");
            return;
        }
        switch (cmd) {
            case Protocol.LOGIN -> onLogin(m);
            case Protocol.ROOM_LIST -> server.sendRoomListTo(this);
            case Protocol.ROOM_CREATE -> onRoomCreate(m);
            case Protocol.ROOM_JOIN -> onRoomJoin(m);
            case Protocol.ROOM_PASSWORD -> onRoomPassword(m);
            case Protocol.ROOM_START_AT -> onRoomStartAt(m);
            case Protocol.LEAVE -> onLeave();
            case Protocol.ROLE -> onRole(m);
            case Protocol.READY -> onReady(m);
            case Protocol.SCENE_DONE -> onSceneDone(m);
            case Protocol.STATE -> onState(m);
            case Protocol.CHECKPOINT -> onCheckpoint(m);
            case Protocol.HELP_REQ -> onHelpRequest();
            case Protocol.HELP_ACCEPT -> onHelpAccept();
            case Protocol.CHAT -> onChat(m);
            case Protocol.SWITCH -> onSwitch(m);
            case Protocol.MASH -> onMash();
            case Protocol.FALL_OUT -> onFallOut(m);
            // 대개편: 정상의 큰 망치 (흐름 팀), 3D 탈출 (3D 팀 메시지, 이름은 명세 3장)
            case Protocol.HAMMER_PICK, Protocol.HAMMER_DROP, Protocol.POT_HIT -> onSummit(m);
            case Protocol.RACE_FINISH -> {
                RaceRoom rr = race;
                if (rr != null) rr.finish(this);
            }
            case Protocol.RACE_RESTART -> {
                RaceRoom rr = race;
                if (rr != null) rr.restart(this);
            }
            case "FSTATE", "KEY_PICK", "DOOR_OPEN", "FSWING" -> onEscape(m);
            default -> sendError(Protocol.ERR_BAD_REQUEST, "모르는 명령: " + cmd);
        }
    }

    // ---------------- 로비 ----------------

    /** LOGIN|닉네임 → LOGIN_OK + ROOM_LIST, 또는 LOGIN_FAIL */
    private void onLogin(Message m) {
        if (isLoggedIn()) {
            sendError(Protocol.ERR_BAD_REQUEST, "이미 로그인했습니다");
            return;
        }
        String nick = Protocol.clean(m.argOr(0, ""));
        try {
            protocolVersion = Math.max(1, Integer.parseInt(m.argOr(1, "1").trim()));
        } catch (NumberFormatException e) {
            protocolVersion = 1;
        }
        String problem = GameRules.nicknameProblem(nick);
        if (problem == null && !server.login(this, nick)) {
            problem = "이미 쓰는 닉네임";
        }
        if (problem != null) {
            send(Protocol.loginFail(problem));
            server.log(address + " 로그인 실패: " + problem);
        }
    }

    /** ROOM_CREATE|방이름|비밀번호 → 방을 만들고 바로 들어간다 (ROOM_STATE 는 Room.join 이 보냄) */
    private void onRoomCreate(Message m) {
        if (room != null || race != null) {
            sendError(Protocol.ERR_BAD_REQUEST, "이미 방에 있습니다. 먼저 나가세요");
            return;
        }
        String name = Protocol.clean(m.argOr(0, ""), GameConfig.ROOM_NAME_MAX);
        if (name.isEmpty()) {
            name = Protocol.clean(nickname + "의 방", GameConfig.ROOM_NAME_MAX);
        }
        String password = Protocol.cleanPassword(m.argOr(1, ""));
        if (Protocol.MODE_RACE.equalsIgnoreCase(m.argOr(2, "").trim())) {
            // 경쟁 방: ROOM_CREATE|이름|비번|RACE|맵|최대인원
            mommy.common.RaceMap map = mommy.common.RaceMap.parse(m.argOr(3, ""));
            if (map == null) map = mommy.common.RaceMap.CLIFF;
            int max;
            try {
                max = Integer.parseInt(m.argOr(4, String.valueOf(GameConfig.RACE_MAX_PLAYERS)).trim());
            } catch (NumberFormatException e) {
                max = GameConfig.RACE_MAX_PLAYERS;
            }
            race = server.createRace(this, name, password, map, max);
        } else {
            room = server.createRoom(this, name, password);
        }
        server.sendRoomListToLobby();
    }

    /** ROOM_JOIN|방번호|비밀번호 */
    private void onRoomJoin(Message m) {
        if (room != null || race != null) {
            sendError(Protocol.ERR_BAD_REQUEST, "이미 방에 있습니다. 먼저 나가세요");
            return;
        }
        int roomId = m.intArg(0);
        Room target = server.findRoom(roomId);
        String given = Protocol.cleanPassword(m.argOr(1, ""));
        if (target == null) {
            RaceRoom rr = server.findRace(roomId);
            if (rr != null) {
                if (protocolVersion < 2) {
                    // 예전 판 클라이언트는 경쟁 화면이 없다
                    sendError(Protocol.ERR_ROOM_PLAYING, "경쟁 방은 새 판(1.5.0 이상)으로 업데이트해야 들어갈 수 있습니다");
                    return;
                }
                String error = rr.join(this, given);
                if (error != null) {
                    sendError(error, joinErrorText(error));
                    return;
                }
                race = rr;
                server.sendRoomListToLobby();
                return;
            }
        }
        String error = (target == null) ? Protocol.ERR_ROOM_NOT_FOUND : target.join(this, given);
        if (error != null) {
            sendError(error, joinErrorText(error));
            return;
        }
        room = target;
        server.sendRoomListToLobby();
    }

    private static String joinErrorText(String code) {
        return switch (code) {
            case Protocol.ERR_ROOM_FULL -> "방이 꽉 찼습니다";
            case Protocol.ERR_ROOM_PLAYING -> "이미 게임 중인 방입니다";
            case Protocol.ERR_WRONG_PASSWORD -> "비밀번호가 틀렸습니다";
            default -> "없는 방입니다";
        };
    }

    /** ROOM_PASSWORD|비밀번호 (빈 값 = 풀기). 방장만, 대기실에서만 */
    private void onRoomPassword(Message m) {
        Room r = room;
        if (r == null) {
            sendError(Protocol.ERR_NOT_IN_ROOM, "방에 들어가 있지 않습니다");
            return;
        }
        if (r.setPassword(this, m.argOr(0, ""))) {
            server.sendRoomListToLobby(); // 자물쇠 표시가 바뀜
        }
    }

    /** ROOM_START_AT|BEGIN/LAST_CLIMB/ESCAPE. 방장만, 대기실에서만 */
    private void onRoomStartAt(Message m) {
        Room r = room;
        if (r == null) {
            sendError(Protocol.ERR_NOT_IN_ROOM, "방에 들어가 있지 않습니다");
            return;
        }
        r.setStartPoint(this, StartPoint.parse(m.argOr(0, "")));
    }

    /** LEAVE (방 나가기). 방에 없으면 무시한다. */
    private void onLeave() {
        leaveRoom();
    }

    /** 방에서 나간다. LEAVE 와 연결 끊김이 같이 쓴다. */
    private void leaveRoom() {
        RaceRoom rr = race;
        if (rr != null) {
            boolean empty = rr.leave(this);
            race = null;
            if (empty) {
                server.removeRace(rr);
            }
            server.sendRoomListToLobby();
            return;
        }
        Room r = room;
        if (r == null) {
            return;
        }
        boolean empty = r.leave(this);
        room = null;
        if (empty) {
            server.removeRoom(r);
        }
        server.sendRoomListToLobby(); // 인원이 바뀌었으니 로비에 새 목록 (나도 이제 로비)
    }

    // ---------------- 대기실 ----------------

    /** ROLE|MOM, ROLE|DAD (ROLE|NONE 은 역할 취소) */
    private void onRole(Message m) {
        Room r = myRoomOrError();
        if (r == null) return;
        String wire = m.arg(0).trim();
        Role role = Role.parse(wire);
        if (role == null && !wire.equalsIgnoreCase(Role.NONE)) {
            sendError(Protocol.ERR_BAD_REQUEST, "역할은 MOM 또는 DAD 입니다");
            return;
        }
        r.selectRole(this, role);
    }

    /** READY|1 / READY|0 */
    private void onReady(Message m) {
        Room r = myRoomOrError();
        if (r == null) return;
        boolean started = r.setReady(this, m.boolArg(0));
        if (started) {
            server.sendRoomListToLobby(); // 로비 목록에 "진행 중" 표시
        }
    }

    // ---------------- 게임 진행 ----------------

    /** SCENE_DONE|장면 */
    private void onSceneDone(Message m) {
        Room r = myRoomOrError();
        if (r == null) return;
        SceneId scene = SceneId.parse(m.arg(0));
        if (scene == null) {
            sendError(Protocol.ERR_BAD_REQUEST, "모르는 장면: " + m.arg(0));
            return;
        }
        boolean gameOver = r.sceneDone(this, scene);
        if (gameOver) {
            server.sendRoomListToLobby(); // "진행 중" 표시가 풀림
        }
    }

    /** STATE|x|y|... (초당 30번). 방에 없거나 등반 중이 아니면 조용히 버린다. */
    private void onState(Message m) {
        Room r = room;
        RaceRoom rr = race;
        if (r == null && rr == null) return;
        PlayerState s = Protocol.parseClientState(m);
        if (!GameRules.isFinite(s)) {
            sendError(Protocol.ERR_BAD_REQUEST, "STATE 값이 숫자가 아닙니다");
            return;
        }
        if (rr != null) rr.state(this, s);
        else r.state(this, s);
    }

    /** CHECKPOINT|번호 */
    private void onCheckpoint(Message m) {
        Room r = myRoomOrError();
        if (r == null) return;
        r.checkpoint(this, m.intArg(0));
    }

    // ---------------- 협동·채팅 ----------------

    private void onHelpRequest() {
        Room r = myRoomOrError();
        if (r == null) return;
        r.helpRequest(this);
    }

    private void onHelpAccept() {
        Room r = myRoomOrError();
        if (r == null) return;
        r.helpAccept(this);
    }

    /** CHAT|내용 */
    private void onChat(Message m) {
        RaceRoom rr = race;
        if (rr != null) {
            rr.chat(this, m.argOr(0, ""));
            return;
        }
        Room r = myRoomOrError();
        if (r == null) return;
        r.chat(this, m.argOr(0, ""));
    }

    // ---------------- 12주차: 협동 장치·연타·떨어짐 ----------------
    // 셋 다 게임 루프가 보내는 메시지라 방을 나간 직후에 늦게 도착할 수 있다.
    // 그래서 STATE 처럼 방 밖에서 온 것은 오류 없이 조용히 버린다.

    /** SWITCH|장치id|1/0 (내 망치·몸이 장치의 버튼·발판을 누르기 시작/그만) */
    private void onSwitch(Message m) {
        Room r = room;
        if (r == null) return;
        String deviceId = m.arg(0).trim();
        String problem = GameRules.deviceIdProblem(deviceId);
        if (problem != null) {
            sendError(Protocol.ERR_BAD_REQUEST, problem);
            return;
        }
        r.switchDevice(this, deviceId, m.boolArg(1));
    }

    /** MASH (스페이스 한 번) */
    private void onMash() {
        Room r = room;
        if (r == null) return;
        r.mash(this);
    }

    /** FALL_OUT|세이브포인트 (어려운 구간에서 세이브 포인트 아래로 떨어짐) */
    private void onFallOut(Message m) {
        Room r = room;
        if (r == null) return;
        r.fallOut(this, m.intArg(0));
    }

    // ---------------- 대개편: 정상의 큰 망치·3D 탈출 ----------------
    // 게임 화면에서 보내는 메시지라 방을 나간 직후에 늦게 올 수 있다 → 방 밖에서 온 것은 조용히 버린다.
    // 단계가 맞는지(SUMMIT / ESCAPE)는 방이 본다.

    /** HAMMER_PICK / HAMMER_DROP|x|y / POT_HIT */
    private void onSummit(Message m) {
        Room r = room;
        if (r == null) return;
        r.summitMessage(this, m);
    }

    /** FSTATE|x|y|z|yaw|pitch / KEY_PICK / DOOR_OPEN */
    private void onEscape(Message m) {
        Room r = room;
        if (r == null) return;
        r.escapeMessage(this, m);
    }

    /** 방에 있으면 그 방, 없으면 ERROR|NOT_IN_ROOM 을 보내고 null */
    private Room myRoomOrError() {
        Room r = room;
        if (r == null) {
            sendError(Protocol.ERR_NOT_IN_ROOM, "방에 들어가 있지 않습니다");
        }
        return r;
    }

    // ==================================================================
    // 보내기 (여러 스레드가 부름)
    // ==================================================================

    /**
     * 메시지 하나를 보낸다. synchronized 라서 여러 스레드가 동시에 불러도 한 번에 하나씩 나간다.
     * 보내다 실패하면 소켓을 닫는다. 그러면 이 사용자의 run() 이 readUTF 에서 예외를 받고 정리한다
     * (정리를 여기서 바로 하지 않는 이유: 보내는 쪽은 방 락을 쥐고 있을 수 있어서).
     */
    public void send(String message) {
        synchronized (sendLock) {
            if (closed) {
                return;
            }
            try {
                out.writeUTF(message); // 길이 2바이트 + 내용 → 받는 쪽 readUTF 가 한 메시지씩 정확히 읽음
                out.flush();
            } catch (IOException e) {
                close();
            }
        }
    }

    /** ERROR|코드|설명 을 보내고 로그에 남긴다 */
    public void sendError(String code, String description) {
        String msg = Protocol.error(code, description);
        server.log(label() + " ← " + msg);
        send(msg);
    }

    // ==================================================================
    // 정리
    // ==================================================================

    /** 연결이 끊겼을 때: 접속·로그인 목록에서 빼고(닉네임 풀기), LEAVE 와 똑같이 방에서 나간다 */
    private void cleanup(String reason) {
        server.removeUser(this);
        leaveRoom();
        close();
        server.log("접속 종료: " + label() + " (" + reason + ")");
    }

    /** 소켓을 닫는다. 여러 번 불러도 괜찮다. */
    void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // 이미 닫힘
        }
    }
}
