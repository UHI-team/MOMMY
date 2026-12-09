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
 *   내 몸   : 위치·시선, WASD·Shift 로 걷고 달림, Space 점프, 벽·소품 충돌·계단 (FpsPhysics)
 *   소리    : 바닥 재질별 발소리(걷기·달리기는 크기·간격으로)·착지음, 상대 발소리는 거리·방향에 따라 (FpsSounds)
 *   좌클릭  : 팔 휘두르기 (0.3초 간격). 앞 1.5 m 안 소품·벽에 맞으면 그 재질 타격음, 상대에게 FSWING 으로 알림
 *   숨      : Shift 로 오래 달리면 숨이 차서(STAMINA_SECONDS) 한동안 못 달린다 — 헐떡이는 소리
 *   서버 값 : 열쇠 둘(1층·지하)의 자리·든 사람·자물쇠에 꽂힘, 출구 문 열림, 추격자(FDOLL) 위치, 잡힘(ESCAPE_CAUGHT)
 *   추격자  : 10Hz 로 오는 위치를 120ms 늦춰 보간(FpsInterpolator)해 부드럽게. 거리·벽에 따라 발소리·웃음소리,
 *             가장 가까운 위협(거리·보이는지)을 화면에 넘긴다 (심장 박동·시야 좁아짐·손전등 지직)
 *   상대    : 보간된 FSTATE 를 주는 함수 (네트워크가 준다), 이름·역할
 *   E 키    : 가까운 것에 따라 열쇠 줍기(KEY_PICK|i) / 자물쇠에 열쇠 꽂기(DOOR_OPEN) / "잠겨 있다" 안내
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

        /** E: 그 열쇠 줍기 (KEY_PICK|i) */
        default void keyPickRequested(int keyIndex) {
            keyPickRequested();
        }

        void doorOpenRequested();

        /** 팔을 휘둘렀다: FSWING|분류|x|y|z (분류 none = 아무것도 안 맞음) */
        default void swingRequested(String kind, double x, double y, double z) {
        }
    }

    /** 휘두르기 한 번 (화면이 팔 몸짓·흔들림·타격음에 쓴다). hit 이 null 이면 헛손질 */
    public record Swing(long nanos, FpsRaycast.Hit hit) {
    }

    /** 상대가 휘두름 (FSWING 중계, 화면이 소리·상대 팔 몸짓에 쓴다) */
    public record RemoteSwing(int playerId, String kind, double x, double y, double z) {
    }

    /** 추격자 하나 (서버 FDOLL). 목표 값은 EDT 가, 보이는 값은 FX 스레드가 쓴다 */
    public static final class Chaser {
        /** 추격자 위치를 이만큼 늦춰 그린다 (ms). 서버가 초당 10번 보내므로 두 샘플 사이를 늘 보간할 수 있게 */
        static final long CHASER_DELAY_MS = 120;
        public final int id;
        public volatile String kind;
        volatile double tx, tz, tyaw;
        volatile long updatedNanos;
        /** 받은 위치 (EDT add, FX sample) */
        final FpsInterpolator track = new FpsInterpolator(CHASER_DELAY_MS);
        /** 화면용 (FX 스레드만) */
        public double x, y, z, yaw;
        /** 화면용 빠르기 (m/s, FX 스레드) */
        public double speed;
        boolean placed;
        int level;
        /** 발소리용 걸은 거리, 웃음·가위 소리 다음 시각 (FX 스레드) */
        double stepAcc;
        long nextVoiceNanos;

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
    private volatile SoundSink sound = (n, s, v, p) -> { };

    /** 조작 소리 (UI 의 SoundManager.playGame 으로 이어진다) */
    public interface SoundSink {
        /**
         * @param strength 세기 0~1 (클수록 크고 또렷하게)
         * @param volume   거리에 따른 크기 0~1 (1 = 바로 곁)
         * @param pan      좌우 -1 ~ 1
         */
        void play(String name, double strength, double volume, double pan);

        default void play(String name, double strength) {
            play(name, strength, 1, 0);
        }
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
    /** 열쇠마다 자리 (-1 = 이 판에 없는 열쇠) */
    private final java.util.concurrent.atomic.AtomicIntegerArray keySpots = new java.util.concurrent.atomic.AtomicIntegerArray(EscapeRules.KEY_COUNT);
    /** 열쇠마다 든 사람 (0 제자리, 양수 playerId, KEY_IN_DOOR 꽂힘) */
    private final java.util.concurrent.atomic.AtomicIntegerArray keyHolders = new java.util.concurrent.atomic.AtomicIntegerArray(EscapeRules.KEY_COUNT);
    private volatile boolean exitOpen;
    /** 건물이 한 단계 더 깨어난 시각 (열쇠가 하나 더 나옴, nanoTime) */
    private volatile long keyPickedNanos = -1;
    /** 그때 나와 있던 열쇠 수 (1 = 깨어남, 2 = 광란) */
    private volatile int alarmStage;
    /** 지금까지 나왔던 열쇠 수의 최댓값 (잡혀서 제자리로 돌아가도 연출이 되풀이되지 않게, 단 0 이 되면 비움) */
    private int alarmMax;
    /** 자물쇠에 열쇠를 꽂은 시각 (nanoTime, 화면 연출) */
    private volatile long keyInsertNanos = -1;
    /** 놓인 열쇠가 다른 자리로 옮겨진 마지막 시각 (KEY_MOVE, 화면 알림·소리용) */
    private volatile long keyMovedNanos = -1;
    private volatile long caughtNanos = -1;
    private volatile String caughtKind = "RABBIT";
    private volatile int caughtPlayer;
    private final Map<Integer, Chaser> chasers = new ConcurrentHashMap<>();
    private volatile double startX = EscapeMap.START_X, startZ = EscapeMap.START_Z;

    // ---- 입력 (EDT → FX) ----
    private volatile boolean fwd, back, left, right, run;
    // ---- 숨 (FX 스레드) ----
    private double stamina = 1;
    private boolean winded;
    private double breathAcc;
    // ---- 가장 가까운 위협 (FX 스레드가 쓰고 화면이 읽는다) ----
    private volatile double threatDist = Double.MAX_VALUE;
    private volatile boolean threatSeen;
    private volatile String threatKind = "";
    private double lookYaw, lookPitch; // 쌓인 시선 변화 (synchronized)
    /** 아직 화면에 안 넣은 시선 변화 (FX 스레드). 마우스 이벤트가 프레임마다 고르게 오지 않아도 부드럽게 나눠 넣는다 */
    private double lookPendYaw, lookPendPitch;
    /** 시선 고르게 펴기 시간 상수 (초). 60fps 한 프레임에 75% 를 넣고 나머지는 다음 프레임에 (지연은 거의 없다) */
    static final double LOOK_SMOOTH_S = 0.012;
    private final AtomicBoolean interact = new AtomicBoolean();
    private final AtomicBoolean goToStart = new AtomicBoolean();
    private final AtomicBoolean jumpRequest = new AtomicBoolean();
    private final AtomicBoolean swingRequest = new AtomicBoolean();
    private final java.util.concurrent.ConcurrentLinkedQueue<RemoteSwing> remoteSwings = new java.util.concurrent.ConcurrentLinkedQueue<>();

    // ---- 내 몸 (FX 스레드) ----
    private final FpsPhysics.Body body = new FpsPhysics.Body(EscapeMap.START_X, 0, EscapeMap.START_Z);
    private double yaw, pitch;
    private double vx, vz;
    private double stepDistance, bobPhase;
    private boolean wasOutside;
    private volatile FpsState snapshot = new FpsState(EscapeMap.START_X, 0, EscapeMap.START_Z, 0, 0);
    private volatile String prompt;
    private volatile double moveSpeedNow;
    /** 마지막 휘두르기 (FX 스레드가 쓰고 화면이 읽는다) */
    private volatile Swing lastSwing;
    /** 마지막 착지 시각(nanoTime)과 그때 떨어지던 빠르기 (화면 출렁임) */
    private volatile long landNanos = -1;
    private volatile double landSpeed;
    private volatile boolean onGround = true;
    /** 상대 발소리: 지난 위치, 걸은 거리, 공중이었는지 */
    private double oppLastX = Double.NaN, oppLastZ, oppStepDistance;
    private boolean oppAirborne;
    /** 화면이 꺼내 가는 상대 휘두르기 (FX 스레드) */
    private final List<RemoteSwing> pendingRemoteSwings = new ArrayList<>();
    /** 조금 뒤에 낼 소리 (주먹이 닿는 순간의 타격음). FX 스레드 */
    private final List<Object[]> delayedSounds = new ArrayList<>();

    public void setListener(Listener l) {
        this.listener = l;
    }

    /** 화면 알림을 받을 곳 (EscapeView 가 단다) */
    public void setNoticeSink(Consumer<String> sink) {
        this.noticeSink = sink != null ? sink : s -> { };
    }

    public void setSoundSink(SoundSink s) {
        this.sound = s != null ? s : (n, st, v, p) -> { };
    }

    // ==================================================================
    // 서버 이벤트 (EDT)
    // ==================================================================

    /** ESCAPE_START: 시작 자리(역할마다 좌우로 비켜 섬)에 서고 상태를 비운다 */
    public void start(int myId, Role myRole, String myName, Role oppRole, String oppName, Supplier<FpsState> opponentSource,
                      int keySpot, double startX, double startZ) {
        start(myId, myRole, myName, oppRole, oppName, opponentSource, keySpot, startX, startZ, -1);
    }

    /** ESCAPE_START (열쇠 둘). keySpot1 이 -1 이면 열쇠 하나짜리 */
    public void start(int myId, Role myRole, String myName, Role oppRole, String oppName, Supplier<FpsState> opponentSource,
                      int keySpot, double startX, double startZ, int keySpot1) {
        this.myId = myId;
        this.myRole = myRole != null ? myRole : Role.MOM;
        this.myName = myName;
        this.oppRole = oppRole != null ? oppRole : this.myRole.other();
        this.oppName = oppName;
        this.opponentSource = opponentSource != null ? opponentSource : () -> null;
        keySpots.set(0, keySpot);
        for (int i = 1; i < keySpots.length(); i++) keySpots.set(i, i == 1 ? keySpot1 : -1);
        for (int i = 0; i < keyHolders.length(); i++) keyHolders.set(i, 0);
        this.startX = startX;
        this.startZ = startZ;
        exitOpen = false;
        keyPickedNanos = -1;
        alarmStage = 0;
        alarmMax = 0;
        keyInsertNanos = -1;
        keyMovedNanos = -1;
        stamina = 1;
        winded = false;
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
        jumpRequest.set(false);
        swingRequest.set(false);
        remoteSwings.clear();
    }

    public boolean isActive() {
        return active;
    }

    /** KEY_STATE (0번 열쇠, 예전 형식) */
    public void setKeyHolder(int holder) {
        setKeyState(holder, 0);
    }

    /** KEY_MOVE|열쇠번호|새자리: 놓인 열쇠가 같은 층의 다른 자리로 옮겨짐 */
    public void setKeySpot(int index, int spot) {
        if (index < 0 || index >= keySpots.length() || EscapeMap.get().keySpot(spot) == null) return;
        if (keySpots.getAndSet(index, spot) != spot && keyHolders.get(index) == 0) keyMovedNanos = System.nanoTime();
    }

    /** KEY_STATE|든사람|열쇠번호: 0 제자리, 양수 든 사람, KEY_IN_DOOR 자물쇠에 꽂힘 */
    public synchronized void setKeyState(int holder, int index) {
        if (index < 0 || index >= keyHolders.length()) return;
        int before = keyHolders.getAndSet(index, holder);
        if (holder == EscapeRules.KEY_IN_DOOR && before != EscapeRules.KEY_IN_DOOR) keyInsertNanos = System.nanoTime();
        int out = keysOut();
        if (out == 0) { // 모두 제자리 (잡힘) → 연출도 처음부터
            alarmMax = 0;
            alarmStage = 0;
            keyPickedNanos = -1;
        } else if (out > alarmMax) { // 열쇠가 하나 더 나옴 → 건물이 깨어나는 연출
            alarmMax = out;
            alarmStage = out;
            keyPickedNanos = System.nanoTime();
        }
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
        c.track.add(c.updatedNanos, new FpsState(x, 0, z, yaw, 0));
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

    /** Space: 점프 (땅에 있을 때만, 다음 프레임에) */
    public void requestJump() {
        jumpRequest.set(true);
    }

    /** 좌클릭: 팔 휘두르기 (쿨다운이 끝났을 때만, 다음 프레임에) */
    public void requestSwing() {
        swingRequest.set(true);
    }

    /** FSWING 중계 (EDT): 상대가 휘두름 → 다음 프레임에 소리 */
    public void remoteSwing(int playerId, String kind, double x, double y, double z) {
        if (!active || playerId == myId) return;
        remoteSwings.add(new RemoteSwing(playerId, kind, x, y, z));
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
            body.vy = 0;
            body.onGround = true;
            yaw = EscapeMap.START_YAW;
            pitch = 0;
            lookPendYaw = lookPendPitch = 0;
            vx = vz = 0;
            wasOutside = false;
            oppLastX = Double.NaN;
        }
        double[] look = takeLook();
        boolean frozen = isScaring(now);
        if (!frozen) {
            lookPendYaw += look[0];
            lookPendPitch += look[1];
            double a = 1 - Math.exp(-dt / LOOK_SMOOTH_S);
            double dy = lookPendYaw * a, dp = lookPendPitch * a;
            if (Math.abs(lookPendYaw - dy) < 1e-3) dy = lookPendYaw;   // 아주 작은 나머지는 바로 넣는다
            if (Math.abs(lookPendPitch - dp) < 1e-3) dp = lookPendPitch;
            lookPendYaw -= dy;
            lookPendPitch -= dp;
            yaw = FpsState.wrapDegrees(yaw + dy);
            pitch = Math.max(-EscapeRules.PITCH_LIMIT, Math.min(EscapeRules.PITCH_LIMIT, pitch + dp));
        } else {
            lookPendYaw = lookPendPitch = 0;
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
        boolean wantRun = run && fwd && len > 1e-6 && active && !frozen;
        boolean sprinting = wantRun && !winded;
        updateStamina(dt, sprinting, len > 1e-6);
        double speed = sprinting ? EscapeRules.RUN_SPEED : winded && len > 1e-6 ? EscapeRules.WALK_SPEED * 0.82 : EscapeRules.WALK_SPEED;
        double tvx = len > 1e-6 ? ix / len * speed : 0, tvz = len > 1e-6 ? iz / len * speed : 0;
        double k = Math.min(1, (len > 1e-6 ? 12 : 16) * dt);
        vx += (tvx - vx) * k;
        vz += (tvz - vz) * k;
        // 점프: 땅에서만. 뛰어오를 때 발 구르는 소리를 작게
        if (jumpRequest.getAndSet(false) && active && !frozen && FpsPhysics.jump(body)) {
            sound.play(FpsSounds.stepSound(FpsSounds.floorUnder(map, body.x, body.y, body.z)), 0.25, 0.7, 0);
        }
        double bx = body.x, bz = body.z;
        boolean wasGround = body.onGround;
        FpsPhysics.move(map, body, vx * dt, vz * dt, exitOpen);
        FpsPhysics.Fall fall = FpsPhysics.fall(map, body, dt);
        if (fall.landed() && !wasGround) {
            // 착지: 높이 떨어질수록 크게 (점프 한 번 ≈ 4 m/s)
            double hard = Math.min(1, fall.landSpeed() / 6.0);
            sound.play(FpsSounds.landSound(FpsSounds.floorUnder(map, body.x, body.y, body.z)), 0.3 + 0.7 * hard, 0.6 + 0.4 * hard, 0);
            landSpeed = fall.landSpeed();
            landNanos = now;
            stepDistance = 0;
        } else if (fall.bumped()) {
            sound.play("punch_wall", 0.15, 0.4, 0); // 머리 콩
        }
        onGround = body.onGround;
        double moved = Math.hypot(body.x - bx, body.z - bz);
        moveSpeedNow = dt > 0 ? moved / dt : 0;
        if (body.onGround) {
            bobPhase += moved * 2.2;
            stepDistance += moved;
        }
        // 걷기: 1.1 m 마다 작게, 달리기: 1.5 m 마다 크게 (걸음 간격 걷기 0.37초, 달리기 0.29초)
        boolean running = sprinting && moveSpeedNow > EscapeRules.WALK_SPEED + 0.4;
        double stride = running ? 1.5 : 1.1;
        if (stepDistance > stride) {
            stepDistance = 0;
            String floor = FpsSounds.floorUnder(map, body.x, body.y, body.z);
            // 발소리 파일은 주먹 소리보다 7 dB 쯤 작게 다듬어져 있어서 많이 줄이지 않는다 (걷기 약 -7 dB, 달리기 약 -1 dB)
            if (running) sound.play(FpsSounds.stepSound(floor), 0.8, 1.0, 0);
            else sound.play(FpsSounds.stepSound(floor), 0.45, 0.75, 0);
        }

        updateChasers(dt, now);
        updateThreat();
        updatePrompt();
        if (interact.getAndSet(false) && active && !frozen) interact();
        boolean wantSwing = swingRequest.getAndSet(false);
        if (wantSwing && active && !frozen) swing(now);
        opponentSounds(dt);
        flushDelayedSounds(now);

        boolean outside = exitOpen && EscapeMap.inExitZone(body.x, body.y, body.z);
        if (outside && !wasOutside) noticeSink.accept("밖으로 나왔다! " + oppName + "을(를) 기다린다…");
        wasOutside = outside;

        snapshot = new FpsState(body.x, body.y, body.z, yaw, pitch);
    }

    // ==================================================================
    // 숨 (FX 스레드)
    // ==================================================================

    /** 달리면 숨이 줄고, 다 쓰면 헐떡이며 STAMINA_RECOVER 까지 못 달린다 */
    private void updateStamina(double dt, boolean sprinting, boolean moving) {
        if (sprinting) {
            stamina -= dt / EscapeRules.STAMINA_SECONDS;
            if (stamina <= 0) {
                stamina = 0;
                winded = true;
                sound.play("breath", 1.0, 0.9, 0);
                breathAcc = 0;
            }
        } else {
            stamina = Math.min(1, stamina + dt * (moving ? EscapeRules.STAMINA_REGEN_WALK : EscapeRules.STAMINA_REGEN_IDLE));
            if (winded && stamina >= EscapeRules.STAMINA_RECOVER) winded = false;
        }
        // 숨이 차 있는 동안 헐떡임 (점점 잦아든다)
        if (winded || stamina < 0.25) {
            breathAcc += dt;
            double gap = 0.95 + stamina * 1.6;
            if (breathAcc > gap) {
                breathAcc = 0;
                sound.play("breath", winded ? 0.8 : 0.45, winded ? 0.75 : 0.45, 0);
            }
        }
    }

    // ==================================================================
    // 가장 가까운 위협 (FX 스레드)
    // ==================================================================

    /** 같은 층에서 가장 가까운 추격자의 거리·보이는지 (벽에 안 가림) */
    private void updateThreat() {
        double best = Double.MAX_VALUE;
        boolean seen = false;
        String kind = "";
        int myLevel = EscapeMap.levelOf(body.y);
        for (Chaser c : chasers.values()) {
            if (!c.placed || c.level != myLevel) continue;
            double d = Math.hypot(c.x - body.x, c.z - body.z);
            if (d > 24) continue;
            boolean clear = map.lineOfSight(myLevel, body.x, body.z, c.x, c.z, exitOpen);
            double eff = clear ? d : d * 1.6; // 벽 너머는 조금 멀게 친다
            if (eff < best) {
                best = eff;
                seen = clear;
                kind = c.kind;
            }
        }
        threatDist = best;
        threatSeen = seen;
        threatKind = kind;
    }

    // ==================================================================
    // 팔 휘두르기 (FX 스레드)
    // ==================================================================

    /** 좌클릭 한 번: 쿨다운이 끝났으면 앞을 훑어 맞은 것의 타격음 (없으면 휘두르는 소리), 상대에게 FSWING */
    private void swing(long now) {
        Swing prev = lastSwing;
        if (prev != null && now - prev.nanos() < EscapeRules.SWING_COOLDOWN_MS * 1_000_000L) return;
        double[] eye = {body.x, body.y + EscapeRules.EYE_HEIGHT, body.z};
        FpsRaycast.Hit hit = FpsRaycast.cast(map, eye, yaw, pitch, EscapeRules.SWING_REACH, exitOpen, swingTargets());
        lastSwing = new Swing(now, hit);
        sound.play("swing", hit != null ? 0.4 : 0.7, hit != null ? 0.6 : 0.95, 0.15);
        String kind = hit != null ? hit.kind() : EscapeRules.SWING_NONE;
        double[] at = hit != null ? new double[]{hit.x(), hit.y(), hit.z()} : FpsRaycast.reachPoint(eye, yaw, pitch, EscapeRules.SWING_REACH);
        // 타격음은 팔이 다 뻗은 순간(휘두르는 소리의 봉우리)에
        if (hit != null) playLater(now, FpsSounds.swingSound(kind), 0.85, 1.0, 0.15);
        Listener l = listener;
        if (l != null) l.swingRequested(kind, at[0], at[1], at[2]);
    }

    /** 주먹이 닿는 순간(SWING_HIT_DELAY_MS 뒤)에 낼 소리를 맡겨 둔다 */
    private void playLater(long fromNanos, String name, double strength, double volume, double pan) {
        delayedSounds.add(new Object[]{fromNanos + EscapeRules.SWING_HIT_DELAY_MS * 1_000_000L, name, strength, volume, pan});
    }

    /** 때가 된 소리를 낸다 */
    private void flushDelayedSounds(long now) {
        for (java.util.Iterator<Object[]> it = delayedSounds.iterator(); it.hasNext(); ) {
            Object[] d = it.next();
            if (now < (long) d[0]) continue;
            sound.play((String) d[1], (double) d[2], (double) d[3], (double) d[4]);
            it.remove();
        }
    }

    /** 주먹에 맞을 수 있는 사람·인형 (상대, 추격자) */
    private List<FpsRaycast.Target> swingTargets() {
        List<FpsRaycast.Target> out = new ArrayList<>();
        FpsState opp = opponentSource.get();
        if (opp != null) out.add(new FpsRaycast.Target(opp.x(), opp.y(), opp.z(), 0.3, EscapeRules.BODY_HEIGHT, "PERSON"));
        for (Chaser c : chasers.values()) {
            if (!c.placed) continue;
            double h = switch (c.kind) {
                case "PORCELAIN" -> 1.0;
                case "ROLYPOLY" -> 1.1;
                case "SLICE" -> 1.5;
                case "RABBIT" -> 1.9;
                default -> 1.85;
            };
            out.add(new FpsRaycast.Target(c.x, c.y, c.z, 0.35, h, c.kind));
        }
        return out;
    }

    /** 상대 발소리·착지음 (거리·방향에 따라) 과 상대 휘두르기 소리 */
    private void opponentSounds(double dt) {
        FpsState o = opponentSource.get();
        RemoteSwing rs;
        while ((rs = remoteSwings.poll()) != null) {
            double d = Math.hypot(rs.x() - body.x, rs.z() - body.z);
            boolean same = EscapeMap.levelOf(rs.y() - EscapeRules.EYE_HEIGHT) == EscapeMap.levelOf(body.y); // 맞은 자리 ≈ 눈높이
            boolean clear = same && map.lineOfSight(EscapeMap.levelOf(body.y), body.x, body.z, rs.x(), rs.z(), exitOpen);
            double vol = FpsSounds.distanceVolume(d, same, clear);
            if (vol > 0.02) {
                double pan = FpsSounds.pan(yaw, rs.x() - body.x, rs.z() - body.z);
                boolean miss = EscapeRules.SWING_NONE.equals(rs.kind());
                sound.play("swing", miss ? 0.7 : 0.4, vol * (miss ? 0.95 : 0.6), pan);
                if (!miss) playLater(System.nanoTime(), FpsSounds.swingSound(rs.kind()), 0.8, vol, pan);
            }
            pendingRemoteSwings.add(rs);
            while (pendingRemoteSwings.size() > 8) pendingRemoteSwings.remove(0);
        }
        if (o == null) {
            oppLastX = Double.NaN;
            return;
        }
        if (Double.isNaN(oppLastX) || Math.hypot(o.x() - oppLastX, o.z() - oppLastZ) > 3) { // 처음·순간이동
            oppLastX = o.x();
            oppLastZ = o.z();
            oppStepDistance = 0;
            oppAirborne = false;
            return;
        }
        double moved = Math.hypot(o.x() - oppLastX, o.z() - oppLastZ);
        oppLastX = o.x();
        oppLastZ = o.z();
        double ground = FpsPhysics.groundAt(map, o.x(), o.z(), o.y() + 0.01);
        boolean air = o.y() - ground > 0.08;
        double d = Math.hypot(o.x() - body.x, o.z() - body.z);
        boolean same = EscapeMap.levelOf(o.y()) == EscapeMap.levelOf(body.y);
        boolean clear = same && map.lineOfSight(EscapeMap.levelOf(body.y), body.x, body.z, o.x(), o.z(), exitOpen);
        double vol = FpsSounds.distanceVolume(d, same, clear);
        double pan = FpsSounds.pan(yaw, o.x() - body.x, o.z() - body.z);
        String floor = FpsSounds.floorUnder(map, o.x(), air ? ground : o.y(), o.z());
        if (oppAirborne && !air) {
            if (vol > 0.02) sound.play(FpsSounds.landSound(floor), 0.5, vol, pan);
            oppStepDistance = 0;
        }
        oppAirborne = air;
        if (air) return;
        oppStepDistance += moved;
        double speed = dt > 0 ? moved / dt : 0;
        boolean running = speed > EscapeRules.WALK_SPEED + 0.6;
        if (oppStepDistance > (running ? 1.5 : 1.1)) {
            oppStepDistance = 0;
            if (vol > 0.02) sound.play(FpsSounds.stepSound(floor), running ? 0.8 : 0.45, vol * (running ? 1.0 : 0.75), pan);
        }
    }

    /** 추격자 보이는 위치: 받은 위치를 120ms 늦춰 두 샘플 사이로 보간하고, 높이는 직전 층에서 이어 간다. 발소리도 */
    private void updateChasers(double dt, long now) {
        List<Integer> stale = new ArrayList<>();
        int myLevel = EscapeMap.levelOf(body.y);
        for (Chaser c : chasers.values()) {
            if (now - c.updatedNanos > 2_000_000_000L) { // 2초 동안 소식이 없으면 치움
                stale.add(c.id);
                continue;
            }
            FpsState p = c.track.sample(now);
            if (p == null) continue;
            double jump = Math.hypot(p.x() - c.x, p.z() - c.z);
            if (!c.placed || jump > 3.0) {
                EscapeMap.ChaserSpawn sp = map.chaserSpawn(c.id);
                int level = c.placed ? c.level : (sp != null ? sp.level() : EscapeMap.F1);
                if (c.placed && jump > 3.0) level = guessLevel(p.x(), p.z(), level);
                c.x = p.x();
                c.z = p.z();
                c.yaw = p.yaw();
                c.y = map.floorAt(level, c.x, c.z);
                c.level = level;
                c.placed = true;
                c.speed = 0;
                c.stepAcc = 0;
                continue;
            }
            c.x = p.x();
            c.z = p.z();
            // 고개는 조금 더 부드럽게 (박사는 홱홱 돌아가는 게 무섭게 빠르게)
            c.yaw = FpsState.wrapDegrees(c.yaw + FpsState.wrapDegrees(p.yaw() - c.yaw) * Math.min(1, dt * (c.isDoctor() ? 28 : 14)));
            c.y = map.floorAt(c.level, c.x, c.z);
            c.level = EscapeMap.levelOf(c.y);
            double v = dt > 0 ? jump / dt : 0;
            c.speed += (v - c.speed) * Math.min(1, dt * 8);
            chaserSounds(c, jump, myLevel, now);
        }
        for (int id : stale) chasers.remove(id);
    }

    /** 추격자 발소리 (인형은 작고 삐걱, 박사는 무겁게) + 가까이서 쫓을 때 가끔 킥킥·가위 소리. 거리·벽·좌우에 따라 */
    private void chaserSounds(Chaser c, double moved, int myLevel, long now) {
        double d = Math.hypot(c.x - body.x, c.z - body.z);
        if (d > EscapeRules.HEAR_RANGE_M) {
            c.stepAcc = 0;
            return;
        }
        boolean same = c.level == myLevel;
        boolean clear = same && map.lineOfSight(myLevel, body.x, body.z, c.x, c.z, exitOpen);
        double vol = FpsSounds.distanceVolume(d, same, clear);
        double pan = FpsSounds.pan(yaw, c.x - body.x, c.z - body.z);
        c.stepAcc += moved;
        double stride = c.isDoctor() ? 1.35 : "ROLYPOLY".equals(c.kind) ? 0.7 : 0.85;
        if (c.stepAcc > stride) {
            c.stepAcc = 0;
            if (vol > 0.02) {
                if (c.isDoctor()) sound.play(FpsSounds.stepSound(FpsSounds.floorUnder(map, c.x, c.y, c.z)), 1.0, Math.min(1, vol * 1.25), pan);
                else sound.play("doll_step", 0.7, vol, pan);
            }
        }
        if (now >= c.nextVoiceNanos && vol > 0.05 && c.speed > 1.2 && d < 14) {
            c.nextVoiceNanos = now + (long) ((2.5 + Math.random() * 4.0) * 1e9);
            if (c.isDoctor()) sound.play("snip", 0.9, Math.min(1, vol * 1.2), pan);
            else sound.play("giggle", 0.6, vol * 0.8, pan);
        } else if (c.nextVoiceNanos == 0) {
            c.nextVoiceNanos = now + (long) ((1.5 + Math.random() * 3.0) * 1e9);
        }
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
        int k = nearestFreeKey(EscapeRules.KEY_PROMPT_RADIUS);
        int total = keyCount();
        if (k >= 0) {
            p = "E  열쇠 줍기" + (total > 1 ? "  (" + (keysOut() + 1) + "/" + total + ")" : "");
        } else if (nearDoor(EscapeRules.DOOR_PROMPT_RADIUS) && !exitOpen) {
            int mine = keysHeldBy(myId);
            int in = keysInDoor();
            if (mine > 0 && myId != 0) p = total > 1 ? "E  자물쇠에 열쇠 꽂기  (" + in + "/" + total + " → " + (in + mine) + "/" + total + ")" : "E  출구 문 열기";
            else if (total > 1) p = "잠겨 있다 — 자물쇠 " + total + "개 중 " + in + "개 열림" + (keysHeldBy(-2) > 0 ? " · 열쇠는 " + oppName + "에게" : "");
            else if (keyHolders.get(0) != 0) p = "잠겨 있다 — 열쇠는 " + oppName + "에게 있다";
            else p = "잠겨 있다. 열쇠를 찾아야 한다";
        } else if (nearFrontDoor()) {
            p = "정문은 밖에서 사슬로 잠겼다";
        }
        prompt = p;
    }

    private void interact() {
        Listener l = listener;
        int k = nearestFreeKey(EscapeRules.KEY_PROMPT_RADIUS);
        if (k >= 0) {
            if (l != null) l.keyPickRequested(k);
            return;
        }
        if (nearDoor(EscapeRules.DOOR_PROMPT_RADIUS) && !exitOpen) {
            if (keysHeldBy(myId) > 0 && myId != 0) {
                if (l != null) l.doorOpenRequested();
                sound.play("key_insert", 0.9);
            } else {
                sound.play("hit_metal", 0.5);
                int total = keyCount(), in = keysInDoor();
                if (total > 1) {
                    noticeSink.accept(keysHeldBy(-2) > 0 ? "열쇠는 " + oppName + "이(가) 가지고 있다 (자물쇠 " + in + "/" + total + ")"
                            : "자물쇠가 " + (total - in) + "개 남았다. 열쇠를 더 찾아야 한다");
                } else {
                    noticeSink.accept(keyHolders.get(0) != 0 ? "열쇠는 " + oppName + "이(가) 가지고 있다" : "문이 잠겨 있다. 열쇠가 필요하다");
                }
            }
            return;
        }
        if (nearFrontDoor()) {
            sound.play("hit_wood", 0.6);
            noticeSink.accept("정문은 꿈쩍도 하지 않는다…");
        }
    }

    /** 닿는 거리 안에서 제자리에 놓인 가장 가까운 열쇠 번호 (없으면 -1) */
    private int nearestFreeKey(double r) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < keySpots.length(); i++) {
            if (keyHolders.get(i) != 0) continue;
            EscapeMap.KeySpot k = map.keySpot(keySpots.get(i));
            if (k == null || !nearKey(k, r)) continue;
            double d = Math.hypot(body.x - k.x(), body.z - k.z());
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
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

    /** 0번 열쇠 자리 */
    public int keySpot() {
        return keySpots.get(0);
    }

    /** i 번 열쇠 자리 (-1 = 이 판에 없음) */
    public int keySpot(int i) {
        return i >= 0 && i < keySpots.length() ? keySpots.get(i) : -1;
    }

    /** 0번 열쇠를 든 사람 */
    public int keyHolder() {
        return keyHolders.get(0);
    }

    /** i 번 열쇠를 든 사람 (0 제자리, 양수 든 사람, KEY_IN_DOOR 꽂힘) */
    public int keyHolder(int i) {
        return i >= 0 && i < keyHolders.length() ? keyHolders.get(i) : 0;
    }

    /** 이 판의 열쇠 수 (1 또는 2) */
    public int keyCount() {
        int n = 0;
        for (int i = 0; i < keySpots.length(); i++) if (keySpots.get(i) >= 0) n++;
        return Math.max(1, n);
    }

    /** 제자리에 없는 열쇠 수 (든 것 + 꽂은 것) */
    public int keysOut() {
        int n = 0;
        for (int i = 0; i < keyHolders.length(); i++) if (keySpots.get(i) >= 0 && keyHolders.get(i) != 0) n++;
        return n;
    }

    /** 자물쇠에 꽂힌 열쇠 수 */
    public int keysInDoor() {
        int n = 0;
        for (int i = 0; i < keyHolders.length(); i++) if (keySpots.get(i) >= 0 && keyHolders.get(i) == EscapeRules.KEY_IN_DOOR) n++;
        return n;
    }

    /** 그 사람이 든 열쇠 수. -2 = 상대(나 아닌 사람)가 든 수 */
    public int keysHeldBy(int playerId) {
        int n = 0;
        for (int i = 0; i < keyHolders.length(); i++) {
            int h = keyHolders.get(i);
            if (keySpots.get(i) < 0 || h <= 0) continue;
            if (playerId == -2 ? h != myId : h == playerId) n++;
        }
        return n;
    }

    /** 누가 열쇠를 하나라도 손에 들고 있는지 */
    public boolean anyKeyHeld() {
        return keysHeldBy(myId) + keysHeldBy(-2) > 0;
    }

    public boolean iHoldKey() {
        return myId != 0 && keysHeldBy(myId) > 0;
    }

    /** 건물이 깨어난 단계 연출값 (1 = 열쇠 하나, 2 = 열쇠 둘 — 광란) */
    public int alarmStage() {
        return alarmStage;
    }

    /** 마지막으로 자물쇠에 열쇠를 꽂은 시각 (nanoTime, 없으면 -1) */
    public long keyMovedNanos() {
        return keyMovedNanos;
    }

    public long keyInsertNanos() {
        return keyInsertNanos;
    }

    /** 숨 (0~1) */
    public double stamina() {
        return stamina;
    }

    /** 숨이 차서 못 달리는 중 */
    public boolean isWinded() {
        return winded;
    }

    /** 같은 층 가장 가까운 추격자까지 (m, 벽 너머는 1.6배로 친 값. 없으면 아주 큰 값) */
    public double threatDistance() {
        return threatDist;
    }

    /** 가장 가까운 추격자가 벽에 안 가려 보이는지 */
    public boolean threatSeen() {
        return threatSeen;
    }

    public String threatKind() {
        return threatKind;
    }

    public boolean isExitOpen() {
        return exitOpen;
    }

    public Collection<Chaser> chasers() {
        return chasers.values();
    }

    /** 열쇠가 하나 더 나와 건물이 깨어나는 연출 시작 시각 (nanoTime, 없으면 -1) */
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

    /** 땅에 서 있는지 (점프·떨어지는 중이면 false) */
    public boolean isOnGround() {
        return onGround;
    }

    /** 마지막 착지 시각 (nanoTime, 없으면 -1) */
    public long landNanos() {
        return landNanos;
    }

    /** 마지막 착지 때 떨어지던 빠르기 (m/s) */
    public double landSpeed() {
        return landSpeed;
    }

    /** 걸음 몸짓 위상 (팔 흔들기) */
    public double bobPhase() {
        return bobPhase;
    }

    /** 마지막 휘두르기 (없으면 null) */
    public Swing lastSwing() {
        return lastSwing;
    }

    /** 상대 휘두르기를 꺼낸다 (FX 스레드, 화면이 상대 팔 몸짓에) */
    public List<RemoteSwing> takeRemoteSwings() {
        List<RemoteSwing> out = new ArrayList<>(pendingRemoteSwings);
        pendingRemoteSwings.clear();
        return out;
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
        body.vy = 0;
        body.onGround = true;
        snapshot = new FpsState(x, y, z, yaw, pitch);
    }
}
