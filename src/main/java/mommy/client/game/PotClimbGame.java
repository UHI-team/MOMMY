package mommy.client.game;

import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbGame;
import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 항아리 등반 게임 본체 (ClimbGame 구현). 60Hz 게임 루프 스레드를 하나 돌린다.
 * 조작·중력·충돌 계산은 ScratchClimber (출처: griffpatch "Getting Over It v1.4",
 * https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0 의 블록을 옮긴 것)가 한다.
 *
 * ── 60 Hz 루프와 원본 30 Hz 프레임 ─────────────────────────────
 *
 *   루프 틱   0      1      2      3      4   ...   (1/60 초마다)
 *   원본 프레임 ●F1           ●F2           ●F3       (두 틱에 한 번 = 초당 30번, 원본과 같은 속도)
 *   내놓는 값  F0~F1 가운데  F1   F1~F2 가운데  F2  ...  (두 프레임 사이를 보간해 60 Hz 로 부드럽게)
 *
 * 한 루프 틱에 하는 일
 *   ① 다른 스레드가 맡겨 둔 요청 처리 (디버그 키 F9·F10, 순간이동, 세이브 포인트로 되돌리기, 장치 상태)
 *      장치 상태가 바뀌면 그 충돌 모양으로 바꾸고, 몸·망치가 새 모양에 끼었으면 바로 빼낸다(ScratchClimber.unstick)
 *   ② 짝수 틱이면 원본 프레임 하나: 마우스 → 무대 좌표 → ScratchClimber.frame(), 소리 사건 모으기,
 *      체크포인트 판정(정상이면 멈춰 고정), 떨어져서 게임오버 판정, 맵 밖으로 떨어졌으면 시작 위치로
 *   ③ 버튼(망치 머리)·발판(몸 상자) 누름 판정 → 장치마다 "하나라도 누름"이 바뀌면 알릴 것으로 모아 두기
 *   ④ 보간한 불변 스냅샷(PlayerState, CameraView)을 volatile 필드로 내놓기
 *   ⑤ (락 밖에서) 스위치·체크포인트·게임오버 콜백, 소리 훅, repaint 훅
 *
 * ── 12주차: 협동 장치 · 떨어져서 게임오버 · 세이브 포인트 ─────────
 *   장치   : setDeviceState(id, on) (서버 DEVICE) → 다음 틱 ①에서 충돌 모양 교체. 그림용 isDeviceOn() 은 반영된 상태.
 *   스위치 : 망치 머리(8 x 8 px)가 BUTTON 영역과, 몸 충돌 상자가 PLATE 영역과 겹치면 그 장치를 누르는 중.
 *            누름/뗌이 바뀔 때만 onSwitchChanged(id, 누름). pause·shutdown·respawnAt·setup 때 누르던 것은 뗌으로 알린다.
 *   게임오버: 몸이 땅을 디딘 마지막 자리가 어려운 구간(HardZone) 안이고 그 세이브 포인트 y − 1.5 m 보다 위였는데,
 *            그 뒤 몸 기준점 y 가 세이브 포인트 y − 1.5 m 아래로 가면 onFellOut(세이브 포인트) 한 번. 다시 디디면 초기화.
 *   되돌리기: respawnAt(cp) → 그 체크포인트(0 = 시작) 위에 세우고 속도 0, 도착 기록 = cp, 정상 도착 표시 지움.
 *
 * ── 대개편: 정상의 큰 망치 ─────────────────────────────────────
 *   정상 도착 : 정상 평지 위에 세운 뒤에도 계속 움직인다(상대를 기다리는 동안·끌어올려 줄 때도).
 *              평지보다 SUMMIT_FALL_M 넘게 아래로 떨어지면 정상 평지 위에 다시 세운다(떨어져서 다시 오르는 일 없게).
 *   정상 단계 : setSummitPlay(true) (서버 SUMMIT_START) → 이때부터 큰 망치를 주울 수 있다.
 *   큰 망치   : setBigHammer(true) (서버 HAMMER_STATE) → 마우스를 늦게 따라오고(BIG_FOLLOW) 조금 처지게(BIG_SAG) 해서 무겁게.
 *              원본 프레임마다 PotSmash 로 "망치 머리가 항아리 구역에 세게 들어왔는지" 보고, 그러면 onPotSmash(세기).
 *   깨짐      : setPotBroken(true) (서버 POT_STATE) → 그 자리에 서서 계산을 멈춘다(항아리 밖으로 나온 모습은 화면이 그림).
 *
 * ── 마우스 ───────────────────────────────────────────────────
 *   원본 마우스 좌표 = 무대(480 x 360) 가운데 기준 위치 = "망치 쥔 점에서 망치 머리로 가고 싶은 곳".
 *   패널에서 원본 1 px = 패널 높이 / 360 화면 px 로 보고
 *     mouseX = (화면 x - 패널 가운데 x) / 배율,  mouseY = -(화면 y - 패널 가운데 y) / 배율
 *   을 무대 범위(±240, ±180)로 자른다. 카메라나 몸이 움직여도 마우스를 안 움직이면 값은 그대로다.
 *
 * ── 스레드 ───────────────────────────────────────────────────
 *   - ScratchClimber 는 lock 을 잡은 채로만 만진다. 루프가 돌 때는 사실상 루프 스레드만 만진다.
 *   - teleport·keyPressed·respawnAt·setDeviceState 는 EDT·네트워크 스레드에서 온다. 루프가 돌고 있으면 요청만
 *     저장해 두고 다음 틱 ①에서 반영, 멈춰 있으면(컷신·게임오버 화면 중 등) 락을 잡고 바로 반영한다.
 *   - 스위치 콜백은 생긴 순서대로 한 줄(switchQueue)에 넣고, 한 번에 한 스레드만(switchDeliverLock) 락 밖에서 꺼내 알린다.
 *     보통은 게임 루프 스레드가 알리고(멈추거나 끝날 때도 루프가 멈추기 전에 뗌을 알린다), 루프가 없을 때만
 *     pause·shutdown·respawnAt 을 부른 스레드가 알린다. 그래서 "누름"보다 "뗌"이 먼저 서버로 가는 일이 없다.
 *   - 마우스·화면 크기는 불변 값 하나로 묶어 volatile 로 받는다(x, y 가 섞이지 않게).
 *   - 그리는 쪽(EDT)은 getLocalState()/getCamera() 로 매 틱 새로 만든 불변 객체를 읽기만 한다.
 *
 * 담당: 게임플레이팀(조작)
 */
public class PotClimbGame implements ClimbGame {

    /** 한 루프 틱 길이 (ns) */
    private static final long TICK_NANOS = 1_000_000_000L / GameConfig.GAME_HZ;
    /** 루프 몇 틱에 원본 프레임 한 번인지 (60 / 30 = 2) */
    static final int LOOP_TICKS_PER_FRAME = Math.max(1, GameConfig.GAME_HZ / ScratchClimber.FRAME_HZ);
    /** 마우스를 아직 안 움직였을 때 쓰는 무대 좌표 (망치를 몸 앞 아래로 늘어뜨림) */
    static final double REST_MOUSE_X = 60, REST_MOUSE_Y = -40;
    /** 원본 Game Loop: PLAYER Y < -180 이면 밖으로 떨어진 것. 우리는 시작 위치로 돌려보낸다 (px) */
    static final double OUT_OF_BOUNDS_Y = -180;

    private record ScreenPoint(double x, double y) {
    }

    private record Viewport(int width, int height) {
    }

