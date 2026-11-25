package mommy.client.game;

import java.awt.event.KeyEvent;
import java.awt.geom.Point2D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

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
 *
 * 한 틱(1/60 초)에 하는 일
 *   ① 다른 스레드가 맡겨 둔 요청 처리 (순간이동, 디버그 키)
 *   ② 마우스 화면 좌표 → 카메라로 월드 좌표 → 망치 목표
 *   ③ 물리 한 스텝 (ClimbWorld: 망치 힘 + dyn4j)
 *   ④ 체크포인트 판정 (정상이면 멈춰 고정)
 *   ⑤ 카메라 따라가기, 불변 스냅샷(PlayerState, CameraView)을 volatile 필드로 내놓기
 *   ⑥ (락 밖에서) 체크포인트 콜백, repaint 훅
 *
 * 스레드
 *   - 물리 월드(ClimbWorld)는 lock 을 잡은 채로만 만진다. 루프가 돌 때는 사실상 루프 스레드만 만진다.
 *   - teleport·keyPressed 는 EDT 에서 온다. 루프가 돌고 있으면 요청만 저장해 두고 다음 틱 ①에서 반영,
 *     멈춰 있으면(컷신 중 등) 락을 잡고 바로 반영한다.
 *   - 마우스·화면 크기는 불변 값 하나로 묶어 volatile 로 받는다(x, y 가 섞이지 않게).
 *   - 그리는 쪽(EDT)은 getLocalState()/getCamera() 로 매 틱 새로 만든 불변 객체를 읽기만 한다.
 *
 * 담당: 게임플레이팀
 */
public class PotClimbGame implements ClimbGame {

    /** 한 틱 길이 (ns) */
    private static final long TICK_NANOS = 1_000_000_000L / GameConfig.GAME_HZ;
    /** 마우스를 아직 안 움직였을 때 망치 위치 (몸통 중심 기준, m) */
    private static final double REST_AIM_DX = 0.9, REST_AIM_DY = -0.1;

    private record ScreenPoint(double x, double y) {
    }

    private record Viewport(int width, int height) {
    }

    // ---- 루프 스레드 제어 (lock 으로 보호) ----
    private final Object lock = new Object();
    private Thread loopThread;
    private boolean running;

    // ---- 게임 상태 (lock 안에서만 만짐) ----
    private ClimbWorld world;
    private CameraFollower follower;
    private Role role = Role.MOM;
    private int reached;
    private boolean atSummit;
    private double[] pendingTeleport;
    private final ArrayDeque<Integer> pendingKeys = new ArrayDeque<>();

    // ---- 마우스 직결 (lock 안, 루프 스레드에서만) ----
    private ScreenPoint prevMouse;
    private double mouseVx, mouseVy;

    // ---- 입력 (EDT 가 쓰고 루프가 읽음) ----
    private volatile ScreenPoint mouse;
    private volatile Viewport viewport = new Viewport(1280, 720);
    /** 테스트용: 마우스 대신 쓸 월드 목표. null 이면 마우스 사용 */
    private volatile Point2D.Double aimOverride;
    private volatile double[] aimOverrideVel = {0, 0};

    // ---- 밖으로 내놓는 값 (불변 객체, 아무 스레드에서 읽기) ----
    private volatile MapData map;
    private volatile PlayerState localState;
    private volatile CameraView camera;
    private volatile int reachedView;
    private volatile boolean summitView;

    private volatile ClimbListener listener;
    private volatile Runnable repaintHook;

    /** 손맛 값 (F8 슬라이더 창이 바꾼다) */
    private final Tuning tuning;

    /** 이 PC 의 공용 손맛 값(Tuning.shared)을 쓴다. ClientMain 이 이걸로 만든다 */
    public PotClimbGame() {
        this(Tuning.shared());
    }

    /** 손맛 값을 직접 주는 생성자 (테스트용) */
    PotClimbGame(Tuning tuning) {
        this.tuning = tuning;
    }

    /** 이 게임이 쓰는 손맛 값 (샌드박스가 슬라이더 창을 열 때 씀) */
    public Tuning tuning() {
        return tuning;
    }

    // ==================================================================
    // 생명 주기
    // ==================================================================

    @Override
    public void setup(Role myRole) {
        stopLoop(); // 이전 판 루프가 돌고 있으면 끝낸다
        synchronized (lock) {
            role = (myRole != null) ? myRole : Role.MOM;
            MapData m = PizzeriaMap.create();
            double sx = m.spawnX(role), sy = m.spawnY();
            world = new ClimbWorld(m.terrain(), sx, sy, tuning);
            follower = new CameraFollower(m.width(), m.height());
            Viewport v = viewport;
            follower.snapTo(sx, sy, v.width(), v.height());
            reached = 0;
            atSummit = false;
            pendingTeleport = null;
            pendingKeys.clear();
            mouse = null;
            prevMouse = null;
            mouseVx = mouseVy = 0;
            map = m;
            camera = follower.current(v.height());
            publishLocked();
        }
    }

