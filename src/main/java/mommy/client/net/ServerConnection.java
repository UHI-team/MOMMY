package mommy.client.net;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import mommy.client.api.NetEventListener;
import mommy.client.api.NetworkClient;
import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 서버와의 통신 (NetworkClient 구현). 소켓 하나에 수신 스레드·송신 스레드를 따로 붙인다.
 *
 * 스레드 구조
 *   [EDT·게임 루프]  login(), sendChat(), sendSwitch(), sendMash() ... ──offer──▶ 송신 큐 ──take──▶ [송신 스레드] writeUTF + flush
 *   [STATE 타이머]  초당 30번 source.get() → STATE ──▶ 송신 큐 (대기 중인 STATE 는 최신 1개만)
 *   [수신 스레드]   readUTF 반복 ─┬─ STATE  → 보간 버퍼(OpponentInterpolator), 리스너로는 안 감
 *                               └─ 그 밖  → 해석 → SwingUtilities.invokeLater → [EDT] NetEventListener
 *                                          (12주차 DOLL 은 초당 10번 오지만 리스너로 보낸다. UI 가 받은 위치를 따라 부드럽게 그린다)
 *
 * 12주차 송신(SWITCH·MASH·FALL_OUT)
 *   STATE 와 달리 "한 번 = 한 번"이라 최신 것으로 합치지 않고 큐에 넣은 순서대로 하나씩 보낸다.
 *   STATE 를 최신 1개로 줄이는 putLatestState 는 "STATE|" 로 시작하는 줄만 빼므로 MASH·SWITCH 는 건드리지 않는다.
 *   MASH 는 스페이스를 누를 때마다 오므로(초당 10번 넘게) 네트워크가 밀리면 큐에 쌓일 수 있다.
 *   그래도 다른 메시지(SWITCH, SCENE_DONE 등)가 들어갈 자리를 남기려고, 아직 못 보낸 MASH 가
 *   MASH_PENDING_LIMIT 개 이상이면 더 누른 것은 버린다(putMash). 서버는 한 사람 연타를 한 판에 그만큼까지만
 *   세므로(초당 14번 × 5초) 그 이상 쌓인 것은 보내도 소용이 없다.
 *
 * 왜 수신·송신 스레드를 나누나?
 *   readUTF() 는 서버가 무언가 보낼 때까지 멈춰서 기다리고(블로킹), writeUTF() 도 네트워크가 밀리면 멈출 수 있다.
 *   한 스레드로 둘 다 하면 "받기를 기다리는 동안 내 위치를 못 보내는" 일이 생긴다. 그래서 둘을 나눴다.
 *   또 EDT·게임 루프가 writeUTF 를 직접 부르면 네트워크가 느릴 때 화면과 물리가 같이 멈춘다.
 *   그래서 부르는 쪽은 큐에 넣고 바로 돌아가고, 실제 쓰기는 송신 스레드 혼자 한다
 *   (쓰는 스레드가 하나뿐이라 두 메시지가 섞여 써질 일도 없다).
 *
 * 왜 리스너는 EDT 에서 부르나?
 *   Swing 은 스레드 안전하지 않아서 화면은 EDT 에서만 바꿔야 한다. 컨트롤러도 "이벤트는 모두 EDT 에서 온다"는
 *   약속 덕분에 자기 상태(방, 내 번호 등)를 락 없이 다룬다. 그래서 수신 스레드는 해석까지만 하고
 *   리스너 호출은 invokeLater 로 EDT 에 넘긴다. 해석은 수신 스레드에서 끝내므로, 이상한 메시지는
 *   여기서 로그만 찍고 건너뛸 수 있다(수신 스레드가 죽지 않는다).
 *
 * 끊김
 *   서버가 끊거나 송수신 중 IOException 이 나면 정리하고 onDisconnected(이유)를 EDT 에서 한 번 부른다.
 *   사용자가 disconnect() 를 부른 경우에는 부르지 않는다. 스레드는 모두 데몬이고 끊길 때 함께 끝난다.
 *
 * 담당: 클라이언트 네트워크팀
 */
public class ServerConnection implements NetworkClient {

    /** 접속 시간 제한 (ms). 주소를 잘못 넣었을 때 한없이 기다리지 않게 */
    static final int CONNECT_TIMEOUT_MS = 5000;
    /** 송신 큐 최대 길이. 꽉 차면 버리고 로그 (부르는 쪽을 절대 막지 않기 위해) */
    static final int SEND_QUEUE_LIMIT = 1000;
    /** disconnect() 때 큐에 남은 메시지(예: LEAVE)를 마저 보내도록 기다려 주는 최대 시간 (ms) */
    static final int CLOSE_FLUSH_WAIT_MS = 300;
    /** 통계 로그 간격 (초). STATE 송신 중일 때만 찍는다 */
    static final int STATS_LOG_SECONDS = 5;
    /**
     * 송신 큐에서 기다릴 수 있는 MASH 최대 개수 = 서버가 한 판에 한 사람 몫으로 셀 수 있는 최대 연타 (14 × 5초 = 70).
     * 네트워크가 밀려도 MASH 가 큐 한도(1000)를 다 차지해 SWITCH·SCENE_DONE 같은 메시지가 버려지는 일을 막는다.
     */
    static final int MASH_PENDING_LIMIT = GameConfig.MASH_MAX_PER_SECOND * GameConfig.MASH_DURATION_MS / 1000;

