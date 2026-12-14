package mommy.server;

import java.util.ArrayList;
import java.util.List;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.RaceMap;
import mommy.common.Role;
import mommy.common.RoomSummary;

/**
 * 경쟁 모드 방 하나. 최대 8명이 각자 맨 아래에서 시작해 정상까지 누가 빨리 오르는지 겨룬다.
 * 스토리 방(Room)과 달리 대기실·역할·준비·컷신이 없다. 들어오면 바로 오르기 시작하고(RACE_START),
 * 다른 사람이 하는 중에도 자리만 있으면 들어온다. 나가도 남은 사람은 계속한다.
 *
 * 하는 일
 *   - STATE 중계: 보낸 사람을 뺀 모두에게 STATE|id|… (스토리와 같은 형식)
 *   - 시간 재기: 들어온 때(또는 RACE_RESTART 때)부터 RACE_FINISH 를 받은 때까지, 서버 시각으로
 *   - 정상 도착 확인: 마지막 STATE 높이가 그 맵 정상 근처이고 RACE_MIN_FINISH_MS 보다 오래 걸렸을 때만 믿는다
 *   - 기록: RaceRecords 에 넣고 순위가 들면 모두에게 RACE_RECORDS
 *   - 들어옴·나감 알림(RACE_JOINED / LEAVE)과 사람 목록(RACE_PLAYERS)
 *   - 망치로 남의 항아리를 미는 것은 서버를 거치지 않는다: 각 클라이언트가 받은 STATE 의 망치 머리로 스스로 밀린다
 *
 * 동시성: Room 과 같이 메서드마다 synchronized(이 방), 메시지도 락을 쥔 채 보낸다(모두가 같은 순서로 받음).
 * 이 클래스는 GameServer 를 부르지 않는다(락 순서 "서버 → 방 → 기록 / 사용자 송신").
 *
 * 담당: 서버팀(경쟁 모드)
 */
public class RaceRoom {

    /** 방 안 한 사람 */
    private static final class Racer {
        final UserService user;
        /** 자리 번호 0 ~ maxPlayers-1 (출발 자리·모습을 정한다) */
        final int slot;
        final Role look;
        /** 이번 도전을 시작한 서버 시각 (ms) */
        long startedAt;
        /** 이번 도전에서 이미 정상에 닿았는지 (R 로 다시 하면 false) */
        boolean finished;
        /** 이 방에서 낸 가장 좋은 기록 (ms, 없으면 -1) */
        long bestMs = -1;
        int finishes;
        PlayerState lastState;
        /**
         * 정상 도착을 받았지만 마지막 STATE 높이가 아직 정상이 아니었던 시각 (0 = 없음).
         * STATE 는 20 Hz 라 RACE_FINISH 가 조금 먼저 올 수 있다 → RACE_FINISH_WAIT_MS 안에 정상 높이 STATE 가 오면 인정
         */
        long pendingFinishAt;

        Racer(UserService user, int slot, long now) {
            this.user = user;
            this.slot = slot;
            this.look = slot % 2 == 0 ? Role.MOM : Role.DAD;
            this.startedAt = now;
        }

        int id() {
            return user.playerId();
        }

        String nickname() {
            return user.nickname();
        }
    }

    private final int id;
    private final String name;
    private final String password;
    private final RaceMap map;
    private final int maxPlayers;
    private final RaceRecords records;
    private final ServerLog log;

    private final List<Racer> racers = new ArrayList<>();
    private boolean closed;
    /** 시각 (ms). 테스트는 미래 시각을 넣어 20초를 기다리지 않는다 */
    private volatile java.util.function.LongSupplier clock = Room::now;
    private long stateCount;

    public RaceRoom(int id, String name, String password, RaceMap map, int maxPlayers, RaceRecords records,
                    ServerLog log) {
        this.id = id;
        this.name = name;
        this.password = Protocol.cleanPassword(password);
        this.map = map != null ? map : RaceMap.CLIFF;
        this.maxPlayers = clampMax(maxPlayers);
        this.records = records;
        this.log = log;
    }

