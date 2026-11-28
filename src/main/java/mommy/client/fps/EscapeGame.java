package mommy.client.fps;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/**
 * 3D 탈출 단계의 내 쪽 게임 상태 (JavaFX 를 모른다 → 화면 없이 테스트할 수 있다).
 *
 *   내 몸   : 위치·시선, WASD·Shift 로 걷고 달림, 벽·소품 충돌·계단 (FpsPhysics)
 *   서버 값 : 열쇠 자리·든 사람, 출구 문 열림, 추격자(FDOLL) 위치, 잡힘(ESCAPE_CAUGHT)
 *   상대    : 보간된 FSTATE 를 주는 함수 (네트워크가 준다), 이름·역할
 *   E 키    : 가까운 것에 따라 열쇠 줍기(KEY_PICK) / 문 열기(DOOR_OPEN) / "잠겨 있다" 안내
 *
 * 스레드
 *   - update()·몸은 JavaFX 스레드(화면 타이머)만 만진다.
 *   - 키·마우스(EDT)는 volatile 값과 쌓아 둔 시선 변화로 넘어오고, 서버 값(EDT)도 volatile 로 넘어온다.
 *   - localState() 는 네트워크 송신 스레드가 초당 30번 읽는다 → 프레임마다 새 FpsState 로 바꿔 끼운다.
 *
 * 담당: 허윤(조작·동기화)
 */
public class EscapeGame {

    /** 서버로 보낼 요청 (컨트롤러가 네트워크로 잇는다). FX 스레드에서 불린다 */
    public interface Listener {
        void keyPickRequested();

        void doorOpenRequested();
    }

    /** 추격자 하나 (서버 FDOLL). 목표 값은 EDT 가, 보이는 값은 FX 스레드가 쓴다 */
    public static final class Chaser {
        public final int id;
        public volatile String kind;
        volatile double tx, tz, tyaw;
        volatile long updatedNanos;
        /** 화면용 (FX 스레드만) */
        public double x, y, z, yaw;
        boolean placed;
        int level;

        Chaser(int id, String kind) {
            this.id = id;
            this.kind = kind;
        }

        public boolean isDoctor() {
            return Protocol.FDOLL_DOCTOR.equals(kind);
        }
    }

    private final EscapeMap map = EscapeMap.get();
    private volatile Listener listener;
    private volatile Consumer<String> noticeSink = s -> { };
    private volatile SoundSink sound = (n, s) -> { };

    /** 조작 소리 (UI 의 playGameSound 로 이어진다) */
    public interface SoundSink {
        void play(String name, double strength);
    }

    // ---- 나·상대 (EDT 가 start 에서 정함) ----
    private volatile int myId;
    private volatile Role myRole = Role.MOM;
    private volatile String myName = "나";
    private volatile Role oppRole = Role.DAD;
    private volatile String oppName = "상대";
    private volatile Supplier<FpsState> opponentSource = () -> null;

    // ---- 서버 값 ----
    private volatile boolean active;
    private volatile int keySpot = -1;
    private volatile int keyHolder;
    private volatile boolean exitOpen;
    private volatile long keyPickedNanos = -1;
    private volatile long caughtNanos = -1;
    private volatile String caughtKind = "RABBIT";
    private volatile int caughtPlayer;
    private final Map<Integer, Chaser> chasers = new ConcurrentHashMap<>();
    private volatile double startX = EscapeMap.START_X, startZ = EscapeMap.START_Z;

    // ---- 입력 (EDT → FX) ----
    private volatile boolean fwd, back, left, right, run;
    private double lookYaw, lookPitch; // 쌓인 시선 변화 (synchronized)
    private final AtomicBoolean interact = new AtomicBoolean();
    private final AtomicBoolean goToStart = new AtomicBoolean();

