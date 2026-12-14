package mommy.server;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import mommy.common.GameConfig;
import mommy.common.Protocol;
import mommy.common.RoomSummary;

/**
 * 게임 서버 본체. 서버 소켓, 접속한 사람 목록, 방 목록, 방 타이머(0.1초)를 가진다.
 *
 * 스레드 구조 (자세한 그림은 docs/server.md)
 *   - AcceptServer 스레드 1개 : accept() 반복, 접속마다 UserService 스레드를 만든다.
 *   - UserService 스레드 (사람마다 1개) : readUTF() 반복, 명령 처리.
 *   - RoomTimer 스레드 1개 : 0.1초마다 모든 방의 tick() (박사의 인형 움직임·연타 시간·게임오버 화면 시간,
 *                           정체 판정, STATE 로그 요약).
 *
 * 동시성: 사람·방 목록은 이 객체의 락(synchronized 메서드)으로 보호한다.
 *   락 순서는 "서버 → 방 → 사용자 송신" 하나뿐이다. 서버 락 안에서 방 메서드를 부를 수는 있지만
 *   방 락 안에서 서버 메서드를 부르는 곳은 없다. 그래서 데드락이 생기지 않는다.
 *
 * 담당: 서버팀
 */
public class GameServer {

    /**
     * 방 타이머 주기 (ms) = 1000 / DOLL_UPDATE_HZ = 100ms.
     * 인형 위치(DOLL)를 초당 10번 보내야 해서 12주차에 1초에서 0.1초로 줄였다.
     */
    private static final long TICK_MS = 1000 / GameConfig.DOLL_UPDATE_HZ;

    private final int requestedPort;
    private final int threatIdleSeconds;
    private final ServerLog log;
    /** 방 타이머를 돌릴지. 테스트에서 Room.tick 을 직접 부를 때만 false */
    private final boolean runTimer;

    private volatile ServerSocket serverSocket; // 창(EDT)에서도 getPort() 로 읽음
    private ScheduledExecutorService timer;

    // ---- 아래 목록은 서버 락(synchronized)으로 보호 ----
    /** 접속한 모든 사람 (로그인 전 포함) */
    private final List<UserService> connections = new ArrayList<>();
    /** 로그인한 사람 (LOGIN_OK 를 받은 사람만 플레이어로 센다) */
    private final List<UserService> players = new ArrayList<>();
    /** 방 번호 → 방 (만든 순서) */
    private final Map<Integer, Room> rooms = new LinkedHashMap<>();
    /** 방 번호 → 경쟁 방 (방 번호는 스토리 방과 같이 하나로 센다) */
    private final Map<Integer, RaceRoom> races = new LinkedHashMap<>();
    /** 경쟁 모드 최고 기록 (setRecordsFile 로 파일을 정하지 않으면 메모리에만) */
    private RaceRecords records;
    private int nextPlayerId = 1;
    private int nextRoomId = 1;
    /** stop() 이 불렸는지 */
    private boolean stopped;

    /**
     * @param port              포트. 0 이면 운영체제가 빈 포트를 골라 준다(테스트용, getPort() 로 확인)
     * @param threatIdleSeconds 인형 정체 시간(초). 보통 GameConfig.THREAT_IDLE_SECONDS
     * @param log               로그
     */
    public GameServer(int port, int threatIdleSeconds, ServerLog log) {
        this(port, threatIdleSeconds, log, true);
    }

    /** 테스트용: runTimer 가 false 면 방 타이머를 돌리지 않는다(테스트가 Room.tick 을 직접 부름) */
    GameServer(int port, int threatIdleSeconds, ServerLog log, boolean runTimer) {
        this.requestedPort = port;
        this.threatIdleSeconds = threatIdleSeconds;
        this.log = log;
        this.runTimer = runTimer;
        this.records = new RaceRecords(null, log);
    }

    /** 경쟁 스테이지 길이 (ms, 0 = 기본 5분). --race-stage-seconds (시연·시험용) */
    private volatile long raceStageMs;

    public void setRaceStageMs(long ms) {
        this.raceStageMs = ms;
    }

    /** 경쟁 기록을 이 파일에 남긴다 (ServerMain 이 start 전에 부름). null 이면 메모리에만 */
    public synchronized void setRecordsFile(java.nio.file.Path file) {
        this.records = new RaceRecords(file, log);
    }

    // ==================================================================
    // 시작·종료
    // ==================================================================

