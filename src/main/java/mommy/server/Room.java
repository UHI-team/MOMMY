package mommy.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 방 하나. 대기실(입장·역할·준비)과 게임 진행(컷신 동기화 → 등반 → 엔딩)을 함께 맡는다.
 *
 * 진행 단계(Phase), 자세한 그림은 docs/server.md:
 *   WAITING ─두 명 준비─▶ CUTSCENE(PROLOGUE → PIZZERIA → FALL) ─▶ CLIMBING
 *   CLIMBING ─둘 다 체크포인트 k─▶ CUTSCENE(STORY_k) ─▶ CLIMBING
 *   CLIMBING ─둘 다 정상─▶ CLEAR ▶ CUTSCENE(ENDING → EPILOGUE) ─▶ GAME_OVER ▶ WAITING
 *
 * 동시성:
 *   - 이 방을 건드리는 메서드는 모두 synchronized (락 = 이 Room 객체).
 *     두 플레이어의 UserService 스레드와 서버 타이머 스레드가 같은 방을 동시에 건드리기 때문이다.
 *   - 메시지도 락을 쥔 채 보낸다. 그래서 두 사람이 받는 메시지 순서가 항상 같다
 *     (예: CLEAR 다음에 SCENE_PLAY|ENDING 이 끼어들기 없이 온다).
 *   - 이 클래스는 GameServer 도, 다른 방도 부르지 않는다.
 *     락은 "서버 → 방 → 사용자 송신" 순서로만 잡히고 거꾸로 잡는 곳이 없어서 데드락이 생기지 않는다.
 *
 * 담당: 서버팀
 */
public class Room {

    /** 방의 진행 단계 */
    enum Phase {
        /** 대기실 (게임 전, 또는 게임이 끝난 뒤) */
        WAITING,
        /** 컷신 재생 중: 두 사람의 SCENE_DONE 을 기다린다 */
        CUTSCENE,
        /** 등반 중: STATE 중계, 체크포인트, 인형 위협, 끌어올려주기 */
        CLIMBING
    }

    /** 끌어올려주기 요청 하나 (위 사람 helper 가 아래 사람 target 에게 손을 내밂) */
    private record HelpOffer(RoomPlayer helper, RoomPlayer target, long offeredAt) {
    }

    /** STATE 개수 요약 로그 간격 (ms). STATE 는 초당 60개라 하나씩 찍으면 로그가 넘친다. */
    private static final long STATE_LOG_INTERVAL_MS = 5000;

    private static final long START_NANOS = System.nanoTime();

    /** 서버가 켜진 뒤 지난 시간(ms). 컴퓨터 시계를 바꿔도 흔들리지 않게 nanoTime 을 쓴다. */
    static long now() {
        return (System.nanoTime() - START_NANOS) / 1_000_000L;
    }

    private final int id;
    private final String name;
    private final ServerLog log;
    private final long threatIdleMs;

    /** 방 안의 사람 (들어온 순서, 최대 2명) */
    private final List<RoomPlayer> players = new ArrayList<>();
    /** 마지막 사람이 나가서 없어진 방이면 true (그 뒤로는 아무도 못 들어옴) */
    private boolean closed;

    // ---- 게임 진행 ----
    private Phase phase = Phase.WAITING;
    /** 재생 중인 컷신 (CUTSCENE 일 때만) */
    private SceneId currentScene;
    /** 첫 CLIMB_START 를 보낸 시각. 아직이면 -1. CLEAR 의 걸린 시간 계산에 쓴다. */
    private long climbStartedAt = -1;
    /** 둘 다 정상에 도착해서 CLEAR 를 보냈는지 */
    private boolean cleared;
    /** 재생한 체크포인트 스토리 중 가장 높은 번호 (0 = 아직 없음) */
    private int lastStoryPlayed;

    // ---- 인형 위협 ----
    /** 마지막으로 누군가 1m 이상 올라간 시각 (정체 시간을 이때부터 잰다) */
    private long idleSince;
    /** 마지막으로 인형이 나온 시각. 한 번도 안 나왔으면 -1 */
    private long lastThreatAt = -1;

