package mommy.server;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import mommy.common.Message;
import mommy.common.Protocol;

/**
 * 테스트용 가짜 클라이언트. 실제 소켓으로 서버에 붙어서 writeUTF 로 보내고,
 * 받은 메시지는 수신 스레드가 큐에 쌓는다. 테스트는 "이 명령이 올 때까지 기다림(시간 제한)" 도우미로 확인한다.
 * sleep 으로 막연히 기다리지 않아서 빠르고 안정적이다.
 *
 * 담당: 서버팀
 */
final class TestClient implements AutoCloseable {

    /** 메시지 하나를 기다리는 최대 시간 */
    static final long TIMEOUT_MS = 3000;

    /** 연결이 끊겼을 때 큐에 넣는 표시 */
    private static final String CLOSED = "\u0000CLOSED";

    private final String name;
    private final Socket socket;
    private final DataOutputStream out;
    private final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
    /** 받은 메시지 전체 기록 (실패했을 때 무엇을 받았는지 보여 주려고) */
    private final List<String> history = Collections.synchronizedList(new ArrayList<>());
    private int syncCount;

    /** LOGIN_OK 로 받은 번호와 닉네임 */
    int id;
    String nickname;

    TestClient(String name, int port) throws IOException {
        this.name = name;
        socket = new Socket("127.0.0.1", port);
        socket.setTcpNoDelay(true);
        out = new DataOutputStream(socket.getOutputStream());
        DataInputStream in = new DataInputStream(socket.getInputStream());
        Thread reader = new Thread(() -> {
            try {
                while (true) {
                    String line = in.readUTF();
                    history.add(line);
                    inbox.add(line);
                }
            } catch (IOException e) {
                inbox.add(CLOSED);
            }
        }, "TestClient-" + name);
        reader.setDaemon(true);
        reader.start();
    }

    void send(String line) throws IOException {
        out.writeUTF(line);
        out.flush();
    }

    /** 다음 메시지 하나 (건너뛰지 않음). 시간 안에 안 오면 실패. */
    Message next() throws InterruptedException {
        String line = inbox.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (line == null) {
            fail(name + ": " + TIMEOUT_MS + "ms 동안 메시지가 없음. 받은 기록 " + history);
        }
        if (line.equals(CLOSED)) {
            fail(name + ": 연결이 끊김. 받은 기록 " + history);
        }
        return Message.parse(line);
    }

    /** command 가 올 때까지 기다린다. 그 사이에 온 다른 메시지는 건너뛴다. */
    Message waitFor(String command) throws InterruptedException {
        return waitFor(command, m -> true, TIMEOUT_MS);
    }

    /** command 이면서 조건에 맞는 메시지가 올 때까지 기다린다 */
    Message waitFor(String command, Predicate<Message> condition) throws InterruptedException {
        return waitFor(command, condition, TIMEOUT_MS);
    }

    Message waitFor(String command, Predicate<Message> condition, long timeoutMs) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (true) {
            long left = deadline - System.nanoTime();
            String line = left > 0 ? inbox.poll(left, TimeUnit.NANOSECONDS) : null;
            if (line == null) {
                fail(name + ": " + timeoutMs + "ms 안에 " + command + " 가 오지 않음. 받은 기록 " + history);
            }
            if (line.equals(CLOSED)) {
                fail(name + ": " + command + " 를 기다리는 중 연결이 끊김. 받은 기록 " + history);
            }
            Message m = Message.parse(line);
            if (m.is(command) && condition.test(m)) {
                return m;
            }
        }
    }

    /** ERROR|code 가 올 때까지 기다린다 */
    Message waitForError(String code) throws InterruptedException {
        return waitFor(Protocol.ERROR, m -> m.arg(0).equals(code));
    }

    /**
     * 지금까지 보낸 명령을 서버가 다 처리할 때까지 기다리고, 그동안 받은 메시지를 모두 돌려준다.
     *
     * 방법: 서버가 모르는 명령(SYNC번호)을 보낸다. 서버는 한 사람의 메시지를 순서대로 처리하고,
     * 모르는 명령에는 보낸 사람에게만 ERROR|BAD_REQUEST|모르는 명령: SYNC번호 로 답한다.
     * 그러니 그 답이 오기 전에 받은 것이 "앞서 보낸 명령들의 결과 전부"다.
     * "아무것도 오지 않았다"를 sleep 없이 확인할 때 쓴다.
     */
    List<Message> sync() throws IOException, InterruptedException {
        String marker = "SYNC" + (++syncCount);
        send(marker);
        List<Message> before = new ArrayList<>();
        while (true) {
            Message m = next();
            if (m.is(Protocol.ERROR) && m.argOr(1, "").endsWith(marker)) {
                return before;
            }
            before.add(m);
        }
    }

    /** LOGIN → LOGIN_OK(번호 저장) → ROOM_LIST 까지 */
    TestClient login(String nick) throws IOException, InterruptedException {
        send(Protocol.login(nick));
        Message ok = waitFor(Protocol.LOGIN_OK);
        id = ok.intArg(0);
        nickname = ok.arg(1);
        waitFor(Protocol.ROOM_LIST);
        return this;
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // 이미 닫힘
        }
    }

    @Override
    public String toString() {
        return name;
    }
}
