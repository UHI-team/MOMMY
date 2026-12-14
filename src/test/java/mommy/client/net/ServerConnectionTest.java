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
import mommy.common.GameConfig;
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

        assertEquals("LOGIN|허윤|" + mommy.common.GameConfig.PROTOCOL_VERSION, server.next());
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
        assertEquals("LOGIN|허윤|" + mommy.common.GameConfig.PROTOCOL_VERSION, left.get(0));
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

    /** 경쟁 모드: 여러 사람 STATE 를 사람마다 따로 보간하고, 경쟁 메시지는 EDT 에서 알린다 */
    @Test
    void raceMessagesAndEveryRacersStateArrive() throws Exception {
        FakeServer server = connectToFakeServer();
        net.createRaceRoom("빨리", "", 15, 6);
        assertEquals("ROOM_CREATE|빨리||RACE|15|6", server.next());
        net.sendRaceGo();
        assertEquals(Protocol.raceGo(), server.next());

        server.send(Protocol.relayState(2, new PlayerState(1, 2, 0, 0, 1, 0, 0)));
        server.send(Protocol.relayState(3, new PlayerState(5, 6, 0, 0, 1, 0, 0)));
        server.send(Protocol.raceJoined(4, "새손님"));
        Event ev = recorder.next();
        assertNotNull(ev);
        assertEquals("RACE_JOINED 4 새손님", ev.text());
        assertTrue(ev.onEdt());
        java.util.Map<Integer, PlayerState> racers = net.sampleRacers(System.nanoTime());
        assertEquals(2, racers.size());
        assertEquals(1, racers.get(2).x(), 1e-3);
        assertEquals(6, racers.get(3).y(), 1e-3);

        server.send(Protocol.racePhase(new Protocol.RacePhaseInfo(Protocol.RacePhase.BREAK, 0, 3,
                mommy.common.RaceMap.TOWER, 7_500, 3, mommy.common.RaceMap.CLIFF)));
        ev = recorder.next();
        assertEquals("RACE_PHASE BREAK 0/3 TOWER 7500 3 CLIFF", ev.text());
        assertTrue(ev.onEdt());
        server.send(Protocol.racePlayers(List.of(
                new Protocol.RacePlayer(2, "둘", mommy.common.Role.DAD, 120, List.of(120)),
                new Protocol.RacePlayer(3, "셋", mommy.common.Role.MOM, 0, List.of()),
                new Protocol.RacePlayer(4, "넷", mommy.common.Role.MOM, 30, List.of(-1, 30)))));
        ev = recorder.next();
        assertEquals("RACE_PLAYERS 둘=120[120] 셋=0[] 넷=30[-1, 30]", ev.text());
        server.send(Protocol.raceRecords(15, List.of(new Protocol.RaceRecord("셋", 900))));
        assertEquals("RACE_RECORDS 15 셋=900", recorder.next().text());

        net.removeRacer(2);
        assertEquals(java.util.Set.of(3), net.sampleRacers(System.nanoTime()).keySet());
        net.clearRacers();
        assertTrue(net.sampleRacers(System.nanoTime()).isEmpty());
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
        assertEquals("LOGIN|다시|" + mommy.common.GameConfig.PROTOCOL_VERSION, again.next());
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
    // 12주차: 협동 장치·박사의 인형·연타·게임오버
    // ==================================================================

    @Test
    void week12SendsGoOutAsExactLinesFromAnyThread() throws Exception {
        FakeServer server = connectToFakeServer();

        // SWITCH·FALL_OUT 은 게임 루프 스레드에서, MASH 는 EDT(스페이스 키)에서 불린다
        Thread gameLoop = new Thread(() -> {
            net.sendSwitch("gate2", true);
            net.sendSwitch("lift1", false);
        }, "test-game-loop");
        gameLoop.start();
        gameLoop.join(2000);
        SwingUtilities.invokeAndWait(net::sendMash);
        net.sendFallOut(2);
        net.sendSwitch("", true);    // 장치id 가 비면 보내지 않는다
        net.sendSwitch(null, false);
        net.sendChat("끝");           // 이게 도착하면 앞의 것은 다 처리된 것

        assertEquals("SWITCH|gate2|1", server.next());
        assertEquals("SWITCH|lift1|0", server.next());
        assertEquals("MASH", server.next());
        assertEquals("FALL_OUT|2", server.next());
        assertEquals("CHAT|끝", server.next(), "빈 장치id 로 SWITCH 가 나감");
    }

    @Test
    void mashBurstOf40AllGoOutInOrderWhileStateStreams() throws Exception {
        FakeServer server = connectToFakeServer();
        // 실제 등반 중처럼 STATE 가 초당 30번 사이사이 끼어 나가는 상태에서 연타
        net.startStateStream(() -> new PlayerState(1, 2, 0, 0, 1, 0, 0));
        assertNotNull(server.nextState(1000));

        net.sendSwitch("gate2", true);
        long[] tookNanos = new long[1];
        SwingUtilities.invokeAndWait(() -> { // 스페이스 연타는 EDT 에서 온다
            long start = System.nanoTime();
            for (int i = 0; i < 40; i++) {
                net.sendMash();
                if (i == 19) net.sendFallOut(1); // 가운데 다른 메시지를 끼워 순서가 지켜지는지 본다
            }
            tookNanos[0] = System.nanoTime() - start;
        });
        net.sendSwitch("gate2", false);

        List<String> expected = new ArrayList<>();
        expected.add("SWITCH|gate2|1");
        for (int i = 0; i < 20; i++) expected.add("MASH");
        expected.add("FALL_OUT|1");
        for (int i = 0; i < 20; i++) expected.add("MASH");
        expected.add("SWITCH|gate2|0");

        List<String> got = new ArrayList<>();
        for (int i = 0; i < expected.size(); i++) got.add(server.next()); // STATE 는 건너뛰고 센다
        assertEquals(expected, got, "MASH 가 빠지거나 순서가 바뀜");
        assertTrue(server.nonStateLines(300).isEmpty(), "MASH 가 더 나감");
        // 큐에 넣기만 하므로 40번 불러도 EDT 를 거의 붙잡지 않는다 (넉넉히 0.5초)
        assertTrue(tookNanos[0] < 500_000_000L, "sendMash 40번에 " + tookNanos[0] / 1_000_000 + "ms 걸림");
    }

    @Test
    void pendingMashIsNeverMergedAndIsCappedWhenQueueBacksUp() {
        // 송신 스레드가 네트워크 때문에 막힌 상황 흉내: 큐에 넣기만 한다
        BlockingQueue<String> queue = new LinkedBlockingQueue<>();
        queue.add(Protocol.switchState("gate2", true));
        for (int i = 0; i < 40; i++) {
            assertTrue(ServerConnection.putMash(queue));
            // STATE 타이머도 계속 돈다. 밀린 STATE 를 지울 때 MASH 를 같이 지우면 안 된다
            ServerConnection.putLatestState(queue, Protocol.state(new PlayerState(i, 0, 0, 0, 1, 0, 0)));
        }
        queue.add(Protocol.switchState("gate2", false));

        List<String> left = new ArrayList<>(queue);
        assertEquals(40, count(left, Protocol.mash()), "STATE 를 줄이다가 MASH 가 빠짐: " + left);
        assertEquals(1, left.stream().filter(l -> l.startsWith("STATE|")).count());
        assertEquals("SWITCH|gate2|1", left.get(0));
        assertEquals("SWITCH|gate2|0", left.get(left.size() - 1));

        // 한도(서버가 한 판에 셀 수 있는 14 × 5.5 = 77번)까지는 들어가고, 그 뒤로 더 누른 것은 버린다
        assertEquals(77, ServerConnection.MASH_PENDING_LIMIT);
        for (int i = 40; i < ServerConnection.MASH_PENDING_LIMIT; i++) assertTrue(ServerConnection.putMash(queue));
        assertFalse(ServerConnection.putMash(queue), "한도를 넘었는데 MASH 가 들어감");
        assertEquals(ServerConnection.MASH_PENDING_LIMIT, count(new ArrayList<>(queue), Protocol.mash()));
        // MASH 가 아무리 밀려도 다른 메시지 자리는 남는다
        assertTrue(queue.offer(Protocol.sceneDone(SceneId.PUSHED)));
        // 송신 스레드가 MASH 하나를 보내면 다시 들어간다
        queue.remove(Protocol.mash());
        assertTrue(ServerConnection.putMash(queue));
    }

    @Test
    void week12MessagesArriveOnEdtWithValuesAndBadOnesAreSkipped() throws Exception {
        FakeServer server = connectToFakeServer();

        server.send(Protocol.device("gate2", true));
        server.send("DEVICE|gate2|2");                       // 1/0 이 아님 → 건너뜀
        server.send("DEVICE||1");                            // 장치id 가 빔 → 건너뜀
        server.send(Protocol.doll(3, "RABBIT", 12.5, 20.1, 2));
        server.send("DOLL|3|RABBIT|NaN|20.100|2");           // 좌표가 NaN → 건너뜀
        server.send("DOLL|3|RABBIT|12.500|Infinity|2");      // 좌표가 무한대 → 건너뜀
        server.send("DOLL|3|TEDDY|12.500|20.100|2");         // 모르는 인형 종류 → 건너뜀
        server.send("DOLL|3|RABBIT|12.500|20.100");          // 값이 모자람 → 건너뜀
        server.send(Protocol.dollGone(3, Protocol.GONE_ESCAPED));
        server.send("DOLL_GONE|3|EATEN");                    // 모르는 이유 → 건너뜀
        server.send(Protocol.mashStart(3, 2, 44, 5000));
        server.send("MASH_START|3|2|0|5000");                // 필요 0 → 건너뜀
        server.send("MASH_START|3|2|44|-1");                 // 시간이 음수 → 건너뜀
        server.send(Protocol.mashProgress(17, 44));
        server.send("MASH_PROGRESS|17");                     // 값이 모자람 → 건너뜀
        server.send("MASH_PROGRESS|-1|44");                  // 음수 → 건너뜀
        server.send(Protocol.mashResult(false));
        server.send("MASH_RESULT|yes");                      // 1/0 이 아님 → 건너뜀
        server.send(Protocol.fallGameOver(1, 2));
        server.send("FALL_GAMEOVER|1|-1");                   // 체크포인트 음수 → 건너뜀
        server.send(Protocol.respawn(0));
        server.send("RESPAWN|4");                            // 정상(4)으로 되돌아갈 일은 없음 → 건너뜀
        server.send("RESPAWN|abc");                          // 숫자 아님 → 건너뜀
        server.send(Protocol.dollGone(3, Protocol.GONE_PUSHED));
        server.send(Protocol.mashResult(true));
        server.send(Protocol.device("lift1", false));
        server.send(Protocol.fallGameOver(2, 0));
        server.send(Protocol.respawn(3));
        server.send(Protocol.dollGone(4, Protocol.GONE_RESET));

        String[] expected = {
                "DEVICE gate2 true",
                "DOLL 3 RABBIT 12.5 20.1 2",
                "DOLL_GONE 3 ESCAPED",
                "MASH_START 3 2 44 5000",
                "MASH_PROGRESS 17/44",
                "MASH_RESULT false",
                "FALL_GAMEOVER 1 2",
                "RESPAWN 0",
                "DOLL_GONE 3 PUSHED",
                "MASH_RESULT true",
                "DEVICE lift1 false",
                "FALL_GAMEOVER 2 0",
                "RESPAWN 3",
                "DOLL_GONE 4 RESET",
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
    void everyDollUpdateReachesListenerInOrderOnEdt() throws Exception {
        FakeServer server = connectToFakeServer();
        // 실제로는 초당 10번이지만 몰아서 30개를 보내도 하나도 빠지지 않고 순서대로 와야 한다 (STATE 처럼 버리지 않음)
        String[] kinds = GameConfig.DOLL_KINDS;
        for (int i = 0; i < 30; i++) {
            server.send(Protocol.doll(7, kinds[i % kinds.length], i * 0.1, 5.0 + i * 0.25, 1));
        }
        for (int i = 0; i < 30; i++) {
            Event ev = recorder.next();
            assertNotNull(ev, i + "번째 DOLL 이 오지 않음");
            double x = Math.round(i * 0.1 * 1000) / 1000.0; // 소수 셋째 자리로 보내므로
            assertEquals("DOLL 7 " + kinds[i % kinds.length] + " " + x + " " + (5.0 + i * 0.25) + " 1", ev.text());
            assertTrue(ev.onEdt());
        }
        assertTrue(net.isConnected());
    }

    @Test
    void serverCloseDuringMashStillCallsOnDisconnectedOnce() throws Exception {
        FakeServer server = connectToFakeServer();
        server.send(Protocol.mashStart(3, 1, 34, 5000));
        Event start = recorder.next();
        assertNotNull(start);
        assertEquals("MASH_START 3 1 34 5000", start.text());
        for (int i = 0; i < 5; i++) net.sendMash();
        for (int i = 0; i < 5; i++) assertEquals("MASH", server.next());

        server.closeClient();
        assertTrue(recorder.disconnected.await(3, TimeUnit.SECONDS), "onDisconnected 가 불리지 않음");
        assertFalse(net.isConnected());

        // 끊긴 뒤 연타·장치·떨어짐은 예외 없이 무시
        net.sendMash();
        net.sendSwitch("gate2", false);
        net.sendFallOut(1);

        Thread.sleep(200);
        flushEdt();
        List<Event> all = recorder.drain();
        assertEquals(1, all.size(), "끊김 알림은 한 번만: " + all);
        assertTrue(all.get(0).text().startsWith("DISCONNECTED"));
        assertTrue(all.get(0).onEdt());
        assertNetThreadsGone();
    }

    // ==================================================================
    // 도우미
    // ==================================================================

    private static long count(List<String> lines, String line) {
        return lines.stream().filter(line::equals).count();
    }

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
        public void onRaceJoined(int playerId, String nickname) {
            add("RACE_JOINED " + playerId + " " + nickname);
        }

        @Override
        public void onRacePhase(Protocol.RacePhaseInfo p) {
            add("RACE_PHASE " + p.phase() + " " + p.stage() + "/" + p.stageCount() + " " + p.map() + " "
                    + p.remainingMs() + " " + p.ownerId() + " " + p.nextMap());
        }

        @Override
        public void onRacePlayers(List<Protocol.RacePlayer> players) {
            StringBuilder sb = new StringBuilder("RACE_PLAYERS");
            for (Protocol.RacePlayer p : players) sb.append(' ').append(p.nickname()).append('=').append(p.total()).append(p.stages());
            add(sb.toString());
        }

        @Override
        public void onRaceRecords(int minutes, List<Protocol.RaceRecord> records) {
            StringBuilder sb = new StringBuilder("RACE_RECORDS " + minutes);
            for (Protocol.RaceRecord r : records) sb.append(' ').append(r.nickname()).append('=').append(r.points());
            add(sb.toString());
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
        public void onDeviceState(String deviceId, boolean on) {
            add("DEVICE " + deviceId + " " + on);
        }

        @Override
        public void onDoll(int dollId, String kind, double x, double y, int targetPlayerId) {
            add("DOLL " + dollId + " " + kind + " " + x + " " + y + " " + targetPlayerId);
        }

        @Override
        public void onDollGone(int dollId, String reason) {
            add("DOLL_GONE " + dollId + " " + reason);
        }

        @Override
        public void onMashStart(int dollId, int targetPlayerId, int required, int durationMs) {
            add("MASH_START " + dollId + " " + targetPlayerId + " " + required + " " + durationMs);
        }

        @Override
        public void onMashProgress(int count, int required) {
            add("MASH_PROGRESS " + count + "/" + required);
        }

        @Override
        public void onMashResult(boolean success) {
            add("MASH_RESULT " + success);
        }

        @Override
        public void onFallGameOver(int playerId, int respawnCheckpoint) {
            add("FALL_GAMEOVER " + playerId + " " + respawnCheckpoint);
        }

        @Override
        public void onRespawn(int checkpointIndex) {
            add("RESPAWN " + checkpointIndex);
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

        /** durationMs 동안 받은 STATE 가 아닌 메시지 */
        List<String> nonStateLines(long durationMs) throws InterruptedException {
            List<String> lines = new ArrayList<>();
            long deadline = System.currentTimeMillis() + durationMs;
            long left;
            while ((left = deadline - System.currentTimeMillis()) > 0) {
                String line = received.poll(left, TimeUnit.MILLISECONDS);
                if (line != null && !line.startsWith("STATE|")) lines.add(line);
            }
            return lines;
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