    // ---- 내 몸 (FX 스레드) ----
    private final FpsPhysics.Body body = new FpsPhysics.Body(EscapeMap.START_X, 0, EscapeMap.START_Z);
    private double yaw, pitch;
    private double vx, vz;
    private double stepDistance, bobPhase;
    private boolean wasOutside;
    private volatile FpsState snapshot = new FpsState(EscapeMap.START_X, 0, EscapeMap.START_Z, 0, 0);
    private volatile String prompt;
    private volatile double moveSpeedNow;

    public void setListener(Listener l) {
        this.listener = l;
    }

    /** 화면 알림을 받을 곳 (EscapeView 가 단다) */
    public void setNoticeSink(Consumer<String> sink) {
        this.noticeSink = sink != null ? sink : s -> { };
    }

    public void setSoundSink(SoundSink s) {
        this.sound = s != null ? s : (n, st) -> { };
    }

    // ==================================================================
    // 서버 이벤트 (EDT)
    // ==================================================================

    /** ESCAPE_START: 시작 자리(역할마다 좌우로 비켜 섬)에 서고 상태를 비운다 */
    public void start(int myId, Role myRole, String myName, Role oppRole, String oppName, Supplier<FpsState> opponentSource,
                      int keySpot, double startX, double startZ) {
        this.myId = myId;
        this.myRole = myRole != null ? myRole : Role.MOM;
        this.myName = myName;
        this.oppRole = oppRole != null ? oppRole : this.myRole.other();
        this.oppName = oppName;
        this.opponentSource = opponentSource != null ? opponentSource : () -> null;
        this.keySpot = keySpot;
        this.startX = startX;
        this.startZ = startZ;
        keyHolder = 0;
        exitOpen = false;
        keyPickedNanos = -1;
        caughtNanos = -1;
        chasers.clear();
        goToStart.set(true);
        active = true;
        double[] p = startPosition(this.myRole);
        snapshot = new FpsState(p[0], 0, p[1], EscapeMap.START_YAW, 0);
    }

    /** 단계 끝 (컷신으로 넘어감, 게임 끝) */
    public void stop() {
        active = false;
        fwd = back = left = right = run = false;
    }

    public boolean isActive() {
        return active;
    }

    /** KEY_STATE: 열쇠를 든 사람 (0 = 제자리) */
    public void setKeyHolder(int holder) {
        int before = keyHolder;
        keyHolder = holder;
        if (before == 0 && holder != 0 && keyPickedNanos < 0) keyPickedNanos = System.nanoTime(); // 광란 연출 시작
        if (holder == 0) keyPickedNanos = -1;
    }

    /** EXIT_STATE */
    public void setExitOpen(boolean open) {
        exitOpen = open;
    }

    /** FDOLL: 추격자 위치 (kind 가 GONE 이면 치움) */
    public void updateChaser(int id, String kind, double x, double z, double yaw) {
        if (EscapeRules.FDOLL_GONE.equals(kind)) {
            chasers.remove(id);
            return;
        }
        Chaser c = chasers.computeIfAbsent(id, k -> new Chaser(id, kind));
        c.kind = kind;
        c.tx = x;
        c.tz = z;
        c.tyaw = yaw;
        c.updatedNanos = System.nanoTime();
    }

    /** ESCAPE_CAUGHT: 점프스케어 뒤 둘 다 시작 자리로 (열쇠·문은 서버가 KEY_STATE·EXIT_STATE 로 따로 알려 줌) */
    public void caught(int playerId) {
        Chaser nearest = null;
        double best = Double.MAX_VALUE;
        FpsState who = playerId == myId ? snapshot : opponentSource.get();
        for (Chaser c : chasers.values()) {
            if (who == null) break;
            double d = Math.hypot(c.tx - who.x(), c.tz - who.z());
            if (d < best) {
                best = d;
                nearest = c;
            }
        }
        caughtKind = nearest != null ? nearest.kind : "RABBIT";
        caughtPlayer = playerId;
        caughtNanos = System.nanoTime();
        goToStart.set(true);
        fwd = back = left = right = run = false;
    }