    /** 서버 소켓을 열고 접속 스레드와 타이머를 시작한다 */
    public void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true); // 서버를 껐다 바로 다시 켜도 같은 포트를 쓸 수 있게
        serverSocket.bind(new InetSocketAddress(requestedPort));

        new AcceptServer(this, serverSocket).start(); // 접속 받기 시작

        if (runTimer) {
            timer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "RoomTimer");
                t.setDaemon(true);
                return t;
            });
            timer.scheduleAtFixedRate(this::tickRooms, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
        }

        log("MOMMY 서버 시작: 포트 " + getPort() + ", 인형 정체 시간 " + threatIdleSeconds + "초");
        List<String> addresses = localAddresses();
        if (!addresses.isEmpty()) {
            log("다른 PC 에서는 이 주소로 접속: " + String.join(", ", addresses));
        }
    }

    /** 실제로 열린 포트 (포트 0 으로 시작했을 때 확인용). 시작 전이면 요청한 포트. */
    public int getPort() {
        ServerSocket ss = serverSocket;
        return ss != null ? ss.getLocalPort() : requestedPort;
    }

    /** 서버를 멈춘다. 접속한 사람의 소켓도 모두 닫는다. */
    public void stop() {
        try {
            if (serverSocket != null) serverSocket.close(); // AcceptServer 의 accept() 가 예외로 빠져나옴
        } catch (IOException ignored) {
            // 이미 닫힘
        }
        if (timer != null) timer.shutdownNow();
        List<UserService> all;
        synchronized (this) {
            stopped = true;
            all = new ArrayList<>(connections);
        }
        for (UserService u : all) {
            u.close(); // 각 UserService 가 readUTF 예외를 받고 스스로 정리
        }
        log("서버 종료");
    }

    // ==================================================================
    // 접속·로그인 (서버 락)
    // ==================================================================

    /**
     * AcceptServer 가 새 접속마다 부른다.
     * @return 서버가 이미 멈췄으면 false (그 접속은 닫아야 함)
     */
    synchronized boolean addConnection(UserService user) {
        if (stopped) {
            return false;
        }
        connections.add(user);
        return true;
    }

    /**
     * 로그인. 닉네임이 겹치지 않으면 번호를 주고 LOGIN_OK, 이어서 ROOM_LIST 를 보낸다.
     * 서버 락 안에서 둘 다 보내므로 LOGIN_OK 보다 로비 방송(ROOM_LIST)이 먼저 도착하는 일이 없다.
     *
     * @return 닉네임이 이미 쓰이고 있으면 false
     */
    public synchronized boolean login(UserService user, String nickname) {
        for (UserService p : players) {
            if (p.nickname().equals(nickname)) {
                return false;
            }
        }
        int id = nextPlayerId++;
        user.setLogin(id, nickname);
        players.add(user);
        log("로그인: " + user.label() + " (접속 " + connections.size() + "명, 로그인 " + players.size() + "명)");
        user.send(Protocol.loginOk(id, nickname));
        user.send(roomListMessage());
        return true;
    }

    /** 연결이 끊긴 사람을 접속·로그인 목록에서 뺀다 (닉네임이 풀린다) */
    synchronized void removeUser(UserService user) {
        connections.remove(user);
        players.remove(user);
    }

    // ==================================================================
    // 방 목록 (서버 락)
    // ==================================================================

    /** 방을 만들고 만든 사람을 넣은 뒤 목록에 올린다 (비밀번호 없는 방) */
    public synchronized Room createRoom(UserService creator, String name) {
        return createRoom(creator, name, "");
    }

    /** 방을 만들고 만든 사람을 넣은 뒤 목록에 올린다. password 가 비면 누구나 들어올 수 있는 방 */
    public synchronized Room createRoom(UserService creator, String name, String password) {
        Room room = new Room(nextRoomId++, name, log, threatIdleSeconds * 1000L);
        room.initPassword(password);
        room.join(creator, Protocol.cleanPassword(password)); // 만든 사람은 정한 비밀번호로. 목록에 올리기 전이라 다른 사람이 먼저 들어올 틈이 없다
        rooms.put(room.id(), room);
        boolean locked = !Protocol.cleanPassword(password).isEmpty();
        log("방 만들기: " + room.id() + "번 \"" + name + "\" (" + creator.label() + ")" + (locked ? " 비밀번호 있음" : ""));
        return room;
    }

    /** 방 번호로 찾기. 없으면 null */
    public synchronized Room findRoom(int roomId) {
        return rooms.get(roomId);
    }

    /** 빈 방을 목록에서 지운다 */
    public synchronized void removeRoom(Room room) {
        rooms.remove(room.id(), room);
    }

    // ---- 경쟁 방 ----

    /**
     * 경쟁 방을 만들고 만든 사람을 넣는다 (들어가자마자 RACE_START).
     * @return 만든 방. 만든 사람이 못 들어가는 일은 없다(빈 방, 같은 비밀번호)
     */
    public synchronized RaceRoom createRace(UserService creator, String name, String password,
                                            int minutes, int maxPlayers) {
        RaceRoom room = new RaceRoom(nextRoomId++, name, password, minutes, maxPlayers, records, log);
        if (raceStageMs > 0) room.setStageMs(raceStageMs);
        room.join(creator, Protocol.cleanPassword(password));
        races.put(room.id(), room);
        log("경쟁 방 만들기: " + room.id() + "번 \"" + name + "\" " + room.minutes() + "분 최대 "
                + RaceRoom.clampMax(maxPlayers) + "명 (" + creator.label() + ")"
                + (Protocol.cleanPassword(password).isEmpty() ? "" : " 비밀번호 있음"));
        return room;
    }

    /** 경쟁 방 번호로 찾기. 없으면 null */
    public synchronized RaceRoom findRace(int roomId) {
        return races.get(roomId);
    }

    /** 빈 경쟁 방을 목록에서 지운다 */
    public synchronized void removeRace(RaceRoom room) {
        races.remove(room.id(), room);
    }

    /** 한 사람에게 방 목록 (ROOM_LIST 요청의 답) */
    public synchronized void sendRoomListTo(UserService user) {
        user.send(roomListMessage());
    }

    /**
     * 로비에 있는 사람(로그인했고 방에 없는 사람) 모두에게 방 목록.
     * 방이 생기거나, 인원이 바뀌거나, 게임이 시작·끝날 때 부른다.
     * 서버 락 안에서 만들고 보내므로, 두 스레드가 동시에 불러도 옛 목록이 새 목록 뒤에 도착하지 않는다.
     */
    public synchronized void sendRoomListToLobby() {
        String msg = roomListMessage();
        for (UserService p : players) {
            if (p.room() == null && p.race() == null) {
                p.send(msg);
            }
        }
    }

    /** ROOM_LIST 메시지 (서버 락 안에서 부름) */
    private String roomListMessage() {
        return Protocol.roomList(roomSummaries());
    }

    private List<RoomSummary> roomSummaries() {
        List<RoomSummary> list = new ArrayList<>();
        for (Room r : rooms.values()) {
            RoomSummary s = r.summary(); // 서버 락 → 방 락 (허용된 순서)
            if (s.playerCount() > 0) {
                list.add(s);
            }
        }
        for (RaceRoom r : races.values()) {
            RoomSummary s = r.summary();
            if (s.playerCount() > 0) {
                list.add(s);
            }
        }
        list.sort((a, b) -> Integer.compare(a.roomId(), b.roomId())); // 만든 순서
        return list;
    }

    // ==================================================================
    // 타이머
    // ==================================================================

    /** 0.1초마다: 모든 방의 tick (박사의 인형·연타·게임오버 화면 시간, STATE 로그 요약) */
    private void tickRooms() {
        long now = Room.now();
        for (Room r : roomsCopy()) { // 서버 락은 복사할 때만 잡고, 방 락은 하나씩
            try {
                r.tick(now);
            } catch (RuntimeException e) {
                // 예외가 밖으로 나가면 ScheduledExecutorService 가 이후 실행을 조용히 멈추므로 여기서 잡는다
                log("방 " + r.id() + " 타이머 오류: " + e);
            }
        }
        for (RaceRoom r : racesCopy()) {
            try {
                r.tick(now);
            } catch (RuntimeException e) {
                log("경쟁 방 " + r.id() + " 타이머 오류: " + e);
            }
        }
    }

    // ==================================================================
    // 조회 (서버 로그 창·콘솔·테스트용)
    // ==================================================================

    /** 접속한 사람 수 (로그인 전 포함) */
    public synchronized int getConnectionCount() {
        return connections.size();
    }

    /** 로그인한 사람 수 */
    public synchronized int getPlayerCount() {
        return players.size();
    }

    /** 방 목록 */
    public synchronized List<RoomSummary> getRoomSummaries() {
        return roomSummaries();
    }

    private synchronized List<Room> roomsCopy() {
        return new ArrayList<>(rooms.values());
    }

    private synchronized List<RaceRoom> racesCopy() {
        return new ArrayList<>(races.values());
    }

    public void log(String message) {
        log.log(message);
    }

    /** 이 PC 의 IPv4 주소들 (같은 와이파이의 다른 PC 가 접속할 때 쓸 주소) */
    private static List<String> localAddresses() {
        List<String> result = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address) {
                        result.add(a.getHostAddress());
                    }
                }
            }
        } catch (SocketException e) {
            // 주소를 못 구해도 서버는 돌아간다
        }
        return result;
    }
}