    /** 송신 스레드에게 "여기까지 보내고 끝내라"를 알리는 표시. Protocol 이 만드는 메시지와 겹치지 않는다 */
    private static final String CLOSE_MARK = "<CLOSE>";

    /** DOLL_GONE 이유로 올 수 있는 값 (그 밖의 값은 건너뜀) */
    private static final String[] DOLL_GONE_REASONS = {Protocol.GONE_PUSHED, Protocol.GONE_ESCAPED, Protocol.GONE_RESET};

    /**
     * 접속 한 번(connect ~ 끊김)에 쓰는 소켓·스트림·큐·스레드 묶음.
     * 다시 접속하면 새 Session 을 만들기 때문에, 옛 연결의 스레드가 늦게 깨어나도 새 연결을 건드리지 못한다.
     */
    private static final class Session {
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        final BlockingQueue<String> sendQueue = new LinkedBlockingQueue<>(SEND_QUEUE_LIMIT);
        /** 송신이 밀려 버린 MASH 수 (로그를 가끔만 찍으려고 센다) */
        final AtomicInteger droppedMash = new AtomicInteger();
        Thread receiveThread;
        Thread sendThread;
        /** 사용자가 disconnect() 를 불렀으면 true. 이 연결에서 온 이벤트(끊김 포함)는 리스너에 알리지 않는다 */
        volatile boolean closedByUser;
        private boolean closed;

        Session(Socket socket) throws IOException {
            this.socket = socket;
            this.in = new DataInputStream(socket.getInputStream());
            this.out = new DataOutputStream(socket.getOutputStream());
        }

        /** 닫힘으로 표시. 처음 부른 쪽만 true → 수신·송신 스레드와 disconnect() 가 겹쳐도 정리는 한 번만 */
        synchronized boolean markClosed() {
            if (closed) return false;
            closed = true;
            return true;
        }

        synchronized boolean isClosed() {
            return closed;
        }
    }

    private volatile NetEventListener listener;
    /** 지금(또는 마지막) 연결. 한 번도 접속하지 않았으면 null */
    private volatile Session session;

    /** 상대 STATE 보간 버퍼 (수신 스레드가 넣고 EDT 가 꺼냄) */
    private final OpponentInterpolator opponent = new OpponentInterpolator();
    /** 경쟁 모드: 사람마다 STATE 보간 버퍼 (playerId → 버퍼). 수신 스레드가 넣고 EDT·게임 루프가 꺼냄 */
    private final java.util.concurrent.ConcurrentHashMap<Integer, OpponentInterpolator> racers =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** 3D 탈출: 상대 FSTATE 보간 버퍼 */
    private final mommy.client.fps.FpsInterpolator escapeOpponent = new mommy.client.fps.FpsInterpolator();
    private final NetStats stats = new NetStats(System.nanoTime());
    private volatile boolean statsLogging = true;

    // ---- STATE 송신 타이머 (stateLock 으로 시작·정지를 한 번에 하나씩) ----
    private final Object stateLock = new Object();
    private ScheduledExecutorService stateTimer;
    private volatile Supplier<PlayerState> stateSource;

    @Override
    public void setListener(NetEventListener listener) {
        this.listener = listener;
    }

    // ==================================================================
    // 접속 · 끊기
    // ==================================================================

    @Override
    public void connect(String host, int port) throws IOException {
        disconnect(); // 이미 연결돼 있으면 먼저 정리 (사용자 요청이므로 onDisconnected 는 안 부름)

        Socket socket = new Socket();
        Session s;
        try {
            // Nagle 알고리즘 끄기. Nagle 은 앞에서 보낸 데이터의 ACK 를 못 받았을 때 작은 패킷을 모아 두었다 보낸다.
            // 10주차 실험(LatencyTest, 33ms 간격 300번 왕복)에서는 localhost 라 켜고 끈 차이가 거의 없었다
            // (평균 0.2~0.3ms, 켰을 때 최대값만 한 번 20.7ms 로 튐). 같은 PC 안에서는 ACK 가 바로 와서 기다릴 일이 없기 때문.
            // 하지만 PC 두 대(와이파이)에서는 ACK 가 늦어 STATE 가 모여서 갈 수 있으므로,
            // 50바이트 남짓을 초당 30번 보내는 STATE 를 바로바로 보내도록 끈다.
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS); // 5초 넘으면 IOException
            s = new Session(socket);
        } catch (IOException e) {
            closeQuietly(socket);
            throw e;
        } catch (IllegalArgumentException e) {
            // 포트가 0~65535 밖이거나 주소가 비었을 때. 컨트롤러는 IOException 만 잡으므로 바꿔서 던진다
            closeQuietly(socket);
            throw new IOException("잘못된 주소 또는 포트: " + host + ":" + port, e);
        }

