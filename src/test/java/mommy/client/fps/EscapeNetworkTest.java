package mommy.client.fps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import mommy.client.api.NetEventListener;
import mommy.client.net.ServerConnection;
import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;
import mommy.server.EscapePhase;

/**
 * 3D 탈출 통신 왕복: 진짜 ServerConnection 두 개를 진짜 소켓으로 작은 서버에 붙이고,
 * 서버는 Room 대신 EscapePhase 만 돌린다 (Room 연결은 흐름 팀 몫이라 여기서는 판정·메시지만 확인).
 *   ESCAPE_START → 둘 다 받음, FSTATE 30Hz 송신 → 상대 보간값, KEY_PICK → KEY_STATE, DOOR_OPEN → EXIT_STATE,
 *   둘 다 출구 → onEscaped, FDOLL·ESCAPE_CAUGHT 해석.
 * (담당: 허윤 / 서버 판정 이성수)
 */
@Timeout(value = 20, unit = TimeUnit.SECONDS)
class EscapeNetworkTest {

    /** EscapePhase 하나를 품은 아주 작은 서버 (접속 순서대로 playerId 1, 2) */
    private static final class MiniServer {
        final ServerSocket ss;
        final DataOutputStream[] outs = new DataOutputStream[3];
        final AtomicInteger escaped = new AtomicInteger();
        final EscapePhase phase;

        MiniServer() throws IOException {
            ss = new ServerSocket(0);
            phase = new EscapePhase(this::sendAll, (from, line) -> send(from == 1 ? 2 : 1, line), escaped::incrementAndGet, 7);
            phase.setChaseEnabled(false);
        }

        void accept(int id) throws IOException {
            Socket s = ss.accept();
            outs[id] = new DataOutputStream(s.getOutputStream());
            DataInputStream in = new DataInputStream(s.getInputStream());
            Thread t = new Thread(() -> {
                try {
                    while (true) {
                        String line = in.readUTF();
                        synchronized (MiniServer.this) { // Room 처럼 한 번에 하나씩
                            phase.handle(id, Message.parse(line));
                        }
                    }
                } catch (IOException e) {
                    // 끝
                }
            }, "mini-" + id);
            t.setDaemon(true);
            t.start();
        }

        synchronized void sendAll(String line) {
            send(1, line);
            send(2, line);
        }

        synchronized void send(int id, String line) {
            try {
                if (outs[id] != null) {
                    outs[id].writeUTF(line);
                    outs[id].flush();
                }
            } catch (IOException e) {
                // 무시
            }
        }

        void close() throws IOException {
            ss.close();
        }
    }

    /** 받은 ESCAPE 이벤트 기록 */
    private static final class Rec implements NetEventListener {
        final AtomicReference<double[]> start = new AtomicReference<>();
        final AtomicInteger keyHolder = new AtomicInteger(-1);
        final AtomicReference<Boolean> exit = new AtomicReference<>();
        final List<String> dolls = new CopyOnWriteArrayList<>();
        final AtomicInteger caught = new AtomicInteger();
        final List<String> swings = new CopyOnWriteArrayList<>();

        @Override
        public void onEscapeStart(int keySpot, double startX, double startZ) {
            start.set(new double[]{keySpot, startX, startZ});
        }

        final AtomicReference<int[]> keys = new AtomicReference<>(new int[]{-9, -9});

        @Override
        public void onEscapeStart(int keySpot, double startX, double startZ, int keySpot1) {
            start.set(new double[]{keySpot, startX, startZ, keySpot1});
        }

        @Override
        public void onKeyState(int holder) {
            keyHolder.set(holder);
        }

        @Override
        public void onKeyState(int holder, int index) {
            int[] k = keys.get().clone();
            k[index] = holder;
            keys.set(k);
            if (index == 0) keyHolder.set(holder);
        }

        @Override
        public void onExitState(boolean open) {
            exit.set(open);
        }

        @Override
        public void onFDoll(int id, String kind, double x, double z, double yaw) {
            dolls.add(id + ":" + kind);
        }

        @Override
        public void onEscapeCaught(int playerId) {
            caught.set(playerId);
        }

        @Override
        public void onEscapeSwing(int playerId, String kind, double x, double y, double z) {
            swings.add(playerId + ":" + kind + ":" + Math.round(x * 10) / 10.0);
        }
    }

    private MiniServer server;
    private final ServerConnection mom = new ServerConnection(), dad = new ServerConnection();
    private final Rec momRec = new Rec(), dadRec = new Rec();
    private volatile FpsState momPos = new FpsState(9.3, 0, 26.6, 0, 0), dadPos = new FpsState(10.7, 0, 26.6, 0, 0);

    @BeforeEach
    void setUp() throws Exception {
        server = new MiniServer();
        mom.setStatsLogging(false);
        dad.setStatsLogging(false);
        mom.setListener(momRec);
        dad.setListener(dadRec);
        mom.connect("127.0.0.1", server.ss.getLocalPort());
        server.accept(1);
        dad.connect("127.0.0.1", server.ss.getLocalPort());
        server.accept(2);
        synchronized (server) {
            server.phase.start(List.of(1, 2));
        }
        waitUntil(() -> momRec.start.get() != null && dadRec.start.get() != null);
        mom.startEscapeStream(() -> momPos);
        dad.startEscapeStream(() -> dadPos);
    }

