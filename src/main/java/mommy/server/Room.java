package mommy.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;
import mommy.common.StartPoint;

/**
 * 방 하나. 대기실(입장·역할·준비)과 게임 진행(컷신 동기화 → 등반 → 엔딩)을 함께 맡는다.
 *
 * 진행 단계(Phase), 자세한 그림은 docs/server.md:
 *   WAITING ─두 명 준비─▶ CUTSCENE(PROLOGUE → PIZZERIA → FALL) ─▶ CLIMBING
 *   CLIMBING ─둘 다 체크포인트 k─▶ CUTSCENE(STORY_k) ─▶ CLIMBING
 *   CLIMBING ─둘 다 정상─▶ SUMMIT (큰 망치로 자기 항아리 깨기, SummitPhase)
 *   SUMMIT ─둘 다 깸─▶ CUTSCENE(DOOR) ─▶ ESCAPE (3D 1인칭 탈출, EscapePhase)
 *   ESCAPE ─탈출─▶ CLEAR ▶ CUTSCENE(ENDING) ─▶ GAME_OVER ▶ WAITING          (대개편: EPILOGUE 없앰)
 *   (12주차) CLIMBING ─연타 실패─▶ CUTSCENE(PUSHED) ─▶ RESPAWN|체크포인트 ▶ CLIMBING
 *   (12주차) CLIMBING ─FALL_OUT─▶ GAMEOVER(3초) ─▶ RESPAWN|cp ▶ CLIMBING
 *
 * 동시성:
 *   - 이 방을 건드리는 메서드는 모두 synchronized (락 = 이 Room 객체).
 *     두 플레이어의 UserService 스레드와 서버 타이머 스레드가 같은 방을 동시에 건드리기 때문이다.
 *   - 메시지도 락을 쥔 채 보낸다. 그래서 두 사람이 받는 메시지 순서가 항상 같다
 *     (예: CLEAR 다음에 SCENE_PLAY|ENDING 이 끼어들기 없이 온다).
 *   - 정상 단계(SummitPhase)·탈출 단계(EscapePhase)는 따로 뺀 클래스이고, 이 방의 락 안에서만 불린다.
 *   - 이 클래스는 GameServer 도, 다른 방도 부르지 않는다.
 *     락은 "서버 → 방 → 사용자 송신" 순서로만 잡히고 거꾸로 잡는 곳이 없어서 데드락이 생기지 않는다.
 *
 * 시각: 사용자 스레드에서 불리는 메서드는 now() 로 지금 시각을 읽고,
 *       타이머가 부르는 tick(now) 쪽은 받은 now 하나로만 판정한다(테스트가 미래 시각을 넣어 바로 확인할 수 있게).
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
        /** 등반 중: STATE 중계, 체크포인트, 협동 장치, 박사의 인형·연타, 끌어올려주기 */
        CLIMBING,
        /** 12주차: 떨어져서 게임오버 화면 중. GAMEOVER_SCREEN_MS 뒤 RESPAWN → CLIMB_START */
        GAMEOVER,
        /** 대개편: 둘 다 정상. 큰 망치 하나로 차례로 자기 항아리 깨기 (SummitPhase). STATE 는 계속 중계 */
        SUMMIT,
        /** 대개편: DOOR 컷신 뒤 3D 1인칭 탈출 (EscapePhase) */
        ESCAPE
    }

    /**
     * 끌어올려주기 한 건 (12주차 후반): helper 가 E 로 망치를 길게 내밀고(OFFER),
     * target 이 손을 망치 머리에 대고 F 로 잡으면 매달린다(HOLD). 한 번에 한 건만 (둘이 동시에 내밀기 없음).
     */
    private static final class Help {
        final RoomPlayer helper;
        final RoomPlayer target;
        /** false = OFFER(내밀기만), true = HOLD(잡혀서 매달림) */
        boolean holding;
        /** OFFER 를 시작한 시각, HOLD 가 되면 잡은 시각 (시간 끝 판정 기준) */
        long since;

        Help(RoomPlayer helper, RoomPlayer target, long since) {
            this.helper = helper;
            this.target = target;
            this.since = since;
        }
    }

    /** 바로 앞에 나온 인형 종류 (같은 인형이 연달아 나오지 않게) */
    private String lastDollKind;
    private final java.util.Random dollRandom = new java.util.Random();

    /**
     * 연타 하나 (12주차): 인형이 붙잡은 뒤 점프스케어(CATCH_SCARE_MS)가 끝난 때(startedAt)부터
     * MASH_DURATION_MS 동안, 두 사람 합으로 required 번
     */
    private static final class Mash {
        final long startedAt;
        final int required;
        /** 지금까지 센 횟수 (두 사람 합) */
        int count;
        /** 점프스케어가 끝나 세기 시작했는지 (서버 타이머 tick 이 startedAt 을 지나면 켬) */
        boolean open;

        Mash(long startedAt, int required) {
            this.startedAt = startedAt;
            this.required = required;
        }

        /** 제한 시간이 지났는지 */
        boolean timeUp(long now) {
            return now - startedAt >= GameConfig.MASH_DURATION_MS;
        }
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
    /** 방 비밀번호. 빈 문자열이면 누구나 들어올 수 있다. 방장(맨 앞 사람)만 대기실에서 바꾼다 */
    private String password = "";
    /** 어디서부터 시작할지 (방장만 대기실에서 고름). 게임이 끝나 대기실로 돌아와도 그대로 남는다 */
    private StartPoint startPoint = StartPoint.BEGIN;

    // ---- 게임 진행 ----
    private Phase phase = Phase.WAITING;
    /** 재생 중인 컷신 (CUTSCENE 일 때만) */
    private SceneId currentScene;
    /** 첫 CLIMB_START 를 보낸 시각. 아직이면 -1. CLEAR 의 걸린 시간 계산에 쓴다(RESPAWN 해도 그대로). */
    private long climbStartedAt = -1;
    /** 둘 다 정상에 도착해서 정상 단계(SUMMIT)로 넘어갔는지 (그 뒤로 CHECKPOINT 는 안 받음) */
    private boolean cleared;
    /** 대개편: 정상 단계 (SUMMIT 일 때만, 아니면 null) */
    private SummitPhase summit;
    /** 대개편: 3D 탈출 단계 (ESCAPE 일 때만, 아니면 null) */
    private EscapePhase escape;
    /** 재생한 체크포인트 스토리 중 가장 높은 번호 (0 = 아직 없음). RESPAWN 해도 그대로 → 본 스토리는 다시 안 튼다 */
    private int lastStoryPlayed;

    // ---- 정체 시간 (인형이 나올지 정함) ----
    /** 마지막으로 누군가 1m 이상 올라간 시각 (정체 시간을 이때부터 잰다) */
    private long idleSince;

    // ---- 12주차: 협동 장치 ----
    /** 지금까지 SWITCH 로 알게 된 장치 id → 켜짐 여부 (처음 알게 된 순서. CLIMB_START 때 전부 다시 보냄) */
    private final Map<String, Boolean> devices = new LinkedHashMap<>();

    // ---- 12주차: 박사의 인형·연타 (대개편: 한 번에 여러 마리) ----
    /** 지금 나와 있는 인형들 (없으면 빈 목록). 구간이 높을수록 한 번에 여러 마리(GameRules.dollCount) */
    private final List<Doll> dolls = new ArrayList<>();
    /** 연타 중이면 붙잡은 인형, 아니면 null */
    private Doll catcher;
    /** 연타 중이면 그 연타 (인형이 누군가를 붙잡은 상태), 아니면 null */
    private Mash mash;
    private int nextDollId = 1;
    /** 지난 인형이 사라진 시각. 한 번도 없었으면 -1. 이때부터 쿨다운(20초) */
    private long lastDollGoneAt = -1;

    // ---- 12주차: 떨어져서 게임오버 ----
    /** GAMEOVER 단계가 끝나고 RESPAWN 할 시각 */
    private long respawnDueAt;
    /** GAMEOVER 뒤 돌아갈 체크포인트 */
    private int respawnCheckpoint;

    // ---- 끌어올려주기 ----
    /** 지금 진행 중인 끌어올리기 (없으면 null). 등반 중에만 있다 */
    private Help help;

    // ---- STATE 로그 요약 ----
    private int stateCount;
    private long lastStateLogAt;

    /**
     * @param threatIdleMs 인형 정체 시간(ms). 보통 GameConfig.THREAT_IDLE_SECONDS, 시연·테스트 때는 짧게.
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
        return new RoomSummary(id, name, players.size(), phase != Phase.WAITING, !password.isEmpty());
    }

    /** 대기실 상태(ROOM_STATE) */
    public synchronized RoomState toRoomState() {
        List<RoomState.Player> list = new ArrayList<>();
        for (RoomPlayer p : players) {
            list.add(p.toWire());
        }
        return new RoomState(id, name, list, password, startPoint);
    }

    // ==================================================================
    // 입장·퇴장
    // ==================================================================

    /** 비밀번호 없이 들어간다 (방을 만든 사람, 비밀번호 없는 방) */
    public synchronized String join(UserService user) {
        return join(user, "");
    }

    /**
     * 방에 들어간다. 성공하면 방 안 모두에게 ROOM_STATE.
     * 비밀번호가 걸린 방이면 given 이 같아야 한다 (꽉 참·게임 중 검사가 먼저).
     * @return 성공하면 null, 실패하면 ERROR 코드 (ROOM_NOT_FOUND / ROOM_PLAYING / ROOM_FULL / WRONG_PASSWORD)
     */
    public synchronized String join(UserService user, String given) {
        if (closed) {
            return Protocol.ERR_ROOM_NOT_FOUND; // 찾은 직후 마지막 사람이 나가서 없어진 방
        }
        if (phase != Phase.WAITING) {
            return Protocol.ERR_ROOM_PLAYING;
        }
        if (players.size() >= GameConfig.MAX_PLAYERS) {
            return Protocol.ERR_ROOM_FULL;
        }
        if (!password.isEmpty() && !password.equals(given == null ? "" : given)) {
            log(user.label() + " 입장 거절: 비밀번호가 틀림");
            return Protocol.ERR_WRONG_PASSWORD;
        }
        players.add(new RoomPlayer(user));
        log(user.label() + " 입장 (" + players.size() + "/" + GameConfig.MAX_PLAYERS + ")");
        sendRoomState();
        return null;
    }

    /**
     * 방에서 나간다 (LEAVE 또는 연결 끊김).
     * 게임 중이었으면 게임을 끝내고 대기실로 돌린다. 남은 사람에게 LEAVE|id|닉네임, ROOM_STATE.
     * 인형이 나와 있었으면(연타 중 포함) 남은 사람에게 DOLL_GONE|id|RESET 을 먼저 보내 화면에서 치우게 한다.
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
            log("게임 중에 나가서 게임을 끝내고 대기실로 돌아감 (" + phase + ")");
            removeDolls(Protocol.GONE_RESET, now()); // 나간 사람은 이미 목록에서 빠져서 남은 사람에게만 감
            endHelp("나감"); // 끌어올리기 중이었으면 남은 사람 화면에서도 망치·매달림을 풀게
            if (summit != null) summit.playerLeft(me.id());
            if (escape != null) escape.playerLeft(me.id());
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
    // 대기실: 비밀번호
    // ==================================================================

    /** 방을 만들 때 처음 비밀번호를 정한다 (만든 사람이 들어가기 전, GameServer.createRoom 이 부름) */
    synchronized void initPassword(String pw) {
        password = Protocol.cleanPassword(pw);
    }

    /**
     * ROOM_PASSWORD. 대기실에서 방장(맨 앞 사람)만 비밀번호를 걸거나 바꾸거나 푼다(빈 값).
     * 바뀌면 방 안 모두에게 ROOM_STATE.
     * @return 걸림/풀림이 바뀌었으면 true (로비 방 목록의 자물쇠 표시가 바뀜)
     */
    public synchronized boolean setPassword(UserService user, String pw) {
        RoomPlayer me = find(user);
        if (me == null) {
            return false;
        }
        if (phase != Phase.WAITING) {
            user.sendError(Protocol.ERR_ROOM_PLAYING, "게임 중에는 비밀번호를 바꿀 수 없습니다");
            return false;
        }
        if (players.get(0) != me) {
            user.sendError(Protocol.ERR_NOT_ROOM_OWNER, "방장만 비밀번호를 바꿀 수 있습니다");
            return false;
        }
        String next = Protocol.cleanPassword(pw);
        boolean wasLocked = !password.isEmpty();
        password = next;
        log(user.label() + (next.isEmpty() ? " 비밀번호 풂" : wasLocked ? " 비밀번호 바꿈" : " 비밀번호 걺"));
        sendRoomState();
        return wasLocked != !next.isEmpty();
    }

    /**
     * ROOM_START_AT. 대기실에서 방장(맨 앞 사람)만 시작 지점을 고른다 (처음부터 / 마지막 등반 / 3D 탈출).
     * 바뀌면 방 안 모두에게 ROOM_STATE (상대도 어디서 시작하는지 본다).
     */
    public synchronized void setStartPoint(UserService user, StartPoint next) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        if (next == null) {
            user.sendError(Protocol.ERR_BAD_REQUEST, "시작 지점은 BEGIN / LAST_CLIMB / ESCAPE 중 하나입니다");
            return;
        }
        if (phase != Phase.WAITING) {
            user.sendError(Protocol.ERR_ROOM_PLAYING, "게임 중에는 시작 지점을 바꿀 수 없습니다");
            return;
        }
        if (players.get(0) != me) {
            user.sendError(Protocol.ERR_NOT_ROOM_OWNER, "방장만 시작 지점을 고를 수 있습니다");
            return;
        }
        if (startPoint != next) {
            startPoint = next;
            log(user.label() + " 시작 지점: " + next.label());
        }
        sendRoomState();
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

    /**
     * START 다음은 방장이 고른 시작 지점에 따라 다르다.
     *   - BEGIN      : SCENE_PLAY|PROLOGUE (처음부터)
     *   - LAST_CLIMB : 컷신 없이 RESPAWN|마지막체크포인트 → CLIMB_START (본 것으로 치고 스토리도 건너뜀)
     *   - ESCAPE     : 컷신·등반·정상 없이 바로 ESCAPE_START (3D 탈출)
     */
    private void startGame() {
        log("게임 시작 (" + startPoint.label() + ")");
        for (RoomPlayer p : players) {
            p.resetForGame();
        }
        climbStartedAt = -1;
        cleared = false;
        lastStoryPlayed = 0;
        lastDollGoneAt = -1;
        dolls.clear();
        catcher = null;
        mash = null;
        devices.clear();
        help = null;
        summit = null;
        escape = null;
        stateCount = 0;
        sendAll(Protocol.start(id));
        switch (startPoint) {
            case BEGIN -> playScene(SceneId.PROLOGUE);
            case LAST_CLIMB -> {
                int last = GameConfig.STORY_CHECKPOINTS; // 정상 바로 아래 체크포인트
                lastStoryPlayed = last;                  // 그 아래 스토리는 본 것으로 친다
                respawn(last);                           // 둘 다 그 체크포인트 위로 (RESPAWN|last)
                startClimb(now());
            }
            case ESCAPE -> {
                climbStartedAt = now(); // CLEAR 시간은 탈출 시작부터 잰다
                cleared = true;         // 늦게 온 CHECKPOINT 는 받지 않는다
                startEscape();
            }
        }
    }

    /**
     * 컷신 하나를 두 사람에게 동시에 재생시킨다.
     * 인형이 나와 있었으면 먼저 물러가게 한다(DOLL_GONE|id|ESCAPED): 체크포인트 스토리는 둘 다 세이브 포인트에
     * 도착했다는 뜻이다. (연타 실패 뒤의 PUSHED 는 이미 인형을 치운 뒤에 부른다. 정상 단계에 들어가면 인형은 이미 없다.)
     */
    private void playScene(SceneId scene) {
        removeDolls(Protocol.GONE_ESCAPED, now());
        endHelp("컷신"); // 끌어올리기 중이었으면 놓는다 (보통 체크포인트 스토리)
        phase = Phase.CUTSCENE; // 컷신 동안은 인형 타이머가 멈춘다 (tick 이 CLIMBING 만 봄)
        currentScene = scene;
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
     * 컷신이 끝난 뒤 다음 단계 (protocol.md 3장·6장 순서)
     * @return 게임이 끝났으면 true
     */
    private boolean goNext(SceneId finished) {
        switch (finished) {
            case PROLOGUE -> playScene(SceneId.PIZZERIA);
            case PIZZERIA -> playScene(SceneId.FALL);
            case FALL, STORY_1, STORY_2, STORY_3 -> startClimb(now());
            case PUSHED -> { // 인형에게 떠밀림 → 떨어졌을 때처럼 둘 다 도착한 마지막 체크포인트에서 다시
                respawn(GameRules.section(lowestCheckpoint()));
                startClimb(now());
            }
            case DOOR -> startEscape();      // 대개편: 문이 닫힘 → 3D 탈출
            case ENDING -> {                 // 대개편: 슬픈 엔딩이 마지막 (EPILOGUE 없앰)
                finishGame();
                return true;
            }
        }
        return false;
    }

    /**
     * CLIMB_START (처음 등반 시작, 체크포인트 스토리 뒤 재개, RESPAWN 뒤 재시작).
     * 바로 뒤에 지금 알고 있는 장치 상태를 전부 다시 보낸다(DEVICE|id|1/0).
     */
    private void startClimb(long now) {
        phase = Phase.CLIMBING;
        currentScene = null;
        if (climbStartedAt < 0) {
            climbStartedAt = now; // CLEAR 시간은 첫 CLIMB_START 부터 잰다 (RESPAWN 해도 계속 센다)
        }
        resetThreatTimer(now);
        sendAll(Protocol.climbStart());
        sendAllDevices();

        // 컷신 중에 늦게 도착한 CHECKPOINT 가 있으면 여기서 바로 반영한다
        checkClimbProgress();
    }

    /**
     * CHECKPOINT. 사람마다 가장 높은 번호만 기록하고 CHECKPOINT|playerId|번호 를 둘 다에게.
     * 등반 중이면 스토리·정상 조건을 확인한다(연타 중이면 연타가 성공으로 끝난 뒤로 미룬다).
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
        // 등반을 시작한 뒤 ~ 정상 단계 전까지만 받는다.
        // 스토리 컷신 중에 늦게 도착한 것도 기록은 한다(클라이언트는 처음 도착할 때 한 번만 보내므로).
        if (phase == Phase.WAITING || climbStartedAt < 0 || cleared) {
            return;
        }
        // 되돌아가는 중(게임오버 화면, PUSHED 컷신)에 늦게 온 것은 버린다. 곧 RESPAWN 이 도착 기록을 덮어쓴다.
        if (phase == Phase.GAMEOVER || currentScene == SceneId.PUSHED) {
            log(user.label() + " 의 CHECKPOINT|" + index + " 무시 (되돌아가는 중)");
            return;
        }
        if (index <= me.checkpoint) {
            return; // 이미 더 높은 체크포인트를 기록함
        }
        me.checkpoint = index;
        sendAll(Protocol.checkpointReached(me.id(), index));

        // 매달려 올라오던 사람이 정상에 닿으면 끌어올리기는 끝. 도와주는 사람이 정상에 닿은 것은 그대로 이어 간다
        if (me.reachedSummit() && help != null && help.target == me) {
            endHelp("정상");
        }
        // 쫓기던 사람이 정상에 닿으면 그 사람을 쫓던 인형은 물러간다 (정상 도착자는 쫓지 않음)
        if (mash == null && me.reachedSummit()) {
            dollsGiveUpOn(me, now());
        }
        if (phase == Phase.CLIMBING && mash == null) {
            checkClimbProgress();
        }
    }

    /**
     * 두 사람이 모두 도착한 곳을 보고 다음 단계를 정한다.
     *   - 둘 다 정상 → 정상 단계 (SUMMIT_START)
     *   - 둘 다 체크포인트 k 이상 → 아직 안 본 가장 높은 스토리 하나만 재생 (그 아래 것은 본 것으로 침)
     */
    private void checkClimbProgress() {
        int lowest = lowestCheckpoint(); // 두 사람 중 덜 올라간 사람의 체크포인트
        if (lowest >= GameConfig.SUMMIT_INDEX) {
            startSummit();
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

    /** 두 사람 중 덜 올라간 사람의 체크포인트 번호 */
    private int lowestCheckpoint() {
        int lowest = Integer.MAX_VALUE;
        for (RoomPlayer p : players) {
            lowest = Math.min(lowest, p.checkpoint);
        }
        return lowest == Integer.MAX_VALUE ? 0 : lowest;
    }

    // ==================================================================
    // 대개편: 정상 단계(SUMMIT) → DOOR → 3D 탈출(ESCAPE) → CLEAR → ENDING
    //   판정은 SummitPhase·EscapePhase 가 하고, 여기서는 단계만 잇는다.
    // ==================================================================

    /** 둘 다 정상: 인형·끌어올리기를 치우고 정상 단계 시작 (SUMMIT_START). STATE 는 계속 중계한다 */
    private void startSummit() {
        cleared = true;
        removeDolls(Protocol.GONE_ESCAPED, now()); // 보통은 이미 없다 (쫓기던 사람이 정상에 닿으면 물러감)
        endHelp("정상");
        phase = Phase.SUMMIT;
        summit = new SummitPhase(this::sendAll, this::refuseHammer, this::lastStateOf, this::allPotsBroken, this::log);
        summit.start(playerIds());
    }

    /** HAMMER_PICK / HAMMER_DROP / POT_HIT (정상 단계에서만, 아니면 조용히 버림) */
    public synchronized void summitMessage(UserService user, Message m) {
        RoomPlayer me = find(user);
        if (me == null || phase != Phase.SUMMIT || summit == null) {
            return;
        }
        summit.handle(me.id(), m, now());
    }

    /** 둘 다 항아리를 깸 (SummitPhase 가 SUMMIT_DOOR_DELAY_MS 뒤에 부름) → SCENE_PLAY|DOOR */
    private void allPotsBroken() {
        summit = null;
        playScene(SceneId.DOOR);
    }

    /** DOOR 컷신이 끝남 → 3D 탈출 단계 (ESCAPE_START 는 EscapePhase 가 보낸다) */
    private void startEscape() {
        phase = Phase.ESCAPE;
        currentScene = null;
        escape = new EscapePhase(this::sendAll, this::sendToOthers, this::escaped, dollRandom.nextLong());
        escape.start(playerIds());
    }

    /** FSTATE / KEY_PICK / DOOR_OPEN (탈출 단계에서만, 아니면 조용히 버림) */
    public synchronized void escapeMessage(UserService user, Message m) {
        RoomPlayer me = find(user);
        if (me == null || phase != Phase.ESCAPE || escape == null) {
            return;
        }
        escape.handle(me.id(), m);
    }

    /** 탈출 성공 (EscapePhase 가 부름): CLEAR|첫 CLIMB_START 부터 걸린ms → SCENE_PLAY|ENDING */
    private void escaped() {
        escape = null;
        long elapsed = now() - climbStartedAt;
        log("탈출 성공! 첫 등반부터 걸린 시간 " + (elapsed / 1000) + "초");
        sendAll(Protocol.clear(elapsed));
        playScene(SceneId.ENDING);
    }

    /** 큰 망치 거절은 그 사람에게만 ERROR|HAMMER_INVALID|설명 */
    private void refuseHammer(int playerId, String text) {
        RoomPlayer p = findById(playerId);
        if (p != null) p.user.sendError(Protocol.ERR_HAMMER_INVALID, text);
    }

    /** playerId 의 마지막 STATE (없으면 null) */
    private PlayerState lastStateOf(int playerId) {
        RoomPlayer p = findById(playerId);
        return p == null ? null : p.lastState;
    }

    /** 방 안 사람 번호 (들어온 순서) */
    private List<Integer> playerIds() {
        List<Integer> ids = new ArrayList<>();
        for (RoomPlayer p : players) {
            ids.add(p.id());
        }
        return ids;
    }

    /** 엔딩까지 끝: GAME_OVER → 대기실(준비 풀림, 역할 유지) → ROOM_STATE */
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
        help = null;
        dolls.clear();
        catcher = null;
        mash = null;
        summit = null;
        escape = null;
        devices.clear();
        for (RoomPlayer p : players) {
            p.ready = false;
            p.pressing.clear();
        }
    }

    // ==================================================================
    // 12주차: RESPAWN (세이브 포인트에서 다시)
    // ==================================================================

    /**
     * RESPAWN|cp 를 둘에게 보내고 다시 시작할 준비를 한다. 바로 뒤에 startClimb 이 CLIMB_START 를 보낸다.
     *   - 두 사람의 도착 기록을 cp 로 맞춘다 (그보다 높은 곳은 다시 도착하면 다시 기록·알림)
     *   - 위치·최고 높이·정체 타이머 기준을 지운다 (새 위치는 CLIMB_START 뒤 STATE 로)
     *   - 누르고 있던 스위치를 모두 뗀 것으로 → 장치는 모두 꺼짐 (CLIMB_START 뒤에 전부 다시 보냄)
     *   - 인형·연타·끌어올리기 요청을 지운다
     * 이미 본 스토리(lastStoryPlayed)와 클리어 시간(climbStartedAt)은 그대로 둔다.
     */
    private void respawn(int checkpointIndex) {
        removeDolls(Protocol.GONE_RESET, now()); // 보통은 이미 치웠다 (혹시 남았을 때만)
        mash = null;
        endHelp("다시 시작"); // 보통은 게임오버·컷신 때 이미 끝났다 (혹시 남았을 때만)
        for (RoomPlayer p : players) {
            p.resetForRespawn(checkpointIndex);
        }
        devices.replaceAll((deviceId, on) -> false);
        log("둘 다 체크포인트 " + checkpointIndex + " 에서 다시 시작"
                + (checkpointIndex == 0 ? " (맨 처음)" : ""));
        sendAll(Protocol.respawn(checkpointIndex));
    }

    // ==================================================================
    // 등반 중: STATE 중계
    // ==================================================================

    /**
     * STATE. 등반 중과 정상 단계(SUMMIT)에서 받는다. 마지막 상태와 최고 높이를 기록하고 상대에게만 중계한다
     * (보낸 사람에게는 돌려주지 않음, 맨 앞에 보낸 사람 번호를 붙임).
     */
    public synchronized void state(UserService user, PlayerState s) {
        if (phase != Phase.CLIMBING && phase != Phase.SUMMIT) {
            return; // 컷신·게임오버가 시작된 직후 늦게 도착한 STATE 는 버린다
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
        // 매달린 동안 손과 망치 머리가 너무 벌어지면 놓친다 (중계한 뒤에 판정)
        checkHoldBroken();
    }

    // ==================================================================
    // 12주차: 협동 장치 (SWITCH → DEVICE)
    // ==================================================================

    /**
     * SWITCH|장치id|1/0. 사람별로 "지금 누르고 있는 장치"를 기억하고,
     * 장치가 "둘 중 하나라도 누르고 있으면 켜짐"으로 바뀌면 DEVICE|id|1/0 을 둘에게 보낸다.
     * 서버는 맵을 몰라도 된다(장치 id 는 클라이언트가 보냄).
     *
     * 등반 중과 컷신 중에 받는다. 컷신 직전에 뗀 것이 늦게 와도 반영해야 장치가 켜진 채로 남지 않는다.
     * 대기실·게임오버 화면 중에는 무시한다(게임오버 뒤 RESPAWN 이 어차피 모두 뗀 것으로 친다).
     */
    public synchronized void switchDevice(UserService user, String deviceId, boolean pressed) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        if (phase != Phase.CLIMBING && phase != Phase.CUTSCENE) {
            log(user.label() + " 의 SWITCH|" + deviceId + " 무시 (" + phase + ")");
            return;
        }
        devices.putIfAbsent(deviceId, false); // 처음 보는 장치는 꺼짐으로 기억
        boolean changed = pressed ? me.pressing.add(deviceId) : me.pressing.remove(deviceId);
        if (changed) {
            updateDevice(deviceId);
        }
    }

    /** 장치 하나의 켜짐 여부를 다시 계산해서, 바뀌었으면 둘에게 DEVICE 를 보낸다 */
    private void updateDevice(String deviceId) {
        boolean on = false;
        for (RoomPlayer p : players) {
            if (p.pressing.contains(deviceId)) {
                on = true; // 둘 중 하나라도 누르고 있으면 켜짐
            }
        }
        if (devices.get(deviceId) != on) {
            devices.put(deviceId, on);
            sendAll(Protocol.device(deviceId, on));
        }
    }

    /** 지금 알고 있는 장치 상태를 전부 보낸다 (CLIMB_START 바로 뒤) */
    private void sendAllDevices() {
        for (Map.Entry<String, Boolean> e : devices.entrySet()) {
            sendAll(Protocol.device(e.getKey(), e.getValue()));
        }
    }

    // ==================================================================
    // 12주차: 연타 (MASH)
    // ==================================================================

    /**
     * MASH (스페이스 한 번). 연타 중일 때만 센다. 사람마다 초당 MASH_MAX_PER_SECOND 번까지만 세고
     * 넘는 것은 버린다. 셀 때마다 두 사람 합을 MASH_PROGRESS|지금|필요 로 둘에게 보내고(최대 초당 2×14번),
     * 필요 횟수를 채우면 바로 성공.
     * 연타 중이 아닐 때(결과가 난 뒤 늦게 온 것, 게임오버 화면 중) 온 MASH 는 조용히 버린다.
     */
    public synchronized void mash(UserService user) {
        RoomPlayer me = find(user);
        if (me == null || mash == null || phase != Phase.CLIMBING) {
            return;
        }
        long now = now();
        if (mash.timeUp(now)) {
            return; // 시간이 지났다. 실패 처리는 타이머(tick)가 곧 한다
        }
        if (!mash.open) {
            return; // 아직 점프스케어 중 (이때 누른 것은 세지 않는다)
        }
        if (!me.mashLimiter.tryCount(now)) {
            me.mashDropped++; // 너무 빠름 (매크로 방지)
            return;
        }
        me.mashCounted++;
        mash.count++;
        sendAllQuiet(Protocol.mashProgress(mash.count, mash.required));
        if (mash.count >= mash.required) {
            mashSucceeded(now);
        }
    }

    /**
     * 인형이 목표를 붙잡음 → MASH_START|인형id|잡힌사람|필요|제한ms.
     * 연타하는 동안 다른 인형은 그 자리에 멈춰 기다린다(연타 중에 또 붙잡히지 않게).
     */
    private void startMash(Doll d, long now) {
        PlayerState s = d.target.lastState;
        d.holdAt(s.x(), s.y(), now); // 붙잡은 뒤에는 목표에 붙어 있다
        catcher = d;
        mash = new Mash(now + GameConfig.CATCH_SCARE_MS, GameRules.mashRequired(d.section)); // 점프스케어 뒤부터
        endHelp("인형"); // MASH_START 보다 먼저: 매달림을 풀고 나서 붙잡힌다
        for (RoomPlayer p : players) {
            p.resetMash();
        }
        log("인형 " + d.id + " 이(가) " + d.target.nickname() + " 을(를) 붙잡음! "
                + (GameConfig.MASH_DURATION_MS / 1000.0) + "초 안에 연타 " + mash.required + "번"
                + (dolls.size() > 1 ? " (다른 인형 " + (dolls.size() - 1) + "마리는 멈춰 기다림)" : ""));
        sendAll(Protocol.mashStart(d.id, d.target.id(), mash.required, GameConfig.MASH_DURATION_MS));
    }

    /**
     * 필요 횟수를 채움 → MASH_RESULT|1, 붙잡은 인형과 같은 사람을 쫓던 인형들이 DOLL_GONE|id|PUSHED.
     * 다른 사람을 쫓던 인형은 남아서 다시 쫓는다. 모두 사라지면 그때부터 쉬는 시간.
     * 미뤄 둔 스토리·CLEAR 판정을 이제 한다.
     */
    private void mashSucceeded(long now) {
        log("연타 성공! " + mashSummary());
        sendAll(Protocol.mashResult(true));
        RoomPlayer victim = catcher.target;
        mash = null;
        catcher = null;
        for (java.util.Iterator<Doll> it = dolls.iterator(); it.hasNext(); ) {
            Doll d = it.next();
            if (d.target == victim) {
                sendAll(Protocol.dollGone(d.id, Protocol.GONE_PUSHED));
                it.remove();
            } else {
                d.backToChase(now); // 다시 쫓는다 (멈춰 있던 동안의 시간만큼 한 번에 뛰지 않게)
            }
        }
        if (dolls.isEmpty()) {
            lastDollGoneAt = now;
        } else {
            log("남은 인형 " + dolls.size() + "마리가 다시 쫓아옴");
        }
        checkClimbProgress();
    }

    /** 제한 시간 안에 못 채움 → MASH_RESULT|0, 모든 인형 DOLL_GONE|id|RESET, SCENE_PLAY|PUSHED (그 뒤 RESPAWN|두 사람이 모두 도착한 체크포인트) */
    private void mashFailed(long now) {
        log("연타 실패 " + mashSummary() + " → 인형이 둘을 맨 아래로 밀어 떨어뜨림");
        sendAll(Protocol.mashResult(false));
        removeDolls(Protocol.GONE_RESET, now);
        playScene(SceneId.PUSHED);
    }

    /** 로그용: "(24/44, 허윤 14번·버림 3, 이성수 10번)" */
    private String mashSummary() {
        StringBuilder sb = new StringBuilder("(" + mash.count + "/" + mash.required);
        for (RoomPlayer p : players) {
            sb.append(", ").append(p.nickname()).append(' ').append(p.mashCounted).append("번");
            if (p.mashDropped > 0) {
                sb.append("·너무 빨라 버림 ").append(p.mashDropped);
            }
        }
        return sb.append(')').toString();
    }

    // ==================================================================
    // 12주차: 떨어져서 게임오버 (FALL_OUT)
    // ==================================================================

    /**
     * FALL_OUT|세이브포인트. 등반 중(연타 중 포함)에만 받는다.
     * 나와 있는 인형·연타를 취소하고(DOLL_GONE|id|RESET), FALL_GAMEOVER|떨어진사람|cp 를 둘에게 보낸 뒤
     * GAMEOVER_SCREEN_MS 동안 기다린다. 그 뒤 타이머가 RESPAWN|cp → CLIMB_START.
     * cp = 두 사람이 모두 도착한 가장 높은 체크포인트(두 사람 도착 번호 중 작은 값).
     * 게임오버 화면 중에 또 온 FALL_OUT, 컷신 중에 온 것, 정상 도착자가 보낸 것은 무시한다.
     */
    public synchronized void fallOut(UserService user, int savePoint) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        if (phase != Phase.CLIMBING || me.reachedSummit()) {
            log(user.label() + " 의 FALL_OUT|" + savePoint + " 무시 ("
                    + (me.reachedSummit() ? "정상 도착함" : phase.toString()) + ")");
            return;
        }
        long now = now();
        removeDolls(Protocol.GONE_RESET, now); // 연타 중이었으면 연타도 같이 취소
        endHelp("게임오버"); // FALL_GAMEOVER 보다 먼저
        // 두 사람이 모두 도착한 가장 높은 체크포인트 = 둘 중 작은 도착 번호 (정상 4 는 세이브 포인트가 아니라 3까지)
        int cp = GameRules.section(lowestCheckpoint());
        phase = Phase.GAMEOVER;
        respawnCheckpoint = cp;
        respawnDueAt = now + GameConfig.GAMEOVER_SCREEN_MS;
        log(me.nickname() + " 이(가) 세이브 포인트 " + savePoint + " 아래로 떨어짐 → 게임오버, "
                + (GameConfig.GAMEOVER_SCREEN_MS / 1000) + "초 뒤 둘 다 체크포인트 " + cp + " 에서 다시");
        sendAll(Protocol.fallGameOver(me.id(), cp));
    }

    // ==================================================================
    // 등반 중: 끌어올려주기 (P2, 12주차 후반: 망치 내밀어 잡기)
    //   E(HELP_REQ) = 위 사람이 망치를 길게 내밂/거둠·놓음, F(HELP_ACCEPT) = 아래 사람이 망치 머리를 잡음/놓음.
    //   바뀔 때마다 둘에게 HELP_STATE|helper|target|OFFER/HOLD/NONE|이유. 위치는 서버가 옮기지 않는다
    //   (매달린 사람 위치는 그 사람 클라이언트가 계산해서 STATE 로 보냄).
    // ==================================================================

    /**
     * HELP_REQ (E). 보낸 사람이 도와주는 사람(helper).
     *   - 내가 내밀고 있으면 → 거둠(NONE|거둠), 내가 잡아 주고 있으면 → 놓음(NONE|놓음)
     *   - 상대가 내밀고 있거나 잡아 주는 중이면 → ERROR|HELP_INVALID (둘이 동시에 내밀 수 없음)
     *   - 아니면 조건(등반 중, 연타 중 아님, 상대가 정상 전, 상대 있음)을 보고 OFFER 시작. 정상에 먼저 간 사람도 내밀 수 있다.
     *     높이·거리는 보지 않는다(망치를 내미는 건 언제든). 안 되면 ERROR|HELP_INVALID|이유.
     */
    public synchronized void helpRequest(UserService user) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        if (help != null && help.helper == me) {
            endHelp(help.holding ? "놓음" : "거둠");
            return;
        }
        if (help != null) {
            user.sendError(Protocol.ERR_HELP_INVALID, "상대가 망치를 내밀고 있습니다");
            return;
        }
        RoomPlayer target = otherThan(me);
        String problem = helpProblem(me, target);
        if (problem != null) {
            user.sendError(Protocol.ERR_HELP_INVALID, problem);
            return;
        }
        help = new Help(me, target, now());
        log(who(me) + " 망치 내밂 → " + who(target) + " 이(가) 잡을 수 있음 ("
                + (GameConfig.HELP_OFFER_MS / 1000) + "초)");
        sendAll(Protocol.helpState(me.id(), target.id(), Protocol.HELP_OFFER, ""));
    }

    /**
     * HELP_ACCEPT (F). 보낸 사람이 도움받는 사람(target)이어야 한다.
     *   - 매달려 있으면 → 놓음(NONE|놓음)
     *   - 내민 망치가 있으면 → 내 손(x, y+HAMMER_PIVOT_DY)과 상대 망치 머리(최신 STATE) 거리를 본다.
     *     HELP_GRAB_RADIUS + HELP_GRAB_TOLERANCE 이내면 HOLD, 멀면 나에게만 ERROR|HELP_INVALID (OFFER 는 그대로)
     *   - 받은 망치가 없으면 ERROR|HELP_INVALID
     */
    public synchronized void helpAccept(UserService user) {
        RoomPlayer me = find(user);
        if (me == null) {
            return;
        }
        if (help == null || help.target != me) {
            user.sendError(Protocol.ERR_HELP_INVALID, "잡을 망치가 없습니다");
            return;
        }
        if (help.holding) {
            endHelp("놓음");
            return;
        }
        double d = GameRules.handToHeadDistance(me.lastState, help.helper.lastState);
        if (Double.isNaN(d)) {
            user.sendError(Protocol.ERR_HELP_INVALID, "아직 위치 정보가 없습니다");
            return;
        }
        if (!GameRules.canGrab(d)) {
            log(String.format(Locale.ROOT, "%s 이(가) 망치를 잡으려 했지만 멂 (%.2fm)", who(me), d));
            user.sendError(Protocol.ERR_HELP_INVALID,
                    String.format(Locale.ROOT, "망치 머리에 손이 닿지 않습니다 (%.1f m)", d));
            return;
        }
        help.holding = true;
        help.since = now();
        log(String.format(Locale.ROOT, "%s 이(가) 망치를 잡음 (%.2fm) → %s 이(가) 끌어올림, 최대 %d초",
                who(me), d, who(help.helper), GameConfig.HELP_HOLD_MAX_MS / 1000));
        sendAll(Protocol.helpState(help.helper.id(), me.id(), Protocol.HELP_HOLD, ""));
    }

    /** 망치를 내밀 수 있는 조건 (protocol.md 4장). 되면 null, 안 되면 이유. */
    private String helpProblem(RoomPlayer helper, RoomPlayer target) {
        if (phase != Phase.CLIMBING) {
            return "등반 중이 아닙니다";
        }
        if (target == null) {
            return "상대가 없습니다";
        }
        if (mash != null) {
            return "인형에게 붙잡혀 있는 동안은 끌어올릴 수 없습니다";
        }
        if (target.reachedSummit()) {
            return "상대가 이미 정상에 있습니다"; // 정상에 먼저 간 사람이 아래 사람을 끌어올려 주는 건 된다
        }
        return null;
    }

    /**
     * 진행 중인 끌어올리기를 끝내고 둘에게 HELP_STATE|helper|target|NONE|이유. 없으면 아무것도 안 한다.
     * 이유: 거둠, 놓음, 시간 끝, 오래 매달림, 놓침, 인형, 게임오버, 다시 시작, 컷신, 정상, 나감
     */
    private void endHelp(String reason) {
        if (help == null) {
            return;
        }
        Help h = help;
        help = null;
        log("끌어올리기 끝(" + reason + "): " + who(h.helper) + " → " + who(h.target)
                + (h.holding ? " (매달려 있었음)" : " (잡기 전)"));
        sendAll(Protocol.helpState(h.helper.id(), h.target.id(), Protocol.HELP_NONE, reason));
    }

    /** 타이머: 내민 채 HELP_OFFER_MS 가 지나면 "시간 끝", 매달린 채 HELP_HOLD_MAX_MS 가 지나면 "오래 매달림", 벌어지면 "놓침" */
    private void tickHelp(long now) {
        if (help == null) {
            return;
        }
        if (!help.holding && GameRules.helpOfferExpired(help.since, now)) {
            endHelp("시간 끝");
        } else if (help.holding && GameRules.helpHoldTooLong(help.since, now)) {
            endHelp("오래 매달림");
        } else {
            checkHoldBroken();
        }
    }

    /** 매달린 사람 손과 망치 머리가 HELP_HOLD_BREAK_M 넘게 벌어졌으면 "놓침" */
    private void checkHoldBroken() {
        if (help == null || !help.holding) {
            return;
        }
        double d = GameRules.handToHeadDistance(help.target.lastState, help.helper.lastState);
        if (GameRules.holdBroken(d)) {
            log(String.format(Locale.ROOT, "손과 망치 머리가 %.2fm 벌어짐", d));
            endHelp("놓침");
        }
    }

    /** 로그용 "허윤(엄마)" */
    private static String who(RoomPlayer p) {
        return p.role == null ? p.nickname() : p.nickname() + "(" + p.role.label() + ")";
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
    // 서버 타이머 (0.1초마다): 끌어올리기 시간, 박사의 인형·연타 시간·게임오버 화면 시간, 정상·탈출 단계, STATE 로그 요약
    // ==================================================================

    synchronized void tick(long now) {
        if (closed) {
            return;
        }
        logStateSummary(now);
        switch (phase) {
            case CLIMBING -> tickClimbing(now);
            case GAMEOVER -> {
                if (now >= respawnDueAt) { // 게임오버 화면이 끝남 → 둘 다 세이브 포인트에서 다시
                    respawn(respawnCheckpoint);
                    startClimb(now);
                }
            }
            case SUMMIT -> {
                if (summit != null) summit.tick(now); // 둘 다 깨고 잠깐 뒤 DOOR
            }
            case ESCAPE -> {
                if (escape != null) escape.tick(now); // 3D 팀: 추격 등
            }
            default -> {
                // 대기실·컷신에서는 타이머가 멈춘다
            }
        }
    }

    /**
     * 등반 중 한 번의 tick.
     *   1. 정체 시간 확인 (누가 1m 이상 올라갔으면 다시 잼)
     *   (먼저 끌어올리기 시간 끝·벌어짐 확인)
     *   2. 연타 중이면 → 시간 확인, 붙잡은 인형은 잡힌 사람에게 붙어 있고 나머지는 멈춤
     *      인형이 쫓는 중이면 → 인형마다 한 걸음 다가감, 붙잡음·도망 판정
     *      인형이 없으면 → 나올 때인지 판정 (구간이 높을수록 문턱·쉬는 시간이 짧고, 한 번에 여러 마리)
     */
    private void tickClimbing(long now) {
        tickHelp(now);
        RoomPlayer lowest = checkIdle(now);
        if (mash != null) {
            tickMash(now);
        } else if (!dolls.isEmpty()) {
            moveDolls(now);
        } else if (lowest != null) {
            int section = waveSection();
            if (GameRules.dollDue(now, idleSince, lastDollGoneAt, GameRules.dollIdleMs(threatIdleMs, section),
                    GameRules.dollCooldownMs(section))) {
                spawnDolls(section, now);
            }
        }
    }

    /**
     * 정체 시간 확인.
     *   - 정상에 안 간 사람만 본다.
     *   - 그중 한 명이라도 자기 최고 높이를 기준보다 THREAT_PROGRESS_M(1m) 이상 올렸으면 정체 시간을 다시 잰다.
     *
     * @return 인형이 쫓을 사람 = 정상 안 간 사람 중 지금 더 낮은 사람. 위치를 아직 모르면 null
     */
    private RoomPlayer checkIdle(long now) {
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
        if (someoneClimbed) {
            resetThreatTimer(now); // 그러면 이번 tick 에는 dollDue 가 false
        }
        return lowest;
    }

    /** 정체 시간을 지금부터 다시 잰다. 기준 높이도 지금의 최고 높이로. */
    private void resetThreatTimer(long now) {
        idleSince = now;
        for (RoomPlayer p : players) {
            p.threatBaseY = p.bestY;
        }
    }

    /** 인형 무리의 구간 = 정상 안 간 사람 중 더 높이 간 사람의 구간 (누구든 올라가면 그때부터 더 어렵다) */
    private int waveSection() {
        int section = 0;
        for (RoomPlayer p : players) {
            if (!p.reachedSummit()) {
                section = Math.max(section, GameRules.section(p.checkpoint));
            }
        }
        return section;
    }

    /**
     * 박사의 인형 무리 등장 (대개편). 구간에 따라 1·2·2·3마리.
     * 쫓을 사람(정상 전, 위치를 앎)을 낮은 순서로 세우고 GameRules.dollTargets 로 나눈다(2마리 = 한 명씩 따로).
     * 같은 사람의 첫 인형은 그 사람 아래 8m, 두 번째는 위쪽 비스듬히(GameRules.dollSpawnAt) 나타난다.
     * 종류는 넷 중 무작위(바로 앞 것과 다르게), 빠르기·필요 연타 수는 쫓는 사람의 구간으로 정한다.
     */
    private void spawnDolls(int section, long now) {
        List<RoomPlayer> chasable = new ArrayList<>();
        for (RoomPlayer p : players) {
            if (!p.reachedSummit() && p.lastState != null) {
                chasable.add(p);
            }
        }
        if (chasable.isEmpty()) {
            return;
        }
        chasable.sort((a, b) -> Double.compare(a.lastState.y(), b.lastState.y()));
        int[] targets = GameRules.dollTargets(GameRules.dollCount(section), chasable.size());
        int[] nthOnTarget = new int[chasable.size()];
        StringBuilder names = new StringBuilder();
        for (int t : targets) {
            RoomPlayer target = chasable.get(t);
            double[] at = GameRules.dollSpawnAt(target.lastState.x(), target.lastState.y(), nthOnTarget[t]++);
            lastDollKind = GameRules.pickDollKind(lastDollKind, dollRandom);
            int dollSection = GameRules.section(target.checkpoint);
            Doll d = new Doll(nextDollId++, dollSection, lastDollKind, target, at[0], at[1], now);
            dolls.add(d);
            names.append(String.format(Locale.ROOT, " %d(%s→%s, %.1fm/s)", d.id, d.kind, target.nickname(), d.speed));
        }
        log(String.format(Locale.ROOT, "박사의 인형 %d마리 등장! 구간 %d, %d초 동안 아무도 못 올라감:%s",
                dolls.size(), section, (now - idleSince) / 1000, names));
        for (Doll d : dolls) {
            sendAll(dollMessage(d));
        }
    }

    /**
     * 인형마다 한 걸음 움직이고 위치·상태(DOLL)를 둘에게 보낸다. 쫓는 사람 위치 = 그 사람의 최신 STATE 몸 기준점.
     *   - CHASE : 똑바로 다가감. DOLL_CATCH_RADIUS(0.9m) 안이면 붙잡음, DOLL_LUNGE_RANGE_M(2.6m) 안이면 멈춰 떨며 그 자리를 노림(WINDUP),
     *             DOLL_GIVE_UP_M(14m) 넘게 멀어졌으면 물러감 → DOLL_GONE|id|ESCAPED
     *   - WINDUP: 제자리. 그사이 몸이 닿으면 붙잡음. DOLL_WINDUP_MS 가 지나면 덤벼듦(LUNGE)
     *   - LUNGE : 노린 자리를 지나 더 곧게 감. 0.1초 동안 지나간 선분이 몸에서 0.9m 안이면 붙잡음,
     *             끝까지 못 잡으면 빗나감 → 물러감 DOLL_GONE|id|ESCAPED|DODGED (연타 없음)
     * 붙잡으면 MASH_START (그 tick 은 거기서 멈춤). 모두 사라지면 그때부터 쉬는 시간.
     */
    private void moveDolls(long now) {
        for (java.util.Iterator<Doll> it = dolls.iterator(); it.hasNext(); ) {
            Doll d = it.next();
            PlayerState s = d.target.lastState;
            if (s == null) {
                continue; // 위치를 모름 (RESPAWN 직후라면 인형은 이미 없어서 보통은 안 생김)
            }
            boolean caught = false;
            boolean dodged = false;
            switch (d.mode) {
                case CHASE -> {
                    double left = d.chase(s.x(), s.y(), now);
                    if (left <= GameConfig.DOLL_CATCH_RADIUS) {
                        caught = true;
                    } else if (left <= GameConfig.DOLL_LUNGE_RANGE_M) {
                        d.startWindup(s.x(), s.y(), now);
                    } else if (left > GameConfig.DOLL_GIVE_UP_M) {
                        log(d.target.nickname() + " 이(가) 인형 " + d.id + " 에게서 도망침");
                        sendAllQuiet(dollMessage(d)); // 마지막 위치 → 물러감
                        sendAll(Protocol.dollGone(d.id, Protocol.GONE_ESCAPED));
                        it.remove();
                        continue;
                    }
                }
                case WINDUP -> {
                    d.holdAt(d.x, d.y, now);
                    if (Math.hypot(s.x() - d.x, s.y() - d.y) <= GameConfig.DOLL_CATCH_RADIUS) {
                        caught = true;
                    } else if (now >= d.windupEndsAt) {
                        d.startLunge(now);
                    }
                }
                case LUNGE -> {
                    double ax = d.x, ay = d.y;
                    boolean end = d.lungeStep(now);
                    if (Doll.segmentDistance(ax, ay, d.x, d.y, s.x(), s.y()) <= GameConfig.DOLL_CATCH_RADIUS) {
                        caught = true;
                    } else if (end) {
                        dodged = true;
                    }
                }
            }
            if (dodged) {
                log(d.target.nickname() + " 이(가) 덤벼든 인형 " + d.id + " 을(를) 피함 → 물러감");
                sendAll(Protocol.dollDodged(d.id));
                it.remove();
                continue;
            }
            sendAllQuiet(dollMessage(d)); // 초당 10번이라 로그는 남기지 않는다
            if (caught) {
                startMash(d, now);
                return;
            }
        }
        if (dolls.isEmpty()) {
            lastDollGoneAt = now;
        }
    }

    /** 연타 중 tick: 시간이 다 됐으면 실패. 아니면 붙잡은 인형은 잡힌 사람에게 붙이고, 나머지는 제자리에서 기다린다 */
    private void tickMash(long now) {
        if (!mash.open && now >= mash.startedAt) {
            mash.open = true; // 점프스케어 끝 → 이제부터 연타를 센다
        }
        if (mash.timeUp(now)) {
            mashFailed(now);
            return;
        }
        for (Doll d : dolls) {
            if (d == catcher) {
                PlayerState s = d.target.lastState;
                if (s != null) {
                    d.holdAt(s.x(), s.y(), now);
                }
            } else {
                d.holdAt(d.x, d.y, now); // 멈춤
            }
            sendAllQuiet(dollMessage(d));
        }
    }

    /** 인형을 모두 없앤다: 인형마다 DOLL_GONE|id|이유 를 둘에게, 연타도 끝, 이때부터 쉬는 시간. 없으면 아무것도 안 함 */
    private void removeDolls(String reason, long now) {
        if (dolls.isEmpty()) {
            return;
        }
        for (Doll d : dolls) {
            sendAll(Protocol.dollGone(d.id, reason));
        }
        dolls.clear();
        catcher = null;
        mash = null;
        lastDollGoneAt = now;
    }

    /** 정상에 닿은 사람(me)을 쫓던 인형은 물러간다 (DOLL_GONE|id|ESCAPED). 모두 사라지면 쉬는 시간 */
    private void dollsGiveUpOn(RoomPlayer me, long now) {
        boolean removed = false;
        for (java.util.Iterator<Doll> it = dolls.iterator(); it.hasNext(); ) {
            Doll d = it.next();
            if (d.target == me) {
                sendAll(Protocol.dollGone(d.id, Protocol.GONE_ESCAPED));
                it.remove();
                removed = true;
            }
        }
        if (removed && dolls.isEmpty()) {
            lastDollGoneAt = now;
        }
    }

    /** DOLL|id|종류|x|y|쫓는사람|상태 */
    private String dollMessage(Doll d) {
        return Protocol.doll(d.id, d.kind, d.x, d.y, d.target.id(), d.modeWire());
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
        sendAllQuiet(message);
    }

    /** sendAll 과 같지만 로그를 남기지 않는다 (초당 여러 번 나가는 DOLL 위치·MASH_PROGRESS 용) */
    private void sendAllQuiet(String message) {
        for (RoomPlayer p : players) {
            p.user.send(message);
        }
    }

    /** 보낸 사람(playerId)을 뺀 모두에게 (탈출 단계의 FSTATE 중계 등) */
    private void sendToOthers(int playerId, String message) {
        for (RoomPlayer p : players) {
            if (p.id() != playerId) p.user.send(message);
        }
    }

    private RoomPlayer findById(int playerId) {
        for (RoomPlayer p : players) {
            if (p.id() == playerId) return p;
        }
        return null;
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