        s.receiveThread = newDaemonThread(() -> receiveLoop(s), "net-receive");
        s.sendThread = newDaemonThread(() -> sendLoop(s), "net-send");
        session = s;
        s.receiveThread.start();
        s.sendThread.start();
        log("접속: " + host + ":" + port);
    }

    @Override
    public boolean isConnected() {
        Session s = session;
        return s != null && !s.isClosed();
    }

    @Override
    public void disconnect() {
        Session s = session;
        if (s == null) return;
        // 이 연결에서 오는 이벤트는 이제 리스너로 보내지 않는다 (이미 EDT 에 예약된 끊김 알림도 막힌다)
        s.closedByUser = true;
        if (!s.markClosed()) return; // 서버 쪽에서 이미 끊겨 정리된 연결

        stopStateStream();
        stopEscapeStream();
        // 큐에 남은 메시지(예: 종료 직전에 넣은 LEAVE)는 보내고 끝내도록 표시를 넣고 잠깐 기다린다
        s.sendQueue.offer(CLOSE_MARK);
        joinQuietly(s.sendThread, CLOSE_FLUSH_WAIT_MS);
        // 소켓을 닫으면 readUTF 에서 기다리던 수신 스레드도 예외로 빠져나와 끝난다
        closeQuietly(s.socket);
        s.sendThread.interrupt();
        opponent.clear();
        racers.clear();
        escapeOpponent.clear();
        log("접속 끊음 (사용자 요청)");
    }

    /** 서버가 끊었거나 송수신 중 오류: 정리하고 onDisconnected 를 EDT 에서 한 번 */
    private void connectionLost(Session s, String reason) {
        if (!s.markClosed()) return; // 이미 정리됨 (disconnect() 했거나 다른 스레드가 먼저 처리)

        stopStateStream();
        stopEscapeStream();
        closeQuietly(s.socket);    // 다른 쪽 스레드(수신 또는 송신)도 예외로 빠져나오게
        s.sendThread.interrupt();  // take() 에서 기다리는 송신 스레드 깨우기
        opponent.clear();
        racers.clear();
        escapeOpponent.clear();
        log("연결 끊김: " + reason);
        // 예약해 둔 알림이 EDT 에서 실행되기 전에 사용자가 disconnect() 를 불렀다면 post 가 알아서 건너뛴다
        post(s, l -> l.onDisconnected(reason));
    }

    // ==================================================================
    // 수신 스레드
    // ==================================================================

    private void receiveLoop(Session s) {
        try {
            while (true) {
                String line = s.in.readUTF(); // 메시지 하나가 올 때까지 기다림 (블로킹)
                if (s.isClosed()) break;      // 그 사이 정리된 연결이면 받은 것도 버린다
                handleLine(s, line);
            }
        } catch (EOFException e) {
            connectionLost(s, "서버가 연결을 끊었습니다");
        } catch (IOException e) {
            connectionLost(s, "수신 오류: " + e.getMessage());
        }
    }

    /** 받은 한 줄 처리. 형식이 이상하면 로그만 찍고 건너뛴다 (수신 스레드가 죽으면 안 됨) */
    private void handleLine(Session s, String line) {
        try {
            Message m = Message.parse(line);
            if (m.is(Protocol.FSTATE)) {
                // 3D 탈출: 상대 FSTATE 도 초당 30번 오므로 STATE 처럼 보간 버퍼에만 넣는다
                escapeOpponent.add(System.nanoTime(), Protocol.parseRelayedFstate(m));
            } else if (m.is(Protocol.STATE)) {
                // 초당 30번 오므로 EDT 로 보내지 않고 받은 시각과 함께 보간 버퍼에만 넣는다
                PlayerState state = Protocol.parseRelayedState(m);
                long now = System.nanoTime();
                opponent.add(now, state);
                // 경쟁 모드는 여러 사람이 보내므로 보낸 사람(playerId)마다 따로 보간한다
                racers.computeIfAbsent(m.intArg(0), k -> new OpponentInterpolator()).add(now, state);
                stats.stateReceived(now);
            } else {
                dispatch(s, m);
            }
        } catch (RuntimeException e) {
            log("이상한 메시지 건너뜀: \"" + line + "\" (" + e.getMessage() + ")");
        }
    }

    /**
     * STATE 를 뺀 메시지를 해석해서 맞는 리스너 메서드를 EDT 에 예약한다.
     * 값 꺼내기(intArg 등)는 여기, 수신 스레드에서 끝낸다. 실패하면 예외 → handleLine 이 로그 찍고 건너뜀.
     */
    private void dispatch(Session s, Message m) {
        switch (m.command()) {
            case Protocol.LOGIN_OK -> {
                int id = m.intArg(0);
                String nickname = m.arg(1);
                post(s, l -> l.onLoginOk(id, nickname));
            }
            case Protocol.RACE_START -> {
                Protocol.RaceStart rs = Protocol.parseRaceStart(m);
                post(s, l -> l.onRaceStart(rs));
            }
            case Protocol.RACE_PLAYERS -> {
                List<Protocol.RacePlayer> players = Protocol.parseRacePlayers(m);
                post(s, l -> l.onRacePlayers(players));
            }
            case Protocol.RACE_JOINED -> {
                int id = m.intArg(0);
                String nick = m.arg(1);
                post(s, l -> l.onRaceJoined(id, nick));
            }
            case Protocol.RACE_FINISH -> {
                int id = m.intArg(0);
                String nick = m.arg(1);
                long ms = m.longArg(2);
                int rank = m.intArg(3);
                boolean pb = m.boolArg(4);
                post(s, l -> l.onRaceFinish(id, nick, ms, rank, pb));
            }
            case Protocol.RACE_RECORDS -> {
                mommy.common.RaceMap map = mommy.common.RaceMap.parse(m.arg(0));
                List<Protocol.RaceRecord> recs = Protocol.parseRaceRecords(m);
                post(s, l -> l.onRaceRecords(map, recs));
            }
            case Protocol.LOGIN_FAIL -> {
                String reason = m.argOr(0, "");
                post(s, l -> l.onLoginFail(reason));
            }
            case Protocol.ROOM_LIST -> {
                List<RoomSummary> rooms = Protocol.parseRoomList(m);
                post(s, l -> l.onRoomList(rooms));
            }
            case Protocol.ROOM_STATE -> {
                RoomState room = Protocol.parseRoomState(m);
                post(s, l -> l.onRoomState(room));
            }
            case Protocol.START -> {
                int roomId = m.intArg(0);
                post(s, l -> l.onGameStart(roomId));
            }
            case Protocol.SCENE_PLAY -> {
                SceneId scene = sceneArg(m, 0);
                post(s, l -> l.onScenePlay(scene));
            }
            case Protocol.SCENE_PROGRESS -> {
                SceneId scene = sceneArg(m, 0);
                int done = m.intArg(1);
                int total = m.intArg(2);
                post(s, l -> l.onSceneProgress(scene, done, total));
            }
            case Protocol.CLIMB_START -> post(s, NetEventListener::onClimbStart);
            case Protocol.CHECKPOINT -> {
                int playerId = m.intArg(0);
                int index = m.intArg(1);
                post(s, l -> l.onCheckpoint(playerId, index));
            }
            case Protocol.CLEAR -> {
                long elapsedMs = m.longArg(0);
                post(s, l -> l.onClear(elapsedMs));
            }
            case Protocol.GAME_OVER -> post(s, NetEventListener::onGameOver);
            case Protocol.HELP_REQ -> {
                int fromId = m.intArg(0);
                String fromNickname = m.argOr(1, "");
                post(s, l -> l.onHelpRequest(fromId, fromNickname));
            }
            case Protocol.HELP_STATE -> {
                int helperId = m.intArg(0);
                int targetId = m.intArg(1);
                String state = m.argOr(2, Protocol.HELP_NONE);
                String reason = m.argOr(3, "");
                post(s, l -> l.onHelpState(helperId, targetId, state, reason));
            }
            case Protocol.HELP_RESULT -> {
                int targetId = m.intArg(0);
                boolean ok = m.boolArg(1);
                double x = doubleArgOrZero(m, 2); // 실패면 좌표가 비어 올 수도 있어서
                double y = doubleArgOrZero(m, 3);
                String reason = m.argOr(4, "");
                post(s, l -> l.onHelpResult(targetId, ok, x, y, reason));
            }
            case Protocol.THREAT -> {
                String kind = m.arg(0);
                double x = m.doubleArg(1);
                double y = m.doubleArg(2);
                int durationMs = m.intArg(3);
                post(s, l -> l.onThreat(kind, x, y, durationMs));
            }
            case Protocol.CHAT -> {
                int playerId = m.intArg(0);
                String nickname = m.arg(1);
                String text = m.argOr(2, "");
                post(s, l -> l.onChat(playerId, nickname, text));
            }
            case Protocol.LEAVE -> {
                int playerId = m.intArg(0);
                String nickname = m.argOr(1, "");
                post(s, l -> l.onPlayerLeft(playerId, nickname));
            }
            case Protocol.ERROR -> {
                String code = m.arg(0);
                String description = m.argOr(1, "");
                post(s, l -> l.onError(code, description));
            }

            // ---------------- 12주차: 협동 장치·박사의 인형·게임오버 ----------------
            case Protocol.DEVICE -> {
                String deviceId = textArg(m, 0);
                boolean on = flagArg(m, 1);
                post(s, l -> l.onDeviceState(deviceId, on));
            }
            case Protocol.DOLL -> {
                // 초당 10번 오지만 STATE 와 달리 리스너로 보낸다 (UI 가 받은 위치를 향해 부드럽게 따라가게 그린다)
                int dollId = m.intArg(0);
                String kind = oneOfArg(m, 1, GameConfig.DOLL_KINDS);
                double x = finiteArg(m, 2);
                double y = finiteArg(m, 3);
                int targetId = m.intArg(4);
                post(s, l -> l.onDoll(dollId, kind, x, y, targetId));
                // 덤벼들기 상태 (덧붙임 값, 예전 서버는 안 보냄 → 쫓는 중)
                String mode = m.argOr(5, Protocol.DOLL_CHASE);
                String knownMode = Protocol.DOLL_WINDUP.equals(mode) || Protocol.DOLL_LUNGE.equals(mode) ? mode : Protocol.DOLL_CHASE;
                post(s, l -> l.onDollMode(dollId, knownMode));
            }
            case Protocol.DOLL_GONE -> {
                int dollId = m.intArg(0);
                String base = oneOfArg(m, 1, DOLL_GONE_REASONS);
                // DOLL_GONE|id|ESCAPED|DODGED = 덤벼든 인형을 몸으로 피함
                String reason = Protocol.GONE_DODGED.equals(m.argOr(2, "")) ? Protocol.GONE_DODGED : base;
                post(s, l -> l.onDollGone(dollId, reason));
            }
            case Protocol.MASH_START -> {
                int dollId = m.intArg(0);
                int targetId = m.intArg(1);
                int required = intArgIn(m, 2, 1, Integer.MAX_VALUE);   // 0 이하면 게이지를 그릴 수 없다
                int durationMs = intArgIn(m, 3, 1, Integer.MAX_VALUE);
                post(s, l -> l.onMashStart(dollId, targetId, required, durationMs));
            }
            case Protocol.MASH_PROGRESS -> {
                int count = intArgIn(m, 0, 0, Integer.MAX_VALUE);     // 마지막 한 번에 필요 수를 넘을 수는 있다
                int required = intArgIn(m, 1, 1, Integer.MAX_VALUE);
                post(s, l -> l.onMashProgress(count, required));
            }
            case Protocol.MASH_RESULT -> {
                boolean success = flagArg(m, 0);
                post(s, l -> l.onMashResult(success));
            }
            case Protocol.FALL_GAMEOVER -> {
                int playerId = m.intArg(0);
                int checkpoint = checkpointArg(m, 1);
                post(s, l -> l.onFallGameOver(playerId, checkpoint));
            }
            case Protocol.RESPAWN -> {
                int checkpoint = checkpointArg(m, 0);
                post(s, l -> l.onRespawn(checkpoint));
            }

            // ---------------- 대개편: 정상의 큰 망치 (흐름 팀) ----------------
            case Protocol.SUMMIT_START -> {
                double x = finiteArg(m, 0);
                double y = finiteArg(m, 1);
                post(s, l -> l.onSummitStart(x, y));
            }
            case Protocol.HAMMER_STATE -> {
                int holderId = m.intArg(0);
                double x = finiteArg(m, 1);
                double y = finiteArg(m, 2);
                post(s, l -> l.onHammerState(holderId, x, y));
            }
            case Protocol.POT_STATE -> {
                int playerId = m.intArg(0);
                int hits = intArgIn(m, 1, 0, Integer.MAX_VALUE);
                boolean broken = flagArg(m, 2);
                post(s, l -> l.onPotState(playerId, hits, broken));
            }
            // ===== 3D 탈출 (ESCAPE) =====
            case Protocol.ESCAPE_START -> {
                int keySpot = m.intArg(0);
                double x = finiteArg(m, 1);
                double z = finiteArg(m, 2);
                int keySpot1 = m.argCount() > 3 ? m.intArg(3) : -1;
                post(s, l -> l.onEscapeStart(keySpot, x, z, keySpot1));
            }
            case Protocol.KEY_STATE -> {
                int holder = m.intArg(0);
                int index = m.argCount() > 1 ? intArgIn(m, 1, 0, mommy.common.escape.EscapeRules.KEY_COUNT - 1) : 0;
                post(s, l -> l.onKeyState(holder, index));
            }
            case Protocol.KEY_MOVE -> {
                int index = intArgIn(m, 0, 0, mommy.common.escape.EscapeRules.KEY_COUNT - 1);
                int spot = m.intArg(1);
                post(s, l -> l.onKeyMove(index, spot));
            }
            case Protocol.EXIT_STATE -> {
                boolean open = flagArg(m, 0);
                post(s, l -> l.onExitState(open));
            }
            case Protocol.FDOLL -> {
                int id = m.intArg(0);
                String kind = textArg(m, 1);
                double x = finiteArg(m, 2);
                double z = finiteArg(m, 3);
                double yaw = finiteArg(m, 4);
                post(s, l -> l.onFDoll(id, kind, x, z, yaw));
            }
            case Protocol.ESCAPE_CAUGHT -> {
                int playerId = m.intArg(0);
                post(s, l -> l.onEscapeCaught(playerId));
            }
            case Protocol.FSWING -> {
                int playerId = m.intArg(0);
                String kind = textArg(m, 1);
                double x = finiteArg(m, 2);
                double y = finiteArg(m, 3);
                double z = finiteArg(m, 4);
                post(s, l -> l.onEscapeSwing(playerId, kind, x, y, z));
            }
            default -> log("모르는 메시지 건너뜀: \"" + m.raw() + "\"");
        }
    }

    /**
     * 리스너 호출을 EDT 에 예약한다 (SwingUtilities.invokeLater).
     * 실행될 때 사용자가 이미 이 연결을 끊었으면(disconnect) 건너뛴다.
     */
    private void post(Session s, Consumer<NetEventListener> call) {
        SwingUtilities.invokeLater(() -> {
            NetEventListener l = listener;
            if (l != null && !s.closedByUser) {
                call.accept(l);
            }
        });
    }

    // ==================================================================
    // 송신 스레드
    // ==================================================================

    private void sendLoop(Session s) {
        try {
            while (true) {
                String line = s.sendQueue.take(); // 보낼 것이 생길 때까지 기다림
                if (CLOSE_MARK.equals(line)) break; // disconnect(): 앞에 쌓인 것은 다 보냈으니 끝
                s.out.writeUTF(line);
                s.out.flush();
                if (isStateLine(line)) stats.stateSent();
            }
        } catch (InterruptedException e) {
            // 연결 정리 중에 깨움 → 그냥 끝낸다
        } catch (IOException e) {
            connectionLost(s, "송신 오류: " + e.getMessage());
        }
    }

    /** 송신 큐에 넣고 바로 돌아온다. 어느 스레드에서 불러도 안전하고 막히지 않는다. */
    private void send(String line) {
        Session s = session;
        if (s == null || s.isClosed()) {
            log("연결 안 됨, 보내지 않음: " + line);
            return;
        }
        if (!s.sendQueue.offer(line)) {
            log("송신 큐가 가득 차서 버림: " + line);
        }
    }

    private static boolean isStateLine(String line) {
        return line.startsWith(Protocol.STATE + Protocol.SEPARATOR);
    }

    private static boolean isFstateLine(String line) {
        return line.startsWith(Protocol.FSTATE + Protocol.SEPARATOR);
    }

    // ==================================================================
    // STATE 송신 (초당 30번)
    // ==================================================================

    @Override
    public void startStateStream(Supplier<PlayerState> source) {
        if (source == null) {
            log("startStateStream(null) 무시");
            return;
        }
        synchronized (stateLock) {
            if (stateTimer != null) {
                stateSource = source; // 이미 돌고 있으면 source 만 바꾼다
                return;
            }
            if (!isConnected()) {
                log("연결 안 됨, STATE 송신을 시작하지 않음");
                return;
            }
            stateSource = source;
            stats.reset(System.nanoTime());
            stateTimer = Executors.newSingleThreadScheduledExecutor(r -> newDaemonThread(r, "net-state-timer"));
            long periodNanos = 1_000_000_000L / GameConfig.STATE_SEND_HZ; // 30Hz → 약 33.3ms
            // scheduleAtFixedRate: 시작 시각 기준으로 일정 간격 (sleep 을 반복하는 것과 달리 오차가 쌓이지 않음)
            stateTimer.scheduleAtFixedRate(this::sendStateTick, 0, periodNanos, TimeUnit.NANOSECONDS);
            stateTimer.scheduleAtFixedRate(this::logStats, STATS_LOG_SECONDS, STATS_LOG_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Override
    public void stopStateStream() {
        synchronized (stateLock) {
            stateSource = null;
            if (stateTimer != null) {
                stateTimer.shutdownNow();
                stateTimer = null;
            }
        }
    }

    /** STATE 타이머 스레드가 초당 30번 부른다 */
    private void sendStateTick() {
        // 여기서 예외가 밖으로 나가면 scheduleAtFixedRate 가 조용히 멈춰 버리므로 전부 잡는다
        try {
            Supplier<PlayerState> source = stateSource;
            Session s = session;
            if (source == null || s == null || s.isClosed()) return;

            PlayerState state = source.get();
            if (state == null) return; // 게임이 아직 준비 전 → 이번 회차는 건너뜀

            if (putLatestState(s.sendQueue, Protocol.state(state))) stats.stateDropped();
        } catch (RuntimeException e) {
            log("STATE 만들기 실패: " + e);
        }
    }

    /**
     * 네트워크가 밀려 아직 못 보낸 STATE 가 큐에 있으면 빼 버리고 새 STATE 를 넣는다.
     * 위치는 최신 값만 의미가 있으므로, 이렇게 하면 큐에서 기다리는 STATE 는 항상 1개 이하다
     * (다른 메시지는 그대로 순서대로 남는다).
     * @return 오래된 STATE 를 버렸으면 true
     */
    static boolean putLatestState(BlockingQueue<String> queue, String stateLine) {
        boolean dropped = queue.removeIf(ServerConnection::isStateLine);
        if (!queue.offer(stateLine)) log("송신 큐가 가득 차서 STATE 버림");
        return dropped;
    }

    /**
     * MASH 한 번을 송신 큐 맨 뒤에 넣는다. STATE 와 달리 합치지 않고 누른 횟수만큼 순서대로 넣는다.
     * 단, 아직 못 보낸 MASH 가 MASH_PENDING_LIMIT 개 이상이면(네트워크가 밀림) 넣지 않는다.
     * 큐를 한 번 훑어 세지만 큐는 길어야 1000개라 스페이스를 누를 때마다 해도 부담이 없다.
     * @return 넣었으면 true, 밀려서 버렸으면 false
     */
    static boolean putMash(BlockingQueue<String> queue) {
        String line = Protocol.mash();
        long pending = queue.stream().filter(line::equals).count();
        if (pending >= MASH_PENDING_LIMIT) return false;
        return queue.offer(line);
    }

    private void logStats() {
        try {
            if (statsLogging) log(stats.report(System.nanoTime()));
        } catch (RuntimeException e) {
            log("통계 로그 실패: " + e);
        }
    }

    /** 몇 초마다 STATE 통계를 로그로 찍을지 (기본 켬). 컨트롤러는 쓰지 않는 디버그용 */
    public void setStatsLogging(boolean on) {
        statsLogging = on;
    }

    // ==================================================================
    // 상대 보간
    // ==================================================================

    @Override
    public PlayerState sampleOpponent(long nowNanos) {
        return opponent.sample(nowNanos);
    }

    @Override
    public void clearOpponent() {
        opponent.clear();
    }

    @Override
    public java.util.Map<Integer, PlayerState> sampleRacers(long nowNanos) {
        java.util.Map<Integer, PlayerState> out = new java.util.HashMap<>();
        for (java.util.Map.Entry<Integer, OpponentInterpolator> e : racers.entrySet()) {
            PlayerState p = e.getValue().sample(nowNanos);
            if (p != null) out.put(e.getKey(), p);
        }
        return out;
    }

    @Override
    public void clearRacers() {
        racers.clear();
    }

    @Override
    public void removeRacer(int playerId) {
        racers.remove(playerId);
    }

    @Override
    public void createRaceRoom(String roomName, String password, mommy.common.RaceMap map, int maxPlayers) {
        send(Protocol.roomCreateRace(roomName, password, map, maxPlayers));
    }

    @Override
    public void sendRaceFinish() {
        send(Protocol.raceFinish());
    }

    @Override
    public void sendRaceRestart() {
        send(Protocol.raceRestart());
    }

    // ==================================================================
    // 보내기 (모두 Protocol 로 한 줄을 만들어 송신 큐에 넣는다)
    // ==================================================================

    @Override
    public void login(String nickname) {
        send(Protocol.login(nickname));
    }

    @Override
    public void requestRoomList() {
        send(Protocol.roomListRequest());
    }

    @Override
    public void createRoom(String roomName, String password) {
        send(Protocol.roomCreate(roomName, password));
    }

    @Override
    public void joinRoom(int roomId, String password) {
        send(Protocol.roomJoin(roomId, password));
    }

    @Override
    public void setRoomPassword(String password) {
        send(Protocol.roomPassword(password));
    }

    @Override
    public void setStartPoint(mommy.common.StartPoint startPoint) {
        send(Protocol.roomStartAt(startPoint));
    }

    @Override
    public void leaveRoom() {
        send(Protocol.leave());
    }

    @Override
    public void selectRole(Role role) {
        send(Protocol.role(role));
    }

    @Override
    public void setReady(boolean ready) {
        send(Protocol.ready(ready));
    }

    @Override
    public void sceneDone(SceneId scene) {
        send(Protocol.sceneDone(scene));
    }

    @Override
    public void reachCheckpoint(int index) {
        send(Protocol.checkpoint(index));
    }

    @Override
    public void requestHelp() {
        send(Protocol.helpRequest());
    }

    @Override
    public void acceptHelp() {
        send(Protocol.helpAccept());
    }

    @Override
    public void sendChat(String text) {
        send(Protocol.chat(text));
    }

    // ---------------- 12주차: 협동 장치·인형 연타·게임오버 ----------------
    // 셋 다 게임 루프 스레드(SWITCH·FALL_OUT)나 EDT(MASH)에서 바로 불린다. 큐에 넣고 바로 돌아온다.

    @Override
    public void sendSwitch(String deviceId, boolean pressed) {
        if (deviceId == null || deviceId.isBlank()) {
            log("장치id 가 비어서 SWITCH 를 보내지 않음");
            return;
        }
        send(Protocol.switchState(deviceId, pressed));
    }

    @Override
    public void sendMash() {
        Session s = session;
        if (s == null || s.isClosed()) {
            log("연결 안 됨, 보내지 않음: " + Protocol.MASH);
            return;
        }
        if (!putMash(s.sendQueue)) {
            // 밀린 동안 누를 때마다 찍으면 로그가 넘치므로 처음 한 번과 20번마다만 찍는다
            int n = s.droppedMash.incrementAndGet();
            if (n == 1 || n % 20 == 0) log("송신이 밀려 MASH 를 버림 (이 연결에서 " + n + "번째)");
        }
    }

    @Override
    public void sendFallOut(int savePoint) {
        send(Protocol.fallOut(savePoint));
    }

    // ---------------- 대개편: 정상의 큰 망치 (흐름 팀) ----------------

    @Override
    public void sendHammerPick() {
        send(Protocol.hammerPick());
    }

    @Override
    public void sendHammerDrop(double x, double y) {
        send(Protocol.hammerDrop(x, y));
    }

    @Override
    public void sendPotHit() {
        send(Protocol.potHit());
    }

    // ==================================================================
    // 작은 도구
    // ==================================================================

    /** 모르는 장면 이름이면 예외 (→ 그 메시지는 건너뜀) */
    private static SceneId sceneArg(Message m, int i) {
        SceneId scene = SceneId.parse(m.arg(i));
        if (scene == null) throw new IllegalArgumentException("모르는 장면: " + m.arg(i));
        return scene;
    }

    private static double doubleArgOrZero(Message m, int i) {
        return m.argOr(i, "").isBlank() ? 0 : m.doubleArg(i);
    }

    // ---- 12주차 메시지용: 값이 이상하면 예외 → handleLine 이 로그만 찍고 그 메시지를 건너뛴다 ----

    /** 비어 있으면 안 되는 글자 값 (장치id) */
    private static String textArg(Message m, int i) {
        String v = m.arg(i).trim();
        if (v.isEmpty()) throw new IllegalArgumentException(i + "번째 값이 비어 있음");
        return v;
    }

    /**
     * 참·거짓 값. 프로토콜은 1/0 만 쓴다.
     * Message.boolArg 는 "2"·"yes" 같은 값도 조용히 거짓으로 읽으므로, 장치·연타 결과는 1/0 이 아니면 건너뛴다.
     */
    private static boolean flagArg(Message m, int i) {
        String v = m.arg(i).trim();
        if (v.equals("1")) return true;
        if (v.equals("0")) return false;
        throw new IllegalArgumentException(i + "번째 값이 1/0 이 아님: " + v);
    }

    /** min 이상 max 이하인 정수 */
    private static int intArgIn(Message m, int i, int min, int max) {
        int v = m.intArg(i);
        if (v < min || v > max) {
            throw new IllegalArgumentException(i + "번째 값이 범위(" + min + "~" + max + ") 밖: " + v);
        }
        return v;
    }

    /** 되돌아갈 세이브 포인트 번호: 0(맨 처음) ~ 3(마지막 중간 체크포인트). 정상(4)으로 되돌아갈 일은 없다 */
    private static int checkpointArg(Message m, int i) {
        return intArgIn(m, i, 0, GameConfig.STORY_CHECKPOINTS);
    }

    /** 좌표. Double.parseDouble 은 "NaN"·"Infinity" 도 받아 주므로 따로 막는다 (그리면 화면이 깨진다) */
    private static double finiteArg(Message m, int i) {
        double v = m.doubleArg(i);
        if (!Double.isFinite(v)) throw new IllegalArgumentException(i + "번째 값이 유한한 실수가 아님: " + v);
        return v;
    }

    /** 정해진 값 중 하나여야 하는 글자 값 (인형 종류, 인형이 사라진 이유) */
    private static String oneOfArg(Message m, int i, String[] allowed) {
        String v = m.arg(i).trim();
        for (String a : allowed) {
            if (a.equals(v)) return a;
        }
        throw new IllegalArgumentException(i + "번째 값이 " + Arrays.toString(allowed) + " 중 하나가 아님: " + v);
    }

    /** 데몬 스레드: 창을 닫아 main 이 끝나면 같이 끝난다 (JVM 이 이 스레드를 기다리지 않음) */
    private static Thread newDaemonThread(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    private static void joinQuietly(Thread t, long millis) {
        if (t == null || t == Thread.currentThread()) return;
        try {
            t.join(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // 닫다가 난 오류는 더 할 수 있는 게 없다
        }
    }

    // ==================================================================
    // ===== 3D 탈출 (ESCAPE) =====  내 FSTATE 송신(초당 30번, 최신 1개만), 상대 보간, KEY_PICK·DOOR_OPEN
    // ==================================================================

    private final Object escapeLock = new Object();
    private ScheduledExecutorService escapeTimer;
    private volatile Supplier<mommy.common.escape.FpsState> escapeSource;

    @Override
    public void startEscapeStream(Supplier<mommy.common.escape.FpsState> source) {
        if (source == null) return;
        synchronized (escapeLock) {
            escapeSource = source;
            if (escapeTimer != null) return;
            if (!isConnected()) {
                log("연결 안 됨, FSTATE 송신을 시작하지 않음");
                return;
            }
            escapeTimer = Executors.newSingleThreadScheduledExecutor(r -> newDaemonThread(r, "net-fstate-timer"));
            long period = 1_000_000_000L / mommy.common.escape.EscapeRules.FSTATE_HZ;
            escapeTimer.scheduleAtFixedRate(this::sendEscapeTick, 0, period, TimeUnit.NANOSECONDS);
        }
    }

    @Override
    public void stopEscapeStream() {
        synchronized (escapeLock) {
            escapeSource = null;
            if (escapeTimer != null) {
                escapeTimer.shutdownNow();
                escapeTimer = null;
            }
        }
    }

    private void sendEscapeTick() {
        try {
            Supplier<mommy.common.escape.FpsState> src = escapeSource;
            Session s = session;
            if (src == null || s == null || s.isClosed()) return;
            mommy.common.escape.FpsState st = src.get();
            if (st == null || !st.isFinite()) return;
            putLatestFstate(s.sendQueue, Protocol.fstate(st));
        } catch (RuntimeException e) {
            log("FSTATE 만들기 실패: " + e);
        }
    }

    /** 못 보낸 FSTATE 가 큐에 있으면 빼고 새 것을 넣는다 (STATE 와 같은 방식, 다른 메시지 순서는 그대로) */
    static boolean putLatestFstate(BlockingQueue<String> queue, String line) {
        boolean dropped = queue.removeIf(ServerConnection::isFstateLine);
        if (!queue.offer(line)) log("송신 큐가 가득 차서 FSTATE 버림");
        return dropped;
    }

    @Override
    public mommy.common.escape.FpsState sampleEscapeOpponent(long nowNanos) {
        return escapeOpponent.sample(nowNanos);
    }

    @Override
    public void clearEscapeOpponent() {
        escapeOpponent.clear();
    }

    @Override
    public void sendKeyPick() {
        send(Protocol.keyPick());
    }

    @Override
    public void sendKeyPick(int keyIndex) {
        send(Protocol.keyPick(keyIndex));
    }

    @Override
    public void sendDoorOpen() {
        send(Protocol.doorOpen());
    }

    @Override
    public void sendEscapeSwing(String kind, double x, double y, double z) {
        send(Protocol.fswing(kind, x, y, z));
    }

    static void log(String msg) {
        System.out.println("[net] " + msg);
    }
}