    private record SoundEvent(String name, double strength) {
    }

    /** 버튼·발판 누름/뗌 하나 */
    private record SwitchEvent(String deviceId, boolean pressed) {
    }

    /** 한 틱에서 생긴 일 (락 밖에서 콜백을 부르려고 모아 둔다). 스위치 사건은 따로 switchQueue 에. smashes = 항아리 내려친 세기 */
    private record TickResult(List<Integer> checkpoints, List<SoundEvent> sounds, List<Integer> fellOut, List<Double> smashes) {
        static final TickResult EMPTY = new TickResult(List.of(), List.of(), List.of(), List.of());
    }

    // ---- 루프 스레드 제어 (lock 으로 보호) ----
    private final Object lock = new Object();
    private Thread loopThread;
    private boolean running;

    // ---- 게임 상태 (lock 안에서만 만짐) ----
    private ScratchClimber climber;
    private Role role = Role.MOM;
    private int reached;
    private boolean atSummit;
    private double[] pendingTeleport;
    private final ArrayDeque<Integer> pendingKeys = new ArrayDeque<>();
    /** 루프가 돌 때 받은 세이브 포인트 되돌리기 (다음 틱에 반영). 없으면 null */
    private Integer pendingRespawn;
    /** 루프가 돌 때 받은 장치 상태 (id → 켜짐, 받은 순서대로, 다음 틱에 반영) */
    private final Map<String, Boolean> pendingDevices = new LinkedHashMap<>();
    /** 지금 내 망치·몸이 누르고 있는 장치 id */
    private Set<String> pressed = new LinkedHashSet<>();
    /** 아직 알리지 않은 스위치 사건 (생긴 순서대로) */
    private final ArrayDeque<SwitchEvent> switchQueue = new ArrayDeque<>();
    /** 몸이 마지막으로 땅을 디딘 곳이 들어 있던 어려운 구간 (그 구간 떨어짐 선보다 위에서 디뎠을 때만). 없으면 null */
    private MapData.HardZone fallZone;
    /** 이번에 떨어지면서 onFellOut 을 이미 알렸는지 (다시 땅을 디디면 false) */
    private boolean fellOutSent;
    /** 이미 "모르는 장치"라고 로그를 남긴 id */
    private final Set<String> unknownDeviceLogged = new HashSet<>();
    /** 지금까지 돈 루프 틱 수 (짝수 틱에 원본 프레임) */
    private long loopTick;
    /** 바로 앞 원본 프레임과 지금 원본 프레임의 상태 (보간용) */
    private ScratchClimber.Snapshot prevSnap, curSnap;

    // ---- 입력 (EDT 가 쓰고 루프가 읽음) ----
    private volatile ScreenPoint mouse;
    private volatile Viewport viewport = new Viewport(1280, 720);
    /** 테스트용: 화면 대신 쓸 무대 마우스 좌표. null 이면 화면 마우스 */
    private volatile double[] stageMouseOverride;

    // ---- 밖으로 내놓는 값 (불변 객체, 아무 스레드에서 읽기) ----
    private volatile MapData map;
    private volatile PlayerState localState;
    private volatile CameraView camera;
    private volatile int reachedView;
    private volatile boolean summitView;
    /** 켜져 있는 장치 id (충돌에 반영된 상태, 불변 Set) */
    private volatile Set<String> devicesOnView = Set.of();
    /** 지금 누르고 있는 장치 id (불변 Set) */
    private volatile Set<String> pressedView = Set.of();
    /** 스위치 콜백을 한 번에 한 스레드만, 생긴 순서대로 부르게 하는 락 (lock 보다 먼저 잡는다) */
    private final Object switchDeliverLock = new Object();

    private volatile ClimbListener listener;
    private volatile Runnable repaintHook;
    private volatile BiConsumer<String, Double> soundHook;

    // ---- 경쟁 모드 (RACE) ----
    /** 경쟁 맵. null 이면 스토리 (mapSource) */
    private volatile MapData raceMap;
    /** 경쟁 방 자리 번호 (출발 자리를 옆으로 비킨다) */
    private volatile int raceSlot;
    /** 다른 사람들 모습 (망치에 밀리기). null 이면 안 밀림 */
    private volatile Supplier<Map<Integer, PlayerState>> pushSource;
    /** 사람마다 지난 원본 프레임의 망치 머리 (m) — 휘두르는 빠르기 계산 (lock) */
    private final Map<Integer, double[]> lastHeads = new HashMap<>();
    /** 사람마다 마지막으로 세게 맞은 원본 프레임 번호 (한 번 휘두른 것이 여러 번 세게 들어가지 않게, lock) */
    private final Map<Integer, Long> lastHardPush = new HashMap<>();
    /** 원본 프레임 번호 (밀림 간격용, lock) */
    private long frameCount;
    /** 이 원본 프레임 전까지는 안 밀린다 (출발·다시 시작 직후 — 출발 자리에 놓인 남의 망치에 바로 밀려나지 않게, lock) */
    private long pushGraceUntil;
    /** 출발·다시 시작 뒤 안 밀리는 원본 프레임 수 (30 = 1초) */
    static final int PUSH_GRACE_FRAMES = 60;

    /** 망치에 밀림: 내 항아리 판정 타원 가운데 (몸 기준점에서, m)와 반지름 */
    static final double PUSH_CX = (GameConfig.BODY_LEFT + GameConfig.BODY_RIGHT) / 2, PUSH_CY = -0.35;
    static final double PUSH_RX = 0.5, PUSH_RY = 0.8;
    /** 망치 머리가 판정 타원 안에 있기만 해도 바깥으로 미는 세기 (가장 깊을 때, m/원본 프레임) */
    static final double PUSH_BASE = 0.03;
    /** 망치 머리가 나를 향해 움직인 빠르기에 곱하는 값 */
    static final double PUSH_SWING = 0.55;
    /** 한 번에 받는 밀림 최대 (m/원본 프레임 = 30배 하면 m/s) */
    static final double PUSH_MAX = 0.45;
    /** 세게 맞은 뒤 다음 세게 맞을 때까지 원본 프레임 수 */
    static final int PUSH_HARD_GAP = 6;
    /** 스테이지 장애물 (맵 종류, 스테이지 시계 ms). null 이면 없음 */
    private volatile mommy.common.RaceMap hazardMap;
    private volatile java.util.function.LongSupplier hazardClock;
    /** 장애물에 마지막으로 맞은 원본 프레임 (한 번 맞으면 잠깐은 다시 안 맞음, lock) */
    private long lastHazardHit = -1000;
    static final int HAZARD_GAP = 20;

    /** 경쟁 출발 자리: 같은 모습(엄마/아빠)끼리 자리 번호 2 칸마다 이만큼 오른쪽으로 (m) */
    static final double RACE_SPAWN_STEP = 0.9;

    /** 손맛 값 (F8 슬라이더 창이 바꾼다) */
    private final Tuning tuning;
    /** 맵을 어디서 받을지 (게임은 GameMaps.current, 테스트는 작은 시험 지형) */
    private final Supplier<MapData> mapSource;

    /** 이 PC 의 공용 손맛 값(Tuning.shared)과 GameMaps.current() 맵을 쓴다. ClientMain 이 이걸로 만든다 */
    public PotClimbGame() {
        this(Tuning.shared(), GameMaps::current);
    }

    /** 손맛 값을 직접 주는 생성자 (테스트용, 맵은 GameMaps.current) */
    PotClimbGame(Tuning tuning) {
        this(tuning, GameMaps::current);
    }