    // ---- 끌어올려주기 ----
    private HelpOffer helpOffer;

    // ---- STATE 로그 요약 ----
    private int stateCount;
    private long lastStateLogAt;

    /**
     * @param threatIdleMs 인형 위협 정체 시간(ms). 보통 GameConfig.THREAT_IDLE_SECONDS, 시연·테스트 때는 짧게.
     */
    Room(int id, String name, ServerLog log, long threatIdleMs) {
        this.id = id;
        this.name = name;
        this.log = log;
        this.threatIdleMs = threatIdleMs;
    }

    public int id() {
        return id;
    }

    public String name() {
        return name;
    }

    // ==================================================================
    // 조회
    // ==================================================================

    /** 로비 방 목록(ROOM_LIST)에 들어갈 한 줄 */
    public synchronized RoomSummary summary() {
        return new RoomSummary(id, name, players.size(), phase != Phase.WAITING);
    }

    /** 대기실 상태(ROOM_STATE) */
    public synchronized RoomState toRoomState() {
        List<RoomState.Player> list = new ArrayList<>();
        for (RoomPlayer p : players) {
            list.add(p.toWire());
        }
        return new RoomState(id, name, list);
    }

    // ==================================================================
    // 입장·퇴장
    // ==================================================================

    /**
     * 방에 들어간다. 성공하면 방 안 모두에게 ROOM_STATE.
     * @return 성공하면 null, 실패하면 ERROR 코드 (ROOM_NOT_FOUND / ROOM_PLAYING / ROOM_FULL)
     */
    public synchronized String join(UserService user) {
        if (closed) {
            return Protocol.ERR_ROOM_NOT_FOUND; // 찾은 직후 마지막 사람이 나가서 없어진 방
        }
        if (phase != Phase.WAITING) {
            return Protocol.ERR_ROOM_PLAYING;
        }
        if (players.size() >= GameConfig.MAX_PLAYERS) {
            return Protocol.ERR_ROOM_FULL;
        }
        players.add(new RoomPlayer(user));
        log(user.label() + " 입장 (" + players.size() + "/" + GameConfig.MAX_PLAYERS + ")");
        sendRoomState();
        return null;
    }

    /**
     * 방에서 나간다 (LEAVE 또는 연결 끊김).
     * 게임 중이었으면 게임을 끝내고 대기실로 돌린다. 남은 사람에게 LEAVE|id|닉네임, ROOM_STATE.
     *
     * @return 방이 비었으면 true (서버가 방 목록에서 지운다)
     */
    public synchronized boolean leave(UserService user) {
        RoomPlayer me = find(user);
        if (me == null) {
            return players.isEmpty();
        }
        players.remove(me);
        log(user.label() + " 퇴장");

        if (phase != Phase.WAITING) {
            log("게임 중에 나가서 게임을 끝내고 대기실로 돌아감");
            backToWaiting();
        }
        if (players.isEmpty()) {
            closed = true;
            log("빈 방이 되어 없앰");
            return true;
        }
        sendAll(Protocol.left(me.id(), me.nickname()));
        sendRoomState();
        return false;
    }

    // ==================================================================
    // 대기실: 역할, 준비
    // ==================================================================