    @AfterEach
    void tearDown() throws Exception {
        mom.disconnect();
        dad.disconnect();
        server.close();
    }

    private static void waitUntil(BooleanSupplier cond) throws InterruptedException {
        long end = System.currentTimeMillis() + 5000;
        while (!cond.getAsBoolean()) {
            if (System.currentTimeMillis() > end) throw new AssertionError("기다리다 시간 초과");
            Thread.sleep(10);
        }
    }

    @Test
    void bothReceiveEscapeStartAndSeeEachOther() throws Exception {
        assertEquals(EscapeMap.START_X, momRec.start.get()[1], 1e-3);
        assertEquals(momRec.start.get()[0], dadRec.start.get()[0], 1e-9, "같은 열쇠 자리");
        momPos = new FpsState(12.5, 0, 20.25, 45, -10);
        waitUntil(() -> {
            FpsState s = dad.sampleEscapeOpponent(System.nanoTime() + 300_000_000L);
            return s != null && Math.abs(s.x() - 12.5) < 1e-3;
        });
        FpsState s = dad.sampleEscapeOpponent(System.nanoTime() + 300_000_000L);
        assertNotNull(s);
        assertEquals(20.25, s.z(), 1e-3);
        assertEquals(45, s.yaw(), 1e-3);
        assertEquals(-10, s.pitch(), 1e-3);
    }

    @Test
    void keyDoorAndEscapeOverTheWire() throws Exception {
        for (int i = 0; i < 2; i++) { // 열쇠 둘 (1층·지하)
            int idx = i;
            EscapeMap.KeySpot k = EscapeMap.get().keySpot((int) momRec.start.get()[i == 0 ? 0 : 3]);
            momPos = new FpsState(k.x() + 0.5, k.y() < -1 ? EscapeMap.B1_FLOOR : 0, k.z(), 0, 0);
            Thread.sleep(150); // 서버가 새 위치를 받을 때까지 (FSTATE 30Hz)
            mom.sendKeyPick(idx);
            waitUntil(() -> momRec.keys.get()[idx] == 1 && dadRec.keys.get()[idx] == 1);
        }

        momPos = new FpsState(EscapeMap.doorX() - 0.8, 0, EscapeMap.doorZ(), 90, 0);
        Thread.sleep(150);
        dad.sendDoorOpen(); // 열쇠 없는 아빠는 못 연다
        Thread.sleep(150);
        assertEquals(null, momRec.exit.get());
        mom.sendDoorOpen();
        waitUntil(() -> Boolean.TRUE.equals(momRec.exit.get()) && Boolean.TRUE.equals(dadRec.exit.get()));

        momPos = new FpsState(EscapeMap.EXIT_ZONE.centerX(), 0, EscapeMap.EXIT_ZONE.centerZ(), 90, 0);
        Thread.sleep(200);
        assertEquals(0, server.escaped.get(), "한 사람만 나감");
        dadPos = new FpsState(EscapeMap.EXIT_ZONE.centerX() + 1, 0, EscapeMap.EXIT_ZONE.centerZ(), 90, 0);
        waitUntil(() -> server.escaped.get() == 1);
    }

    @Test
    void chaserAndCaughtMessagesAreParsed() throws Exception {
        server.sendAll(Protocol.fdoll(1, Protocol.FDOLL_DOCTOR, 38.5, 6.5, 90));
        server.sendAll(Protocol.fdoll(1, EscapeRules.FDOLL_GONE, 38.5, 6.5, 0));
        server.sendAll(Protocol.escapeCaught(2));
        server.sendAll("FDOLL|1|DOCTOR|NaN|1|0"); // 이상한 값은 건너뜀 (수신 스레드가 죽지 않음)
        server.sendAll(Protocol.keyState(0));
        waitUntil(() -> dadRec.caught.get() == 2 && dadRec.keyHolder.get() == 0);
        assertEquals(List.of("1:DOCTOR", "1:" + EscapeRules.FDOLL_GONE), dadRec.dolls);
        assertTrue(momRec.dolls.containsAll(dadRec.dolls));
    }

    @Test
    void swingReachesOnlyTheOtherPlayer() throws Exception {
        momPos = new FpsState(31.0, 0, 37.0, 270, 0);
        Thread.sleep(150); // 서버가 새 위치를 받을 때까지
        mom.sendEscapeSwing("wall", 30.0, 1.6, 37.0);
        waitUntil(() -> !dadRec.swings.isEmpty());
        assertEquals(List.of("1:wall:30.0"), dadRec.swings);
        Thread.sleep(100);
        assertTrue(momRec.swings.isEmpty(), "내 휘두르기는 나에게 안 돌아옴");
    }
}
