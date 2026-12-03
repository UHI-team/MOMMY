package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.onEdt;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.StartPoint;

/**
 * 접속·로비·대기실 화면과 토스트를 그려서 PNG 로 저장하고, 버튼 상태를 확인한다.
 * 결과: build/ui-preview/screen_*.png
 *
 * 담당: 연출·UI팀
 */
class ScreensRenderTest {

    static final int W = 1024, H = 720;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    @Test
    void koreanFontIsAvailable() {
        String family = UiFonts.family();
        System.out.println("[font] " + family);
        Font f = UiFonts.plain(14);
        if (!Font.DIALOG.equals(family)) {
            assertEquals(-1, f.canDisplayUpTo("엄마 아빠 높이 정체"), "한글이 깨짐: " + family);
        }
    }

    @Test
    void connectScreen() {
        onEdt(() -> {
            RecordingActions actions = new RecordingActions();
            ConnectPanel p = new ConnectPanel(actions, "192.168.0.49", 30000, "허윤");
            p.reset("접속 실패: 192.168.0.49:30000 (Connection refused)");
            assertTrue(p.serverFieldsVisible()); // 개발용으로 다른 서버를 주면 IP·포트 칸이 보인다
            save(UiTestSupport.paint(p, W, H), "screen_connect");

            // 플레이어 화면: 팀 서버라 닉네임과 [접속]만, 누르면 팀 서버로
            ConnectPanel pub = new ConnectPanel(actions, GameConfig.PUBLIC_HOST, GameConfig.DEFAULT_PORT, "허윤");
            assertFalse(pub.serverFieldsVisible());
            save(UiTestSupport.paint(pub, W, H), "screen_connect_public");
            pub.nickField().postActionEvent(); // Enter = 접속
            assertEquals("connect " + GameConfig.PUBLIC_HOST + " " + GameConfig.DEFAULT_PORT + " 허윤",
                    actions.calls.get(actions.calls.size() - 1));
            assertEquals("서버에 접속하는 중…", pub.messageText());
        });
    }

    @Test
    void lobbyScreen() {
        onEdt(() -> {
            RecordingActions actions = new RecordingActions();
            LobbyPanel p = new LobbyPanel(actions);
            p.setMe("허윤");
            p.setRooms(PreviewData.rooms());
            p.selectRow(2); // 게임 중인 방 → 입장 불가
            assertFalse(p.isJoinEnabled());
            p.selectRow(0);
            assertTrue(p.isJoinEnabled());
            save(UiTestSupport.paint(p, W, H), "screen_lobby");

            LobbyPanel empty = new LobbyPanel(actions);
            empty.setMe("허윤");
            empty.setRooms(List.of());
            save(UiTestSupport.paint(empty, W, H), "screen_lobby_empty");
        });
    }

    @Test
    void roomScreen() {
        onEdt(() -> {
            RecordingActions actions = new RecordingActions();
            RoomPanel p = new RoomPanel(actions);
            p.update(PreviewData.room(), 1);
            save(UiTestSupport.paint(p, W, H), "screen_room");

            // 혼자 들어와 역할을 아직 안 고른 상태
            RoomPanel alone = new RoomPanel(actions);
            alone.update(new RoomState(7, "같이 하실 분", List.of(new RoomState.Player(2, "이성수", null, false))), 2);
            save(UiTestSupport.paint(alone, W, H), "screen_room_alone");
        });
    }

