package mommy.client.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import mommy.client.api.NetEventListener;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * ServerConnection 을 테스트 안의 가짜 서버(포트 0 = 빈 포트 아무거나)에 붙여서 확인한다.
 * 화면 없이(headless) 돌고, EDT 는 SwingUtilities 가 알아서 만든다.
 *
 * 담당: 클라이언트 네트워크팀
 */
@Timeout(value = 15, unit = TimeUnit.SECONDS)
class ServerConnectionTest {

    private ServerConnection net;
    private Recorder recorder;
    private final List<FakeServer> servers = new ArrayList<>();

    @BeforeEach
    void setUp() {
        net = new ServerConnection();
        net.setStatsLogging(false);
        recorder = new Recorder();
        net.setListener(recorder);
    }

    @AfterEach
    void tearDown() {
        net.disconnect();
        for (FakeServer s : servers) s.close();
    }

    /** 가짜 서버를 열고 net 을 접속시킨 뒤, 서버 쪽 소켓을 받아 둔다 */
    private FakeServer connectToFakeServer() throws Exception {
        FakeServer server = new FakeServer();
        servers.add(server);
        net.connect("127.0.0.1", server.port());
        server.acceptClient();
        return server;
    }

    // ------------------------------------------------------------------

    @Test
    void connectThenLoginReachesServer() throws Exception {
        FakeServer server = connectToFakeServer();
        assertTrue(net.isConnected());

        net.login("허윤");
        net.selectRole(Role.DAD);
        net.sendChat("여기 | 위로!");

        assertEquals("LOGIN|허윤", server.next());
        assertEquals("ROLE|DAD", server.next());
        assertEquals("CHAT|여기 / 위로!", server.next()); // Protocol 이 구분자를 바꿔 준다
    }

    @Test
    void serverMessagesArriveOnEdtAndBadLinesAreSkipped() throws Exception {
        FakeServer server = connectToFakeServer();
        RoomState room = new RoomState(1, "허윤의 방", List.of(
                new RoomState.Player(1, "허윤", Role.MOM, true),
                new RoomState.Player(2, "이성수", null, false)));

        server.send(Protocol.loginOk(1, "허윤"));
        server.send("LOGIN_OK|abc|허윤");          // 번호가 숫자가 아님 → 건너뜀
        server.send(Protocol.roomList(List.of(new RoomSummary(1, "허윤의 방", 1, false))));
        server.send("ROOM_LIST|2|1|반쪽");          // 값이 모자람 → 건너뜀
        server.send(Protocol.roomState(room));
        server.send(Protocol.start(1));
        server.send("SCENE_PLAY|NOPE");             // 모르는 장면 → 건너뜀
        server.send(Protocol.scenePlay(SceneId.PROLOGUE));
        server.send(Protocol.sceneProgress(SceneId.PROLOGUE, 1, 2));
        server.send("WHAT_IS_THIS|1");              // 모르는 명령 → 건너뜀
        server.send("");                            // 빈 메시지 → 건너뜀
        server.send(Protocol.climbStart());
        server.send(Protocol.checkpointReached(2, 3));
        server.send(Protocol.helpOffered(2, "이성수"));
        server.send(Protocol.helpResult(1, true, 4.1, 31.3, ""));
        server.send(Protocol.threat(Protocol.THREAT_DOLL, 3.0, 12.0, 4000));
        server.send(Protocol.chatFrom(2, "이성수", "기다려!"));
        server.send(Protocol.clear(312000));
        server.send(Protocol.gameOver());
        server.send(Protocol.left(2, "이성수"));
        server.send(Protocol.loginFail("이미 쓰는 닉네임"));
        server.send(Protocol.error(Protocol.ERR_ROLE_TAKEN, "상대가 이미 고른 역할입니다"));

        String[] expected = {
                "LOGIN_OK 1 허윤",
                "ROOM_LIST 1:허윤의 방:1:false",
                "ROOM_STATE 1 허윤의 방 2 MOM",
                "START 1",
                "SCENE_PLAY PROLOGUE",
                "SCENE_PROGRESS PROLOGUE 1/2",
                "CLIMB_START",
                "CHECKPOINT 2 3",
                "HELP_REQ 2 이성수",
                "HELP_RESULT 1 true 4.1 31.3",
                "THREAT DOLL 3.0 12.0 4000",
                "CHAT 2 이성수 기다려!",
                "CLEAR 312000",
                "GAME_OVER",
                "LEAVE 2 이성수",
                "LOGIN_FAIL 이미 쓰는 닉네임",
                "ERROR ROLE_TAKEN 상대가 이미 고른 역할입니다",
        };
        for (String e : expected) {
            Event ev = recorder.next();
            assertNotNull(ev, "이벤트가 오지 않음: " + e);
            assertEquals(e, ev.text());
            assertTrue(ev.onEdt(), "EDT 가 아닌 스레드에서 불림: " + e);
        }
        flushEdt();
        assertNull(recorder.events.poll(), "건너뛰어야 할 메시지가 리스너로 감");
        assertTrue(net.isConnected(), "이상한 메시지 때문에 연결이 끊기면 안 됨");
    }

