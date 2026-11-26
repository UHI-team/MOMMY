package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.onEdt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.RoomState;

/**
 * 대기실 채팅: 입력칸 Enter → sendChat, addChat → 화면 기록, 새 방·방 나가기 → 기록 비움.
 *
 * 담당: 연출·UI팀
 */
class RoomChatTest {

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    @Test
    void enterSendsChatAndAddChatShowsLine() {
        RecordingActions actions = new RecordingActions();
        RoomPanel[] room = new RoomPanel[1];
        onEdt(() -> {
            room[0] = new RoomPanel(actions);
            room[0].update(PreviewData.room(), 1);
            room[0].chatField().setText("  안녕하세요  ");
            room[0].chatField().postActionEvent(); // Enter
        });
        onEdt(() -> { // invokeLater 로 미룬 전송이 끝난 뒤
            assertTrue(actions.calls.contains("chat 안녕하세요"), actions.calls.toString());
            assertEquals("", room[0].chatField().getText());

            // 빈 칸 Enter 는 보내지 않는다
            room[0].chatField().postActionEvent();
        });
        onEdt(() -> {
            assertEquals(1, actions.calls.stream().filter(c -> c.startsWith("chat")).count());

            // 너무 긴 글은 CHAT_MAX 로 자른다
            room[0].chatField().setText("가".repeat(GameConfig.CHAT_MAX + 20));
            room[0].chatField().postActionEvent();
        });
        onEdt(() -> {
            assertTrue(actions.calls.contains("chat " + "가".repeat(GameConfig.CHAT_MAX)));

            room[0].addChat("허윤", "안녕하세요");
            room[0].addChat("이성수", "반가워요");
            assertEquals(List.of("허윤: 안녕하세요", "이성수: 반가워요"), room[0].chatLines());

            // 같은 방 갱신은 기록 유지, 다른 방에 들어가면 비움
            room[0].update(PreviewData.room(), 1);
            assertEquals(2, room[0].chatLines().size());
            room[0].update(new RoomState(9, "새 방", List.of(new RoomState.Player(1, "허윤", null, false))), 1);
            assertTrue(room[0].chatLines().isEmpty());

            room[0].addChat("허윤", "또 왔어요");
            room[0].leftRoom();
            assertTrue(room[0].chatLines().isEmpty());
        });
    }
}
