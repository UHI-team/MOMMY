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
 * 경쟁 모드 등반 화면: 여러 사람 + 이름표, 위쪽 띠(스테이지·남은 시간), 오른쪽 점수판, 스테이지 장애물,
 * 3·2·1, 마지막 10초, 쉬는 시간 결과판, 우승 화면, [Tab] 점수표, [G] 시작, [R] 맨 아래로.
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
        Protocol.RacePhase phase = Protocol.RacePhase.PLAY;
        int stage = 1;
        RaceMap map = RaceMap.TOWER;
        RaceMap next;
        long remaining = 143_000;
        long age = 9_000;
        boolean owner = true;
        /** 나: 총점, 스테이지 점수 */
        int myTotal = 310;
        List<Integer> myStages = List.of(310);

        @Override
        public List<Racer> others() {
            return others;
        }

        @Override
        public List<Standing> standings(PlayerState me) {
            boolean live = phase == Protocol.RacePhase.PLAY;
            List<Standing> out = new ArrayList<>();
            out.add(new Standing(1, "허윤", Role.MOM, true, live && me != null ? map.points(me.y()) : 0, myTotal, myStages));
            for (Racer r : others) {
                int cur = live && r.state() != null ? map.points(r.state().y()) : 0;
                out.add(new Standing(r.playerId(), r.nickname(), r.look(), false, cur, r.total(), r.stages()));
            }
            out.sort(java.util.Comparator.comparingInt(Standing::live).reversed());
            return out;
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
        public int minutes() {
            return 15;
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
        public Protocol.RacePhase phase() {
            return phase;
        }

        @Override
        public int stage() {
            return stage;
        }

        @Override
        public int stageCount() {
            return 3;
        }

        @Override
        public RaceMap map() {
            return map;
        }

        @Override
        public RaceMap nextMap() {
            return next;
        }

        @Override
        public long remainingMs() {
            return remaining;
        }

        @Override
        public long phaseAgeMs() {
            return age;
        }

        @Override
        public boolean amOwner() {
            return owner;
        }

        @Override
        public String ownerName() {
            return owner ? "허윤" : "이성수";
        }

        @Override
        public List<Protocol.RaceRecord> records() {
            return List.of(new Protocol.RaceRecord("이성수", 1_240), new Protocol.RaceRecord("허윤", 980),
                    new Protocol.RaceRecord("손님", 420));
        }
    }

    /** 맵마다 장애물 하나 근처에 서서 그린다 (벽돌·나무통·쇠공) → build/ui-preview/race_hazard_*.png */
    @Test
    void everyStageHasAHazardOnScreen() {
        UiTestSupport.onEdt(() -> {
            for (RaceMap m : RaceMap.values()) {
                long t = pickTime(m);
                mommy.client.game.RaceHazards.Hazard h = mommy.client.game.RaceHazards.at(m, t).stream()
                        .filter(z -> !z.warning()).findFirst().orElseThrow();
                AtomicLong now = new AtomicLong(1_000_000L);
                PreviewClimbGame game = new PreviewClimbGame();
                game.setRace(mommy.client.game.GameMaps.race(m), 0);
                game.setHazards(m, () -> t);
                game.setup(Role.MOM);
                game.setState(new PlayerState(h.x() + 1.2, h.y() - 0.6, 0, 0.6, 1.7, 0, 0));
                FakeRace race = new FakeRace();
                race.map = m;
                GamePanel panel = new GamePanel(new UiTestSupport.RecordingActions(), SoundManager.silent());
                panel.setClock(now::get);
                panel.setSize(W, H);
                panel.startRace(game, race, "허윤", Role.MOM);
                BufferedImage img = draw(panel, now.addAndGet(500));
                UiTestSupport.save(img, "race_hazard_" + m.name().toLowerCase());
                assertTrue(!game.hazards().isEmpty(), m + " 장애물");
            }
        });
    }

    /** 장애물이 (경고가 아닌 채로) 있는 시각 하나 */
    private static long pickTime(RaceMap m) {
        for (long t = 0; t < 60_000; t += 250) {
            if (mommy.client.game.RaceHazards.at(m, t).stream().anyMatch(z -> !z.warning())) return t;
        }
        throw new AssertionError(m + " 장애물이 없다");
    }

    @Test
    void racersLiveBoardPhasesAndVictoryScreen() {
        UiTestSupport.onEdt(() -> {
            AtomicLong now = new AtomicLong(1_000_000L);
            PreviewClimbGame game = new PreviewClimbGame();
            game.setRace(mommy.client.game.GameMaps.race(RaceMap.TOWER), 0);
            game.setHazards(RaceMap.TOWER, () -> 2_000);
            game.setup(Role.MOM);
            game.setState(new PlayerState(8.0, 4.13, 0, 0.55, 1.9, 0, 0));
            FakeRace race = new FakeRace();
            race.others.add(new RaceView.Racer(2, "이성수", Role.DAD, new PlayerState(6.0, 2.95, 0, 2.4, 1.6, 0, 0), 420, List.of(420)));
            race.others.add(new RaceView.Racer(3, "손님", Role.MOM, new PlayerState(10.5, 5.35, 0, 0.3, 1.7, 0, 0), 150, List.of(150)));
            race.others.add(new RaceView.Racer(4, "늦게옴", Role.DAD, null, 0, List.of(-1)));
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

            // [Tab] 누르고 있는 동안 점수표 (스테이지별 + 역대 최고 총점)
            press(panel, KeyEvent.VK_TAB, KeyEvent.KEY_PRESSED);
            for (int i = 0; i < 10; i++) draw(panel, now.addAndGet(40));
            BufferedImage board = draw(panel, now.addAndGet(40));
            UiTestSupport.save(board, "race_scoreboard");
            assertTrue(diff(base, board) > 5000, "점수표가 그려져야 한다");
            press(panel, KeyEvent.VK_TAB, KeyEvent.KEY_RELEASED);
            for (int i = 0; i < 10; i++) draw(panel, now.addAndGet(40));

            // 마지막 10초
            race.remaining = 6_400;
            BufferedImage last = draw(panel, now.addAndGet(40));
            UiTestSupport.save(last, "race_last10");
            assertTrue(diff(base, last) > 1500, "마지막 10초 숫자");

            // 3·2·1
            race.phase = Protocol.RacePhase.COUNTDOWN;
            race.remaining = 2_300;
            UiTestSupport.save(draw(panel, now.addAndGet(40)), "race_countdown");

            // 쉬는 시간: 방금 스테이지 점수 + 다음 맵
            race.phase = Protocol.RacePhase.BREAK;
            race.stage = 0;
            race.next = RaceMap.PIZZERIA;
            race.remaining = 5_000;
            BufferedImage brk = draw(panel, now.addAndGet(40));
            UiTestSupport.save(brk, "race_break");
            assertTrue(diff(base, brk) > 20000, "쉬는 시간 결과판");

            // 우승 화면
            race.phase = Protocol.RacePhase.RESULT;
            race.stage = 2;
            race.age = 3_000;
            race.remaining = 21_000;
            race.myTotal = 1_310;
            race.myStages = List.of(310, 520, 480);
            race.others.set(0, new RaceView.Racer(2, "이성수", Role.DAD, null, 1_020, List.of(420, 300, 300)));
            race.others.set(1, new RaceView.Racer(3, "손님", Role.MOM, null, 650, List.of(150, 250, 250)));
            race.others.set(2, new RaceView.Racer(4, "늦게옴", Role.DAD, null, 210, List.of(-1, 90, 120)));
            BufferedImage win = draw(panel, now.addAndGet(40));
            UiTestSupport.save(win, "race_victory");
            assertTrue(diff(base, win) > 100000, "우승 화면");

            // 대기실: [G] = 방장 시작, [R] = 맨 아래로
            race.phase = Protocol.RacePhase.WAIT;
            UiTestSupport.save(draw(panel, now.addAndGet(40)), "race_wait");
            press(panel, KeyEvent.VK_G, KeyEvent.KEY_PRESSED);
            assertEquals(1, actions.count("startRaceMatch"));
            press(panel, KeyEvent.VK_R, KeyEvent.KEY_PRESSED);
            assertEquals(1, actions.count("restartRace"));
        });
    }

    /** 경쟁 배경음악: 대기실·맵마다·마지막 30초·순위 화면. 새 곡(race_*)이 없으면 예전 곡으로 대신한다 */
    @Test
    void raceMusicFollowsPhaseAndMapWithOldTracksAsFallback() {
        UiTestSupport.onEdt(() -> {
            PreviewClimbGame game = new PreviewClimbGame();
            game.setup(Role.MOM);
            FakeRace race = new FakeRace();
            GamePanel panel = new GamePanel(new UiTestSupport.RecordingActions(), SoundManager.silent());
            panel.setSize(W, H);
            panel.startRace(game, race, "허윤", Role.MOM);
            race.phase = Protocol.RacePhase.WAIT;
            assertEquals("race_lobby,lobby", panel.raceMusic());
            race.phase = Protocol.RacePhase.PLAY;
            race.map = RaceMap.CLIFF;
            race.stage = 0;
            race.remaining = 120_000;
            assertEquals("race_cliff1,race_cliff2,climb3", panel.raceMusic());
            race.map = RaceMap.TOWER;
            race.stage = 1;
            assertEquals("race_tower2,race_tower1,climb4", panel.raceMusic(), "두 번째 스테이지는 다른 버전부터");
            race.remaining = 20_000;
            assertEquals("race_final,chase,race_tower2,race_tower1,climb4", panel.raceMusic(), "마지막 30초");
            race.phase = Protocol.RacePhase.BREAK;
            assertTrue(panel.raceMusic().startsWith("race_rank,escape_dread,"), "쉬는 시간 결과판은 긴장감 있는 곡");
            race.phase = Protocol.RacePhase.RESULT;
            assertEquals("race_rank,escape_dread,lobby", panel.raceMusic(), "최종 순위 화면");
        });
    }

    /** 대기실: [경쟁] 을 고르면 제한 시간·인원 칸이 나오고, 경쟁 방은 하고 있어도 들어갈 수 있다 */
    @Test
    void lobbyCreatesRaceRoomsAndListsThem() {
        UiTestSupport.onEdt(() -> {
            UiTestSupport.RecordingActions actions = new UiTestSupport.RecordingActions();
            LobbyPanel lobby = new LobbyPanel(actions);
            lobby.setMe("허윤");
            lobby.setRooms(List.of(
                    new mommy.common.RoomSummary(1, "허윤의 방", 1, false, false),
                    new mommy.common.RoomSummary(2, "점심 내기", 3, true, false, true, 10, 8),
                    new mommy.common.RoomSummary(3, "꽉 찬 경쟁", 4, true, true, true, 15, 4)));
            lobby.setRaceMode(true);
            lobby.setRaceOptions(15, 6);
            UiTestSupport.save(UiTestSupport.paint(lobby, W, H), "race_lobby");
            lobby.clickCreate();
            assertTrue(actions.calls.contains("createRace  15 6"), actions.calls.toString());
            lobby.selectRow(1);
            assertTrue(lobby.isJoinEnabled(), "하고 있는 경쟁 방에도 들어갈 수 있다");
            lobby.selectRow(2);
            assertTrue(!lobby.isJoinEnabled(), "꽉 찬 경쟁 방은 못 들어간다");
            assertEquals("경쟁 중 · 입장", LobbyPanel.statusText(new mommy.common.RoomSummary(2, "x", 3, true, false, true, 10, 8)));
            assertEquals("대기 중 · 입장", LobbyPanel.statusText(new mommy.common.RoomSummary(2, "x", 3, false, false, true, 10, 8)));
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
