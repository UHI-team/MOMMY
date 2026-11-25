package mommy.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mommy.client.api.NetEventListener;
import mommy.client.net.ServerConnection;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;
import mommy.server.GameServer;
import mommy.server.ServerLog;

/**
 * 통합 테스트: 진짜 서버(GameServer) + 진짜 클라이언트 통신(ServerConnection) 2개로
 * 로그인 → 방 → 역할 → 준비 → 컷신 동기화 → 등반(STATE 중계·보간, 체크포인트) → 엔딩 → GAME_OVER
 * 까지 한 판을 끝까지 돌린다. 화면과 물리는 빼고 네트워크 흐름만 본다.
 *
 * 담당: 팀장 (서버팀·클라이언트 네트워크팀 결과물을 함께 검증)
 */
class EndToEndTest {

    GameServer server;
    Bot mom;
    Bot dad;

    /** 테스트용 클라이언트: 받은 이벤트를 큐에 쌓고, 컷신은 받자마자 다 본 것으로 보낸다 */
    static final class Bot implements NetEventListener {
        final String name;
        final ServerConnection net = new ServerConnection();
        final BlockingQueue<String> events = new LinkedBlockingQueue<>();
        final List<String> history = new CopyOnWriteArrayList<>();
        volatile int myId = -1;
        volatile RoomState room;
        volatile List<RoomSummary> rooms = List.of();
        volatile boolean autoSceneDone = true;

        Bot(String name) {
            this.name = name;
            net.setListener(this);
            net.setStatsLogging(false);
        }

        private void push(String e) {
            history.add(e);
            events.add(e);
        }

        @Override public void onLoginOk(int id, String nick) { myId = id; push("LOGIN_OK"); }
        @Override public void onLoginFail(String reason) { push("LOGIN_FAIL:" + reason); }
        @Override public void onRoomList(List<RoomSummary> r) { rooms = r; push("ROOM_LIST:" + r.size()); }
        @Override public void onRoomState(RoomState r) { room = r; push("ROOM_STATE:" + r.players().size()); }
        @Override public void onGameStart(int roomId) { push("START"); }
        @Override public void onScenePlay(SceneId s) {
            push("SCENE_PLAY:" + s);
            if (autoSceneDone) net.sceneDone(s);
        }
        @Override public void onSceneProgress(SceneId s, int d, int t) { push("PROGRESS:" + s + ":" + d + "/" + t); }
        @Override public void onClimbStart() { push("CLIMB_START"); }
        @Override public void onCheckpoint(int pid, int idx) { push("CHECKPOINT:" + pid + ":" + idx); }
        @Override public void onClear(long ms) { push("CLEAR"); }
        @Override public void onGameOver() { push("GAME_OVER"); }
        @Override public void onHelpRequest(int from, String nick) { push("HELP_REQ:" + nick); }
        @Override public void onHelpResult(int t, boolean ok, double x, double y, String r) { push("HELP_RESULT:" + t + ":" + ok); }
        @Override public void onThreat(String k, double x, double y, int ms) { push("THREAT:" + k); }
        @Override public void onChat(int pid, String nick, String text) { push("CHAT:" + nick + ":" + text); }
        @Override public void onPlayerLeft(int pid, String nick) { push("LEAVE:" + nick); }
        @Override public void onError(String code, String d) { push("ERROR:" + code); }
        @Override public void onDisconnected(String reason) { push("DISCONNECTED"); }
        // 12주차
        final java.util.Set<Integer> seenDolls = java.util.concurrent.ConcurrentHashMap.newKeySet();
        volatile int lastMashTarget = -1;
        @Override public void onDeviceState(String id, boolean on) { push("DEVICE:" + id + ":" + (on ? 1 : 0)); }
        @Override public void onDoll(int id, String kind, double x, double y, int target) {
            if (seenDolls.add(id)) push("DOLL:" + kind + ":" + target); // 처음 나타날 때만 기록 (초당 10번 옴)
        }
        @Override public void onDollGone(int id, String reason) { push("DOLL_GONE:" + reason); }
        @Override public void onMashStart(int id, int target, int required, int ms) { lastMashTarget = target; push("MASH_START:" + target); }
        @Override public void onMashResult(boolean ok) { push("MASH_RESULT:" + (ok ? 1 : 0)); }
        @Override public void onFallGameOver(int pid, int cp) { push("FALL_GAMEOVER:" + pid + ":" + cp); }
        @Override public void onRespawn(int cp) { push("RESPAWN:" + cp); }

