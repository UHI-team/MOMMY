package mommy.client.ui.preview;

import java.awt.event.KeyEvent;
import java.awt.geom.Point2D;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbGame;
import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 미리보기·테스트용 가짜 등반 게임. 물리 계산은 하지 않는다(진짜는 게임플레이팀의 PotClimbGame).
 *  - 망치는 마우스 쪽을 가리킨다
 *  - 방향키로 캐릭터를 움직이고, F9 로 다음 체크포인트로 순간이동한다
 *  - 카메라는 캐릭터를 부드럽게 따라간다
 * 테스트에서는 루프를 돌리지 않고 setState() 로 원하는 순간을 만든 뒤 그린다.
 *
 * 담당: 연출·UI팀
 */
public class PreviewClimbGame implements ClimbGame {

    /** 미리보기 카메라 배율 (1m = 48px) */
    public static final double PPM = 48;

    private volatile MapData map;
    private volatile PlayerState state;
    private volatile CameraView camera;
    private volatile int reached;
    private volatile Runnable repaintHook = () -> { };
    private volatile ClimbListener listener;
    private volatile int viewW = 1024, viewH = 720;
    private volatile double mouseX = -1, mouseY = -1;
    private volatile boolean running;
    private Thread loop;

    @Override
    public void setup(Role myRole) {
        map = PreviewData.map();
        state = new PlayerState(map.spawnX(myRole), map.spawnY(), 0, 0.9, 1.6, 0, 0);
        reached = 0;
        snapCamera();
    }

    /** 테스트용: 상태를 직접 정하고 카메라를 바로 맞춘다 */
    public void setState(PlayerState s) {
        state = s;
        snapCamera();
    }

    /** 테스트용: 도착한 체크포인트 번호 */
    public void setReached(int index) {
        reached = index;
    }

    private void snapCamera() {
        PlayerState s = state;
        if (s != null) camera = new CameraView(s.x(), s.y() + 1.0, PPM);
    }

    @Override
    public synchronized void resume() {
        if (running) return;
        running = true;
        loop = new Thread(this::run, "preview-game");
        loop.setDaemon(true);
        loop.start();
    }

    @Override
    public synchronized void pause() {
        running = false;
    }

    @Override
    public void shutdown() {
        pause();
    }

    /** 초당 60번: 망치가 마우스를 향하고, 카메라가 따라가고, 체크포인트 판정 */
    private void run() {
        long t0 = System.nanoTime();
        while (running) {
            PlayerState s = state;
            CameraView cam = camera;
            if (s != null && cam != null) {
                double t = (System.nanoTime() - t0) / 1e9;
                double ang = s.hammerAngle(), len = s.hammerLen();
                if (mouseX >= 0) {
                    Point2D.Double m = cam.toWorld(mouseX, mouseY, viewW, viewH);
                    ang = Math.atan2(m.y - s.y(), m.x - s.x());
                    len = Math.max(GameConfig.HAMMER_MIN_LEN, Math.min(GameConfig.HAMMER_MAX_LEN, Math.hypot(m.x - s.x(), m.y - s.y())));
                }
                s = new PlayerState(s.x(), s.y(), 0.08 * Math.sin(t * 1.3), ang, len, 0, 0);
                state = s;
                double cx = cam.centerX() + (s.x() - cam.centerX()) * 0.08;
                double cy = cam.centerY() + (s.y() + 1.0 - cam.centerY()) * 0.08;
                camera = new CameraView(cx, cy, PPM);
                checkCheckpoints(s);
            }
            repaintHook.run();
            try {
                Thread.sleep(1000 / GameConfig.GAME_HZ);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void checkCheckpoints(PlayerState s) {
        MapData m = map;
        if (m == null) return;
        while (reached < GameConfig.SUMMIT_INDEX) {
            MapData.Checkpoint next = m.checkpoint(reached + 1);
            if (next == null || s.y() < next.y()) break;
            reached = next.index();
            ClimbListener l = listener;
            if (l != null) l.onCheckpointReached(reached);
        }
    }

    @Override
    public void setListener(ClimbListener listener) {
        this.listener = listener;
    }

    @Override
    public void setRepaintHook(Runnable hook) {
        repaintHook = hook != null ? hook : () -> { };
    }

    @Override
    public void setViewportSize(int width, int height) {
        viewW = width;
        viewH = height;
    }

    @Override
    public void setMouseScreenPosition(double screenX, double screenY) {
        mouseX = screenX;
        mouseY = screenY;
    }

    @Override
    public void keyPressed(int keyCode) {
        PlayerState s = state;
        if (s == null) return;
        switch (keyCode) {
            case KeyEvent.VK_UP -> state = s.movedTo(s.x(), s.y() + 1.0);
            case KeyEvent.VK_DOWN -> state = s.movedTo(s.x(), Math.max(map.spawnY(), s.y() - 1.0));
            case KeyEvent.VK_LEFT -> state = s.movedTo(s.x() - 1.0, s.y());
            case KeyEvent.VK_RIGHT -> state = s.movedTo(s.x() + 1.0, s.y());
            case KeyEvent.VK_F9 -> {
                MapData.Checkpoint cp = map.checkpoint(Math.min(GameConfig.SUMMIT_INDEX, reached + 1));
                if (cp != null) teleport(cp.x(), cp.y() + 0.5);
            }
            default -> { }
        }
    }

    @Override
    public void teleport(double x, double y) {
        PlayerState s = state;
        if (s != null) state = s.movedTo(x, y);
    }

    @Override
    public MapData getMap() {
        return map;
    }

    @Override
    public PlayerState getLocalState() {
        return state;
    }

    @Override
    public CameraView getCamera() {
        return camera;
    }

    @Override
    public int getReachedCheckpoint() {
        return reached;
    }

    @Override
    public boolean isAtSummit() {
        return reached >= GameConfig.SUMMIT_INDEX;
    }
}
