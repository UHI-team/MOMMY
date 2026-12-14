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
 * 경쟁 모드 (RACE): 최대 8명, 하는 중에 들어오고 나가기, STATE 중계, 정상 도착 기록.
 *
 * 담당: 서버팀(경쟁 모드)
 */
class RaceTest extends ServerTestBase {

    @TempDir
    Path tmp;

    /** a 가 경쟁 방을 만들고 RACE_START·RACE_RECORDS·RACE_PLAYERS 를 받을 때까지. 방 번호를 돌려준다 */
    private int createRace(TestClient a, RaceMap map, int max) throws Exception {
        a.send(Protocol.roomCreateRace("오르기 대회", "", map, max));
        Message start = a.waitFor(Protocol.RACE_START);
        Protocol.RaceStart rs = Protocol.parseRaceStart(start);
        assertEquals(map, rs.map());
        assertEquals(max, rs.maxPlayers());
        assertEquals(0, rs.slot());
        assertEquals(Role.MOM, rs.look());
        a.waitFor(Protocol.RACE_RECORDS);
        a.waitFor(Protocol.RACE_PLAYERS);
        return rs.roomId();
    }

    private static int playerCount(TestClient c) throws InterruptedException {
        return Protocol.parseRacePlayers(c.waitFor(Protocol.RACE_PLAYERS)).size();
    }

    @Test
    void raceRoomShowsInLobbyWithModeMapAndMax() throws Exception {
        TestClient a = login("허윤");
        TestClient lobby = login("구경꾼");
        int id = createRace(a, RaceMap.PIZZERIA, 6);
        Message list = lobby.waitFor(Protocol.ROOM_LIST, m -> m.intArg(0) == 1);
        RoomSummary s = Protocol.parseRoomList(list).get(0);
        assertEquals(id, s.roomId());
        assertTrue(s.race());
        assertEquals(RaceMap.PIZZERIA, s.raceMap());
        assertEquals(6, s.maxPlayers());
        assertEquals(1, s.playerCount());
        assertTrue(s.playing(), "오르는 중");
        assertTrue(s.joinable(), "하는 중이어도 자리가 있으면 들어갈 수 있다");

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
        int id = createRace(a, RaceMap.CLIFF, 8);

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
        a.send(Protocol.roomCreateRace("둘만", "1234", RaceMap.CLIFF, 2));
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
        e.send(Protocol.roomCreateRace("많이", "", RaceMap.CLIFF, 20));
        assertEquals(GameConfig.RACE_MAX_PLAYERS, Protocol.parseRaceStart(e.waitFor(Protocol.RACE_START)).maxPlayers());
    }

    /** RACE_FINISH 가 정상 높이 STATE 보다 먼저 와도(20 Hz 라 흔함) 잠깐 기다렸다 인정하고, 너무 늦으면 오류로 알린다 */
    @Test
    void finishThatArrivesBeforeTheTopStateIsHeldBriefly() throws Exception {
        TestClient a = login("허윤");
        int id = createRace(a, RaceMap.PIZZERIA, 4);
        RaceRoom room = server.findRace(id);
        AtomicLong now = new AtomicLong(5_000_000);
        room.setClock(now::get);
        a.send(Protocol.raceRestart());
        a.sync();
        double top = RaceMap.PIZZERIA.finishY();

        now.addAndGet(30_000);
        a.send(Protocol.state(new PlayerState(10, 30, 0, 1, 1.5, 0, 0)));
        a.send(Protocol.raceFinish()); // 아직 30 m 로 알고 있음 → 기다림
        for (Message m : a.sync()) assertFalse(m.is(Protocol.RACE_FINISH));
        now.addAndGet(50);
        a.send(Protocol.state(new PlayerState(10, top, 0, 1, 1.5, 0, 0)));
        Message fin = a.waitFor(Protocol.RACE_FINISH);
        assertEquals(30_000, fin.longArg(2), "시간은 RACE_FINISH 를 받은 때로");

        // 다시: 이번에는 정상 높이 STATE 가 끝내 안 옴 → 1.5초 지나 오류
        a.send(Protocol.raceRestart());
        a.sync();
        now.addAndGet(40_000);
        a.send(Protocol.state(new PlayerState(10, 30, 0, 1, 1.5, 0, 0)));
        a.send(Protocol.raceFinish());
        a.sync();
        now.addAndGet(RaceRoom.RACE_FINISH_WAIT_MS + 1);
        a.send(Protocol.state(new PlayerState(10, top, 0, 1, 1.5, 0, 0)));
        Message err = a.waitFor(Protocol.ERROR);
        assertEquals(Protocol.ERR_RACE_FINISH, err.arg(0));
        for (Message m : a.sync()) assertFalse(m.is(Protocol.RACE_FINISH));
    }

    @Test
    void reachingTheSummitRecordsTheTimeAndRanks() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        int id = createRace(a, RaceMap.CLIFF, 8);
        RaceRoom room = server.findRace(id);
        AtomicLong now = new AtomicLong(1_000_000);
        room.setClock(now::get);
        a.send(Protocol.raceRestart()); // 바꾼 시계로 다시 출발 (시간 0)
        b.send(Protocol.roomJoin(id));  // b 는 바꾼 시계로 들어옴
        b.waitFor(Protocol.RACE_START);
        a.sync();