    @Test
    void stateStreamSendsAbout30PerSecondAndStops() throws Exception {
        FakeServer server = connectToFakeServer();
        PlayerState me = new PlayerState(3.2, 10.5, 0, 1.571, 1.8, 0, -0.3);
        net.startStateStream(() -> me);

        String first = server.nextState(1000);
        assertNotNull(first, "STATE 가 오지 않음");
        PlayerState got = Protocol.parseClientState(Message.parse(first));
        assertEquals(3.2, got.x(), 1e-3);
        assertEquals(-0.3, got.vy(), 1e-3);

        // 1초 동안 센다: 30개 안팎
        int count = server.countStates(1000);
        assertTrue(count >= 25 && count <= 35, "1초 동안 받은 STATE 수: " + count);

        net.stopStateStream();
        Thread.sleep(100);          // 이미 보내는 중이던 것은 도착하게 두고
        server.received.clear();
        assertEquals(0, server.countStates(300), "정지 뒤에도 STATE 가 옴");
        assertTrue(net.isConnected());
    }

    @Test
    void stateStreamSkipsNullAndSwapsSource() throws Exception {
        FakeServer server = connectToFakeServer();
        AtomicReference<PlayerState> current = new AtomicReference<>(null);

        net.startStateStream(current::get); // 처음엔 null → 보내지 않음
        assertNull(server.nextState(300), "source 가 null 을 줬는데 STATE 가 감");

        current.set(new PlayerState(1, 1, 0, 0, 1, 0, 0));
        assertNotNull(server.nextState(1000));

        // 이미 돌고 있을 때 다시 부르면 source 만 바뀐다
        net.startStateStream(() -> new PlayerState(7, 7, 0, 0, 1, 0, 0));
        long deadline = System.currentTimeMillis() + 1000;
        boolean swapped = false;
        while (!swapped && System.currentTimeMillis() < deadline) {
            String line = server.nextState(200);
            if (line != null && Protocol.parseClientState(Message.parse(line)).x() == 7.0) swapped = true;
        }
        assertTrue(swapped, "source 가 바뀌지 않음");
        // 타이머는 하나뿐이어야 한다 (두 개면 초당 60개가 온다)
        server.received.clear();
        int count = server.countStates(1000);
        assertTrue(count <= 35, "STATE 타이머가 둘 이상 도는 것 같음: " + count);
    }

    @Test
    void pendingStateIsAtMostOneAndAlwaysLatest() {
        // 송신 스레드가 네트워크 때문에 막혀 큐를 못 비우는 상황을 흉내: 큐에 넣기만 한다
        BlockingQueue<String> queue = new LinkedBlockingQueue<>();
        queue.add(Protocol.login("허윤"));
        int dropped = 0;
        for (int i = 1; i <= 10; i++) {
            if (ServerConnection.putLatestState(queue, Protocol.state(new PlayerState(i, 0, 0, 0, 1, 0, 0)))) dropped++;
            if (i == 5) queue.add(Protocol.checkpoint(1));
        }
        assertEquals(9, dropped);
        List<String> left = new ArrayList<>(queue);
        assertEquals(3, left.size(), "대기 중인 STATE 는 1개여야 함: " + left);
        assertEquals("LOGIN|허윤", left.get(0));
        assertEquals("CHECKPOINT|1", left.get(1));    // STATE 가 아닌 메시지는 순서대로 남는다
        assertEquals(10.0, Protocol.parseClientState(Message.parse(left.get(2))).x(), 1e-9); // 최신 것만
    }

