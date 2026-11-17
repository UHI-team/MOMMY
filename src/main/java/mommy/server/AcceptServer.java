package mommy.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * 접속을 받는 스레드 (수업 예제의 AcceptServer 와 같은 역할).
 *
 * accept() 로 새 접속을 받으면 그 사람 전용 UserService 스레드만 만들어 시작시키고
 * 곧바로 다음 accept() 로 돌아간다.
 *
 * 10주차 실습 코드는 이 스레드 안에서 첫 메시지(/login)를 readUTF() 로 기다렸다.
 * 그래서 먼저 접속한 사람이 로그인을 늦게 보내면 그동안 accept() 가 불리지 않아,
 * 뒤에 온 사람이 4.6초 동안 들어오지 못했다.
 * 지금은 로그인을 포함한 모든 읽기를 UserService 스레드가 하므로 이 스레드는 오래 막히지 않는다.
 *
 * 담당: 서버팀
 */
class AcceptServer extends Thread {

    private final GameServer server;
    private final ServerSocket serverSocket;

    AcceptServer(GameServer server, ServerSocket serverSocket) {
        super("AcceptServer");
        this.server = server;
        this.serverSocket = serverSocket;
    }

    @Override
    public void run() {
        while (!serverSocket.isClosed()) {
            Socket socket;
            try {
                socket = serverSocket.accept(); // 새 접속이 올 때까지 기다림
            } catch (IOException e) {
                if (serverSocket.isClosed()) break; // GameServer.stop() 이 닫음
                server.log("accept 오류: " + e.getMessage());
                continue;
            }
            try {
                // Nagle 알고리즘 끄기: 작은 메시지(STATE)를 모아 보내느라 늦어지지 않고 바로 나간다
                socket.setTcpNoDelay(true);
                socket.setKeepAlive(true);
                UserService user = new UserService(server, socket);
                if (!server.addConnection(user)) {
                    user.close(); // 서버가 멈추는 중
                    break;
                }
                user.start(); // 로그인 대기는 그 스레드가 한다 → 여기서는 바로 다음 accept() 로
            } catch (IOException e) {
                server.log("접속 준비 실패: " + e.getMessage());
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // 이미 닫힘
                }
            }
        }
        server.log("접속 받기를 멈춤");
    }
}
