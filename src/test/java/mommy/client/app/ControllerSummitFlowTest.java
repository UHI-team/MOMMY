package mommy.client.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.awt.Window;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import mommy.client.api.ClientUi;
import mommy.client.api.ClimbGame;
import mommy.client.api.OpponentView;
import mommy.client.api.SummitState;
import mommy.client.api.UserActions;
import mommy.client.game.PotClimbGame;
import mommy.client.game.map.BasementCliffMap;
import mommy.client.net.ServerConnection;
import mommy.common.GameConfig;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;
import mommy.server.GameServer;
import mommy.server.ServerLog;

/**
 * 대개편 통합 테스트 (화면 없이): 진짜 서버 + 진짜 ClientController 두 개(진짜 ServerConnection·PotClimbGame, 가짜 화면)로
 * 등반 → 정상 → SUMMIT_START → [F] 줍기 → 내려치기 5번 → 깨짐 → [F] 내려놓기 → 상대 차례 → 둘 다 깸 → DOOR 컷신
 * 까지 컨트롤러의 정상 단계 연결이 도는지 본다. 내려치기는 물리 대신 onPotSmash 를 직접 부른다(물리 판정은 SummitPlayTest).
 *
 * 담당: 클라이언트팀(허윤) — 대개편 흐름 팀
 */
@Timeout(60)
class ControllerSummitFlowTest {

    private GameServer server;
    private Player mom;
    private Player dad;

    /** 컨트롤러 하나 + 가짜 화면 (컷신은 받자마자 다 본 것으로) */
    private static final class Player implements ClientUi {
        final String nick;
        final ServerConnection net = new ServerConnection();
        final PotClimbGame game = new PotClimbGame();
        final ClientController c = new ClientController(net, game, this, null);
        final List<String> events = new CopyOnWriteArrayList<>();
        volatile UserActions actions;
        volatile List<RoomSummary> rooms = List.of();
        volatile SummitState summit;

        Player(String nick) {
            this.nick = nick;
            net.setStatsLogging(false);
        }

        // ---- ClientUi (EDT) ----
        @Override public void init(UserActions a, String host, int port, String nick) { actions = a; }
        @Override public Window getWindow() { return null; }
        @Override public void showConnectScreen(String message) { events.add("CONNECT:" + message); }
        @Override public void showLobby(int id, String nickname) { events.add("LOBBY"); }
        @Override public void updateRoomList(List<RoomSummary> list) { rooms = list; }
        @Override public void showRoom(RoomState room, int myId) { events.add("ROOM:" + room.players().size()); }
        @Override public void playCutscene(SceneId scene, Role role) {
            events.add("SCENE:" + scene);
            SwingUtilities.invokeLater(() -> actions.cutsceneFinished(scene));
        }
        @Override public void updateSceneProgress(SceneId scene, int done, int total) { }
        @Override public void showClimb(ClimbGame g, OpponentView o, String n, Role r) { events.add("CLIMB"); }
        @Override public void showNotice(String text) { events.add("NOTICE:" + text); }
        @Override public void showError(String message) { events.add("ERROR:" + message); }
        @Override public void showHelpRequest(String from) { }
        @Override public void showThreat(String kind, double x, double y, int ms) { }
        @Override public void showChat(String nickname, String text) { }
        @Override public void showClear(long ms) { events.add("CLEAR"); }
        @Override public void showPlayerLeft(String nickname) { events.add("LEFT"); }
        @Override public void playGameSound(String name, double strength) { events.add("SOUND:" + name); }
        @Override public void showSummit(SummitState s) {
            summit = s;
            events.add(s == null ? "SUMMIT:off" : "SUMMIT:on");
        }

        boolean saw(String prefix) {
            for (String e : events) if (e.startsWith(prefix)) return true;
            return false;
        }
    }

    @AfterEach
    void tearDown() {
        for (Player p : new Player[]{mom, dad}) {
            if (p != null) {
                p.net.disconnect();
                p.game.shutdown();
            }
        }
        if (server != null) server.stop();
    }

