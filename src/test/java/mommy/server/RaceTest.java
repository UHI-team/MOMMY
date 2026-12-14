package mommy.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.RaceMap;
import mommy.common.Role;
import mommy.common.RoomSummary;

/**
 * 경쟁 모드 (RACE): 최대 8명, 하는 중에 들어오고 나가기, STATE 중계,
 * 제한 시간·스테이지(끝날 때 높이 점수)·우승·역대 최고 총점.
 *
 * 담당: 서버팀(경쟁 모드)
 */
class RaceTest extends ServerTestBase {

    @TempDir
    Path tmp;

    /** a 가 경쟁 방을 만들고 RACE_START·RACE_PHASE·RACE_RECORDS·RACE_PLAYERS 를 받을 때까지. 방 번호를 돌려준다 */
    private int createRace(TestClient a, int minutes, int max) throws Exception {
        a.send(Protocol.roomCreateRace("오르기 대회", "", minutes, max));
        Message start = a.waitFor(Protocol.RACE_START);
        Protocol.RaceStart rs = Protocol.parseRaceStart(start);
        assertEquals(minutes, rs.minutes());
        assertEquals(max, rs.maxPlayers());
        assertEquals(0, rs.slot());
        assertEquals(Role.MOM, rs.look());
        a.waitFor(Protocol.RACE_PHASE);
        a.waitFor(Protocol.RACE_RECORDS);
        a.waitFor(Protocol.RACE_PLAYERS);
        return rs.roomId();
    }

    private static int playerCount(TestClient c) throws InterruptedException {
        return Protocol.parseRacePlayers(c.waitFor(Protocol.RACE_PLAYERS)).size();
    }

    @Test
    void raceRoomShowsInLobbyWithModeMinutesAndMax() throws Exception {
        TestClient a = login("허윤");
        TestClient lobby = login("구경꾼");
        int id = createRace(a, 15, 6);
        Message list = lobby.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1);
        RoomSummary s = Protocol.parseRoomList(list).get(0);
        assertEquals(id, s.roomId());
        assertTrue(s.race());
        assertEquals(15, s.raceMinutes());
        assertEquals(6, s.maxPlayers());
        assertEquals(1, s.playerCount());
        assertFalse(s.playing(), "방장이 시작하기 전 = 대기 중");
        assertTrue(s.joinable());