    @Test
    void statsReportPerSecond() {
        NetStats stats = new NetStats(0);
        for (int i = 0; i < 30; i++) {
            stats.stateSent();
            stats.stateReceived(i * 33_000_000L);
        }
        stats.stateDropped();
        assertEquals("STATE 보냄 30.0/s (밀려서 버림 1), 받음 30.0/s, 평균 수신 간격 33.0ms",
                stats.report(1_000_000_000L));
        // 보고하면 0부터 다시 센다
        assertEquals("STATE 보냄 0.0/s (밀려서 버림 0), 받음 0.0/s, 평균 수신 간격 0.0ms",
                stats.report(2_000_000_000L));
    }

    @Test
    void receivedStateGoesToInterpolatorNotListener() throws Exception {
        FakeServer server = connectToFakeServer();
        assertNull(net.sampleOpponent(System.nanoTime()));

        server.send(Protocol.relayState(2, new PlayerState(3.2, 10.5, 0, 1.571, 1.8, 0, 0)));
        server.send("STATE|2|abc");                         // 망가진 STATE → 건너뜀
        server.send(Protocol.chatFrom(2, "이성수", "끝"));    // 이 이벤트가 오면 앞의 것은 처리가 끝난 것

        Event ev = recorder.next();
        assertNotNull(ev);
        assertEquals("CHAT 2 이성수 끝", ev.text()); // STATE 는 리스너로 오지 않았다

        PlayerState opp = net.sampleOpponent(System.nanoTime());
        assertNotNull(opp, "받은 STATE 가 보간 버퍼에 없음");
        assertEquals(3.2, opp.x(), 1e-3);
        assertEquals(10.5, opp.y(), 1e-3);

        net.clearOpponent();
        assertNull(net.sampleOpponent(System.nanoTime()));
    }

    @Test
    void serverCloseCallsOnDisconnectedOnceOnEdt() throws Exception {
        FakeServer server = connectToFakeServer();
        net.startStateStream(() -> new PlayerState(0, 0, 0, 0, 1, 0, 0));
        assertNotNull(server.nextState(1000));

        server.closeClient();
        assertTrue(recorder.disconnected.await(3, TimeUnit.SECONDS), "onDisconnected 가 불리지 않음");
        assertFalse(net.isConnected());

        Thread.sleep(200);
        flushEdt();
        List<Event> all = recorder.drain();
        assertEquals(1, all.size(), "끊김 알림은 한 번만: " + all);
        assertTrue(all.get(0).text().startsWith("DISCONNECTED"));
        assertTrue(all.get(0).onEdt());
        assertNetThreadsGone();

        net.login("아무도 안 받음"); // 끊긴 뒤 보내기는 무시 (예외 없음)

        // 같은 객체로 다시 접속할 수 있다
        FakeServer again = connectToFakeServer();
        net.login("다시");
        assertEquals("LOGIN|다시", again.next());
    }

    @Test
    void userDisconnectDoesNotCallOnDisconnectedAndFlushesQueue() throws Exception {
        FakeServer server = connectToFakeServer();
        net.startStateStream(() -> new PlayerState(0, 0, 0, 0, 1, 0, 0));
        assertNotNull(server.nextState(1000));

        net.leaveRoom();
        net.disconnect(); // 큐에 넣어 둔 LEAVE 는 보내고 끊어야 한다
        assertFalse(net.isConnected());

        String last = null;
        for (String line; (line = server.received.poll(1, TimeUnit.SECONDS)) != null; ) {
            last = line; // 앞에 STATE 몇 개가 있을 수 있다
            if (Protocol.LEAVE.equals(line)) break;
        }
        assertEquals(Protocol.LEAVE, last);
        assertTrue(server.eof.await(2, TimeUnit.SECONDS), "서버 쪽에서 연결 종료가 보이지 않음");

        Thread.sleep(300);
        flushEdt();
        assertEquals(1, recorder.disconnected.getCount(), "disconnect() 인데 onDisconnected 가 불림");
        assertNull(recorder.events.poll());
        assertNetThreadsGone();
    }

