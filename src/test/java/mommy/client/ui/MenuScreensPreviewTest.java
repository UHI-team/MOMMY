package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.onEdt;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewData;
import mommy.common.RoomState;

/**
 * 표지·로비·대기실을 Grok 초안과 같은 1280×720, 데모 창(화면 절반 960×720), 작은 창(1024×640)으로 그려 PNG 로 저장한다.
 * 결과: build/ui-preview/menu_{connect,lobby,room,room_alone,room_chat}_{1280,960,1024}.png — 초안 이미지와 나란히 놓고 비교한다.
 *
 * 담당: 연출·UI팀
 */
class MenuScreensPreviewTest {

    private static final int[][] SIZES = {{1280, 720}, {960, 720}, {1024, 640}};

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    @Test
    void menuScreensAtMockSize() {
        onEdt(() -> {
            for (int[] s : SIZES) {
                RecordingActions actions = new RecordingActions();
                ConnectPanel connect = new ConnectPanel(actions, "192.168.0.49", 30000, "허윤");
                check(save(UiTestSupport.paint(connect, s[0], s[1]), "menu_connect_" + s[0]));

                LobbyPanel lobby = new LobbyPanel(actions);
                lobby.setMe("허윤");
                lobby.setRooms(PreviewData.rooms());
                lobby.selectRow(0);
                check(save(UiTestSupport.paint(lobby, s[0], s[1]), "menu_lobby_" + s[0]));

                RoomPanel room = new RoomPanel(actions);
                room.update(PreviewData.room(), 1);
                check(save(UiTestSupport.paint(room, s[0], s[1]), "menu_room_" + s[0]));

                RoomPanel alone = new RoomPanel(actions);
                alone.update(new RoomState(7, "같이 하실 분", List.of(new RoomState.Player(2, "이성수", null, false))), 2);
                check(save(UiTestSupport.paint(alone, s[0], s[1]), "menu_room_alone_" + s[0]));

                // 대기실 채팅이 몇 줄 쌓인 모습 (오래된 줄은 흐려진다)
                RoomPanel chat = new RoomPanel(actions);
                chat.update(PreviewData.room(), 1);
                long now = System.currentTimeMillis();
                chat.addChat("이성수", "안녕하세요! 아빠 할게요", now - 150_000);
                chat.addChat("허윤", "좋아요 저는 엄마로 갈게요", now - 90_000);
                chat.addChat("이성수", "준비 누르기 전에 조작법 한 번만 보고 올게요. 망치로 짚는 게 처음이라 좀 헷갈리네요 ㅋㅋ", now - 20_000);
                chat.addChat("허윤", "천천히 하세요~", now);
                chat.chatField().setText("인형 나오면 E 눌러서 손 내밀어 주세요");
                check(save(UiTestSupport.paint(chat, s[0], s[1]), "menu_room_chat_" + s[0]));
            }
        });
    }

    /** 저장이 됐는지만 확인 (모양은 PNG 를 눈으로 본다) */
    private static void check(java.io.File f) {
        assertTrue(f.isFile() && f.length() > 1000, f.getName());
    }
}
