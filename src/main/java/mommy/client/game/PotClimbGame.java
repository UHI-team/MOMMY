package mommy.client.game;

import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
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
 *   ① 다른 스레드가 맡겨 둔 요청 처리 (순간이동, 디버그 키 F9·F10)
 *   ② 짝수 틱이면 원본 프레임 하나: 마우스 → 무대 좌표 → ScratchClimber.frame(), 소리 사건 모으기,
 *      체크포인트 판정(정상이면 멈춰 고정), 맵 밖으로 떨어졌으면 시작 위치로
 *   ③ 보간한 불변 스냅샷(PlayerState, CameraView)을 volatile 필드로 내놓기
 *   ④ (락 밖에서) 체크포인트 콜백, 소리 훅, repaint 훅
 *
 * ── 마우스 ───────────────────────────────────────────────────
 *   원본 마우스 좌표 = 무대(480 x 360) 가운데 기준 위치 = "망치 쥔 점에서 망치 머리로 가고 싶은 곳".
 *   패널에서 원본 1 px = 패널 높이 / 360 화면 px 로 보고
 *     mouseX = (화면 x - 패널 가운데 x) / 배율,  mouseY = -(화면 y - 패널 가운데 y) / 배율
 *   을 무대 범위(±240, ±180)로 자른다. 카메라나 몸이 움직여도 마우스를 안 움직이면 값은 그대로다.
 *
 * ── 스레드 ───────────────────────────────────────────────────
 *   - ScratchClimber 는 lock 을 잡은 채로만 만진다. 루프가 돌 때는 사실상 루프 스레드만 만진다.
 *   - teleport·keyPressed 는 EDT 에서 온다. 루프가 돌고 있으면 요청만 저장해 두고 다음 틱 ①에서 반영,
 *     멈춰 있으면(컷신 중 등) 락을 잡고 바로 반영한다.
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

    /** 한 틱에서 생긴 일 (락 밖에서 콜백을 부르려고 모아 둔다) */
    private record TickResult(List<Integer> checkpoints, List<SoundEvent> sounds) {
        static final TickResult EMPTY = new TickResult(List.of(), List.of());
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

    private volatile ClimbListener listener;
    private volatile Runnable repaintHook;
    private volatile BiConsumer<String, Double> soundHook;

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
            role = (myRole != null) ? myRole : Role.MOM;
            MapData m = mapSource.get();
            double px = ScratchClimber.PX_PER_M;
            climber = new ScratchClimber(new TerrainCollider(m.terrain()), tuning,
                    m.spawnX(role) * px, m.spawnY() * px, m.width() * px);
            reached = 0;
            atSummit = false;
            pendingTeleport = null;
            pendingKeys.clear();
            mouse = null;
            loopTick = 0;
            curSnap = climber.snapshot();
            prevSnap = curSnap;
            map = m;
            publishLocked(1);
        }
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

    @Override
    public void pause() {
        synchronized (lock) {
            running = false;
        }
    }

    @Override
    public void shutdown() {
        stopLoop();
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
            TickResult result;
            synchronized (lock) {
                boolean waited = false;
                while (loopThread == me && !running) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        // shutdown 이면 아래 검사에서 끝난다
                    }
                    waited = true;
                }
                if (loopThread != me) return;
                if (waited) next = System.nanoTime(); // 멈췄다 다시 시작하면 시간을 새로 센다
                result = safeTickLocked();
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

        List<Integer> checkpoints = new ArrayList<>(1);
        List<SoundEvent> sounds = new ArrayList<>(2);
        int phase = (int) (loopTick % LOOP_TICKS_PER_FRAME);
        loopTick++;
        if (phase == 0 && !atSummit) {
            // ② 원본 프레임 하나
            prevSnap = curSnap;
            double[] m = currentStageMouse();
            climber.frame(m[0], m[1]);
            climber.drainEvents((name, s) -> sounds.add(new SoundEvent(name, s)));
            curSnap = climber.snapshot();
            checkCheckpointsLocked(checkpoints);
            fellOutCheckLocked();
        }
        // ③ 두 원본 프레임 사이를 보간해서 내놓기 (phase 0 → 가운데, 1 → 지금 프레임)
        publishLocked((phase + 1) / (double) LOOP_TICKS_PER_FRAME);
        return new TickResult(checkpoints, sounds);
    }

    /** ④ 락 밖에서: 콜백, 소리, repaint. 다른 팀 코드에서 예외가 나도 루프는 계속 돈다 */
    private void afterTick(TickResult r) {
        try {
            ClimbListener l = listener;
            if (l != null) {
                for (int idx : r.checkpoints()) l.onCheckpointReached(idx);
            }
        } catch (RuntimeException e) {
            System.err.println("[game] 체크포인트 콜백 처리 중 오류: " + e);
            e.printStackTrace();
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
            if (reached == GameConfig.SUMMIT_INDEX) freezeAtSummitLocked(next);
        }
    }

    /**
     * 정상 고정: 지금 x 에서 정상 높이 근처에 설 수 있으면(몸이 1 m 안에서 빠지고 2 m 안에 바닥이 있으면) 그 자리,
     * 아니면 체크포인트 자리에 세운다. 바닥 바로 위에 내려놓고 멈춘다.
     */
    private void freezeAtSummitLocked(MapData.Checkpoint cp) {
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

    /** 맵 아래로 빠지면(원본: PLAYER Y < -180) 시작 위치로 */
    private void fellOutCheckLocked() {
        if (climber.playerY() < OUT_OF_BOUNDS_Y) {
            teleportLocked(map.spawnX(role), map.spawnY());
        }
    }

    /** 순간이동 (m). 보간이 옛 위치 → 새 위치를 미끄러지듯 그리지 않게 두 스냅샷을 같게 맞춘다 */
    private void teleportLocked(double x, double y) {
        if (climber == null || atSummit) return; // 정상에서는 상대를 기다리며 고정
        double px = ScratchClimber.PX_PER_M;
        climber.teleport(x * px, y * px);
        curSnap = climber.snapshot();
        prevSnap = curSnap;
    }

    private void handleKeyLocked(int keyCode) {
        if (climber == null) return;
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