    /** ROLE. role 이 null 이면 역할 취소. 역할이 바뀌면 준비가 풀린다. */
    public synchronized void selectRole(UserService user, Role role) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        if (phase != Phase.WAITING) {
            user.sendError(Protocol.ERR_ROOM_PLAYING, "게임 중에는 역할을 바꿀 수 없습니다");
            return;
        }
        if (role != null && toRoomState().isRoleTakenByOther(role, me.id())) {
            user.sendError(Protocol.ERR_ROLE_TAKEN, "상대가 이미 고른 역할입니다");
            return;
        }
        if (me.role != role) {
            me.role = role;
            me.ready = false; // 역할을 바꾸면 다시 준비해야 한다
        }
        sendRoomState();
    }

    /**
     * READY. 두 명 모두 역할이 다르고 준비되면 게임을 시작한다.
     * @return 게임이 시작됐으면 true (로비 방 목록의 "진행 중"이 바뀜)
     */
    public synchronized boolean setReady(UserService user, boolean ready) {
        RoomPlayer me = find(user);
        if (me == null) {
            return false;
        }
        if (phase != Phase.WAITING) {
            user.sendError(Protocol.ERR_ROOM_PLAYING, "이미 게임 중입니다");
            return false;
        }
        if (ready && me.role == null) {
            user.sendError(Protocol.ERR_ROLE_REQUIRED, "먼저 역할을 고르세요");
            return false;
        }
        me.ready = ready;
        sendRoomState();

        if (canStart()) {
            startGame();
            return true;
        }
        return false;
    }

    /** 두 명이 있고, 둘 다 준비했고, 역할이 서로 다르면 시작할 수 있다 */
    private boolean canStart() {
        if (players.size() != GameConfig.MAX_PLAYERS) {
            return false;
        }
        RoomPlayer a = players.get(0);
        RoomPlayer b = players.get(1);
        return a.ready && b.ready && a.role != null && b.role != null && a.role != b.role;
    }

    // ==================================================================
    // 게임 진행 (상태 기계)
    // ==================================================================

    /** START → SCENE_PLAY|PROLOGUE */
    private void startGame() {
        log("게임 시작");
        for (RoomPlayer p : players) {
            p.resetForGame();
        }
        climbStartedAt = -1;
        cleared = false;
        lastStoryPlayed = 0;
        lastThreatAt = -1;
        helpOffer = null;
        stateCount = 0;
        sendAll(Protocol.start(id));
        playScene(SceneId.PROLOGUE);
    }

    /** 컷신 하나를 두 사람에게 동시에 재생시킨다 */
    private void playScene(SceneId scene) {
        phase = Phase.CUTSCENE; // 컷신 동안은 인형 위협 타이머가 멈춘다 (tick 이 CLIMBING 만 봄)
        currentScene = scene;
        helpOffer = null;
        for (RoomPlayer p : players) {
            p.sceneDone = false;
        }
        sendAll(Protocol.scenePlay(scene));
    }

    /**
     * SCENE_DONE. 받을 때마다 SCENE_PROGRESS|장면|n|2 를 둘에게 보내고, 둘 다 봤으면 다음 단계로.
     * 지금 재생 중인 장면이 아니거나 이미 낸 사람이 또 보내면 무시한다.
     *
     * @return 게임이 끝나 대기실로 돌아갔으면 true (로비 방 목록의 "진행 중"이 바뀜)
     */
    public synchronized boolean sceneDone(UserService user, SceneId scene) {
        RoomPlayer me = find(user);
        if (me == null) {
            return false;
        }
        if (phase != Phase.CUTSCENE || scene != currentScene) {
            log(user.label() + " 의 SCENE_DONE|" + scene + " 무시 (지금 장면: " + currentScene + ")");
            return false;
        }
        if (me.sceneDone) {
            return false; // 중복
        }
        me.sceneDone = true;

        int done = 0;
        for (RoomPlayer p : players) {
            if (p.sceneDone) done++;
        }
        sendAll(Protocol.sceneProgress(scene, done, players.size()));

        if (done < players.size()) {
            return false; // 상대가 아직 보는 중
        }
        return goNext(scene);
    }

    /**
     * 컷신이 끝난 뒤 다음 단계 (protocol.md 3장 순서)
     * @return 게임이 끝났으면 true
     */
    private boolean goNext(SceneId finished) {
        switch (finished) {
            case PROLOGUE -> playScene(SceneId.PIZZERIA);
            case PIZZERIA -> playScene(SceneId.FALL);
            case FALL, STORY_1, STORY_2, STORY_3 -> startClimb();
            case ENDING -> playScene(SceneId.EPILOGUE);
            case EPILOGUE -> {
                finishGame();
                return true;
            }
        }
        return false;
    }

    /** CLIMB_START (처음 등반 시작, 또는 체크포인트 스토리 뒤 재개) */
    private void startClimb() {
        long now = now();
        phase = Phase.CLIMBING;
        currentScene = null;
        if (climbStartedAt < 0) {
            climbStartedAt = now; // CLEAR 시간은 첫 CLIMB_START 부터 잰다
        }
        resetThreatTimer(now);
        sendAll(Protocol.climbStart());

        // 컷신 중에 늦게 도착한 CHECKPOINT 가 있으면 여기서 바로 반영한다
        checkClimbProgress();
    }

    /**
     * CHECKPOINT. 사람마다 가장 높은 번호만 기록하고 CHECKPOINT|playerId|번호 를 둘 다에게.
     * 등반 중이면 스토리·정상 조건을 확인한다.
     */
    public synchronized void checkpoint(UserService user, int index) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        if (index < 1 || index > GameConfig.SUMMIT_INDEX) {
            user.sendError(Protocol.ERR_BAD_REQUEST, "체크포인트 번호는 1~" + GameConfig.SUMMIT_INDEX + " 입니다");
            return;
        }
        // 등반을 시작한 뒤 ~ CLEAR 전까지만 받는다.
        // 스토리 컷신 중에 늦게 도착한 것도 기록은 한다(클라이언트는 처음 도착할 때 한 번만 보내므로).
        if (phase == Phase.WAITING || climbStartedAt < 0 || cleared) {
            return;
        }
        if (index <= me.checkpoint) {
            return; // 이미 더 높은 체크포인트를 기록함
        }
        me.checkpoint = index;
        sendAll(Protocol.checkpointReached(me.id(), index));

        if (phase == Phase.CLIMBING) {
            checkClimbProgress();
        }
    }

    /**
     * 두 사람이 모두 도착한 곳을 보고 다음 단계를 정한다.
     *   - 둘 다 정상 → CLEAR
     *   - 둘 다 체크포인트 k 이상 → 아직 안 본 가장 높은 스토리 하나만 재생 (그 아래 것은 본 것으로 침)
     */
    private void checkClimbProgress() {
        int lowest = Integer.MAX_VALUE; // 두 사람 중 덜 올라간 사람의 체크포인트
        for (RoomPlayer p : players) {
            lowest = Math.min(lowest, p.checkpoint);
        }
        if (lowest >= GameConfig.SUMMIT_INDEX) {
            clear();
            return;
        }
        if (GameConfig.CHECKPOINT_STORY_ENABLED) {
            int story = Math.min(lowest, GameConfig.STORY_CHECKPOINTS);
            if (story > lastStoryPlayed) {
                lastStoryPlayed = story;
                log("둘 다 체크포인트 " + story + " 도착 → 스토리");
                playScene(SceneId.storyFor(story));
            }
        }
    }

    /** 둘 다 정상: CLEAR|걸린ms → SCENE_PLAY|ENDING */
    private void clear() {
        cleared = true;
        long elapsed = now() - climbStartedAt;
        log("둘 다 정상 도착! 걸린 시간 " + (elapsed / 1000) + "초");
        sendAll(Protocol.clear(elapsed));
        playScene(SceneId.ENDING);
    }

    /** 에필로그까지 끝: GAME_OVER → 대기실(준비 풀림, 역할 유지) → ROOM_STATE */
    private void finishGame() {
        log("게임 끝, 대기실로");
        sendAll(Protocol.gameOver());
        backToWaiting();
        sendRoomState();
    }

    /** 게임 진행 상태를 지우고 대기실로. 역할은 그대로, 준비는 풀린다. */
    private void backToWaiting() {
        phase = Phase.WAITING;
        currentScene = null;
        climbStartedAt = -1;
        cleared = false;
        helpOffer = null;
        for (RoomPlayer p : players) {
            p.ready = false;
        }
    }

    // ==================================================================
    // 등반 중: STATE 중계
    // ==================================================================

    /**
     * STATE. 등반 중에만 받는다. 마지막 상태와 최고 높이를 기록하고 상대에게만 중계한다
     * (보낸 사람에게는 돌려주지 않음, 맨 앞에 보낸 사람 번호를 붙임).
     */
    public synchronized void state(UserService user, PlayerState s) {
        if (phase != Phase.CLIMBING) {
            return; // 컷신이 시작된 직후 늦게 도착한 STATE 는 버린다
        }
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        me.recordState(s);
        stateCount++;
        String relay = Protocol.relayState(me.id(), s);
        for (RoomPlayer p : players) {
            if (p != me) {
                p.user.send(relay);
            }
        }
    }

    // ==================================================================
    // 등반 중: 끌어올려주기 (P2)
    // ==================================================================

    /**
     * HELP_REQ (위 사람이 손 내밀기). 조건이 맞으면 아래 사람에게 HELP_REQ|id|닉네임,
     * 아니면 요청한 사람에게 ERROR|HELP_INVALID|이유.
     */
    public synchronized void helpRequest(UserService user) {
        RoomPlayer helper = find(user);
        if (helper == null) {
            return;
        }
        RoomPlayer target = otherThan(helper);
        String problem = helpProblem(helper, target);
        if (problem != null) {
            user.sendError(Protocol.ERR_HELP_INVALID, problem);
            return;
        }
        helpOffer = new HelpOffer(helper, target, now());
        log(helper.nickname() + " → " + target.nickname() + " 손 내밀기");
        target.user.send(Protocol.helpOffered(helper.id(), helper.nickname()));
    }

    /**
     * HELP_ACCEPT (아래 사람이 수락). 10초 안인지 보고, 최신 위치로 다시 판정해서
     * HELP_RESULT 를 둘에게 보낸다. 성공하면 도와준 사람 위치에서 1.3m 위로.
     */
    public synchronized void helpAccept(UserService user) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        HelpOffer offer = helpOffer;
        if (offer == null || offer.target() != me) {
            user.sendError(Protocol.ERR_HELP_INVALID, "받은 끌어올리기 요청이 없습니다");
            return;
        }
        helpOffer = null; // 수락은 한 번만

        if (GameRules.helpExpired(offer.offeredAt(), now())) {
            user.sendError(Protocol.ERR_HELP_EXPIRED,
                    "손을 내민 지 " + (GameConfig.HELP_TIMEOUT_MS / 1000) + "초가 지났습니다");
            return;
        }

        RoomPlayer helper = offer.helper();
        String problem = helpProblem(helper, me); // 그 사이에 움직였을 수 있으니 최신 위치로 다시
        if (problem != null) {
            log("끌어올리기 실패: " + problem);
            sendAll(Protocol.helpResult(me.id(), false, 0, 0, problem));
            return;
        }
        double x = helper.lastState.x();
        double y = helper.lastState.y() + GameConfig.HELP_LIFT_OFFSET_Y;
        me.recordState(me.lastState.movedTo(x, y)); // 클라이언트가 순간이동한 위치를 미리 반영
        log(helper.nickname() + " 이(가) " + me.nickname() + " 을(를) 끌어올림");
        sendAll(Protocol.helpResult(me.id(), true, x, y, ""));
    }

    /** 끌어올려주기 조건 (protocol.md 4장). 되면 null, 안 되면 이유. */
    private String helpProblem(RoomPlayer helper, RoomPlayer target) {
        if (phase != Phase.CLIMBING) {
            return "등반 중이 아닙니다";
        }
        if (target == null) {
            return "상대가 없습니다";
        }
        if (helper.reachedSummit() || target.reachedSummit()) {
            return "정상에 도착한 뒤에는 끌어올릴 수 없습니다";
        }
        return GameRules.helpPositionProblem(helper.lastState, target.lastState);
    }

    // ==================================================================
    // 채팅
    // ==================================================================

    /** CHAT. 방 안 두 사람 모두에게 (보낸 사람 포함) */
    public synchronized void chat(UserService user, String text) {
        RoomPlayer me = find(user);
        String clean = Protocol.clean(text, GameConfig.CHAT_MAX);
        if (me == null || clean.isEmpty()) {
            return;
        }
        sendAll(Protocol.chatFrom(me.id(), me.nickname(), clean));
    }

    // ==================================================================
    // 서버 타이머 (1초마다): 인형 위협, STATE 로그 요약
    // ==================================================================

    synchronized void tick(long now) {
        if (closed) {
            return;
        }
        logStateSummary(now);
        if (phase == Phase.CLIMBING) {
            checkThreat(now); // 컷신·대기실에서는 멈춤
        }
    }

    /**
     * 인형 위협 판정.
     *   - 정상에 안 간 사람만 본다.
     *   - 그중 한 명이라도 자기 최고 높이를 기준보다 THREAT_PROGRESS_M(1m) 이상 올렸으면 정체 시간을 다시 잰다.
     *   - 정체 시간(기본 45초)이 지나고 쿨다운(20초)도 지났으면 THREAT|DOLL|x|y|지속ms 를 둘에게.
     *     위치는 더 낮은 사람 근처.
     */
    private void checkThreat(long now) {
        RoomPlayer lowest = null;
        boolean someoneClimbed = false;
        for (RoomPlayer p : players) {
            if (p.reachedSummit() || p.lastState == null) {
                continue;
            }
            if (Double.isNaN(p.threatBaseY)) {
                p.threatBaseY = p.bestY; // 기준을 잡은 뒤 처음 받은 높이를 기준으로
            }
            if (p.bestY - p.threatBaseY >= GameConfig.THREAT_PROGRESS_M) {
                someoneClimbed = true;
            }
            if (lowest == null || p.lastState.y() < lowest.lastState.y()) {
                lowest = p;
            }
        }
        if (lowest == null) {
            return; // 위치를 아직 모름
        }
        if (someoneClimbed) {
            resetThreatTimer(now);
            return;
        }
        if (!GameRules.threatDue(now, idleSince, lastThreatAt, threatIdleMs)) {
            return;
        }
        lastThreatAt = now;
        double x = lowest.lastState.x() + GameRules.DOLL_OFFSET_X;
        double y = lowest.lastState.y() + GameRules.DOLL_OFFSET_Y;
        log("인형 등장! " + ((now - idleSince) / 1000) + "초 동안 아무도 못 올라감 (" + lowest.nickname() + " 근처)");
        sendAll(Protocol.threat(Protocol.THREAT_DOLL, x, y, GameConfig.THREAT_DURATION_MS));
    }

    /** 정체 시간을 지금부터 다시 잰다. 기준 높이도 지금의 최고 높이로. */
    private void resetThreatTimer(long now) {
        idleSince = now;
        for (RoomPlayer p : players) {
            p.threatBaseY = p.bestY;
        }
    }

    /** 몇 초마다 STATE 개수와 높이만 요약해서 찍는다 */
    private void logStateSummary(long now) {
        if (now - lastStateLogAt < STATE_LOG_INTERVAL_MS) {
            return;
        }
        lastStateLogAt = now;
        if (stateCount == 0) {
            return;
        }
        StringBuilder sb = new StringBuilder("최근 " + (STATE_LOG_INTERVAL_MS / 1000) + "초 STATE " + stateCount + "개 중계");
        for (RoomPlayer p : players) {
            if (p.lastState != null) {
                sb.append(String.format(Locale.ROOT, " | %s y=%.1f (최고 %.1f, 체크포인트 %d)",
                        p.nickname(), p.lastState.y(), p.bestY, p.checkpoint));
            }
        }
        log(sb.toString());
        stateCount = 0;
    }

    // ==================================================================
    // 보내기·도구
    // ==================================================================

    /** 방 안 모두에게 ROOM_STATE */
    public synchronized void sendRoomState() {
        sendAll(Protocol.roomState(toRoomState()));
    }

    /** 방 안 모두에게 보낸다 (락 안에서 불림 → 두 사람이 받는 순서가 같다) */
    private void sendAll(String message) {
        log("→ 모두: " + message);
        for (RoomPlayer p : players) {
            p.user.send(message);
        }
    }

    private RoomPlayer find(UserService user) {
        for (RoomPlayer p : players) {
            if (p.user == user) return p;
        }
        return null;
    }

    private RoomPlayer otherThan(RoomPlayer me) {
        for (RoomPlayer p : players) {
            if (p != me) return p;
        }
        return null;
    }

    private void log(String message) {
        log.log("[방 " + id + "] " + message);
    }
}