    /** 최대 인원 설정값을 2 ~ 8 로 자른다 */
    public static int clampMax(int n) {
        return Math.max(GameConfig.RACE_MIN_PLAYERS, Math.min(GameConfig.RACE_MAX_PLAYERS, n));
    }

    public int id() {
        return id;
    }

    /** 테스트용: 시각을 바꿔 끼운다 */
    void setClock(java.util.function.LongSupplier clock) {
        this.clock = clock;
    }

    public RaceMap map() {
        return map;
    }

    public synchronized int size() {
        return racers.size();
    }

    public synchronized RoomSummary summary() {
        return new RoomSummary(id, name, racers.size(), !racers.isEmpty(), !password.isEmpty(), true, map,
                maxPlayers);
    }

    // ==================================================================
    // 들어오기·나가기
    // ==================================================================

    /**
     * 들어간다. 하는 중이어도 자리만 있으면 된다.
     * 성공하면 들어온 사람에게 RACE_START·RACE_RECORDS, 다른 사람에게 RACE_JOINED, 모두에게 RACE_PLAYERS.
     * @return 성공하면 null, 아니면 ERROR 코드
     */
    public synchronized String join(UserService user, String given) {
        if (closed) return Protocol.ERR_ROOM_NOT_FOUND;
        if (racers.size() >= maxPlayers) return Protocol.ERR_ROOM_FULL;
        if (!password.isEmpty() && !password.equals(given == null ? "" : given)) {
            log(user.label() + " 입장 거절: 비밀번호가 틀림");
            return Protocol.ERR_WRONG_PASSWORD;
        }
        Racer r = new Racer(user, freeSlot(), clock.getAsLong());
        r.bestMs = records.bestOf(map, user.nickname());
        racers.add(r);
        log(user.label() + " 입장 (" + racers.size() + "/" + maxPlayers + ", 자리 " + r.slot + ")");
        user.send(Protocol.raceStart(id, name, map, maxPlayers, r.look, r.slot, password));
        user.send(Protocol.raceRecords(map, records.top(map)));
        String joined = Protocol.raceJoined(r.id(), r.nickname());
        for (Racer o : racers) {
            if (o != r) o.user.send(joined);
        }
        sendPlayers();
        return null;
    }

    private int freeSlot() {
        for (int s = 0; s < maxPlayers; s++) {
            boolean used = false;
            for (Racer r : racers) {
                if (r.slot == s) used = true;
            }
            if (!used) return s;
        }
        return racers.size();
    }

    /** 나간다 (LEAVE 또는 끊김). 남은 사람에게 LEAVE|id|닉네임, RACE_PLAYERS. @return 방이 비었으면 true */
    public synchronized boolean leave(UserService user) {
        Racer me = find(user);
        if (me == null) return racers.isEmpty();
        racers.remove(me);
        log(user.label() + " 퇴장 (" + racers.size() + "/" + maxPlayers + ")");
        if (racers.isEmpty()) {
            closed = true;
            log("빈 방이 되어 없앰");
            return true;
        }
        sendAll(Protocol.left(me.id(), me.nickname()));
        sendPlayers();
        return false;
    }

    // ==================================================================
    // 오르는 중
    // ==================================================================

    /** STATE: 보낸 사람을 뺀 모두에게 중계 */
    public synchronized void state(UserService user, PlayerState s) {
        Racer me = find(user);
        if (me == null) return;
        me.lastState = s;
        stateCount++;
        if (me.pendingFinishAt != 0) {
            long since = clock.getAsLong() - me.pendingFinishAt;
            if (since > RACE_FINISH_WAIT_MS) {
                me.pendingFinishAt = 0;
                log(user.label() + " 정상 도착을 믿지 않음: 마지막 높이 " + String.format("%.1f m", s.y()));
                user.sendError(Protocol.ERR_RACE_FINISH, "정상 도착 기록을 인정하지 않았어요. [R] 로 다시 도전하세요");
            } else if (reachedTop(s)) {
                complete(me, me.pendingFinishAt - me.startedAt);
            }
        }
        String relay = Protocol.relayState(me.id(), s);
        for (Racer o : racers) {
            if (o != me) o.user.send(relay);
        }
    }

