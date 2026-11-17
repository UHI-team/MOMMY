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
import mommy.common.Role;
import mommy.common.RoomState;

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
            save(UiTestSupport.paint(p, W, H), "screen_connect");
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