    /** 손맛 값과 맵을 직접 주는 생성자 (테스트용) */
    PotClimbGame(Tuning tuning, Supplier<MapData> mapSource) {
        this.tuning = tuning;
        this.mapSource = mapSource;
    }

    /** 이 게임이 쓰는 손맛 값 (샌드박스가 슬라이더 창을 열 때 씀) */
    public Tuning tuning() {
        return tuning;
    }

    /**
     * 소리 사건 훅. 원본에서 sound_play 하던 자리에서 (이름, 세기 0~1) 로 부른다. 이름은 ClimbSounds 참고.
     * 게임 루프 스레드에서 불린다. 아무 스레드에서 걸어도 되고, 훅에서 예외가 나도 무시하고 계속 돈다.
     */
    public void setSoundHook(BiConsumer<String, Double> hook) {
        this.soundHook = hook;
    }

    // ==================================================================
    // 생명 주기
    // ==================================================================

    @Override
    public void setup(Role myRole) {
        stopLoop(); // 이전 판 루프가 돌고 있으면 끝낸다
        synchronized (lock) {
            releaseSwitchesLocked(); // 이전 판에서 누르던 것은 뗀 것으로
            role = (myRole != null) ? myRole : Role.MOM;
            MapData rm = raceMap;
            MapData m = rm != null ? rm : mapSource.get();
            double px = ScratchClimber.PX_PER_M;
            // 지형 + 협동 장치(처음엔 모두 꺼짐). 서버가 등반 시작 때 DEVICE 로 상태를 다시 보내 준다
            climber = new ScratchClimber(new TerrainCollider(m.terrain(), m.devices()), tuning,
                    m.spawnX(role) * px, m.spawnY() * px, m.width() * px);
            lastHeads.clear();
            lastHardPush.clear();
            frameCount = 0;
            pushGraceUntil = PUSH_GRACE_FRAMES;
            if (rm != null) {
                // 경쟁 모드: 협동 장치는 모두 켠 채로(문 열림·다리 펼침·승강판 위) → 혼자서도 오를 수 있다
                for (MapData.Device d : m.devices()) climber.collider().setDeviceOn(d.id(), true);
                double[] sp = raceSpawnLocked(m);
                climber.standAt(sp[0] * px, sp[1] * px);
                climber.snapCamera();
                devicesOnView = deviceIds(m);
            }
            reached = 0;
            atSummit = false;
            pendingTeleport = null;
            pendingRespawn = null;
            pendingKeys.clear();
            pendingDevices.clear();
            resetFallLocked();
            mouse = null;
            loopTick = 0;
            curSnap = climber.snapshot();
            prevSnap = curSnap;
            map = m;
            if (rm == null) devicesOnView = Set.of();
            summitPlay = false;
            bigHammer = false;
            potBroken = false;
            smash.reset();
            publishLocked(1);
        }
        flushSwitches();
    }

    @Override
    public void resume() {
        synchronized (lock) {
            if (climber == null) return;
            running = true;
            if (loopThread == null || !loopThread.isAlive()) {
                loopThread = new Thread(this::loop, "game-loop");
                loopThread.setDaemon(true);
                loopThread.start();
            }
            lock.notifyAll();
        }
    }

    /**
     * 일시 정지. 누르던 버튼·발판은 뗀 것으로 알린다: 루프 스레드가 살아 있으면 루프가 멈추기 직전에(게임 루프 스레드),
     * 없으면 이 메서드를 부른 스레드에서 바로.
     */
    @Override
    public void pause() {
        boolean here;
        synchronized (lock) {
            running = false;
            here = loopThread == null || !loopThread.isAlive();
            if (here) releaseSwitchesLocked();
            lock.notifyAll();
        }
        if (here) flushSwitches();
    }

    /** 루프 스레드 종료. 누르던 버튼·발판은 루프가 끝나기 전에(루프가 없었으면 여기서) 뗀 것으로 알린다 */
    @Override
    public void shutdown() {
        stopLoop();
        synchronized (lock) {
            releaseSwitchesLocked();
        }
        flushSwitches();
    }

