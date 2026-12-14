package mommy.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.RaceView;
import mommy.client.ui.preview.PreviewClimbGame;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.RaceMap;
import mommy.common.Role;

/**
 * 경쟁 모드 등반 화면: 여러 사람 + 이름표, 위쪽 시간 띠, [Tab] 순위표, 정상 도착 알림판, 들어옴 알림 줄, [R] 다시.
 * 결과 그림: build/ui-preview/race_*.png
 *
 * 담당: 연출·UI팀(경쟁 모드)
 */
class RaceScreenTest {

    static final int W = 1280, H = 720;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    /** 고정된 값을 돌려주는 경쟁 화면 값 */
    static final class FakeRace implements RaceView {
        List<Racer> others = new ArrayList<>();
        boolean finished;
        long finishedAt = -1;

        @Override
        public List<Racer> others() {
            return others;
        }

        @Override
        public int myId() {
            return 1;
        }

        @Override
        public String roomName() {
            return "점심 내기";
        }

        @Override
        public RaceMap map() {
            return RaceMap.CLIFF;
        }

        @Override
        public int maxPlayers() {
            return 8;
        }

        @Override
        public int playerCount() {
            return others.size() + 1;
        }

        @Override
        public long myElapsedMs() {
            return 83_450;
        }

        @Override
        public boolean myFinished() {
            return finished;
        }

        @Override
        public long myFinishMs() {
            return finished ? 83_450 : -1;
        }

        @Override
        public int myFinishRank() {
            return finished ? 2 : -1;
        }

        @Override
        public boolean myFinishPersonalBest() {
            return finished;
        }

        @Override
        public long myFinishedAt() {
            return finishedAt;
        }

        @Override
        public long myBestMs() {
            return 91_200;
        }

        @Override
        public List<Protocol.RaceRecord> records() {
            return List.of(new Protocol.RaceRecord("이성수", 74_120), new Protocol.RaceRecord("허윤", 83_450),
                    new Protocol.RaceRecord("손님", 120_900));
        }
    }

    @Test
    void racersTimerScoreboardAndFinishBanner() {
        UiTestSupport.onEdt(() -> {
            AtomicLong now = new AtomicLong(1_000_000L);
            PreviewClimbGame game = new PreviewClimbGame();
            game.setup(Role.MOM);
            game.setState(new PlayerState(16.7, 3.0 + 0.95, 0, 0.55, 1.9, 0, 0));
            FakeRace race = new FakeRace();
            race.others.add(new RaceView.Racer(2, "이성수", Role.DAD, new PlayerState(14.2, 3.95, 0, 2.4, 1.6, 0, 0), 74_120, 1));
            race.others.add(new RaceView.Racer(3, "손님", Role.MOM, new PlayerState(19.0, 3.95, 0, 0.3, 1.7, 0, 0), -1, 0));
            race.others.add(new RaceView.Racer(4, "아직안옴", Role.DAD, null, -1, 0));
            UiTestSupport.RecordingActions actions = new UiTestSupport.RecordingActions();
            GamePanel panel = new GamePanel(actions, SoundManager.silent());
            panel.setClock(now::get);
            panel.setSize(W, H);
            panel.startRace(game, race, "허윤", Role.MOM);
            assertTrue(panel.isRace());
            panel.addSystemLine("손님님이 들어왔습니다");
            panel.addChat("이성수", "먼저 간다~");
            BufferedImage base = draw(panel, now.addAndGet(500));
            UiTestSupport.save(base, "race_climb");

            // [Tab] 누르고 있는 동안 순위표
            press(panel, KeyEvent.VK_TAB, KeyEvent.KEY_PRESSED);
            for (int i = 0; i < 10; i++) draw(panel, now.addAndGet(40));
            BufferedImage board = draw(panel, now.addAndGet(40));
            UiTestSupport.save(board, "race_scoreboard");
            assertTrue(diff(base, board) > 5000, "순위표가 그려져야 한다");
            press(panel, KeyEvent.VK_TAB, KeyEvent.KEY_RELEASED);

            // 정상 도착 알림판
            race.finished = true;
            race.finishedAt = now.get();
            BufferedImage fin = draw(panel, now.addAndGet(800));
            UiTestSupport.save(fin, "race_finish");
            assertTrue(diff(base, fin) > 3000, "정상 도착 알림판");

            // [R] = 처음부터
            press(panel, KeyEvent.VK_R, KeyEvent.KEY_PRESSED);
            assertEquals(1, actions.count("restartRace"));
        });
    }

    /** 대기실: [경쟁] 을 고르면 맵·인원 칸이 나오고, 경쟁 방은 하고 있어도 들어갈 수 있다 */
    @Test
    void lobbyCreatesRaceRoomsAndListsThem() {
        UiTestSupport.onEdt(() -> {
            UiTestSupport.RecordingActions actions = new UiTestSupport.RecordingActions();
            LobbyPanel lobby = new LobbyPanel(actions);
            lobby.setMe("허윤");
            lobby.setRooms(List.of(
                    new mommy.common.RoomSummary(1, "허윤의 방", 1, false, false),
                    new mommy.common.RoomSummary(2, "점심 내기", 3, true, false, true, RaceMap.CLIFF, 8),
                    new mommy.common.RoomSummary(3, "꽉 찬 경쟁", 4, true, true, true, RaceMap.PIZZERIA, 4)));
            lobby.setRaceMode(true);
            lobby.setRaceOptions(RaceMap.PIZZERIA, 6);
            UiTestSupport.save(UiTestSupport.paint(lobby, W, H), "race_lobby");
            lobby.clickCreate();
            assertTrue(actions.calls.contains("createRace  PIZZERIA 6"), actions.calls.toString());
            lobby.selectRow(1);
            assertTrue(lobby.isJoinEnabled(), "하고 있는 경쟁 방에도 들어갈 수 있다");
            lobby.selectRow(2);
            assertTrue(!lobby.isJoinEnabled(), "꽉 찬 경쟁 방은 못 들어간다");
            assertEquals("경쟁 중 · 입장", LobbyPanel.statusText(new mommy.common.RoomSummary(2, "x", 3, true, false, true, RaceMap.CLIFF, 8)));
        });
    }

    private static void press(GamePanel p, int code, int id) {
        p.handleKey(new KeyEvent(p, id, System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED));
    }

    private static BufferedImage draw(GamePanel p, long t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        p.render(g, W, H, t);
        g.dispose();
        return img;
    }

    private static int diff(BufferedImage a, BufferedImage b) {
        int n = 0;
        for (int y = 0; y < H; y += 2) {
            for (int x = 0; x < W; x += 2) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) n++;
            }
        }
        return n;
    }
}