    // ==================================================================
    // 입력 (EDT)
    // ==================================================================

    public void setMoveKeys(boolean forward, boolean backward, boolean strafeLeft, boolean strafeRight, boolean running) {
        fwd = forward;
        back = backward;
        left = strafeLeft;
        right = strafeRight;
        run = running;
    }

    /** 마우스로 돌린 만큼 (도). 다음 프레임에 한꺼번에 적용 */
    public synchronized void addLook(double dyaw, double dpitch) {
        lookYaw += dyaw;
        lookPitch += dpitch;
    }

    private synchronized double[] takeLook() {
        double[] d = {lookYaw, lookPitch};
        lookYaw = 0;
        lookPitch = 0;
        return d;
    }

    /** E 키 */
    public void requestInteract() {
        interact.set(true);
    }

    // ==================================================================
    // 한 프레임 (FX 스레드)
    // ==================================================================

    /**
     * @param dt  지난 프레임부터 흐른 시간 (초)
     * @param now System.nanoTime()
     */
    public void update(double dt, long now) {
        dt = Math.max(0, Math.min(0.1, dt));
        if (goToStart.getAndSet(false)) {
            double[] p = startPosition(myRole);
            body.x = p[0];
            body.z = p[1];
            body.y = 0;
            yaw = EscapeMap.START_YAW;
            pitch = 0;
            vx = vz = 0;
            wasOutside = false;
        }
        double[] look = takeLook();
        boolean frozen = isScaring(now);
        if (!frozen) {
            yaw = FpsState.wrapDegrees(yaw + look[0]);
            pitch = Math.max(-EscapeRules.PITCH_LIMIT, Math.min(EscapeRules.PITCH_LIMIT, pitch + look[1]));
        }

        // 걷기: 입력 방향 → 목표 속도, 부드럽게 따라감 (가속 12/s)
        double ix = 0, iz = 0;
        if (active && !frozen) {
            double fx = Math.sin(Math.toRadians(yaw)), fz = -Math.cos(Math.toRadians(yaw)); // 앞
            double rx = Math.cos(Math.toRadians(yaw)), rz = Math.sin(Math.toRadians(yaw));  // 오른쪽
            if (fwd) { ix += fx; iz += fz; }
            if (back) { ix -= fx; iz -= fz; }
            if (right) { ix += rx; iz += rz; }
            if (left) { ix -= rx; iz -= rz; }
        }
        double len = Math.hypot(ix, iz);
        double speed = run && fwd ? EscapeRules.RUN_SPEED : EscapeRules.WALK_SPEED;
        double tvx = len > 1e-6 ? ix / len * speed : 0, tvz = len > 1e-6 ? iz / len * speed : 0;
        double k = Math.min(1, (len > 1e-6 ? 12 : 16) * dt);
        vx += (tvx - vx) * k;
        vz += (tvz - vz) * k;
        double bx = body.x, bz = body.z;
        FpsPhysics.move(map, body, vx * dt, vz * dt, exitOpen);
        double moved = Math.hypot(body.x - bx, body.z - bz);
        moveSpeedNow = dt > 0 ? moved / dt : 0;
        bobPhase += moved * 2.2;
        stepDistance += moved;
        double stride = run ? 0.95 : 0.75;
        if (stepDistance > stride) {
            stepDistance = 0;
            sound.play(stepSound(), run ? 0.35 : 0.2);
        }

        updateChasers(dt, now);
        updatePrompt();
        if (interact.getAndSet(false) && active && !frozen) interact();

        boolean outside = exitOpen && EscapeMap.inExitZone(body.x, body.y, body.z);
        if (outside && !wasOutside) noticeSink.accept("밖으로 나왔다! " + oppName + "을(를) 기다린다…");
        wasOutside = outside;

        snapshot = new FpsState(body.x, body.y, body.z, yaw, pitch);
    }