    /** 루프 스레드를 끝내고 끝날 때까지 기다린다. 여러 번 불러도 안전 */
    private void stopLoop() {
        Thread t;
        synchronized (lock) {
            running = false;
            t = loopThread;
            loopThread = null;
            lock.notifyAll();
        }
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
            try {
                t.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * 게임 루프: 고정 간격(1/60 초)으로 틱을 돈다.
     * next 는 "다음 틱을 시작할 시각". 일이 빨리 끝나면 그때까지 잠들고,
     * 너무 밀리면(창을 끌고 있었다든지) 따라잡으려 몰아서 돌지 않고 지금부터 다시 센다.
     */
    private void loop() {
        Thread me = Thread.currentThread();
        long next = System.nanoTime();
        while (true) {
            TickResult result = null;
            synchronized (lock) {
                if (loopThread == me && running) {
                    result = safeTickLocked();
                } else {
                    releaseSwitchesLocked(); // 멈추거나 끝나기 전에 누르던 것을 뗀 것으로
                }
            }
            if (result == null) {
                flushSwitches(); // 뗌 알림은 이 스레드(게임 루프)에서, 락 밖에서
                synchronized (lock) {
                    while (loopThread == me && !running) {
                        try {
                            lock.wait();
                        } catch (InterruptedException e) {
                            // shutdown 이면 아래 검사에서 끝난다
                        }
                    }
                    if (loopThread != me) return;
                }
                next = System.nanoTime(); // 멈췄다 다시 시작하면 시간을 새로 센다
                continue;
            }
            afterTick(result);

            next += TICK_NANOS;
            long sleep = next - System.nanoTime();
            if (sleep > 0) {
                try {
                    Thread.sleep(sleep / 1_000_000, (int) (sleep % 1_000_000));
                } catch (InterruptedException e) {
                    // shutdown 이면 다음 바퀴에서 끝난다
                }
            } else if (sleep < -10 * TICK_NANOS) {
                next = System.nanoTime();
            }
        }
    }

    /** 테스트용: 루프 스레드 없이 루프 틱(1/60 초) 하나를 지금 스레드에서 돌린다 */
    void stepOnce() {
        TickResult result;
        synchronized (lock) {
            result = safeTickLocked();
        }
        afterTick(result);
    }

    /** 테스트용: 원본 프레임 n 개만큼 (루프 틱 2n 개) 돌린다 */
    void stepFrames(int n) {
        for (int i = 0; i < n * LOOP_TICKS_PER_FRAME; i++) stepOnce();
    }

    /** 틱 하나에서 예외가 나도 루프 스레드가 죽지 않게 (로그만 남기고 다음 틱으로) */
    private TickResult safeTickLocked() {
        try {
            return tickLocked();
        } catch (RuntimeException e) {
            System.err.println("[game] 틱 처리 중 오류: " + e);
            e.printStackTrace();
            return TickResult.EMPTY;
        }
    }

    /** 테스트용: 화면 마우스 대신 원본 무대 좌표(±240, ±180)를 직접 준다. null 이면 다시 화면 마우스 */
    void setStageMouse(double[] stageXY) {
        stageMouseOverride = (stageXY == null) ? null : stageXY.clone();
    }

    void setStageMouse(double x, double y) {
        setStageMouse(new double[] {x, y});
    }

    // ==================================================================
    // 한 틱
    // ==================================================================

    /** lock 을 잡은 상태에서 부른다 */
    private TickResult tickLocked() {
        if (climber == null) return TickResult.EMPTY;
        // ① 맡겨 둔 요청
        Integer key;
        while ((key = pendingKeys.poll()) != null) handleKeyLocked(key);
        if (pendingTeleport != null) {
            teleportLocked(pendingTeleport[0], pendingTeleport[1]);
            pendingTeleport = null;
        }
        if (pendingRespawn != null) {
            respawnLocked(pendingRespawn);
            pendingRespawn = null;
        }
        if (!pendingDevices.isEmpty()) {
            for (Map.Entry<String, Boolean> e : pendingDevices.entrySet()) applyDeviceLocked(e.getKey(), e.getValue());
            pendingDevices.clear();
            afterDeviceChangeLocked();
        }

        List<Integer> checkpoints = new ArrayList<>(1);
        List<SoundEvent> sounds = new ArrayList<>(2);
        List<Integer> fellOut = new ArrayList<>(1);
        List<Double> smashes = new ArrayList<>(1);
        int phase = (int) (loopTick % LOOP_TICKS_PER_FRAME);
        loopTick++;
        // 정상에 먼저 도착해도 멈추지 않고 정상 평지 위에서 계속 움직인다(상대를 기다리는 동안에도, 끌어올려 줄 때도).
        // 큰 망치를 줍는 것만 둘 다 도착한 뒤(서버 SUMMIT_START)에 된다. 항아리가 깨지면 멈춘다
        boolean frozen = potBroken;
        if (phase == 0 && !frozen) {
            // ② 원본 프레임 하나
            prevSnap = curSnap;
            climber.setReach(helpReach, helpHeavy);
            java.util.function.Supplier<double[]> hang = hangAnchor;
            double[] a = hang != null ? hang.get() : null;
            if (a != null) {
                // 12주차 후반: 상대 망치 머리에 매달려 끌려감 (내 마우스는 망치를 못 움직임)
                climber.hang(a[0] * ScratchClimber.PX_PER_M, a[1] * ScratchClimber.PX_PER_M);
            } else {
                if (raceMap != null) applyPushesLocked(sounds); // 경쟁 모드: 남의 망치에 밀림
                if (raceMap != null) applyHazardsLocked(sounds); // 경쟁 모드: 스테이지 장애물
                double[] m = currentStageMouse();
                if (bigHammer) m = heavyMouse(m); // 대개편: 큰 쇠망치는 무겁게
                climber.frame(m[0], m[1]);
            }
            frameCount++;
            climber.drainEvents((name, s) -> sounds.add(new SoundEvent(name, s)));
            curSnap = climber.snapshot();
            tagMaterials(sounds, curSnap);
            checkCheckpointsLocked(checkpoints);
            boolean race = raceMap != null;
            if (!atSummit && !race) checkFallOutLocked(fellOut); // 경쟁 모드는 떨어져도 게임오버 없음 (원작처럼 그냥 떨어짐)
            if (!race && (atSummit || summitPlay)) summitSafetyLocked();
            if (bigHammer && !potBroken) checkSmashLocked(smashes);
            outOfBoundsCheckLocked();
        }
        // ③ 버튼·발판 (틱마다, 보간하지 않은 실제 자리로)
        checkSwitchesLocked();
        // ④ 두 원본 프레임 사이를 보간해서 내놓기 (phase 0 → 가운데, 1 → 지금 프레임)
        publishLocked((phase + 1) / (double) LOOP_TICKS_PER_FRAME);
        return new TickResult(checkpoints, sounds, fellOut, smashes);
    }

    // ---- 대개편: 정상의 큰 망치 ----
    /** 정상 단계: 정상 평지에서 다시 움직임 */
    private volatile boolean summitPlay;
    /** 큰 쇠망치를 들었는지 */
    private volatile boolean bigHammer;
    /** 내 항아리가 깨졌는지 (깨지면 멈춤) */
    private volatile boolean potBroken;
    /** 큰 망치일 때 마우스를 늦게 따라가는 무대 좌표 (lock 안에서만). null 이면 아직 없음 */
    private double[] heavyMouse;
    /** 항아리 내려치기 판정 (lock 안에서만) */
    private final PotSmash smash = new PotSmash();
    /** 큰 망치: 무대 마우스 좌표를 한 프레임에 남은 거리의 이만큼만 따라간다 (작을수록 무거움) */
    static final double BIG_FOLLOW = 0.5;
    /** 큰 망치: 무게로 망치 목표가 처지는 양 (무대 px) */
    static final double BIG_SAG = 12;
    /** 정상 단계: 정상 높이보다 이만큼(m) 넘게 아래로 떨어지면 정상 자리로 되돌린다 */
    static final double SUMMIT_FALL_M = 1.5;

    @Override
    public void setSummitPlay(boolean on) {
        summitPlay = on;
    }

    @Override
    public void setBigHammer(boolean holding) {
        synchronized (lock) {
            if (holding && !bigHammer) {
                heavyMouse = null;
                smash.reset();
            }
            bigHammer = holding;
        }
    }

    @Override
    public void setPotBroken(boolean broken) {
        potBroken = broken;
    }

    /** 큰 망치를 들었는지 (그림·테스트용) */
    public boolean isBigHammer() {
        return bigHammer;
    }

    /** 큰 망치: 마우스 목표를 늦게 따라가고 조금 처지게 (lock 안) */
    private double[] heavyMouse(double[] m) {
        if (heavyMouse == null) heavyMouse = m.clone();
        heavyMouse[0] += (m[0] - heavyMouse[0]) * BIG_FOLLOW;
        heavyMouse[1] += (m[1] - heavyMouse[1]) * BIG_FOLLOW;
        return new double[]{heavyMouse[0], heavyMouse[1] - BIG_SAG};
    }

    /** 원본 프레임마다: 망치 머리가 항아리 구역으로 세게 들어왔으면 세기를 모아 둔다 (lock 안) */
    private void checkSmashLocked(List<Double> out) {
        double px = ScratchClimber.PX_PER_M;
        double k = smash.frame(curSnap.px() / px, curSnap.py() / px, prevSnap.hx() / px, prevSnap.hy() / px,
                curSnap.hx() / px, curSnap.hy() / px, System.currentTimeMillis());
        if (k > 0) out.add(k);
    }

    /** 정상 도착 뒤(상대를 기다릴 때·정상 단계): 정상 평지 아래로 떨어지면 정상 평지 위에 다시 세운다 (lock 안) */
    private void summitSafetyLocked() {
        MapData.Checkpoint top = map.checkpoint(GameConfig.SUMMIT_INDEX);
        if (top == null) return;
        if (climber.playerY() / ScratchClimber.PX_PER_M < top.y() - SUMMIT_FALL_M) {
            backOnSummitFloorLocked(top); // 정상 평지 위에 다시 세운다 (그 뒤로도 계속 움직일 수 있다)
            climber.snapCamera();
            curSnap = climber.snapshot();
            prevSnap = curSnap;
        }
    }

    // ---- 12주차 후반: 망치 내밀어 끌어올리기 ----
    private volatile double helpReach = 1;
    private volatile boolean helpHeavy;
    private volatile java.util.function.Supplier<double[]> hangAnchor;

    @Override
    public void setHelpReach(double reachScale, boolean heavy) {
        helpReach = reachScale > 0 ? reachScale : 1;
        helpHeavy = heavy;
    }

    @Override
    public void setHangAnchor(java.util.function.Supplier<double[]> anchor) {
        hangAnchor = anchor;
    }

    /** 지금 매달려 끌려가는 중인지 (그림·테스트용) */
    public boolean isHanging() {
        return hangAnchor != null;
    }

    /** 재질을 살필 반경 (m): 망치 머리·몸 바닥 둘레 이만큼 안의 지형 */
    private static final double MATERIAL_PROBE_M = 0.22;

    /**
     * 재질별 효과음 (12주차): 망치가 닿은 소리(hit·hardhit·impact)는 망치 머리 자리, 몸이 닿은 소리(clunk·scrape)는
     * 몸 바닥 자리의 지형 재질을 붙여 "hit_metal" 처럼 바꾼다. SoundManager 가 hit_metal1~3.wav 를 찾고, 없으면 원래 소리.
     * 재질: rock(바위·콘크리트·얼음) / wood / metal(철판·협동 장치) / box
     */
    private void tagMaterials(List<SoundEvent> sounds, ScratchClimber.Snapshot s) {
        for (int i = 0; i < sounds.size(); i++) {
            SoundEvent e = sounds.get(i);
            double x, y;
            switch (e.name()) {
                case ClimbSounds.HIT, ClimbSounds.HARDHIT, ClimbSounds.IMPACT -> {
                    x = s.hx() / ScratchClimber.PX_PER_M;
                    y = s.hy() / ScratchClimber.PX_PER_M;
                }
                case ClimbSounds.CLUNK, ClimbSounds.SCRAPE -> {
                    x = s.px() / ScratchClimber.PX_PER_M;
                    y = s.py() / ScratchClimber.PX_PER_M + GameConfig.BODY_BOTTOM;
                }
                default -> {
                    continue;
                }
            }
            String mat = materialAt(map, x, y);
            if (mat != null) sounds.set(i, new SoundEvent(e.name() + "_" + mat, e.strength()));
        }
    }

    /** (x, y) 둘레 지형의 재질 소리 이름 (rock / wood / metal / box). 아무것도 없으면 null */
    static String materialAt(MapData m, double x, double y) {
        if (m == null) return null;
        java.awt.geom.Rectangle2D probe = new java.awt.geom.Rectangle2D.Double(
                x - MATERIAL_PROBE_M, y - MATERIAL_PROBE_M, 2 * MATERIAL_PROBE_M, 2 * MATERIAL_PROBE_M);
        List<java.awt.Shape> terrain = m.terrain();
        for (int i = 0; i < terrain.size(); i++) {
            java.awt.Shape t = terrain.get(i);
            if (t.getBounds2D().intersects(probe) && t.intersects(probe)) {
                return switch (m.terrainKinds().get(i)) {
                    case MapData.KIND_WOOD -> "wood";
                    case MapData.KIND_METAL -> "metal";
                    case MapData.KIND_BOX -> "box";
                    default -> "rock";
                };
            }
        }
        for (MapData.Device d : m.devices()) {
            if ((d.offShape() != null && d.offShape().intersects(probe)) || (d.onShape() != null && d.onShape().intersects(probe))) {
                return "metal"; // 문·승강판·다리는 철
            }
        }
        return null;
    }

    /** ⑤ 락 밖에서: 콜백, 소리, repaint. 다른 팀 코드에서 예외가 나도 루프는 계속 돈다 */
    private void afterTick(TickResult r) {
        flushSwitches();
        ClimbListener l = listener;
        if (l != null) {
            try {
                for (int idx : r.checkpoints()) l.onCheckpointReached(idx);
            } catch (RuntimeException e) {
                System.err.println("[game] 체크포인트 콜백 처리 중 오류: " + e);
                e.printStackTrace();
            }
            try {
                for (int savePoint : r.fellOut()) l.onFellOut(savePoint);
            } catch (RuntimeException e) {
                System.err.println("[game] 게임오버 콜백 처리 중 오류: " + e);
                e.printStackTrace();
            }
            try {
                for (double k : r.smashes()) l.onPotSmash(k);
            } catch (RuntimeException e) {
                System.err.println("[game] 항아리 내려치기 콜백 처리 중 오류: " + e);
                e.printStackTrace();
            }
        }
        BiConsumer<String, Double> sh = soundHook;
        if (sh != null) {
            for (SoundEvent s : r.sounds()) {
                try {
                    sh.accept(s.name(), s.strength());
                } catch (RuntimeException e) {
                    // 소리 쪽 오류는 무시 (게임은 계속)
                }
            }
        }
        try {
            Runnable hook = repaintHook;
            if (hook != null) hook.run();
        } catch (RuntimeException e) {
            System.err.println("[game] repaint 훅 처리 중 오류: " + e);
            e.printStackTrace();
        }
    }

    /** 지금 쓸 원본 무대 마우스 좌표 */
    double[] currentStageMouse() {
        double[] o = stageMouseOverride;
        if (o != null) return o.clone();
        ScreenPoint m = mouse;
        if (m == null) return new double[] {REST_MOUSE_X, REST_MOUSE_Y};
        Viewport v = viewport;
        return screenToStage(m.x(), m.y(), v.width(), v.height());
    }

    /**
     * 패널 안 마우스(px) → 원본 무대 좌표. 원본 1 px = 패널 높이 / 360 화면 px.
     * 가운데가 0, 오른쪽·위가 +, 무대 범위(±240, ±180)로 자른다.
     */
    static double[] screenToStage(double sx, double sy, int w, int h) {
        double scale = Math.max(1, h) / CameraFollower.STAGE_H;
        double mx = (sx - w / 2.0) / scale;
        double my = -(sy - h / 2.0) / scale;
        mx = Math.max(-ScratchClimber.STAGE_HALF_W, Math.min(ScratchClimber.STAGE_HALF_W, mx));
        my = Math.max(-ScratchClimber.STAGE_HALF_H, Math.min(ScratchClimber.STAGE_HALF_H, my));
        return new double[] {mx, my};
    }

    /**
     * 다음 체크포인트 높이에 닿았는지 (몸 기준점 y ≥ 체크포인트 y). 여러 개를 한 번에 넘었으면 번호 순서대로 하나씩.
     * 정상에 닿으면 정상 단 위에 세우고 더는 계산하지 않는다.
     */
    private void checkCheckpointsLocked(List<Integer> events) {
        double y = climber.playerY() / ScratchClimber.PX_PER_M;
        while (reached < GameConfig.SUMMIT_INDEX) {
            MapData.Checkpoint next = map.checkpoint(reached + 1);
            if (next == null || y < next.y()) break;
            reached++;
            events.add(reached);
            if (reached == GameConfig.SUMMIT_INDEX) arriveAtSummitLocked(next);
        }
    }

    /**
     * 정상 도착: 지금 x 에서 정상 높이 근처에 설 수 있으면(몸이 1 m 안에서 빠지고 2 m 안에 바닥이 있으면) 그 자리,
     * 아니면 체크포인트 자리에 세운다. 바닥 바로 위에 내려놓고, 그 뒤로는 정상 평지 위에서 자유롭게 움직인다.
     */
    private void arriveAtSummitLocked(MapData.Checkpoint cp) {
        double px = ScratchClimber.PX_PER_M;
        double x = climber.playerX(), cy = cp.y() * px;
        double y = climber.findStandY(x, cy, 40, 80);
        if (Double.isNaN(y)) {
            x = cp.x() * px;
            y = climber.findStandY(x, cy, 80, 160);
            if (Double.isNaN(y)) y = cy;
        }
        climber.standAt(x, y);
        curSnap = climber.snapshot();
        prevSnap = curSnap;
        atSummit = true;
    }

    /**
     * 정상 단계에서 평지 아래로 떨어졌을 때 정상 평지 위에 다시 세운다.
     * 떨어진 자리 바로 아래에서 바닥을 찾으면 정상 왼쪽 끝 아래 받침(G, 윗면 90.3) 같은 낮은 턱에 세워져
     * 매 프레임 그 자리에 다시 묶인다(망치를 휘둘러도 못 빠져나옴). 그래서 x 를 정상 평지 안쪽으로 당기고,
     * 찾은 자리가 여전히 평지보다 SUMMIT_FALL_M 넘게 낮으면 체크포인트 자리에 세운다.
     */
    private void backOnSummitFloorLocked(MapData.Checkpoint top) {
        double px = ScratchClimber.PX_PER_M;
        double minY = (top.y() - SUMMIT_FALL_M) * px;
        double margin = 0.6;
        double xm = Math.max(GameConfig.SUMMIT_FLOOR_X0 + margin,
                Math.min(GameConfig.SUMMIT_FLOOR_X1 - margin, climber.playerX() / px));
        double x = xm * px;
        double y = climber.findStandY(x, top.y() * px, 40, 80);
        if (Double.isNaN(y) || y < minY) {
            x = top.x() * px;
            y = climber.findStandY(x, top.y() * px, 80, 160);
            if (Double.isNaN(y) || y < minY) y = top.y() * px;
        }
        climber.standAt(x, y);
        curSnap = climber.snapshot();
        prevSnap = curSnap;
    }

    /** 맵 아래로 빠지면(원본: PLAYER Y < -180) 시작 위치로 */
    private void outOfBoundsCheckLocked() {
        if (climber.playerY() < OUT_OF_BOUNDS_Y) {
            double[] sp = spawnLocked();
            teleportLocked(sp[0], sp[1]);
        }
    }

    /**
     * 순간이동 (m). 보간이 옛 위치 → 새 위치를 미끄러지듯 그리지 않게 두 스냅샷을 같게 맞춘다.
     * 떨어짐 판정도 새로 시작한다(옮겨진 곳에서 다시 땅을 디딜 때부터).
     */
    private void teleportLocked(double x, double y) {
        if (climber == null) return;
        double px = ScratchClimber.PX_PER_M;
        climber.teleport(x * px, y * px);
        curSnap = climber.snapshot();
        prevSnap = curSnap;
        resetFallLocked();
    }

    // ==================================================================
    // 12주차: 떨어져서 게임오버, 세이브 포인트로 되돌리기, 협동 장치, 버튼·발판
    // ==================================================================

    /** 어려운 구간 z 의 떨어짐 선 (m) = 세이브 포인트 y − FALL_OUT_MARGIN_M. 몸 기준점 y 가 이 아래면 게임오버 */
    private double fallLine(MapData.HardZone z) {
        return map.savePointY(z.savePoint()) - GameConfig.FALL_OUT_MARGIN_M;
    }

    /** (x, y) m 가 들어 있는 첫 어려운 구간. 없으면 null */
    private MapData.HardZone zoneAt(double x, double y) {
        for (MapData.HardZone z : map.hardZones()) {
            if (z != null && z.area() != null && z.area().contains(x, y)) return z;
        }
        return null;
    }

    private void resetFallLocked() {
        fallZone = null;
        fellOutSent = false;
    }

    /**
     * 떨어져서 게임오버 판정 (원본 프레임마다). 원본 last contact(닿은 높이 기억)와 비슷하지만 몸이 디딘 곳만 본다.
     *   ① 마지막으로 디딘 곳이 어려운 구간 안(그 떨어짐 선보다 위)이었고, 지금 몸 기준점 y 가 떨어짐 선 아래면 → 한 번 알림
     *   ② 지금 땅을 디디고 있으면 "마지막으로 디딘 곳"을 지금 자리로 바꾸고 알림 기록을 지운다
     *      (구간 밖이거나 이미 떨어짐 선 아래에서 디뎠으면 null → 세이브 포인트 위에서 장난치다 떨어지는 건 알리지 않음)
     */
    private void checkFallOutLocked(List<Integer> out) {
        if (map.hardZones().isEmpty()) return;
        double px = ScratchClimber.PX_PER_M;
        double x = climber.playerX() / px, y = climber.playerY() / px;
        if (fallZone != null && !fellOutSent && y < fallLine(fallZone)) {
            fellOutSent = true;
            out.add(fallZone.savePoint());
        }
        if (climber.bodyOnGround()) {
            MapData.HardZone z = zoneAt(x, y);
            fallZone = (z != null && y >= fallLine(z)) ? z : null;
            fellOutSent = false;
        }
    }

    /**
     * 세이브 포인트로 되돌리기. 체크포인트 cp(0 = 시작 위치) 단 위에 세우고 속도 0, 카메라도 바로 그곳으로.
     * 도착 기록 = cp (그보다 높은 체크포인트는 다시 도착하면 다시 알린다), 정상 도착 표시 지움,
     * 떨어짐 판정·버튼 누름 초기화(누르던 것은 뗌으로 알림).
     */
    private void respawnLocked(int cp) {
        if (climber == null) return;
        int idx = Math.max(0, Math.min(cp, GameConfig.SUMMIT_INDEX - 1));
        MapData.Checkpoint c = idx > 0 ? map.checkpoint(idx) : null;
        if (c == null) idx = 0; // 맵에 그 체크포인트가 없으면 시작 위치로
        double px = ScratchClimber.PX_PER_M;
        double[] sp = c == null ? spawnLocked() : null;
        double x = (c != null ? c.x() : sp[0]) * px;
        double y0 = (c != null ? c.y() : sp[1]) * px;
        // 단 위 설 자리: 끼어 있으면 1 px 씩 위로(최대 1 m), 그다음 바닥 바로 위까지 내려 본다(최대 2 m)
        double y = climber.findStandY(x, y0, 40, 80);
        if (Double.isNaN(y)) y = y0 + 0.5 * px; // 못 찾으면 순간이동처럼 0.5 m 위에서 내려앉게
        atSummit = false;
        climber.standAt(x, y);
        climber.snapCamera();
        curSnap = climber.snapshot();
        prevSnap = curSnap;
        reached = idx;
        resetFallLocked();
        releaseSwitchesLocked();
        pushGraceUntil = frameCount + PUSH_GRACE_FRAMES;
    }

    /** 장치 상태 하나를 충돌 검사기에 넣는다 (모르는 id 는 한 번만 로그) */
    private void applyDeviceLocked(String id, boolean on) {
        TerrainCollider col = climber.collider();
        if (!col.hasDevice(id)) {
            if (unknownDeviceLogged.add(id)) System.err.println("[game] 맵에 없는 장치 id (무시): " + id);
            return;
        }
        col.setDeviceOn(id, on);
    }

    /** 장치 모양이 바뀐 뒤: 끼었으면 빼내고, 그림용 상태를 내놓는다 */
    private void afterDeviceChangeLocked() {
        if (climber.unstick()) curSnap = climber.snapshot(); // 다음 보간이 빼낸 자리까지 이어지게
        Set<String> on = new LinkedHashSet<>();
        for (MapData.Device d : map.devices()) {
            if (d != null && climber.collider().isDeviceOn(d.id())) on.add(d.id());
        }
        devicesOnView = Set.copyOf(on);
    }

    /**
     * 버튼·발판 누름 판정 (틱마다). 망치 머리(8 x 8 px)가 BUTTON 영역과, 몸 충돌 상자가 PLATE 영역과 겹치면 그 장치를 누르는 중.
     * 장치마다 "하나라도 누름"이 바뀐 것만 switchQueue 에 넣는다.
     */
    private void checkSwitchesLocked() {
        if (map.triggers().isEmpty() && pressed.isEmpty()) return;
        double px = ScratchClimber.PX_PER_M;
        double bx = climber.playerX() / px, by = climber.playerY() / px;
        double hx = climber.hammerX() / px, hy = climber.hammerY() / px;
        double hr = GameConfig.HAMMER_HEAD_RADIUS;
        Set<String> now = new LinkedHashSet<>();
        for (MapData.Trigger t : map.triggers()) {
            if (t == null || t.area() == null || t.deviceId() == null) continue;
            boolean hit;
            if (MapData.TRIGGER_BUTTON.equals(t.kind())) {
                hit = t.area().intersects(hx - hr, hy - hr, 2 * hr, 2 * hr);
            } else if (MapData.TRIGGER_PLATE.equals(t.kind())) {
                hit = t.area().intersects(bx + GameConfig.BODY_LEFT, by + GameConfig.BODY_BOTTOM,
                        GameConfig.BODY_RIGHT - GameConfig.BODY_LEFT, GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM);
            } else {
                hit = false;
            }
            if (hit) now.add(t.deviceId());
        }
        if (now.equals(pressed)) return;
        for (String id : pressed) {
            if (!now.contains(id)) switchQueue.add(new SwitchEvent(id, false));
        }
        for (String id : now) {
            if (!pressed.contains(id)) switchQueue.add(new SwitchEvent(id, true));
        }
        pressed = now;
        pressedView = Set.copyOf(now);
    }

    /** 누르던 것을 모두 뗀 것으로 (알림은 switchQueue 에) */
    private void releaseSwitchesLocked() {
        if (pressed.isEmpty()) return;
        for (String id : pressed) switchQueue.add(new SwitchEvent(id, false));
        pressed = new LinkedHashSet<>();
        pressedView = Set.of();
    }

    /**
     * 쌓인 스위치 사건을 생긴 순서대로 알린다. lock 을 잡지 않은 채로 불러야 한다.
     * switchDeliverLock 으로 한 번에 한 스레드만 알리므로 순서가 뒤바뀌지 않는다.
     */
    private void flushSwitches() {
        synchronized (switchDeliverLock) {
            while (true) {
                SwitchEvent e;
                synchronized (lock) {
                    e = switchQueue.poll();
                }
                if (e == null) return;
                ClimbListener l = listener;
                if (l == null) continue;
                try {
                    l.onSwitchChanged(e.deviceId(), e.pressed());
                } catch (RuntimeException ex) {
                    System.err.println("[game] 스위치 콜백 처리 중 오류: " + ex);
                    ex.printStackTrace();
                }
            }
        }
    }

    // ==================================================================
    // 경쟁 모드 (RACE)
    // ==================================================================

    @Override
    public void setRace(MapData map, int slot) {
        raceMap = map;
        raceSlot = Math.max(0, slot);
    }

    /** 경쟁 모드인지 */
    public boolean isRace() {
        return raceMap != null;
    }

    @Override
    public void setPushSource(Supplier<Map<Integer, PlayerState>> source) {
        pushSource = source;
    }

    @Override
    public void restartRace() {
        respawnAt(0);
    }

    @Override
    public void setHazards(mommy.common.RaceMap map, java.util.function.LongSupplier clock) {
        hazardMap = map;
        hazardClock = clock;
    }

    @Override
    public List<RaceHazards.Hazard> hazards() {
        mommy.common.RaceMap m = hazardMap;
        java.util.function.LongSupplier c = hazardClock;
        if (m == null || c == null) return List.of();
        return RaceHazards.at(m, c.getAsLong());
    }

    /** 장애물(벽돌·나무통·쇠공)이 내 항아리에 닿으면 세게 밀고 "쾅" */
    private void applyHazardsLocked(List<SoundEvent> sounds) {
        if (climber == null || frameCount < pushGraceUntil || frameCount - lastHazardHit < HAZARD_GAP) return;
        List<RaceHazards.Hazard> list = hazards();
        if (list.isEmpty()) return;
        double px = ScratchClimber.PX_PER_M;
        double cx = climber.playerX() / px + PUSH_CX, cy = climber.playerY() / px + PUSH_CY;
        for (RaceHazards.Hazard h : list) {
            double[] p = RaceHazards.pushOf(h, cx, cy, PUSH_RX, PUSH_RY);
            if (p == null) continue;
            climber.push(p[0] * px, p[1] * px);
            lastHazardHit = frameCount;
            sounds.add(new SoundEvent(ClimbSounds.HARDHIT, 1.0));
            return;
        }
    }

    /** 출발 자리 (m). 경쟁 모드면 자리 번호만큼 비킨 자리 */
    private double[] spawnLocked() {
        if (raceMap != null) return raceSpawnLocked(map != null ? map : raceMap);
        return new double[] {map.spawnX(role), map.spawnY()};
    }

    /**
     * 경쟁 출발 자리: 자리 번호 0, 2, 4, 6 은 엄마 자리에서, 1, 3, 5, 7 은 아빠 자리에서 RACE_SPAWN_STEP 씩 오른쪽.
     * 그 자리에 설 수 없으면(벽·계단 속) 맵의 기본 자리.
     */
    private double[] raceSpawnLocked(MapData m) {
        Role look = raceSlot % 2 == 0 ? Role.MOM : Role.DAD;
        double base = m.spawnX(look);
        double x = base + (raceSlot / 2) * RACE_SPAWN_STEP;
        double px = ScratchClimber.PX_PER_M;
        if (climber != null && x > 0.5 && x < m.width() - 0.5) {
            double y = climber.findStandY(x * px, m.spawnY() * px, 20, 80);
            if (!Double.isNaN(y) && Math.abs(y / px - m.spawnY()) < 0.6) return new double[] {x, y / px};
        }
        return new double[] {base, m.spawnY()};
    }

    private static Set<String> deviceIds(MapData m) {
        Set<String> ids = new LinkedHashSet<>();
        for (MapData.Device d : m.devices()) ids.add(d.id());
        return Set.copyOf(ids);
    }

    /**
     * 남의 망치에 밀림 (원본 프레임마다, climber.frame 직전). 서버를 거치지 않고 받은 STATE(100 ms 보간)의 망치 머리로 판단한다.
     *   ① 망치 머리가 내 항아리 판정 타원 안이면 머리 → 내 몸 방향으로 민다 (깊을수록 세게, PUSH_BASE)
     *   ② 그 망치가 나를 향해 빠르게 움직이고 있었으면 더 세게 (PUSH_SWING × 빠르기). 세게 맞는 건 PUSH_HARD_GAP 프레임에 한 번
     *   한 번에 PUSH_MAX 까지. 세게 맞으면 "쾅" 소리.
     */
    private void applyPushesLocked(List<SoundEvent> sounds) {
        Supplier<Map<Integer, PlayerState>> src = pushSource;
        if (src == null || climber == null) return;
        Map<Integer, PlayerState> others;
        try {
            others = src.get();
        } catch (RuntimeException e) {
            return;
        }
        if (others == null) return;
        lastHeads.keySet().retainAll(others.keySet());
        double px = ScratchClimber.PX_PER_M;
        double cx = climber.playerX() / px + PUSH_CX, cy = climber.playerY() / px + PUSH_CY;
        double totalX = 0, totalY = 0;
        boolean grace = frameCount < pushGraceUntil;
        for (Map.Entry<Integer, PlayerState> e : others.entrySet()) {
            PlayerState o = e.getValue();
            if (o == null) continue;
            double hx = o.hammerHeadX(), hy = o.hammerHeadY();
            if (!Double.isFinite(hx) || !Double.isFinite(hy)) continue;
            double[] prev = lastHeads.put(e.getKey(), new double[] {hx, hy});
            double vx = prev == null ? 0 : hx - prev[0], vy = prev == null ? 0 : hy - prev[1];
            if (Math.hypot(vx, vy) > 1.5) vx = vy = 0; // 순간이동·다시 시작은 휘두름이 아니다
            if (grace) continue; // 머리 자리만 기억해 둔다
            double ex = (cx - hx) / PUSH_RX, ey = (cy - hy) / PUSH_RY;
            double d = Math.sqrt(ex * ex + ey * ey);
            if (d >= 1) continue;
            double nx = cx - hx, ny = cy - hy, nl = Math.hypot(nx, ny);
            if (nl < 1e-6) {
                nx = vx;
                ny = vy;
                nl = Math.hypot(nx, ny);
                if (nl < 1e-6) {
                    nx = 0;
                    ny = 1;
                    nl = 1;
                }
            }
            nx /= nl;
            ny /= nl;
            double strength = PUSH_BASE * (1 - d);
            double toward = vx * nx + vy * ny; // 머리가 나를 향해 움직인 거리 (m/원본 프레임)
            Long last = lastHardPush.get(e.getKey());
            boolean hard = toward > 0.04 && (last == null || frameCount - last >= PUSH_HARD_GAP);
            if (hard) {
                strength += PUSH_SWING * toward;
                lastHardPush.put(e.getKey(), frameCount);
                sounds.add(new SoundEvent(ClimbSounds.HARDHIT, Math.min(1, 0.35 + toward * 2.5)));
            }
            strength = Math.min(PUSH_MAX, strength);
            totalX += nx * strength;
            totalY += ny * strength;
        }
        double t = Math.hypot(totalX, totalY);
        if (t <= 0) return;
        if (t > PUSH_MAX) {
            totalX *= PUSH_MAX / t;
            totalY *= PUSH_MAX / t;
        }
        climber.push(totalX * px, totalY * px);
    }

    private void handleKeyLocked(int keyCode) {
        if (climber == null) return;
        if (raceMap != null) return; // 경쟁 모드: 순간이동 디버그 키는 막는다 (기록이 공정하게)
        if (keyCode == KeyEvent.VK_F9) {
            // 다음 체크포인트 위로 (시연·테스트용)
            int next = Math.min(reached + 1, GameConfig.SUMMIT_INDEX);
            MapData.Checkpoint cp = map.checkpoint(next);
            if (cp != null) teleportLocked(cp.x(), cp.y() + 0.5);
        } else if (keyCode == KeyEvent.VK_F10) {
            // 시작 위치로
            teleportLocked(map.spawnX(role), map.spawnY());
        }
    }

    /** 보간한 상태를 불변 객체로 내놓는다. t = 0 이면 앞 프레임, 1 이면 지금 프레임 */
    private void publishLocked(double t) {
        ScratchClimber.Snapshot s = ScratchClimber.Snapshot.lerp(prevSnap, curSnap, t);
        localState = s.toPlayerState();
        Viewport v = viewport;
        MapData m = map;
        camera = CameraFollower.view(s.camX(), s.camY(), v.width(), v.height(), m.width(), m.height());
        reachedView = reached;
        summitView = atSummit;
    }

    // ==================================================================
    // 다른 스레드(EDT)에서 오는 입력
    // ==================================================================

    @Override
    public void setListener(ClimbListener listener) {
        this.listener = listener;
    }

    @Override
    public void setRepaintHook(Runnable hook) {
        this.repaintHook = hook;
    }

    @Override
    public void setViewportSize(int width, int height) {
        if (width > 0 && height > 0) viewport = new Viewport(width, height);
    }

    @Override
    public void setMouseScreenPosition(double screenX, double screenY) {
        mouse = new ScreenPoint(screenX, screenY);
    }

    @Override
    public void keyPressed(int keyCode) {
        if (keyCode == KeyEvent.VK_F8) {
            // 손맛 조정 슬라이더 창 (계산과 상관없으니 게임 루프를 거치지 않고 바로 EDT 에서 연다)
            SwingUtilities.invokeLater(() -> TuningWindow.open(tuning));
            return;
        }
        synchronized (lock) {
            if (climber == null) return;
            if (running) {
                pendingKeys.add(keyCode);
            } else {
                handleKeyLocked(keyCode);
                publishLocked(1);
            }
        }
    }

    @Override
    public void teleport(double x, double y) {
        synchronized (lock) {
            if (climber == null) return;
            if (running) {
                pendingTeleport = new double[] {x, y};
            } else {
                teleportLocked(x, y);
                publishLocked(1);
            }
        }
    }

    /** 협동 장치 상태 (서버 DEVICE). 루프가 돌면 다음 틱에, 멈춰 있으면 바로 충돌 모양을 바꾼다 */
    @Override
    public void setDeviceState(String deviceId, boolean on) {
        if (deviceId == null) return;
        synchronized (lock) {
            if (climber == null) return;
            if (running) {
                pendingDevices.remove(deviceId); // 같은 장치는 마지막 값만, 받은 순서 유지
                pendingDevices.put(deviceId, on);
            } else {
                applyDeviceLocked(deviceId, on);
                afterDeviceChangeLocked();
                publishLocked(1);
            }
        }
    }

    /**
     * 세이브 포인트로 되돌리기 (서버 RESPAWN). 루프가 돌면 다음 틱에, 멈춰 있으면(게임오버 화면 중) 바로.
     * 누르던 버튼·발판의 뗌 알림은 바로 반영한 경우 이 스레드에서 한다.
     */
    @Override
    public void respawnAt(int checkpointIndex) {
        boolean now;
        synchronized (lock) {
            if (climber == null) return;
            now = !running;
            if (now) {
                respawnLocked(checkpointIndex);
                publishLocked(1);
            } else {
                pendingRespawn = checkpointIndex;
            }
        }
        if (now) flushSwitches();
    }

    // ==================================================================
    // ClimbView (아무 스레드에서 읽기)
    // ==================================================================

    @Override
    public MapData getMap() {
        return map;
    }

    @Override
    public PlayerState getLocalState() {
        return localState;
    }

    @Override
    public CameraView getCamera() {
        return camera;
    }

    @Override
    public int getReachedCheckpoint() {
        return reachedView;
    }

    @Override
    public boolean isAtSummit() {
        return summitView;
    }

    /** 장치가 켜져 있는지 (충돌에 반영된 상태, 그리기용). 모르는 id 면 false */
    @Override
    public boolean isDeviceOn(String deviceId) {
        return deviceId != null && devicesOnView.contains(deviceId);
    }

    /** 내 망치·몸이 지금 누르고 있는 장치 id (불변) */
    @Override
    public Set<String> pressedDevices() {
        return pressedView;
    }

    // ==================================================================
    // 테스트·샌드박스용
    // ==================================================================

    /** 테스트용: 루프 스레드가 살아 있는지 */
    boolean isLoopAlive() {
        synchronized (lock) {
            return loopThread != null && loopThread.isAlive();
        }
    }

    /** 테스트용: 계산기 (루프를 안 돌릴 때만 만진다) */
    ScratchClimber climber() {
        synchronized (lock) {
            return climber;
        }
    }
}