        /** 조건에 맞는 이벤트가 올 때까지 기다린다(다른 이벤트는 건너뜀) */
        String await(Predicate<String> p, String what) throws InterruptedException {
            long end = System.currentTimeMillis() + 5000;
            while (true) {
                long left = end - System.currentTimeMillis();
                String e = left > 0 ? events.poll(left, TimeUnit.MILLISECONDS) : null;
                if (e == null) fail(name + ": '" + what + "' 를 5초 안에 못 받음. 받은 것: " + history);
                if (p.test(e)) return e;
            }
        }

        String await(String exact) throws InterruptedException {
            return await(e -> e.equals(exact), exact);
        }

        /** 오래 걸리는 사건용 (ms 만큼 기다림) */
        String awaitLong(Predicate<String> p, String what, long ms) throws InterruptedException {
            long end = System.currentTimeMillis() + ms;
            while (true) {
                long left = end - System.currentTimeMillis();
                String e = left > 0 ? events.poll(left, TimeUnit.MILLISECONDS) : null;
                if (e == null) fail(name + ": '" + what + "' 를 " + ms + "ms 안에 못 받음. 받은 것: " + history);
                if (p.test(e)) return e;
            }
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        server = new GameServer(0, GameConfig.THREAT_IDLE_SECONDS, new ServerLog(false));
        server.start();
        mom = new Bot("엄마");
        dad = new Bot("아빠");
        mom.net.connect("127.0.0.1", server.getPort());
        dad.net.connect("127.0.0.1", server.getPort());
    }

    @AfterEach
    void tearDown() {
        mom.net.disconnect();
        dad.net.disconnect();
        server.stop();
    }

    /** 로그인부터 등반 시작까지 */
    void lobbyToClimb() throws Exception {
        mom.net.login("엄마");
        dad.net.login("아빠");
        mom.await("LOGIN_OK");
        dad.await("LOGIN_OK");

        mom.net.createRoom("시연방");
        mom.await(e -> e.equals("ROOM_STATE:1"), "방 만들기");
        dad.net.requestRoomList();
        dad.await(e -> e.equals("ROOM_LIST:1"), "방 목록 1개");
        int roomId = dad.rooms.get(0).roomId();
        dad.net.joinRoom(roomId);
        mom.await(e -> e.equals("ROOM_STATE:2"), "아빠 입장");
        dad.await(e -> e.equals("ROOM_STATE:2"), "입장");

        mom.net.selectRole(Role.MOM);
        dad.await(e -> e.startsWith("ROOM_STATE") && dad.room.find(mom.myId).role() == Role.MOM, "엄마 역할 반영");
        dad.net.selectRole(Role.MOM); // 이미 엄마가 고름 → 거절
        dad.await("ERROR:ROLE_TAKEN");
        dad.net.selectRole(Role.DAD);
        mom.await(e -> e.startsWith("ROOM_STATE") && mom.room.find(dad.myId).role() == Role.DAD, "아빠 역할 반영");

        mom.net.setReady(true);
        dad.net.setReady(true);
        for (Bot b : List.of(mom, dad)) {
            b.await("START");
            b.await("SCENE_PLAY:PROLOGUE");
            b.await("SCENE_PLAY:PIZZERIA");
            b.await("SCENE_PLAY:FALL");
            b.await("CLIMB_START");
        }
    }