    private String stepSound() {
        EscapeMap.Zone zone = map.zoneAt(body.x, body.y, body.z);
        return switch (zone) {
            case OFFICE, DOLLROOM, STAIR -> "hit_wood";
            case FREEZER, BOILER -> "hit_metal";
            default -> "hit_rock";
        };
    }

    /** 추격자 보이는 위치: 받은 위치를 부드럽게 따라가고, 높이는 직전 층에서 이어 간다 */
    private void updateChasers(double dt, long now) {
        List<Integer> stale = new ArrayList<>();
        for (Chaser c : chasers.values()) {
            if (now - c.updatedNanos > 2_000_000_000L) { // 2초 동안 소식이 없으면 치움
                stale.add(c.id);
                continue;
            }
            double jump = Math.hypot(c.tx - c.x, c.tz - c.z);
            if (!c.placed || jump > 3.0) {
                EscapeMap.ChaserSpawn sp = map.chaserSpawn(c.id);
                int level = c.placed ? c.level : (sp != null ? sp.level() : EscapeMap.F1);
                if (c.placed && jump > 3.0) level = guessLevel(c.tx, c.tz, level);
                c.x = c.tx;
                c.z = c.tz;
                c.yaw = c.tyaw;
                c.y = map.floorAt(level, c.x, c.z);
                c.level = level;
                c.placed = true;
                continue;
            }
            double a = Math.min(1, dt * 12);
            c.x += (c.tx - c.x) * a;
            c.z += (c.tz - c.z) * a;
            c.yaw = FpsState.wrapDegrees(c.yaw + FpsState.wrapDegrees(c.tyaw - c.yaw) * Math.min(1, dt * (c.isDoctor() ? 25 : 10)));
            c.y = map.floorAt(c.level, c.x, c.z);
            c.level = EscapeMap.levelOf(c.y);
        }
        for (int id : stale) chasers.remove(id);
    }

    /** 순간 이동한 추격자의 층: 그 자리가 한 층에만 열려 있으면 그 층, 둘 다면 원래 층 */
    private int guessLevel(double x, double z, int fallback) {
        int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
        boolean f1 = map.walkable(EscapeMap.F1, cx, cz, true), b1 = map.walkable(EscapeMap.B1, cx, cz, true);
        if (f1 && !b1) return EscapeMap.F1;
        if (b1 && !f1) return EscapeMap.B1;
        return fallback;
    }

    private void updatePrompt() {
        String p = null;
        if (!active) {
            prompt = null;
            return;
        }
        EscapeMap.KeySpot k = map.keySpot(keySpot);
        if (keyHolder == 0 && k != null && nearKey(k, EscapeRules.KEY_PROMPT_RADIUS)) {
            p = "E  열쇠 줍기";
        } else if (nearDoor(EscapeRules.DOOR_PROMPT_RADIUS) && !exitOpen) {
            if (keyHolder == myId && myId != 0) p = "E  출구 문 열기";
            else if (keyHolder != 0) p = "잠겨 있다 — 열쇠는 " + oppName + "에게 있다";
            else p = "잠겨 있다. 열쇠를 찾아야 한다";
        } else if (nearFrontDoor()) {
            p = "정문은 밖에서 사슬로 잠겼다";
        }
        prompt = p;
    }

    private void interact() {
        EscapeMap.KeySpot k = map.keySpot(keySpot);
        Listener l = listener;
        if (keyHolder == 0 && k != null && nearKey(k, EscapeRules.KEY_PROMPT_RADIUS)) {
            if (l != null) l.keyPickRequested();
            return;
        }
        if (nearDoor(EscapeRules.DOOR_PROMPT_RADIUS) && !exitOpen) {
            if (keyHolder == myId && myId != 0) {
                if (l != null) l.doorOpenRequested();
            } else {
                sound.play("hit_metal", 0.5);
                noticeSink.accept(keyHolder != 0 ? "열쇠는 " + oppName + "이(가) 가지고 있다" : "문이 잠겨 있다. 열쇠가 필요하다");
            }
            return;
        }
        if (nearFrontDoor()) {
            sound.play("hit_wood", 0.6);
            noticeSink.accept("정문은 꿈쩍도 하지 않는다…");
        }
    }