        double top = RaceMap.CLIFF.finishY();
        // 너무 빨리 (5초) 정상이라고 하면 믿지 않는다
        now.addAndGet(5_000);
        a.send(Protocol.state(new PlayerState(16, top, 0, 1, 1.5, 0, 0)));
        a.send(Protocol.raceFinish());
        for (Message m : a.sync()) assertFalse(m.is(Protocol.RACE_FINISH), "5초 만의 정상은 버림");

        // 정상 근처가 아닌데 정상이라고 하면 믿지 않는다
        now.addAndGet(60_000); // 65초
        a.send(Protocol.state(new PlayerState(16, 40, 0, 1, 1.5, 0, 0)));
        a.send(Protocol.raceFinish());
        for (Message m : a.sync()) assertFalse(m.is(Protocol.RACE_FINISH), "높이 40 m 에서 정상은 버림");

        // 정상에서 → 기록 65초, 1위, 개인 최고. 모두에게
        a.send(Protocol.state(new PlayerState(16, top, 0, 1, 1.5, 0, 0)));
        a.send(Protocol.raceFinish());
        Message fin = b.waitFor(Protocol.RACE_FINISH);
        assertEquals(a.id, fin.intArg(0));
        assertEquals(65_000, fin.longArg(2));
        assertEquals(1, fin.intArg(3));
        assertTrue(fin.boolArg(4));
        List<Protocol.RaceRecord> recs = Protocol.parseRaceRecords(b.waitFor(Protocol.RACE_RECORDS));
        assertEquals(List.of(new Protocol.RaceRecord("허윤", 65_000)), recs);
        a.waitFor(Protocol.RACE_FINISH);
        Protocol.RacePlayer me = Protocol.parseRacePlayers(a.waitFor(Protocol.RACE_PLAYERS)).stream()
                .filter(p -> p.playerId() == a.id).findFirst().orElseThrow();
        assertEquals(65_000, me.bestMs());
        assertEquals(1, me.finishes());

        // 같은 도전에서 두 번 보내도 한 번만
        a.send(Protocol.raceFinish());
        for (Message m : a.sync()) assertFalse(m.is(Protocol.RACE_FINISH));

        // b 는 더 느리게 → 2위
        b.send(Protocol.state(new PlayerState(16, top, 0, 1, 1.5, 0, 0)));
        b.send(Protocol.raceFinish());
        Message finB = a.waitFor(Protocol.RACE_FINISH, m -> m.intArg(0) == b.id);
        assertEquals(2, finB.intArg(3));

        // a 가 R 로 다시 → 더 느리게 닿으면 순위 0, 개인 최고 아님 (예전 기록 유지)
        a.send(Protocol.raceRestart());
        a.sync();
        now.addAndGet(90_000);
        a.send(Protocol.state(new PlayerState(16, top, 0, 1, 1.5, 0, 0)));
        a.send(Protocol.raceFinish());
        Message slow = b.waitFor(Protocol.RACE_FINISH, m -> m.intArg(0) == a.id);
        assertEquals(90_000, slow.longArg(2));
        assertEquals(0, slow.intArg(3));
        assertFalse(slow.boolArg(4));
    }

    @Test
    void recordsSurviveARestartOfTheServer() throws Exception {
        Path file = tmp.resolve("records.txt");
        RaceRecords r = new RaceRecords(file, new ServerLog());
        assertEquals(1, r.submit(RaceMap.CLIFF, "허윤", 300_000));
        assertEquals(1, r.submit(RaceMap.CLIFF, "이성수", 200_000));
        assertEquals(0, r.submit(RaceMap.CLIFF, "허윤", 400_000), "예전 기록보다 느리면 그대로");
        assertEquals(2, r.submit(RaceMap.CLIFF, "허윤", 250_000), "더 빠르면 바꿈");
        assertEquals(1, r.submit(RaceMap.PIZZERIA, "허윤", 90_000));
        for (int i = 0; i < 12; i++) r.submit(RaceMap.CLIFF, "봇" + i, 500_000 + i);
        assertEquals(GameConfig.RACE_RECORDS_KEEP, r.top(RaceMap.CLIFF).size());
        assertTrue(Files.exists(file));

        RaceRecords again = new RaceRecords(file, new ServerLog());
        assertEquals(r.top(RaceMap.CLIFF), again.top(RaceMap.CLIFF));
        assertEquals(new Protocol.RaceRecord("이성수", 200_000), again.top(RaceMap.CLIFF).get(0));
        assertEquals(90_000, again.bestOf(RaceMap.PIZZERIA, "허윤"));
        assertEquals(-1, again.bestOf(RaceMap.PIZZERIA, "이성수"));
    }

    @Test
    void storyRoomsStillWorkBesideRaceRooms() throws Exception {
        TestClient a = login("허윤");
        TestClient b = login("이성수");
        createRace(login("경쟁"), RaceMap.CLIFF, 8);
        startGame(a, b); // 스토리 방 (둘이 들어와 역할·준비 → START)
        assertEquals(1, server.getRoomSummaries().stream().filter(RoomSummary::race).count());
        assertEquals(1, server.getRoomSummaries().stream().filter(s -> !s.race()).count());
    }

    @Test
    void timeFormat() {
        assertEquals("1:05.00", Protocol.formatRaceTime(65_000));
        assertEquals("0:09.87", Protocol.formatRaceTime(9_875));
        assertEquals("12:00.01", Protocol.formatRaceTime(720_010));
        assertEquals("-", Protocol.formatRaceTime(-1));
    }
}
