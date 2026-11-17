package mommy.client.net;

import java.io.IOException;
import java.util.function.Supplier;

import mommy.client.api.NetEventListener;
import mommy.client.api.NetworkClient;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 서버와의 통신 (NetworkClient 구현).
 * [임시 뼈대] 클라이언트 네트워크팀이 이 파일을 실제 구현으로 바꾼다.
 *
 * 담당: 클라이언트 네트워크팀
 */
public class ServerConnection implements NetworkClient {

    @Override
    public void setListener(NetEventListener listener) {
    }

    @Override
    public void connect(String host, int port) throws IOException {
        throw new IOException("ServerConnection 아직 구현 전");
    }

    @Override
    public boolean isConnected() {
        return false;
    }

    @Override
    public void disconnect() {
    }

    @Override
    public void login(String nickname) {
    }

    @Override
    public void requestRoomList() {
    }

    @Override
    public void createRoom(String roomName) {
    }

    @Override
    public void joinRoom(int roomId) {
    }

    @Override
    public void leaveRoom() {
    }

    @Override
    public void selectRole(Role role) {
    }

    @Override
    public void setReady(boolean ready) {
    }

    @Override
    public void sceneDone(SceneId scene) {
    }

    @Override
    public void reachCheckpoint(int index) {
    }

    @Override
    public void startStateStream(Supplier<PlayerState> source) {
    }

    @Override
    public void stopStateStream() {
    }

    @Override
    public PlayerState sampleOpponent(long nowNanos) {
        return null;
    }

    @Override
    public void clearOpponent() {
    }

    @Override
    public void requestHelp() {
    }

    @Override
    public void acceptHelp() {
    }

    @Override
    public void sendChat(String text) {
    }
}