    @Test
    void wholeGameFromLoginToGameOver() throws Exception {
        lobbyToClimb();

        // ---- 등반: 서로의 STATE 가 보간되어 보이는지 ----
        PlayerState momState = new PlayerState(3.0, 5.0, 0, 1.0, 1.8, 0, 0);
        PlayerState dadState = new PlayerState(20.0, 7.0, 0, 2.0, 1.2, 0, 0);
        mom.net.startStateStream(() -> momState);
        dad.net.startStateStream(() -> dadState);
        PlayerState seenByDad = waitForOpponent(dad);
        PlayerState seenByMom = waitForOpponent(mom);
        assertEquals(3.0, seenByDad.x(), 0.01);
        assertEquals(5.0, seenByDad.y(), 0.01);
        assertEquals(20.0, seenByMom.x(), 0.01);
        assertEquals(1.2, seenByMom.hammerLen(), 0.01);

        // ---- 채팅 ----
        mom.net.sendChat("여기!");
        dad.await("CHAT:엄마:여기!");
        mom.await("CHAT:엄마:여기!");

        // ---- 체크포인트 1: 둘 다 도착 → 스토리 → 등반 재개 ----
        mom.net.reachCheckpoint(1);
        dad.await("CHECKPOINT:" + mom.myId + ":1");
        dad.net.reachCheckpoint(1);
        for (Bot b : List.of(mom, dad)) {
            b.await("SCENE_PLAY:STORY_1");
            b.await("CLIMB_START");
        }

        // ---- 나머지 체크포인트와 정상 → CLEAR → 엔딩 → 에필로그 → GAME_OVER ----
        for (int i = 2; i <= GameConfig.SUMMIT_INDEX; i++) {
            mom.net.reachCheckpoint(i);
            dad.net.reachCheckpoint(i);
        }
        for (Bot b : List.of(mom, dad)) {
            b.await("CLEAR");
            b.await("SCENE_PLAY:ENDING");
            b.await("SCENE_PLAY:EPILOGUE");
            b.await("GAME_OVER");
            b.await(e -> e.startsWith("ROOM_STATE"), "게임 뒤 대기실");
        }
        // 대기실로 돌아오면 준비가 풀리고 역할은 남는다
        RoomState after = mom.room;
        assertNotNull(after);
        assertEquals(Role.MOM, after.find(mom.myId).role());
        assertTrue(!after.find(mom.myId).ready() && !after.find(dad.myId).ready());

        // 장면 순서 확인
        List<String> scenes = new ArrayList<>();
        for (String e : mom.history) if (e.startsWith("SCENE_PLAY:")) scenes.add(e.substring(11));
        assertEquals("PROLOGUE", scenes.get(0));
        assertEquals("EPILOGUE", scenes.get(scenes.size() - 1));
        assertTrue(scenes.indexOf("ENDING") == scenes.size() - 2, "ENDING 다음 EPILOGUE: " + scenes);
    }

    @Test
    void cutsceneWaitsForBothPlayers() throws Exception {
        dad.autoSceneDone = false; // 아빠는 컷신을 아직 보는 중
        mom.net.login("엄마");
        dad.net.login("아빠");
        mom.await("LOGIN_OK");
        dad.await("LOGIN_OK");
        mom.net.createRoom("방");
        mom.await(e -> e.equals("ROOM_STATE:1"), "방");
        dad.net.requestRoomList();
        dad.await(e -> e.equals("ROOM_LIST:1"), "목록");
        dad.net.joinRoom(dad.rooms.get(0).roomId());
        mom.await(e -> e.equals("ROOM_STATE:2"), "입장");
        mom.net.selectRole(Role.MOM);
        dad.net.selectRole(Role.DAD);
        mom.await(e -> e.startsWith("ROOM_STATE") && mom.room.find(dad.myId).role() == Role.DAD, "역할");
        mom.net.setReady(true);
        dad.net.setReady(true);

        mom.await("SCENE_PLAY:PROLOGUE");
        mom.await("PROGRESS:PROLOGUE:1/2"); // 엄마만 다 봄
        Thread.sleep(300);
        assertTrue(!mom.history.contains("SCENE_PLAY:PIZZERIA"), "아빠가 안 봤는데 다음 장면으로 넘어가면 안 됨");
        dad.net.sceneDone(SceneId.PROLOGUE);
        mom.await("SCENE_PLAY:PIZZERIA");
    }

    @Test
    void opponentLeavingDuringClimbReturnsToRoom() throws Exception {
        lobbyToClimb();
        dad.net.leaveRoom();
        mom.await("LEAVE:아빠");
        mom.await(e -> e.equals("ROOM_STATE:1"), "혼자 남은 대기실");
    }

    @Test
    void serverShutdownIsDetected() throws Exception {
        mom.net.login("엄마");
        mom.await("LOGIN_OK");
        server.stop();
        mom.await("DISCONNECTED");
    }

    private static PlayerState waitForOpponent(Bot b) throws InterruptedException {
        long end = System.currentTimeMillis() + 3000;
        PlayerState s = null;
        while (System.currentTimeMillis() < end) {
            s = b.net.sampleOpponent(System.nanoTime());
            if (s != null && Math.abs(s.vx()) < 1e-9 && System.currentTimeMillis() > end - 2500) return s;
            Thread.sleep(50);
        }
        assertNotNull(s, b.name + ": 상대 STATE 를 3초 안에 못 받음");
        return s;
    }
}
