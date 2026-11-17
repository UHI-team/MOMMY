package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Timeout;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 서버 테스트 공통 준비. 테스트마다 포트 0(빈 포트)으로 실제 서버를 띄우고 끝나면 끈다.
 * 방 만들기 → 게임 시작 → 등반까지 가는 도우미도 여기 있다.
 *
 * 담당: 서버팀
 */
@Timeout(30)
abstract class ServerTestBase {

    protected GameServer server;
    private final List<TestClient> clients = new ArrayList<>();
    /** twoInRoom() 이 만든 방 번호 */
    protected int roomId;

    /** 인형 위협 정체 시간(초). 위협 테스트만 짧게 바꾼다. */
    protected int threatSeconds() {
        return GameConfig.THREAT_IDLE_SECONDS;
    }

    /** 서버의 1초 타이머를 돌릴지. Room.tick 을 직접 부르는 테스트만 false */
    protected boolean runTimer() {
        return true;
    }

    @BeforeEach
    void startServer() throws IOException {
        server = new GameServer(0, threatSeconds(), new ServerLog(), runTimer());
        server.start();
    }

    @AfterEach
    void stopServer() {
        for (TestClient c : clients) {
            c.close();
        }
        server.stop();
    }

    /** 접속만 한 클라이언트 */
    protected TestClient connect(String name) throws IOException {
        TestClient c = new TestClient(name, server.getPort());
        clients.add(c);
        return c;
    }

    /** 접속 + 로그인 */
    protected TestClient login(String nick) throws IOException, InterruptedException {
        return connect(nick).login(nick);
    }

    /** a 가 방을 만들고 b 가 들어온 상태 (둘 다 2명짜리 ROOM_STATE 까지 받음) */
    protected void twoInRoom(TestClient a, TestClient b) throws IOException, InterruptedException {
        a.send(Protocol.roomCreate("테스트 방"));
        roomId = a.waitFor(Protocol.ROOM_STATE).intArg(0);
        b.send(Protocol.roomJoin(roomId));
        a.waitFor(Protocol.ROOM_STATE, m -> m.intArg(2) == 2);
        b.waitFor(Protocol.ROOM_STATE, m -> m.intArg(2) == 2);
    }

    /** 방에 둘이 들어가서 a=엄마, b=아빠로 준비 → START → SCENE_PLAY|PROLOGUE 까지 */
    protected void startGame(TestClient a, TestClient b) throws IOException, InterruptedException {
        twoInRoom(a, b);
        a.send(Protocol.role(Role.MOM));
        b.send(Protocol.role(Role.DAD));
        a.send(Protocol.ready(true));
        b.send(Protocol.ready(true));
        for (TestClient c : List.of(a, b)) {
            assertEquals(roomId, c.waitFor(Protocol.START).intArg(0));
            assertScene(c.waitFor(Protocol.SCENE_PLAY), SceneId.PROLOGUE);
        }
    }

    /** 둘 다 scene 을 다 봤다고 보낸다 */
    protected void bothDone(SceneId scene, TestClient a, TestClient b) throws IOException {
        a.send(Protocol.sceneDone(scene));
        b.send(Protocol.sceneDone(scene));
    }

    /** 게임 시작 → 프롤로그·피자가게·추락 컷신 → CLIMB_START 까지 */
    protected void startClimbing(TestClient a, TestClient b) throws IOException, InterruptedException {
        startGame(a, b);
        bothDone(SceneId.PROLOGUE, a, b);
        waitScene(SceneId.PIZZERIA, a, b);
        bothDone(SceneId.PIZZERIA, a, b);
        waitScene(SceneId.FALL, a, b);
        bothDone(SceneId.FALL, a, b);
        a.waitFor(Protocol.CLIMB_START);
        b.waitFor(Protocol.CLIMB_START);
    }

    /** 두 사람 모두 SCENE_PLAY|scene 을 받을 때까지 */
    protected void waitScene(SceneId scene, TestClient a, TestClient b) throws InterruptedException {
        a.waitFor(Protocol.SCENE_PLAY, m -> m.arg(0).equals(scene.name()));
        b.waitFor(Protocol.SCENE_PLAY, m -> m.arg(0).equals(scene.name()));
    }

    /**
     * from 이 (x, y) 위치를 STATE 로 보내고, 상대(to)가 중계를 받을 때까지 기다린다.
     * 상대가 받았다 = 서버가 이 위치를 기록했다.
     */
    protected void moveTo(TestClient from, TestClient to, double x, double y)
            throws IOException, InterruptedException {
        from.send(Protocol.state(new PlayerState(x, y, 0, Math.PI / 2, 1.0, 0, 0)));
        to.waitFor(Protocol.STATE, m -> m.intArg(0) == from.id
                && Math.abs(m.doubleArg(1) - x) < 1e-3 && Math.abs(m.doubleArg(2) - y) < 1e-3);
    }

    protected static void assertScene(Message m, SceneId expected) {
        assertEquals(Protocol.SCENE_PLAY, m.command());
        assertEquals(expected.name(), m.arg(0));
    }

    /** 서버 상태가 바뀔 때까지 짧게 반복 확인 (스레드 정리처럼 메시지로 알 수 없는 것에만 씀) */
    protected static void waitUntil(String what, java.util.function.BooleanSupplier condition)
            throws InterruptedException {
        long deadline = System.nanoTime() + TestClient.TIMEOUT_MS * 1_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError(what + " 가 " + TestClient.TIMEOUT_MS + "ms 안에 되지 않음");
            }
            Thread.sleep(10);
        }
    }
}
