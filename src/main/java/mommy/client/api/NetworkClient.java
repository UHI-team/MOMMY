package mommy.client.api;

import java.io.IOException;
import java.util.function.Supplier;

import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 서버와의 통신 담당 (구현: 클라이언트 네트워크팀, mommy.client.net.ServerConnection).
 *
 * 규칙
 *  - 송신 메서드(login, sendChat 등)는 어느 스레드에서 불러도 안전해야 하고, 오래 막히면 안 된다.
 *    (EDT·게임 루프 스레드에서 바로 부른다. 내부 송신 큐 + 송신 스레드로 처리)
 *  - 서버에서 온 이벤트는 setListener 로 받은 NetEventListener 를 통해
 *    반드시 Swing EDT 에서(SwingUtilities.invokeLater) 알린다.
 *  - 상대의 STATE 는 초당 30번 오므로 리스너로 알리지 않는다. 보간 버퍼에 넣어 두고
 *    화면을 그릴 때 sampleOpponent() 로 꺼내 간다.
 *
 * 담당: 팀장(인터페이스) / 클라이언트 네트워크팀(구현)
 */
public interface NetworkClient {

    /** 서버 이벤트를 받을 리스너 (하나만) */
    void setListener(NetEventListener listener);

    /**
     * 서버에 접속하고 수신 스레드·송신 스레드를 시작한다.
     * 블로킹이므로 EDT 에서 부르지 말 것(컨트롤러가 별도 스레드에서 부른다).
     */
    void connect(String host, int port) throws IOException;

    boolean isConnected();

    /** 접속을 끊는다. 이 경우에는 onDisconnected 를 부르지 않아도 된다. */
    void disconnect();

    // ---------------- 로비 ----------------
    void login(String nickname);

    void requestRoomList();

    /** 방 만들기. password 가 비면 누구나 들어올 수 있는 방 */
    void createRoom(String roomName, String password);

    default void createRoom(String roomName) {
        createRoom(roomName, "");
    }

    /** 방 들어가기. 비밀번호 없는 방이면 password 는 "" */
    void joinRoom(int roomId, String password);

    default void joinRoom(int roomId) {
        joinRoom(roomId, "");
    }

    /** 대기실에서 방장이 비밀번호를 걸거나 바꾸거나 푼다(빈 값) */
    void setRoomPassword(String password);

    /** 대기실에서 방장이 시작 지점을 고른다 (처음부터 / 마지막 등반 / 3D 탈출) */
    void setStartPoint(mommy.common.StartPoint startPoint);

    void leaveRoom();

    void selectRole(Role role);

    void setReady(boolean ready);

    // ---------------- 진행 ----------------
    void sceneDone(SceneId scene);

    void reachCheckpoint(int index);

    /**
     * 내 상태 송신 시작: 초당 GameConfig.STATE_SEND_HZ 번 source.get() 을 불러 STATE 로 보낸다.
     * source 가 null 을 주면 그 회차는 건너뛴다. 이미 돌고 있으면 source 만 바꾼다.
     */
    void startStateStream(Supplier<PlayerState> source);

    /** 내 상태 송신 정지 */
    void stopStateStream();

    /**
     * 상대 캐릭터의 보간된 상태. 화면을 그릴 때마다(초당 60번) 불린다.
     * nowNanos - INTERPOLATION_DELAY_MS 시점의 상태를 받은 값들 사이에서 보간해 돌려준다.
     * 아직 받은 값이 없으면 null.
     */
    PlayerState sampleOpponent(long nowNanos);

    /** 상대 보간 버퍼 비우기 (새 게임 시작, 상대 나감) */
    void clearOpponent();

    // ---------------- 협동·채팅 (P2) ----------------
    void requestHelp();

    void acceptHelp();

    void sendChat(String text);

    // ---------------- 12주차: 협동 장치·인형 연타·게임오버 ----------------
    /** SWITCH|장치id|1/0 */
    default void sendSwitch(String deviceId, boolean pressed) {
    }

    /** MASH (스페이스 한 번) */
    default void sendMash() {
    }

    /** FALL_OUT|세이브포인트 */
    default void sendFallOut(int savePoint) {
    }

    // ---------------- 대개편: 정상의 큰 망치 (흐름 팀) ----------------
    /** HAMMER_PICK (F: 큰 망치 줍기) */
    default void sendHammerPick() {
    }

    /** HAMMER_DROP|x|y (F: 큰 망치를 이 자리에 내려놓기, m) */
    default void sendHammerDrop(double x, double y) {
    }

    /** POT_HIT (큰 망치로 내 항아리를 세게 내려침) */
    default void sendPotHit() {
    }

    // ===== 3D 탈출 (ESCAPE) =====  (3D 팀. FSTATE 는 STATE 처럼 리스너로 안 보내고 보간 버퍼로)

    /** 내 FSTATE 송신 시작: 초당 EscapeRules.FSTATE_HZ 번 source.get() (null 이면 그 회차 건너뜀) */
    default void startEscapeStream(java.util.function.Supplier<mommy.common.escape.FpsState> source) {
    }

    default void stopEscapeStream() {
    }

    /** 상대 FSTATE 보간값 (nowNanos - 100ms 시점). 없으면 null */
    default mommy.common.escape.FpsState sampleEscapeOpponent(long nowNanos) {
        return null;
    }

    default void clearEscapeOpponent() {
    }

    /** KEY_PICK (E: 열쇠 줍기, 가장 가까운 것) */
    default void sendKeyPick() {
    }

    /** KEY_PICK|열쇠번호 (E: 그 열쇠 줍기) */
    default void sendKeyPick(int keyIndex) {
        sendKeyPick();
    }

    /** DOOR_OPEN (열쇠 든 사람이 출구 문 앞에서 E) */
    default void sendDoorOpen() {
    }

    /** FSWING|분류|x|y|z (좌클릭 팔 휘두르기) */
    default void sendEscapeSwing(String kind, double x, double y, double z) {
    }

    // ===== 경쟁 모드 (RACE) =====
    /** ROOM_CREATE|이름|비번|RACE|맵|최대인원 */
    default void createRaceRoom(String roomName, String password, mommy.common.RaceMap map, int maxPlayers) {
    }

    /** RACE_FINISH (정상 도착) */
    default void sendRaceFinish() {
    }

    /** RACE_RESTART (맨 아래에서 다시) */
    default void sendRaceRestart() {
    }

    /** 경쟁 방 다른 사람들의 지금 모습 (playerId → 보간한 상태). STATE 는 보간 버퍼로만 간다 */
    default java.util.Map<Integer, PlayerState> sampleRacers(long nowNanos) {
        return java.util.Map.of();
    }

    /** 경쟁 방 보간 버퍼 비우기 (나갈 때) */
    default void clearRacers() {
    }

    /** 한 사람 보간 버퍼만 비우기 (그 사람이 나감) */
    default void removeRacer(int playerId) {
    }
}