    @Test
    void loginFailThenServerCloseStaysQuietWhenListenerDisconnects() throws Exception {
        // 컨트롤러는 onLoginFail 에서 net.disconnect() 를 부른다. 서버가 바로 소켓을 닫아도
        // "로그인 실패" 화면 위에 "연결 끊김" 알림이 덮어쓰면 안 된다.
        recorder.disconnectOnLoginFail = net;
        FakeServer server = connectToFakeServer();

        server.send(Protocol.loginFail("이미 쓰는 닉네임"));
        server.closeClient();

        Event ev = recorder.next();
        assertNotNull(ev);
        assertEquals("LOGIN_FAIL 이미 쓰는 닉네임", ev.text());
        Thread.sleep(300);
        flushEdt();
        assertEquals(1, recorder.disconnected.getCount(), "사용자가 끊었는데 onDisconnected 가 불림");
        assertNull(recorder.events.poll());
    }

    @Test
    void connectFailsFastWhenNobodyListens() throws Exception {
        int port;
        try (ServerSocket tmp = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = tmp.getLocalPort(); // 잠깐 열었다 닫은 포트 → 아무도 안 듣는다
        }
        final int closedPort = port;
        long start = System.nanoTime();
        assertThrows(IOException.class, () -> net.connect("127.0.0.1", closedPort));
        assertTrue(System.nanoTime() - start < 5_500_000_000L, "접속 시간 제한(5초)을 넘음");
        assertFalse(net.isConnected());
        // 잘못된 포트도 컨트롤러가 잡을 수 있게 IOException 으로
        assertThrows(IOException.class, () -> net.connect("127.0.0.1", 70000));

        net.sendChat("무시돼야 함"); // 연결 안 됐으면 무시
        net.startStateStream(() -> new PlayerState(0, 0, 0, 0, 1, 0, 0)); // 연결 안 됐으면 시작 안 함
        Thread.sleep(100);
        assertNetThreadsGone();
    }

    // ==================================================================
    // 도우미
    // ==================================================================