    @Override
    public void resume() {
        synchronized (lock) {
            if (world == null) return;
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
            List<Integer> events;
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
                if (waited) {
                    next = System.nanoTime(); // 멈췄다 다시 시작하면 시간을 새로 센다
                    prevMouse = null;         // 컷신 동안 움직인 마우스를 한꺼번에 속도로 치지 않게
                    mouseVx = mouseVy = 0;
                }
                events = safeTickLocked();
            }
            afterTick(events);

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

    /** 테스트용: 루프 스레드 없이 틱 하나를 지금 스레드에서 돌린다 */
    void stepOnce() {
        List<Integer> events;
        synchronized (lock) {
            events = safeTickLocked();
        }
        afterTick(events);
    }

    /** 틱 하나에서 예외가 나도 루프 스레드가 죽지 않게 (로그만 남기고 다음 틱으로) */
    private List<Integer> safeTickLocked() {
        try {
            return tickLocked();
        } catch (RuntimeException e) {
            System.err.println("[game] 틱 처리 중 오류: " + e);
            e.printStackTrace();
            return List.of();
        }
    }

    /** 테스트용: 마우스 대신 망치가 가리킬 월드 좌표. null 이면 다시 마우스를 쓴다 (마우스 속도는 0 으로 봄) */
    void setAimWorld(Point2D.Double aim) {
        setAimWorld(aim, 0, 0);
    }

    /** 테스트용: 망치 목표와 함께 "마우스를 움직이는 속도"(m/s)도 준다 (마우스 직결까지 흉내) */
    void setAimWorld(Point2D.Double aim, double mouseVx, double mouseVy) {
        aimOverride = aim;
        aimOverrideVel = new double[] {mouseVx, mouseVy};
    }

    // ==================================================================
    // 한 틱
    // ==================================================================

    /** lock 을 잡은 상태에서 부른다. 이번 틱에 새로 도착한 체크포인트 번호들을 돌려준다 */
    private List<Integer> tickLocked() {
        if (world == null) return List.of();
        // ① 맡겨 둔 요청
        Integer key;
        while ((key = pendingKeys.poll()) != null) handleKeyLocked(key);
        if (pendingTeleport != null) {
            teleportLocked(pendingTeleport[0], pendingTeleport[1]);
            pendingTeleport = null;
        }

        List<Integer> events = new ArrayList<>(1);
        if (!atSummit) {
            // ② 망치 목표, ③ 물리
            Point2D.Double aim = currentAim();
            updateMouseVelocityLocked();
            world.step(aim.x, aim.y, mouseVx, mouseVy);
            // ④ 체크포인트
            checkCheckpointsLocked(events);
            fellOutCheckLocked();
        }

        // ⑤ 카메라, 스냅샷
        PlayerState s = world.snapshot();
        Viewport v = viewport;
        camera = follower.update(s.x(), s.y(), ClimbWorld.DT, v.width(), v.height());
        publishLocked();
        return events;
    }

    /** ⑥ 락 밖에서: 콜백과 repaint. 다른 팀 코드에서 예외가 나도 루프는 계속 돈다 */
    private void afterTick(List<Integer> events) {
        try {
            ClimbListener l = listener;
            if (l != null) {
                for (int idx : events) l.onCheckpointReached(idx);
            }
            Runnable hook = repaintHook;
            if (hook != null) hook.run();
        } catch (RuntimeException e) {
            System.err.println("[game] 콜백 처리 중 오류: " + e);
            e.printStackTrace();
        }
    }

    /**
     * 마우스 직결용: 이번 틱에 마우스가 화면에서 움직인 속도를 월드 단위(m/s)로 구한다.
     * 화면 좌표만 보므로 몸이나 카메라가 움직여도 마우스를 안 움직이면 0 이다
     * (월드 목표의 변화로 구하면 몸이 움직인 것을 마우스를 움직인 것으로 착각해 스스로 커지는 되먹임이 생긴다).
     * 마우스가 창 밖에서 들어오는 등 한 번에 크게 튀면 그 틱은 0 으로 본다(갑자기 튕겨 나가지 않게).
     */
    private void updateMouseVelocityLocked() {
        ScreenPoint m = mouse;
        CameraView cam = camera;
        if (aimOverride != null) { // 테스트가 직접 준 값
            double[] v = aimOverrideVel;
            mouseVx = v[0];
            mouseVy = v[1];
            return;
        }
        if (m == null || cam == null) {
            prevMouse = m;
            mouseVx = mouseVy = 0;
            return;
        }
        double rawX = 0, rawY = 0;
        if (prevMouse != null) {
            double dx = m.x() - prevMouse.x(), dy = m.y() - prevMouse.y();
            boolean jump = Math.hypot(dx, dy) > viewport.height() * 0.25;
            if (!jump) {
                double ppm = cam.pixelsPerMeter();
                rawX = dx / ppm / ClimbWorld.DT;
                rawY = -dy / ppm / ClimbWorld.DT; // 화면은 y 아래가 +, 월드는 위가 +
            }
        }
        // 마우스 이벤트가 틱마다 고르게 오지 않으니 반씩 섞어 부드럽게
        mouseVx = 0.5 * mouseVx + 0.5 * rawX;
        mouseVy = 0.5 * mouseVy + 0.5 * rawY;
        prevMouse = m;
    }

    /** 마우스 화면 좌표 → 월드 좌표. 마우스를 아직 안 움직였으면 몸 옆에 망치를 둔다 */
    private Point2D.Double currentAim() {
        Point2D.Double o = aimOverride;
        if (o != null) return o;
        ScreenPoint m = mouse;
        CameraView cam = camera;
        if (m != null && cam != null) {
            Viewport v = viewport;
            return cam.toWorld(m.x(), m.y(), v.width(), v.height());
        }
        PlayerState s = world.snapshot();
        return new Point2D.Double(s.x() + REST_AIM_DX, s.y() + REST_AIM_DY);
    }

    /**
     * 다음 체크포인트 높이에 닿았는지. 여러 개를 한 번에 넘었으면(순간이동) 번호 순서대로 하나씩.
     * 정상에 닿으면 정상 평지 위에 똑바로 세우고 더는 물리 계산을 하지 않는다.
     */
    private void checkCheckpointsLocked(List<Integer> events) {
        double y = world.potCenter().y;
        while (reached < GameConfig.SUMMIT_INDEX) {
            MapData.Checkpoint next = map.checkpoint(reached + 1);
            if (next == null || y < next.y()) break;
            reached++;
            events.add(reached);
            if (reached == GameConfig.SUMMIT_INDEX) freezeAtSummitLocked();
        }
    }

    private void freezeAtSummitLocked() {
        double margin = GameConfig.POT_RADIUS + 0.2;
        double x = Math.max(PizzeriaMap.SUMMIT_X0 + margin,
                Math.min(PizzeriaMap.SUMMIT_X1 - margin, world.potCenter().x));
        world.teleport(x, PizzeriaMap.SUMMIT_TOP + GameConfig.POT_RADIUS);
        atSummit = true;
    }

    /** 혹시 맵 밖으로 빠지면 시작 위치로 (벽이 있어서 보통은 일어나지 않음) */
    private void fellOutCheckLocked() {
        var c = world.potCenter();
        if (c.y < -5 || c.x < -5 || c.x > map.width() + 5) {
            world.teleport(map.spawnX(role), map.spawnY());
        }
    }

    private void teleportLocked(double x, double y) {
        if (world == null || atSummit) return; // 정상에서는 상대를 기다리며 고정
        world.teleport(x, y);
        prevMouse = null; // 순간이동은 마우스를 움직인 게 아니므로 직결 속도를 0 으로
        mouseVx = mouseVy = 0;
    }

    private void handleKeyLocked(int keyCode) {
        if (world == null) return;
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

    private void publishLocked() {
        localState = world.snapshot();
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
            // 손맛 조정 슬라이더 창 (물리와 상관없으니 게임 루프를 거치지 않고 바로 EDT 에서 연다)
            SwingUtilities.invokeLater(() -> TuningWindow.open(tuning));
            return;
        }
        synchronized (lock) {
            if (world == null) return;
            if (running) {
                pendingKeys.add(keyCode);
            } else {
                handleKeyLocked(keyCode);
                publishLocked();
            }
        }
    }

    @Override
    public void teleport(double x, double y) {
        synchronized (lock) {
            if (world == null) return;
            if (running) {
                pendingTeleport = new double[] {x, y};
            } else {
                teleportLocked(x, y);
                publishLocked();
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

    /** 테스트용: 루프 스레드가 살아 있는지 */
    boolean isLoopAlive() {
        synchronized (lock) {
            return loopThread != null && loopThread.isAlive();
        }
    }
}