    @Test
    void summitHammerTurnsThenDoor() throws Exception {
        server = new GameServer(0, GameConfig.THREAT_IDLE_SECONDS, new ServerLog(false));
        server.start();
        mom = new Player("엄마");
        dad = new Player("아빠");
        for (Player p : new Player[]{mom, dad}) {
            edt(() -> p.c.start("127.0.0.1", server.getPort(), p.nick));
            edt(() -> p.c.connect("127.0.0.1", server.getPort(), p.nick));
            waitUntil(p.nick + " 로비", () -> p.saw("LOBBY"));
        }

        // ---- 방 → 역할 → 준비 → 컷신(자동) → 등반 ----
        edt(() -> mom.c.createRoom("정상 시험"));
        waitUntil("방 만들기", () -> mom.saw("ROOM:1"));
        edt(() -> dad.c.refreshRooms());
        waitUntil("방 목록", () -> !dad.rooms.isEmpty());
        int roomId = dad.rooms.get(0).roomId();
        edt(() -> dad.c.joinRoom(roomId));
        waitUntil("입장", () -> mom.saw("ROOM:2") && dad.saw("ROOM:2"));
        edt(() -> mom.c.selectRole(Role.MOM));
        edt(() -> dad.c.selectRole(Role.DAD));
        Thread.sleep(200);
        edt(() -> mom.c.setReady(true));
        edt(() -> dad.c.setReady(true));
        waitUntil("등반 시작", () -> mom.saw("CLIMB") && dad.saw("CLIMB"));

        // ---- 둘 다 정상 위로 순간이동 → 체크포인트 1~4 (스토리는 자동으로 넘김) → SUMMIT_START ----
        double summitStand = BasementCliffMap.SUMMIT_TOP + BasementCliffMap.STAND;
        mom.game.teleport(16.0, summitStand + 0.5);
        dad.game.teleport(13.0, summitStand + 0.5);
        waitUntil("정상 단계", () -> mom.summit != null && dad.summit != null, 15_000);
        assertTrue(mom.summit.active() && dad.summit.active());
        assertTrue(mom.saw("NOTICE:정상에 큰 쇠망치"));

        // ---- 엄마: 망치 옆으로 → [F] 줍기 ----
        double hx = GameConfig.SUMMIT_HAMMER_X, hy = GameConfig.SUMMIT_HAMMER_Y;
        mom.game.teleport(hx - 0.4, summitStand + 0.2);
        waitUntil("엄마가 망치 옆", () -> mom.summit.nearHammer(mom.game.getLocalState()));
        Thread.sleep(300); // 서버가 새 위치(STATE)를 받게
        edt(() -> mom.c.summitKey());
        waitUntil("엄마가 듦", () -> mom.summit.holder() == SummitState.Holder.ME
                && dad.summit.holder() == SummitState.Holder.OPPONENT);
        assertTrue(mom.saw("SOUND:hammer_pick"));

        // 아빠가 [F] → 상대가 쓰는 중 (서버에 보내지 않고 화면 안내만)
        edt(() -> dad.c.summitKey());
        waitUntil("아빠 안내", () -> dad.events.stream().anyMatch(e -> e.startsWith("NOTICE:") && e.contains("망치를 쓰는 중")));

        // ---- 엄마: 5번 내려침 → 깨짐 → [F] 내려놓기 ----
        smash(mom);
        waitUntil("엄마 깨짐", () -> mom.summit.myBroken() && dad.summit.oppBroken());
        assertTrue(mom.saw("SOUND:pot_crack") && mom.saw("SOUND:pot_break"));
        Thread.sleep(GameConfig.POT_HIT_INTERVAL_MS + 50);
        mom.c.onPotSmash(1.0); // 깬 뒤에는 더 안 보냄
        edt(() -> mom.c.summitKey());
        waitUntil("내려놓음", () -> mom.summit.holder() == SummitState.Holder.GROUND
                && dad.summit.holder() == SummitState.Holder.GROUND);
        assertEquals(GameConfig.POT_HITS_TO_BREAK, dad.summit.oppHits());

        // ---- 아빠 차례 ----
        double nx = dad.summit.hammerX();
        dad.game.teleport(nx + 0.4, summitStand + 0.2);
        waitUntil("아빠가 망치 옆", () -> dad.summit.nearHammer(dad.game.getLocalState()));
        Thread.sleep(300);
        edt(() -> dad.c.summitKey());
        waitUntil("아빠가 듦", () -> dad.summit.holder() == SummitState.Holder.ME);
        smash(dad);
        waitUntil("둘 다 깸", () -> mom.summit.oppBroken() && dad.summit.myBroken());

        // ---- 2초 뒤 DOOR 컷신 → 정상 단계 끝 ----
        waitUntil("DOOR", () -> mom.saw("SCENE:DOOR") && dad.saw("SCENE:DOOR"), 8000);
        waitUntil("정상 단계 끝", () -> mom.saw("SUMMIT:off") && dad.saw("SUMMIT:off"));
        assertFalse(mom.c.summit().active());
        assertFalse(mom.saw("CLEAR"), "CLEAR 는 3D 탈출 뒤");
        assertFalse(mom.saw("ERROR:"), "오류 없음: " + mom.events);
        assertFalse(dad.saw("ERROR:"), "오류 없음: " + dad.events);
    }

    /** 든 사람이 0.3초 넘게 간격을 두고 5번 내려침 (게임 루프 대신 테스트 스레드에서 onPotSmash) */
    private static void smash(Player p) throws InterruptedException {
        for (int i = 0; i < GameConfig.POT_HITS_TO_BREAK; i++) {
            int expect = i + 1;
            p.c.onPotSmash(1.0);
            waitUntil(p.nick + " " + expect + "번째", () -> p.summit.myHits() >= expect);
            Thread.sleep(GameConfig.POT_HIT_INTERVAL_MS + 60);
        }
    }

    private static void edt(Runnable r) throws Exception {
        AtomicReference<Throwable> err = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                r.run();
            } catch (Throwable t) {
                err.set(t);
            }
        });
        if (err.get() != null) throw new AssertionError(err.get());
    }

    private static void waitUntil(String what, BooleanSupplier ok) throws InterruptedException {
        waitUntil(what, ok, 6000);
    }

    private static void waitUntil(String what, BooleanSupplier ok, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (!onEdtBool(ok::getAsBoolean)) {
            if (System.currentTimeMillis() > end) fail(what + " 가 " + ms + "ms 안에 안 됨");
            Thread.sleep(30);
        }
    }

    private static boolean onEdtBool(Callable<Boolean> c) {
        AtomicReference<Boolean> out = new AtomicReference<>(false);
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    out.set(c.call());
                } catch (Exception e) {
                    out.set(false);
                }
            });
        } catch (Exception e) {
            return false;
        }
        return out.get();
    }
}