        // 예전 클라이언트(앞 5칸만 읽음)도 목록을 그대로 읽는다
        int n = list.intArg(0);
        assertEquals("오르기 대회", list.arg(2));
        assertEquals(1 + n * 8, list.argCount());
    }

    @Test
    void playersJoinWhileOthersAreClimbingAndEveryoneSeesEveryone() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        TestClient c = login("셋째");
        int id = createRace(a, 10, 8);

        // a 가 오르는 중에 b 가 들어옴
        a.send(Protocol.state(new PlayerState(5, 12, 0, 1, 1.5, 0, 0)));
        b.send(Protocol.roomJoin(id));
        Protocol.RaceStart rb = Protocol.parseRaceStart(b.waitFor(Protocol.RACE_START));
        assertEquals(1, rb.slot());
        assertEquals(Role.DAD, rb.look(), "자리마다 엄마·아빠 모습을 번갈아");
        Message joined = a.waitFor(Protocol.RACE_JOINED);
        assertEquals(b.id, joined.intArg(0));
        assertEquals("이성수", joined.arg(1));
        assertEquals(2, playerCount(a));
        assertEquals(2, playerCount(b));

        // 셋째도 들어옴 → 앞의 둘 모두 알림
        c.send(Protocol.roomJoin(id));
        c.waitFor(Protocol.RACE_START);
        assertEquals(c.id, a.waitFor(Protocol.RACE_JOINED).intArg(0));
        assertEquals(c.id, b.waitFor(Protocol.RACE_JOINED).intArg(0));
        assertEquals(3, playerCount(c));

        // STATE 는 보낸 사람을 뺀 모두에게 (playerId 를 붙여서)
        b.send(Protocol.state(new PlayerState(7, 20, 0, 1, 1.5, 0, 0)));
        Message toA = a.waitFor(Protocol.STATE, m -> m.intArg(0) == b.id);
        Message toC = c.waitFor(Protocol.STATE, m -> m.intArg(0) == b.id);
        assertEquals(20.0, Protocol.parseRelayedState(toA).y(), 1e-6);
        assertEquals(20.0, Protocol.parseRelayedState(toC).y(), 1e-6);
        for (Message m : b.sync()) assertFalse(m.is(Protocol.STATE) && m.intArg(0) == b.id, "내 STATE 는 안 돌아옴");

        // 채팅은 모두에게
        c.send(Protocol.chat("안녕"));
        assertEquals("안녕", a.waitFor(Protocol.CHAT).arg(2));
        assertEquals("안녕", b.waitFor(Protocol.CHAT).arg(2));

        // b 가 나감 → 남은 둘에게 LEAVE, 방은 그대로
        b.send(Protocol.leave());
        Message left = a.waitFor(Protocol.LEAVE);
        assertEquals(b.id, left.intArg(0));
        assertEquals(2, playerCount(a));
        c.waitFor(Protocol.LEAVE);
        assertNotNull(server.findRace(id));

        // 빈 자리(1번)에 새로 들어온 사람이 앉는다
        TestClient d = login("넷째");
        d.send(Protocol.roomJoin(id));
        assertEquals(1, Protocol.parseRaceStart(d.waitFor(Protocol.RACE_START)).slot());
    }

    @Test
    void fullRoomWrongPasswordAndOldClientsAreRefused() throws Exception {
        TestClient a = login("허윤");
        a.send(Protocol.roomCreateRace("둘만", "1234", 10, 2));
        int id = Protocol.parseRaceStart(a.waitFor(Protocol.RACE_START)).roomId();

        TestClient b = login("이성수");
        b.send(Protocol.roomJoin(id, "0000"));
        b.waitForError(Protocol.ERR_WRONG_PASSWORD);
        b.send(Protocol.roomJoin(id, "1234"));
        b.waitFor(Protocol.RACE_START);

        TestClient c = login("셋째");
        c.send(Protocol.roomJoin(id, "1234"));
        c.waitForError(Protocol.ERR_ROOM_FULL);

        // 예전 판 클라이언트 (LOGIN 에 판 번호가 없음) 는 경쟁 방에 못 들어간다
        b.send(Protocol.leave());
        a.waitFor(Protocol.LEAVE);
        TestClient old = connect("옛판");
        old.send("LOGIN|옛판");
        old.waitFor(Protocol.LOGIN_OK);
        old.send(Protocol.roomJoin(id, "1234"));
        Message err = old.waitForError(Protocol.ERR_ROOM_PLAYING);
        assertTrue(err.arg(1).contains("업데이트"));
        assertEquals(1, server.findRace(id).size());

        // 최대 인원은 2 ~ 8 로 자른다
        TestClient e = login("열명");
        e.send(Protocol.roomCreateRace("많이", "", 7, 20));
        Protocol.RaceStart big = Protocol.parseRaceStart(e.waitFor(Protocol.RACE_START));
        assertEquals(GameConfig.RACE_MAX_PLAYERS, big.maxPlayers());
        assertEquals(5, big.minutes(), "제한 시간은 5·10·15분 중 가까운 것");
    }

    private static Protocol.RacePhaseInfo phase(TestClient c, Protocol.RacePhase want) throws InterruptedException {
        return Protocol.parseRacePhase(c.waitFor(Protocol.RACE_PHASE,
                m -> Protocol.parseRacePhase(m).phase() == want));
    }

    private static Protocol.RacePlayer player(List<Protocol.RacePlayer> list, int id) {
        return list.stream().filter(p -> p.playerId() == id).findFirst().orElseThrow();
    }

    /**
     * 한 판 전체: 방장만 시작 → 3·2·1 → 스테이지 1 (끝날 때 "지금 높이" 점수) → 쉬는 시간(중간에 들어옴) →
     * 스테이지 2 (새 맵, 예전 높이는 안 셈) → 우승 화면(역대 기록) → 대기실
     */
    @Test
    void wholeMatchScoresCurrentHeightPerStageAndCrownsTheHighestTotal() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        a.send(Protocol.roomCreateRace("오르기 대회", "", 10, 8));
        int id = Protocol.parseRaceStart(a.waitFor(Protocol.RACE_START)).roomId();
        Protocol.RacePhaseInfo wait = phase(a, Protocol.RacePhase.WAIT);
        assertEquals(2, wait.stageCount(), "10분 = 5분 스테이지 2개");
        assertEquals(a.id, wait.ownerId());
        RaceRoom room = server.findRace(id);
        AtomicLong now = new AtomicLong(1_000_000);
        room.setClock(now::get);
        room.setStageMs(60_000);
        room.setOrder(RaceMap.PIZZERIA, RaceMap.TOWER);
        b.send(Protocol.roomJoin(id));
        b.waitFor(Protocol.RACE_START);
        assertEquals(Protocol.RacePhase.WAIT, phase(b, Protocol.RacePhase.WAIT).phase());
        a.sync();

        // 방장이 아니면 못 시작
        b.send(Protocol.raceGo());
        b.waitForError(Protocol.ERR_NOT_ROOM_OWNER);
        a.send(Protocol.raceGo());
        Protocol.RacePhaseInfo cd = phase(b, Protocol.RacePhase.COUNTDOWN);
        assertEquals(RaceMap.PIZZERIA, cd.map());
        assertEquals(GameConfig.RACE_COUNTDOWN_MS, cd.remainingMs(), 1);
        assertTrue(server.findRace(id).summary().playing());

        now.addAndGet(GameConfig.RACE_COUNTDOWN_MS);
        Protocol.RacePhaseInfo play = phase(a, Protocol.RacePhase.PLAY);
        assertEquals(0, play.stage());
        assertEquals(60_000, play.remainingMs(), 1);
        phase(b, Protocol.RacePhase.PLAY);

        double base = RaceMap.PIZZERIA.baseY();
        a.send(Protocol.state(new PlayerState(5, base + 20, 0, 1, 1.5, 0, 0)));
        b.send(Protocol.state(new PlayerState(5, base + 40, 0, 1, 1.5, 0, 0)));
        b.send(Protocol.state(new PlayerState(5, base + 5, 0, 1, 1.5, 0, 0))); // 떨어짐 → 지금 높이로
        a.sync();
        b.sync();
        now.addAndGet(60_000);
        Protocol.RacePhaseInfo brk = phase(a, Protocol.RacePhase.BREAK);
        assertEquals(RaceMap.TOWER, brk.nextMap());
        List<Protocol.RacePlayer> after1 = Protocol.parseRacePlayers(a.waitFor(Protocol.RACE_PLAYERS));
        assertEquals(List.of(200), player(after1, a.id).stages());
        assertEquals(List.of(50), player(after1, b.id).stages(), "최고 높이가 아니라 끝날 때 높이");
        assertEquals(200, player(after1, a.id).total());

        // 쉬는 동안 셋째가 들어옴 → 놓친 스테이지는 -1
        TestClient c = login("셋째");
        c.send(Protocol.roomJoin(id));
        c.waitFor(Protocol.RACE_START);
        assertEquals(Protocol.RacePhase.BREAK, Protocol.parseRacePhase(c.waitFor(Protocol.RACE_PHASE)).phase());
        assertEquals(List.of(-1), player(Protocol.parseRacePlayers(c.waitFor(Protocol.RACE_PLAYERS)), c.id).stages());

        now.addAndGet(GameConfig.RACE_BREAK_MS);
        Protocol.RacePhaseInfo play2 = phase(c, Protocol.RacePhase.PLAY);
        assertEquals(1, play2.stage());
        assertEquals(RaceMap.TOWER, play2.map());
        double tb = RaceMap.TOWER.baseY();
        // a 는 새 맵에서 STATE 를 안 보냄 → 예전 맵 높이로 셈하지 않고 0
        b.send(Protocol.state(new PlayerState(5, tb + 10, 0, 1, 1.5, 0, 0)));
        c.send(Protocol.state(new PlayerState(5, tb + 50, 0, 1, 1.5, 0, 0)));
        b.sync();
        c.sync();
        a.sync();
        now.addAndGet(60_000);
        Protocol.RacePhaseInfo res = phase(a, Protocol.RacePhase.RESULT);
        assertEquals(GameConfig.RACE_RESULT_MS, res.remainingMs(), 1);
        List<Protocol.RaceRecord> recs = Protocol.parseRaceRecords(a.waitFor(Protocol.RACE_RECORDS));
        assertEquals(List.of(new Protocol.RaceRecord("셋째", 500), new Protocol.RaceRecord("허윤", 200),
                new Protocol.RaceRecord("이성수", 150)), recs);
        List<Protocol.RacePlayer> fin = Protocol.parseRacePlayers(b.waitFor(Protocol.RACE_PLAYERS,
                m -> player(Protocol.parseRacePlayers(m), c.id).stages().size() == 2));
        assertEquals(List.of(200, 0), player(fin, a.id).stages());
        assertEquals(List.of(50, 100), player(fin, b.id).stages());
        assertEquals(List.of(-1, 500), player(fin, c.id).stages());
        assertEquals(500, player(fin, c.id).total());

        // 우승 화면이 끝나면 대기실 (점수 비움, 다시 시작할 수 있음)
        now.addAndGet(GameConfig.RACE_RESULT_MS);
        phase(c, Protocol.RacePhase.WAIT);
        List<Protocol.RacePlayer> reset = Protocol.parseRacePlayers(c.waitFor(Protocol.RACE_PLAYERS));
        assertEquals(List.of(), player(reset, a.id).stages());
        assertFalse(server.findRace(id).summary().playing());
    }

    @Test
    void ownerLeavingHandsTheStartButtonToTheNextPlayer() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        int id = createRace(a, 5, 4);
        b.send(Protocol.roomJoin(id));
        b.waitFor(Protocol.RACE_START);
        assertEquals(a.id, phase(b, Protocol.RacePhase.WAIT).ownerId());
        a.send(Protocol.leave());
        assertEquals(b.id, phase(b, Protocol.RacePhase.WAIT).ownerId());
        b.send(Protocol.raceGo());
        Protocol.RacePhaseInfo cd = phase(b, Protocol.RacePhase.COUNTDOWN);
        assertEquals(1, cd.stageCount(), "5분 = 스테이지 1개");
    }

    @Test
    void recordsSurviveARestartOfTheServer() throws Exception {
        Path file = tmp.resolve("records.txt");
        RaceRecords r = new RaceRecords(file, new ServerLog());
        assertEquals(1, r.submit(10, "허윤", 300));
        assertEquals(1, r.submit(10, "이성수", 500));
        assertEquals(0, r.submit(10, "허윤", 200), "예전 점수보다 낮으면 그대로");
        assertEquals(1, r.submit(10, "허윤", 800), "더 높으면 바꿈");
        assertEquals(1, r.submit(15, "허윤", 900));
        assertEquals(0, r.submit(5, "영점", 0), "0점은 안 넣음");
        for (int i = 0; i < 12; i++) r.submit(10, "봇" + i, 10 + i);
        assertEquals(GameConfig.RACE_RECORDS_KEEP, r.top(10).size());
        assertTrue(Files.exists(file));

        RaceRecords again = new RaceRecords(file, new ServerLog());
        assertEquals(r.top(10), again.top(10));
        assertEquals(new Protocol.RaceRecord("허윤", 800), again.top(10).get(0));
        assertEquals(900, again.bestOf(15, "허윤"));
        assertEquals(-1, again.bestOf(15, "이성수"));
        assertEquals(List.of(), again.top(5));
    }

    @Test
    void storyRoomsStillWorkBesideRaceRooms() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        createRace(login("경쟁"), 10, 8);
        startGame(a, b); // 스토리 방 (둘이 들어와 역할·준비 → START)
        assertEquals(1, server.getRoomSummaries().stream().filter(RoomSummary::race).count());
        assertEquals(1, server.getRoomSummaries().stream().filter(s -> !s.race()).count());
    }

    @Test
    void clockAndPointsFormat() {
        assertEquals("1:05", Protocol.formatClock(65_000));
        assertEquals("0:01", Protocol.formatClock(400), "남은 시간은 올림");
        assertEquals("0:00", Protocol.formatClock(0));
        assertEquals("15:00", Protocol.formatClock(900_000));
        assertEquals("120점", Protocol.formatPoints(120));
        assertEquals("-", Protocol.formatPoints(-1));
        assertEquals(0, RaceMap.CLIFF.points(RaceMap.CLIFF.baseY() - 2));
        assertEquals(123, RaceMap.CLIFF.points(RaceMap.CLIFF.baseY() + 12.3));
    }
}