    /** EDT 에 쌓인 일이 다 끝날 때까지 기다린다 */
    private static void flushEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
    }

    /** net- 으로 시작하는 스레드(수신·송신·STATE 타이머)가 모두 끝났는지 */
    private static void assertNetThreadsGone() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 2000;
        List<String> alive = List.of();
        while (System.currentTimeMillis() < deadline) {
            alive = Thread.getAllStackTraces().keySet().stream()
                    .filter(t -> t.isAlive() && t.getName().startsWith("net-"))
                    .map(Thread::getName)
                    .toList();
            if (alive.isEmpty()) return;
            Thread.sleep(20);
        }
        fail("남아 있는 네트워크 스레드: " + alive);
    }

    /** 리스너가 받은 이벤트 하나 (내용, EDT 에서 불렸는지) */
    record Event(String text, boolean onEdt) {
    }

    /** 받은 이벤트를 글자로 적어 두는 리스너 */
    static final class Recorder implements NetEventListener {
        final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
        final CountDownLatch disconnected = new CountDownLatch(1);
        volatile ServerConnection disconnectOnLoginFail;

        private void add(String text) {
            events.add(new Event(text, SwingUtilities.isEventDispatchThread()));
        }

        Event next() throws InterruptedException {
            return events.poll(3, TimeUnit.SECONDS);
        }

        List<Event> drain() {
            List<Event> list = new ArrayList<>();
            events.drainTo(list);
            return list;
        }

        @Override
        public void onLoginOk(int myPlayerId, String nickname) {
            add("LOGIN_OK " + myPlayerId + " " + nickname);
        }

        @Override
        public void onLoginFail(String reason) {
            add("LOGIN_FAIL " + reason);
            ServerConnection c = disconnectOnLoginFail;
            if (c != null) c.disconnect();
        }

        @Override
        public void onRoomList(List<RoomSummary> rooms) {
            StringBuilder sb = new StringBuilder("ROOM_LIST");
            for (RoomSummary r : rooms) {
                sb.append(' ').append(r.roomId()).append(':').append(r.name())
                  .append(':').append(r.playerCount()).append(':').append(r.playing());
            }
            add(sb.toString());
        }

        @Override
        public void onRoomState(RoomState room) {
            add("ROOM_STATE " + room.roomId() + " " + room.name() + " " + room.players().size()
                    + " " + room.find(1).role());
        }

        @Override
        public void onGameStart(int roomId) {
            add("START " + roomId);
        }

        @Override
        public void onScenePlay(SceneId scene) {
            add("SCENE_PLAY " + scene);
        }

        @Override
        public void onSceneProgress(SceneId scene, int done, int total) {
            add("SCENE_PROGRESS " + scene + " " + done + "/" + total);
        }

        @Override
        public void onClimbStart() {
            add("CLIMB_START");
        }

        @Override
        public void onCheckpoint(int playerId, int index) {
            add("CHECKPOINT " + playerId + " " + index);
        }

        @Override
        public void onClear(long elapsedMs) {
            add("CLEAR " + elapsedMs);
        }

        @Override
        public void onGameOver() {
            add("GAME_OVER");
        }

        @Override
        public void onHelpRequest(int fromPlayerId, String fromNickname) {
            add("HELP_REQ " + fromPlayerId + " " + fromNickname);
        }

        @Override
        public void onHelpResult(int targetPlayerId, boolean ok, double x, double y, String reason) {
            add("HELP_RESULT " + targetPlayerId + " " + ok + " " + x + " " + y + reason);
        }

        @Override
        public void onThreat(String kind, double x, double y, int durationMs) {
            add("THREAT " + kind + " " + x + " " + y + " " + durationMs);
        }

        @Override
        public void onChat(int playerId, String nickname, String text) {
            add("CHAT " + playerId + " " + nickname + " " + text);
        }

        @Override
        public void onPlayerLeft(int playerId, String nickname) {
            add("LEAVE " + playerId + " " + nickname);
        }

        @Override
        public void onError(String code, String description) {
            add("ERROR " + code + " " + description);
        }

        @Override
        public void onDisconnected(String reason) {
            add("DISCONNECTED " + reason);
            disconnected.countDown();
        }
    }

    /** 테스트용 가짜 서버: 접속 하나를 받아 readUTF 로 읽은 줄을 큐에 모으고, writeUTF 로 보낸다 */
    static final class FakeServer implements AutoCloseable {
        final ServerSocket serverSocket;
        final BlockingQueue<String> received = new LinkedBlockingQueue<>();
        final CountDownLatch eof = new CountDownLatch(1);
        Socket client;
        DataOutputStream out;

        FakeServer() throws IOException {
            serverSocket = new ServerSocket(0, 5, InetAddress.getLoopbackAddress()); // 포트 0 = 빈 포트 자동
            serverSocket.setSoTimeout(3000);
        }

        int port() {
            return serverSocket.getLocalPort();
        }

        void acceptClient() throws IOException {
            client = serverSocket.accept();
            out = new DataOutputStream(client.getOutputStream());
            DataInputStream in = new DataInputStream(client.getInputStream());
            Thread reader = new Thread(() -> {
                try {
                    while (true) received.add(in.readUTF());
                } catch (IOException e) {
                    eof.countDown();
                }
            }, "fake-server-reader");
            reader.setDaemon(true);
            reader.start();
        }

        void send(String line) throws IOException {
            out.writeUTF(line);
            out.flush();
        }

        /** STATE 가 아닌 다음 메시지 */
        String next() throws InterruptedException {
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline) {
                String line = received.poll(100, TimeUnit.MILLISECONDS);
                if (line != null && !line.startsWith("STATE|")) return line;
            }
            return null;
        }

        /** 다음 STATE (timeoutMs 안에 안 오면 null) */
        String nextState(long timeoutMs) throws InterruptedException {
            long deadline = System.currentTimeMillis() + timeoutMs;
            long left;
            while ((left = deadline - System.currentTimeMillis()) > 0) {
                String line = received.poll(left, TimeUnit.MILLISECONDS);
                if (line != null && line.startsWith("STATE|")) return line;
            }
            return null;
        }

        /** durationMs 동안 받은 STATE 개수 */
        int countStates(long durationMs) throws InterruptedException {
            int count = 0;
            long deadline = System.currentTimeMillis() + durationMs;
            long left;
            while ((left = deadline - System.currentTimeMillis()) > 0) {
                String line = received.poll(left, TimeUnit.MILLISECONDS);
                if (line != null && line.startsWith("STATE|")) count++;
            }
            return count;
        }

        void closeClient() throws IOException {
            client.close();
        }

        @Override
        public void close() {
            try {
                if (client != null) client.close();
                serverSocket.close();
            } catch (IOException ignored) {
                // 테스트 정리
            }
        }
    }
}