    /** RACE_FINISH: 정상 도착. 믿을 만하면 기록을 내고 모두에게 알린다 */
    public synchronized void finish(UserService user) {
        Racer me = find(user);
        if (me == null || me.finished) return;
        long ms = clock.getAsLong() - me.startedAt;
        PlayerState last = me.lastState;
        if (ms < GameConfig.RACE_MIN_FINISH_MS) {
            log(user.label() + " 정상 도착을 믿지 않음: 너무 빠름 " + ms + "ms");
            user.sendError(Protocol.ERR_RACE_FINISH, "너무 빨라서 기록을 인정하지 않았어요. [R] 로 다시 도전하세요");
            return;
        }
        if (!reachedTop(last)) { // STATE 가 아직 못 따라옴 → 잠깐 기다린다
            if (me.pendingFinishAt == 0) me.pendingFinishAt = clock.getAsLong();
            return;
        }
        complete(me, ms);
    }

    /** 정상 도착 확인: 기록 내고 모두에게 */
    private void complete(Racer me, long ms) {
        UserService user = me.user;
        me.pendingFinishAt = 0;
        me.finished = true;
        me.finishes++;
        boolean personalBest = me.bestMs < 0 || ms < me.bestMs;
        if (personalBest) me.bestMs = ms;
        int rank = records.submit(map, me.nickname(), ms);
        log(user.label() + " 정상 도착! " + Protocol.formatRaceTime(ms) + (rank > 0 ? " (순위 " + rank + ")" : "")
                + (personalBest ? " 개인 최고" : ""));
        sendAll(Protocol.raceFinished(me.id(), me.nickname(), ms, rank, personalBest));
        if (rank > 0) sendAll(Protocol.raceRecords(map, records.top(map)));
        sendPlayers();
    }

    private boolean reachedTop(PlayerState s) {
        return s != null && s.y() >= map.finishY() - GameConfig.RACE_FINISH_TOLERANCE_M;
    }

    /** 정상 도착을 받은 뒤 정상 높이 STATE 를 기다리는 최대 시간 (ms) */
    static final long RACE_FINISH_WAIT_MS = 1500;

    /** RACE_RESTART: 맨 아래에서 다시 (시간도 0부터) */
    public synchronized void restart(UserService user) {
        Racer me = find(user);
        if (me == null) return;
        me.startedAt = clock.getAsLong();
        me.finished = false;
        me.lastState = null;
        me.pendingFinishAt = 0;
        log(user.label() + " 처음부터 다시");
    }

    /** CHAT: 방 안 모두에게 (보낸 사람 포함) */
    public synchronized void chat(UserService user, String text) {
        Racer me = find(user);
        String clean = Protocol.clean(text, GameConfig.CHAT_MAX);
        if (me == null || clean.isEmpty()) return;
        sendAll(Protocol.chatFrom(me.id(), me.nickname(), clean));
    }

    /** 서버 타이머 (0.1초마다): STATE 개수 요약 로그만 */
    private long lastSummaryAt;

    synchronized void tick(long now) {
        if (closed || now - lastSummaryAt < 5000) return;
        lastSummaryAt = now;
        if (stateCount == 0) return;
        StringBuilder sb = new StringBuilder("최근 5초 STATE " + stateCount + "개 중계 |");
        for (Racer r : racers) {
            sb.append(' ').append(r.nickname());
            if (r.lastState != null) sb.append(String.format(java.util.Locale.ROOT, " y=%.1f", r.lastState.y()));
        }
        stateCount = 0;
        log(sb.toString());
    }

    // ==================================================================
    // 도구
    // ==================================================================

    private void sendPlayers() {
        List<Protocol.RacePlayer> list = new ArrayList<>();
        for (Racer r : racers) {
            list.add(new Protocol.RacePlayer(r.id(), r.nickname(), r.look, r.bestMs, r.finishes));
        }
        sendAll(Protocol.racePlayers(list));
    }

    private void sendAll(String msg) {
        for (Racer r : racers) r.user.send(msg);
    }

    private Racer find(UserService user) {
        for (Racer r : racers) {
            if (r.user == user) return r;
        }
        return null;
    }

    private void log(String message) {
        log.log("[경쟁 " + id + "] " + message);
    }
}
