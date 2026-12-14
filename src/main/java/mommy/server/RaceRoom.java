package mommy.server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.LongSupplier;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Protocol.RacePhase;
import mommy.common.RaceMap;
import mommy.common.Role;
import mommy.common.RoomSummary;

/**
 * 경쟁 모드 방 하나 (최대 8명). 제한 시간(5·10·15분)을 5분짜리 스테이지로 나누고, 스테이지마다 다른 맵을 쓴다.
 *
 * 흐름 (서버 0.1초 타이머 tick 이 넘긴다)
 *   WAIT ── 방장 RACE_GO ─▶ COUNTDOWN(4초) ─▶ PLAY(스테이지 1) ─▶ BREAK(8초, 점수) ─▶ PLAY(스테이지 2) … ─▶ RESULT(25초, 우승) ─▶ WAIT
 *   - WAIT: 첫 스테이지 맵에서 자유롭게 연습. 들어온 사람도 바로 오른다.
 *   - 단계가 바뀔 때마다 모두에게 RACE_PHASE. 클라이언트는 COUNTDOWN·PLAY 가 시작될 때 그 맵 맨 아래에 다시 선다.
 *   - 점수: 스테이지가 끝나는 순간 각자의 마지막 STATE 높이로 RaceMap.points (최고 높이가 아니라 "지금 높이").
 *     그 스테이지에 없던 사람은 -1(0점). 총점이 가장 높은 사람이 우승.
 *   - 판이 끝나면 총점을 RaceRecords 에 (제한 시간별 역대 최고 총점).
 *   - 하는 중에도 들어온다(놓친 스테이지는 -1). 방장(맨 먼저 들어온 사람)이 나가면 다음 사람이 방장.
 *   - 망치로 밀기·스테이지 장애물은 서버를 거치지 않는다(클라이언트가 STATE 와 스테이지 시간으로 스스로 계산).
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
        PlayerState lastState;
        /** 이번 판 스테이지별 점수 (-1 = 그 스테이지에 없었음) */
        final List<Integer> stages = new ArrayList<>();

        Racer(UserService user, int slot) {
            this.user = user;
            this.slot = slot;
            this.look = slot % 2 == 0 ? Role.MOM : Role.DAD;
        }

        int id() {
            return user.playerId();
        }

        String nickname() {
            return user.nickname();
        }

        int total() {
            int t = 0;
            for (int v : stages) t += Math.max(0, v);
            return t;
        }
    }

    private final int id;
    private final String name;
    private final String password;
    private final int minutes;
    private final int stageCount;
    private final int maxPlayers;
    private final RaceRecords records;
    private final ServerLog log;
    private final Random random = new Random();

    private final List<Racer> racers = new ArrayList<>();
    private boolean closed;
    /** 시각 (ms). 테스트는 시각을 직접 넘긴다 */
    private volatile LongSupplier clock = Room::now;
    private long stateCount;

    // ---- 판 진행 ----
    private RacePhase phase = RacePhase.WAIT;
    /** 지금(또는 방금 끝난) 스테이지 번호 0 ~ stageCount-1 */
    private int stage;
    /** 이번 판 스테이지 맵 순서 (섞음) */
    private RaceMap[] order;
    /** 지금 단계가 끝나는 시각 (WAIT 는 없음) */
    private long phaseEndsAt;
    private long stageMs = GameConfig.RACE_STAGE_MS;

    public RaceRoom(int id, String name, String password, int minutes, int maxPlayers, RaceRecords records,
                    ServerLog log) {
        this.id = id;
        this.name = name;
        this.password = Protocol.cleanPassword(password);
        this.minutes = clampMinutes(minutes);
        this.stageCount = Math.max(1, this.minutes / 5);
        this.maxPlayers = clampMax(maxPlayers);
        this.records = records;
        this.log = log;
        this.order = shuffledMaps();
    }

    /** 최대 인원 설정값을 2 ~ 8 로 자른다 */
    public static int clampMax(int n) {
        return Math.max(GameConfig.RACE_MIN_PLAYERS, Math.min(GameConfig.RACE_MAX_PLAYERS, n));
    }

    /** 제한 시간을 고를 수 있는 값(5·10·15분) 중 가장 가까운 것으로 */
    public static int clampMinutes(int m) {
        int best = GameConfig.RACE_DEFAULT_MINUTES;
        for (int v : GameConfig.RACE_MINUTES) {
            if (Math.abs(v - m) < Math.abs(best - m)) best = v;
        }
        return best;
    }

    public int id() {
        return id;
    }

    public int minutes() {
        return minutes;
    }

    /** 테스트용: 시각을 바꿔 끼운다 */
    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    /** 스테이지 길이 (서버 --race-stage-seconds, 테스트) */
    public synchronized void setStageMs(long ms) {
        this.stageMs = Math.max(1000, ms);
    }

    /** 테스트용: 맵 순서를 정해 둔다 (다음 판부터는 다시 섞는다) */
    synchronized void setOrder(RaceMap... maps) {
        this.order = maps.clone();
    }

    synchronized RacePhase phase() {
        return phase;
    }

    public synchronized int size() {
        return racers.size();
    }

    public synchronized RoomSummary summary() {
        return new RoomSummary(id, name, racers.size(), phase != RacePhase.WAIT, !password.isEmpty(), true, minutes,
                maxPlayers);
    }

    private RaceMap[] shuffledMaps() {
        List<RaceMap> all = new ArrayList<>(Arrays.asList(RaceMap.values()));
        Collections.shuffle(all, random);
        RaceMap[] o = new RaceMap[stageCount];
        for (int i = 0; i < stageCount; i++) o[i] = all.get(i % all.size());
        return o;
    }

    // ==================================================================
    // 들어오기·나가기
    // ==================================================================

    /**
     * 들어간다. 하는 중이어도 자리만 있으면 된다.
     * 성공하면 들어온 사람에게 RACE_START·RACE_PHASE·RACE_RECORDS, 다른 사람에게 RACE_JOINED, 모두에게 RACE_PLAYERS.
     * @return 성공하면 null, 아니면 ERROR 코드
     */
    public synchronized String join(UserService user, String given) {
        if (closed) return Protocol.ERR_ROOM_NOT_FOUND;
        if (racers.size() >= maxPlayers) return Protocol.ERR_ROOM_FULL;
        if (!password.isEmpty() && !password.equals(given == null ? "" : given)) {
            log(user.label() + " 입장 거절: 비밀번호가 틀림");
            return Protocol.ERR_WRONG_PASSWORD;
        }
        Racer r = new Racer(user, freeSlot());
        if (phase != RacePhase.WAIT) {
            // 놓친 스테이지는 -1. 진행 중인 스테이지는 끝날 때 점수를 받는다
            int missed = phase == RacePhase.PLAY || phase == RacePhase.COUNTDOWN ? stage : stage + 1;
            for (int i = 0; i < missed; i++) r.stages.add(-1);
        }
        racers.add(r);
        log(user.label() + " 입장 (" + racers.size() + "/" + maxPlayers + ", 자리 " + r.slot + ", " + phase + ")");
        user.send(Protocol.raceStart(id, name, minutes, maxPlayers, r.look, r.slot, password));
        user.send(Protocol.racePhase(phaseInfo()));
        user.send(Protocol.raceRecords(minutes, records.top(minutes)));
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

    /** 나간다 (LEAVE 또는 끊김). 남은 사람에게 LEAVE|id|닉네임, RACE_PLAYERS (방장이 바뀌면 RACE_PHASE). @return 방이 비었으면 true */
    public synchronized boolean leave(UserService user) {
        Racer me = find(user);
        if (me == null) return racers.isEmpty();
        boolean wasOwner = racers.get(0) == me;
        racers.remove(me);
        log(user.label() + " 퇴장 (" + racers.size() + "/" + maxPlayers + ")");
        if (racers.isEmpty()) {
            closed = true;
            log("빈 방이 되어 없앰");
            return true;
        }
        sendAll(Protocol.left(me.id(), me.nickname()));
        sendPlayers();
        if (wasOwner) {
            log("방장이 " + racers.get(0).user.label() + " 로 바뀜");
            sendAll(Protocol.racePhase(phaseInfo()));
        }
        return false;
    }

    // ==================================================================
    // 진행
    // ==================================================================

    /** RACE_GO: 방장이 대기 중에 판을 시작 */
    public synchronized void go(UserService user) {
        Racer me = find(user);
        if (me == null) return;
        if (racers.get(0) != me) {
            user.sendError(Protocol.ERR_NOT_ROOM_OWNER, "방장만 시작할 수 있어요");
            return;
        }
        if (phase != RacePhase.WAIT) return;
        for (Racer r : racers) r.stages.clear();
        stage = 0;
        enter(RacePhase.COUNTDOWN, GameConfig.RACE_COUNTDOWN_MS);
    }

    /** STATE: 보낸 사람을 뺀 모두에게 중계 */
    public synchronized void state(UserService user, PlayerState s) {
        Racer me = find(user);
        if (me == null) return;
        me.lastState = s;
        stateCount++;
        String relay = Protocol.relayState(me.id(), s);
        for (Racer o : racers) {
            if (o != me) o.user.send(relay);
        }
    }

    /** CHAT: 방 안 모두에게 (보낸 사람 포함) */
    public synchronized void chat(UserService user, String text) {
        Racer me = find(user);
        String clean = Protocol.clean(text, GameConfig.CHAT_MAX);
        if (me == null || clean.isEmpty()) return;
        sendAll(Protocol.chatFrom(me.id(), me.nickname(), clean));
    }

    /** 서버 타이머 (0.1초마다): 단계 넘기기 + 5초마다 STATE 요약 로그 */
    private long lastSummaryAt;

    synchronized void tick(long ignored) {
        if (closed) return;
        long now = clock.getAsLong();
        if (phase != RacePhase.WAIT && now >= phaseEndsAt) advance();
        if (now - lastSummaryAt < 5000) return;
        lastSummaryAt = now;
        if (stateCount == 0) return;
        StringBuilder sb = new StringBuilder("최근 5초 STATE " + stateCount + "개 중계 | " + phase + " " + (stage + 1)
                + "/" + stageCount + " |");
        for (Racer r : racers) {
            sb.append(' ').append(r.nickname());
            if (r.lastState != null) sb.append(String.format(java.util.Locale.ROOT, " y=%.1f", r.lastState.y()));
        }
        stateCount = 0;
        log(sb.toString());
    }

    /** 지금 단계가 끝남 → 다음 단계 */
    private void advance() {
        switch (phase) {
            case COUNTDOWN -> enter(RacePhase.PLAY, stageMs);
            case PLAY -> {
                scoreStage();
                if (stage + 1 < stageCount) enter(RacePhase.BREAK, GameConfig.RACE_BREAK_MS);
                else finishMatch();
                sendPlayers(); // 단계(RACE_PHASE) 다음에 점수 → 화면이 결과판을 바로 채운다
            }
            case BREAK -> {
                stage++;
                enter(RacePhase.PLAY, stageMs);
            }
            case RESULT -> {
                order = shuffledMaps();
                stage = 0;
                for (Racer r : racers) r.stages.clear();
                enter(RacePhase.WAIT, 0);
                sendPlayers();
            }
            default -> {
            }
        }
    }

    private void enter(RacePhase p, long ms) {
        phase = p;
        phaseEndsAt = clock.getAsLong() + ms;
        if (p == RacePhase.PLAY) {
            for (Racer r : racers) r.lastState = null; // 새 맵 맨 아래에서 다시 → 예전 맵 높이로 점수 매기지 않게
        }
        log(p + " " + (stage + 1) + "/" + stageCount + " " + order[stage].label() + (ms > 0 ? " (" + ms / 1000 + "초)" : ""));
        sendAll(Protocol.racePhase(phaseInfo()));
    }

    /** 스테이지 점수: 지금 높이 */
    private void scoreStage() {
        RaceMap map = order[stage];
        StringBuilder sb = new StringBuilder("스테이지 " + (stage + 1) + " 점수:");
        for (Racer r : racers) {
            while (r.stages.size() < stage) r.stages.add(-1);
            int pts = r.lastState != null ? map.points(r.lastState.y()) : 0;
            if (r.stages.size() == stage) r.stages.add(pts);
            else r.stages.set(stage, pts);
            sb.append(' ').append(r.nickname()).append('=').append(pts);
        }
        log(sb.toString());
    }

    private void finishMatch() {
        List<Racer> ranked = new ArrayList<>(racers);
        ranked.sort((a, b) -> Integer.compare(b.total(), a.total()));
        boolean newRecord = false;
        for (Racer r : ranked) {
            if (records.submit(minutes, r.nickname(), r.total()) > 0) newRecord = true;
        }
        if (!ranked.isEmpty()) log("판 끝! 우승 " + ranked.get(0).user.label() + " " + ranked.get(0).total() + "점");
        enter(RacePhase.RESULT, GameConfig.RACE_RESULT_MS);
        if (newRecord) sendAll(Protocol.raceRecords(minutes, records.top(minutes)));
    }

    private Protocol.RacePhaseInfo phaseInfo() {
        long remaining = phase == RacePhase.WAIT ? 0 : phaseEndsAt - clock.getAsLong();
        RaceMap next = phase == RacePhase.BREAK && stage + 1 < stageCount ? order[stage + 1] : null;
        int owner = racers.isEmpty() ? 0 : racers.get(0).id();
        return new Protocol.RacePhaseInfo(phase, stage, stageCount, order[stage], remaining, owner, next);
    }

    // ==================================================================
    // 도구
    // ==================================================================

    private void sendPlayers() {
        List<Protocol.RacePlayer> list = new ArrayList<>();
        for (Racer r : racers) {
            list.add(new Protocol.RacePlayer(r.id(), r.nickname(), r.look, r.total(), r.stages));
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