    private boolean nearKey(EscapeMap.KeySpot k, double r) {
        return Math.hypot(body.x - k.x(), body.z - k.z()) <= r && Math.abs(body.y - k.y()) <= EscapeRules.SAME_FLOOR_DY;
    }

    private boolean nearDoor(double r) {
        return EscapeMap.levelOf(body.y) == EscapeMap.F1 && Math.hypot(body.x - EscapeMap.doorX(), body.z - EscapeMap.doorZ()) <= r;
    }

    private boolean nearFrontDoor() {
        return EscapeMap.levelOf(body.y) == EscapeMap.F1 && Math.hypot(body.x - 10.0, body.z - 29.0) <= 1.6;
    }

    /** 역할마다 시작 자리 (엄마 왼쪽, 아빠 오른쪽) {x, z} */
    double[] startPosition(Role role) {
        double off = role == Role.DAD ? EscapeRules.START_SIDE_OFFSET : -EscapeRules.START_SIDE_OFFSET;
        return new double[]{startX + off, startZ};
    }

    // ==================================================================
    // 읽기 (어느 스레드든)
    // ==================================================================

    /** 서버로 보낼 내 상태 (네트워크 송신 스레드가 초당 30번). 단계가 아니면 null */
    public FpsState localState() {
        return active ? snapshot : null;
    }

    public FpsState me() {
        return snapshot;
    }

    /** 상대 (보간됨). 아직 없으면 null */
    public FpsState opponent() {
        return opponentSource.get();
    }

    public String prompt() {
        return prompt;
    }

    public int myId() {
        return myId;
    }

    public Role myRole() {
        return myRole;
    }

    public String myName() {
        return myName;
    }

    public Role opponentRole() {
        return oppRole;
    }

    public String opponentName() {
        return oppName;
    }

    public int keySpot() {
        return keySpot;
    }

    public int keyHolder() {
        return keyHolder;
    }

    public boolean iHoldKey() {
        return keyHolder != 0 && keyHolder == myId;
    }

    public boolean isExitOpen() {
        return exitOpen;
    }

    public Collection<Chaser> chasers() {
        return chasers.values();
    }

    /** 열쇠를 집은 뒤 광란 연출 시작 시각 (nanoTime, 없으면 -1) */
    public long keyPickedNanos() {
        return keyPickedNanos;
    }

    /** 잡힌 점프스케어 중인지 */
    public boolean isScaring(long now) {
        long c = caughtNanos;
        return c >= 0 && now - c < EscapeRules.CAUGHT_SCARE_MS * 1_000_000L;
    }

    public long caughtNanos() {
        return caughtNanos;
    }

    public String caughtKind() {
        return caughtKind;
    }

    public boolean caughtWasMe() {
        return caughtPlayer == myId;
    }

    /** 머리 흔들림 (m, 걸을 때 아주 조금 — 멀미 나지 않게) */
    public double headBob() {
        return Math.sin(bobPhase) * 0.022 * Math.min(1, moveSpeedNow / EscapeRules.WALK_SPEED);
    }

    public double speedNow() {
        return moveSpeedNow;
    }

    /** 밖(출구 구역)에 나왔는지 */
    public boolean isOutside() {
        FpsState s = snapshot;
        return exitOpen && EscapeMap.inExitZone(s.x(), s.y(), s.z());
    }

    // ---- 테스트·개발용 ----

    /** 몸을 바로 옮긴다 (개발용 순간이동). FX 스레드 */
    void teleport(double x, double y, double z, double yawDeg, double pitchDeg) {
        body.x = x;
        body.y = y;
        body.z = z;
        yaw = yawDeg;
        pitch = pitchDeg;
        vx = vz = 0;
        snapshot = new FpsState(x, y, z, yaw, pitch);
    }
}