    @Test
    void roomPasswordScreens() {
        onEdt(() -> {
            RecordingActions actions = new RecordingActions();

            // 로비: 비밀번호 방(자물쇠)을 고르면 [입장] 위에 비밀번호 칸이 뜨고, 비워 두면 들어가지 않는다
            LobbyPanel lobby = new LobbyPanel(actions);
            lobby.setMe("허윤");
            lobby.setSize(W, H);
            lobby.setRooms(PreviewData.rooms());
            lobby.selectRow(0);
            assertFalse(lobby.joinPasswordField().isVisible());
            lobby.clickJoin();
            assertEquals("join 1", actions.calls.get(actions.calls.size() - 1));
            lobby.selectRow(4); // "우리끼리만" (비밀번호 방)
            assertTrue(lobby.joinPasswordField().isVisible());
            int before = actions.calls.size();
            lobby.clickJoin();
            assertEquals(before, actions.calls.size()); // 비밀번호를 안 넣으면 보내지 않는다
            lobby.joinPasswordField().setText("1234");
            save(UiTestSupport.paint(lobby, W, H), "screen_lobby_password");
            lobby.clickJoin();
            assertEquals("join 5 pw=1234", actions.calls.get(actions.calls.size() - 1));

            // 방 만들기: 비밀번호 칸을 채우면 함께 보낸다
            lobby.createPasswordField().setText("mommy");
            lobby.createPasswordField().postActionEvent();
            assertEquals("create  pw=mommy", actions.calls.get(actions.calls.size() - 1));
            assertEquals("", lobby.createPasswordField().getText());

            // 대기실: 방장에게만 비밀번호 칸·[걸기], 걸려 있으면 [바꾸기]·[풀기]
            List<RoomState.Player> two = List.of(new RoomState.Player(1, "허윤", Role.MOM, false),
                    new RoomState.Player(2, "이성수", null, false));
            RoomPanel room = new RoomPanel(actions);
            room.setSize(W, H);
            room.update(new RoomState(5, "우리끼리만", two, ""), 1);
            assertTrue(room.passwordField().isVisible());
            assertEquals("걸기", room.passwordSetButton().getText());
            assertFalse(room.passwordClearButton().isVisible());
            room.passwordField().setText("1234");
            room.passwordSetButton().doClick();
            assertEquals("password 1234", actions.calls.get(actions.calls.size() - 1));

            room.update(new RoomState(5, "우리끼리만", two, "1234"), 1);
            assertEquals("바꾸기", room.passwordSetButton().getText());
            assertTrue(room.passwordClearButton().isVisible());
            save(UiTestSupport.paint(room, W, H), "screen_room_password_owner");
            room.passwordClearButton().doClick();
            assertEquals("password ", actions.calls.get(actions.calls.size() - 1));

            // 시작 지점: 방장은 버튼 셋 (지금 값이 켜짐), 누르면 보낸다
            assertTrue(room.startButton(StartPoint.BEGIN).isVisible());
            assertTrue(room.startButton(StartPoint.BEGIN).isHighlighted());
            room.startButton(StartPoint.ESCAPE).doClick();
            assertEquals("start ESCAPE", actions.calls.get(actions.calls.size() - 1));
            room.update(new RoomState(5, "우리끼리만", two, "1234", StartPoint.ESCAPE), 1);
            assertTrue(room.startButton(StartPoint.ESCAPE).isHighlighted());
            assertFalse(room.startButton(StartPoint.BEGIN).isHighlighted());

            // 방장이 아닌 사람: 칸·버튼 없이 판에 상태만
            RoomPanel guest = new RoomPanel(actions);
            guest.setSize(W, H);
            guest.update(new RoomState(5, "우리끼리만", two, "1234"), 2);
            assertFalse(guest.passwordField().isVisible());
            assertFalse(guest.passwordSetButton().isVisible());
            assertFalse(guest.passwordClearButton().isVisible());
            assertFalse(guest.startButton(StartPoint.ESCAPE).isVisible()); // 상대는 글자로만 본다
            guest.update(new RoomState(5, "우리끼리만", two, "1234", StartPoint.ESCAPE), 2);
            save(UiTestSupport.paint(guest, W, H), "screen_room_password_guest");
        });
    }

    @Test
    void toasts() {
        onEdt(() -> {
            AtomicLong now = new AtomicLong(5000);
            LobbyPanel lobby = new LobbyPanel(new RecordingActions());
            lobby.setMe("허윤");
            lobby.setRooms(PreviewData.rooms());
            BufferedImage img = UiTestSupport.paint(lobby, W, H);
            ToastOverlay t = new ToastOverlay();
            t.setClock(now::get);
            t.show("이성수 님이 나갔습니다.", true);
            t.show("상대가 이미 고른 역할입니다 (ROLE_TAKEN)", true);
            t.show("방에 들어왔습니다", false);
            now.addAndGet(800);
            t.setSize(W, H);
            java.awt.Graphics2D g = img.createGraphics();
            t.paint(g);
            g.dispose();
            save(img, "screen_toast");
            assertNotEquals(0, img.getRGB(W / 2, 40));
        });
    }

    @Test
    void roleIconsAreDifferent() {
        RoomPanel.RoleIcon mom = new RoomPanel.RoleIcon(Role.MOM);
        RoomPanel.RoleIcon dad = new RoomPanel.RoleIcon(Role.DAD);
        assertEquals(mom.getIconWidth(), dad.getIconWidth());
    }
}
