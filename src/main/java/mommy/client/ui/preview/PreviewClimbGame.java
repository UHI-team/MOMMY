package mommy.client.ui.preview;

import java.awt.event.KeyEvent;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbGame;
import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 미리보기·테스트용 가짜 등반 게임. 충돌 계산은 하지 않는다(진짜는 조작팀의 PotClimbGame).
 *  - 새 조작처럼 "화면 가운데 기준 마우스 위치 = 망치 목표" (망치를 쥔 점 = 기준점 위 HAMMER_PIVOT_DY)
 *  - 화면 세로에 VIEW_HEIGHT_M(9 m)이 보이게 배율을 정한다 (조작팀 CameraView 와 같은 규칙)
 *  - 방향키로 1 m 씩 순간이동, Space 로 포물선 점프(착지 찌그러짐·휘날림 확인용), F9 로 다음 체크포인트
 *  - 카메라는 캐릭터를 부드럽게 따라간다
 *  - 협동 장치(12주차): 내 망치 머리가 버튼 영역에, 몸 상자가 발판 영역에 겹치면 눌림 → 그 장치가 켜짐(서버 흉내).
 *    setDeviceState 로 강제로 켤 수도 있다. respawnAt 은 그 체크포인트(0 = 시작) 위로 옮긴다
 * 테스트에서는 루프를 돌리지 않고 setState() 로 원하는 순간을 만든 뒤 그린다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
public class PreviewClimbGame implements ClimbGame {

    /** 화면 세로에 보이는 높이 (m). pixelsPerMeter = 화면 높이 / 이 값 */
    public static final double VIEW_HEIGHT_M = 9;

    private volatile MapData map;
    /** 경쟁 맵 (미리보기·테스트). null 이면 PreviewData.map() */
    private volatile MapData raceMap;
    private volatile mommy.common.RaceMap hazardMap;
    private volatile java.util.function.LongSupplier hazardClock;

    @Override
    public void setRace(MapData m, int slot) {
        raceMap = m;
    }

    @Override
    public void setHazards(mommy.common.RaceMap m, java.util.function.LongSupplier clock) {
        hazardMap = m;
        hazardClock = clock;
    }

    @Override
    public java.util.List<mommy.client.game.RaceHazards.Hazard> hazards() {
        mommy.common.RaceMap m = hazardMap;
        java.util.function.LongSupplier c = hazardClock;
        return m == null || c == null ? java.util.List.of() : mommy.client.game.RaceHazards.at(m, c.getAsLong());
    }
    private volatile PlayerState state;
    private volatile CameraView camera;
    private volatile int reached;
    private volatile Runnable repaintHook = () -> { };
    private volatile ClimbListener listener;
    private volatile int viewW = 1024, viewH = 720;
    private volatile double mouseX = -1, mouseY = -1;
    private volatile boolean running;
    private Thread loop;
    // Space 점프 (루프 스레드에서만)
    private double jumpVx;
    private double jumpVy;
    private double jumpFloor = Double.NaN;
    private volatile boolean jumpRequested;
    /** setDeviceState 로 강제로 켠 장치 */
    private final Map<String, Boolean> forcedOn = new ConcurrentHashMap<>();

    @Override
    public void setup(Role myRole) {
        map = raceMap != null ? raceMap : PreviewData.map();
        state = new PlayerState(map.spawnX(myRole), map.spawnY(), 0, 0.5, 1.6, 0, 0);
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
        if (s != null) camera = new CameraView(s.x(), s.y() + GameConfig.HAMMER_PIVOT_DY, ppm());
    }

    /** 1 m 가 몇 px 인가 (화면 높이 / 9 m) */
    public double ppm() {
        return Math.max(1, viewH) / VIEW_HEIGHT_M;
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

    /** 초당 60번: 망치가 마우스 목표를 향하고, 점프 중이면 포물선으로 움직이고, 카메라가 따라가고, 체크포인트 판정 */
    private void run() {
        double dt = 1.0 / GameConfig.GAME_HZ;
        while (running) {
            PlayerState s = state;
            CameraView cam = camera;
            if (s != null && cam != null) {
                double ang = s.hammerAngle(), len = s.hammerLen();
                double ppm = ppm();
                if (mouseX >= 0) {
                    // 화면 가운데 기준 마우스 위치 = 망치를 쥔 점(기준점 위 HAMMER_PIVOT_DY) 기준 망치 목표
                    double tx = (mouseX - viewW / 2.0) / ppm;
                    double ty = -(mouseY - viewH / 2.0) / ppm + GameConfig.HAMMER_PIVOT_DY;
                    ang = Math.atan2(ty, tx);
                    len = Math.max(GameConfig.HAMMER_MIN_LEN, Math.min(GameConfig.HAMMER_MAX_LEN, Math.hypot(tx, ty)));
                }
                double x = s.x(), y = s.y(), vx = 0, vy = 0;
                if (jumpRequested && Double.isNaN(jumpFloor)) {
                    jumpRequested = false;
                    jumpFloor = y;
                    jumpVx = Math.cos(ang) >= 0 ? -2.5 : 2.5; // 망치 반대쪽으로 튕겨 나감
                    jumpVy = 7.5;
                }
                if (!Double.isNaN(jumpFloor)) {
                    jumpVy -= 9.8 * dt;
                    x += jumpVx * dt;
                    y += jumpVy * dt;
                    vx = jumpVx;
                    vy = jumpVy;
                    if (y <= jumpFloor) {
                        y = jumpFloor;
                        vx = vy = 0;
                        jumpFloor = Double.NaN;
                    }
                }
                s = new PlayerState(x, y, 0, ang, len, vx, vy);
                state = s;
                double k = 1 - Math.exp(-5.0 * dt);
                double cx = cam.centerX() + (s.x() - cam.centerX()) * k;
                double cy = cam.centerY() + (s.y() + GameConfig.HAMMER_PIVOT_DY - cam.centerY()) * k;
                camera = new CameraView(cx, cy, ppm);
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
        CameraView c = camera;
        if (c != null) camera = new CameraView(c.centerX(), c.centerY(), ppm());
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
            case KeyEvent.VK_SPACE -> jumpRequested = true;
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

    // ---------------- 협동 장치 (12주차) ----------------

    @Override
    public void setDeviceState(String deviceId, boolean on) {
        forcedOn.put(deviceId, on);
    }

    @Override
    public boolean isDeviceOn(String deviceId) {
        return forcedOn.getOrDefault(deviceId, false) || pressedDevices().contains(deviceId);
    }

    /** 내 망치 머리(버튼)·몸 상자(발판)가 누르고 있는 장치 */
    @Override
    public Set<String> pressedDevices() {
        MapData m = map;
        PlayerState s = state;
        Set<String> out = new HashSet<>();
        if (m == null || s == null) return out;
        for (MapData.Trigger t : m.triggers()) {
            boolean hit;
            if (MapData.TRIGGER_PLATE.equals(t.kind())) {
                double x0 = s.x() + GameConfig.BODY_LEFT, y0 = s.y() + GameConfig.BODY_BOTTOM;
                hit = t.area().intersects(x0, y0, GameConfig.BODY_RIGHT - GameConfig.BODY_LEFT, GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM);
            } else {
                double r = GameConfig.HAMMER_HEAD_RADIUS;
                hit = t.area().intersects(s.hammerHeadX() - r, s.hammerHeadY() - r, r * 2, r * 2);
            }
            if (hit) out.add(t.deviceId());
        }
        return out;
    }

    /** 미리보기 조종판: 모든 장치를 한꺼번에 켜거나 끈다 */
    public void toggleAllDevices() {
        MapData m = map;
        if (m == null) return;
        boolean anyOff = false;
        for (MapData.Device d : m.devices()) anyOff |= !forcedOn.getOrDefault(d.id(), false);
        for (MapData.Device d : m.devices()) forcedOn.put(d.id(), anyOff);
    }

    @Override
    public void respawnAt(int checkpointIndex) {
        MapData m = map;
        if (m == null) return;
        MapData.Checkpoint cp = checkpointIndex > 0 ? m.checkpoint(checkpointIndex) : null;
        PlayerState s = state;
        double x = cp != null ? cp.x() : m.momSpawnX(), y = cp != null ? cp.y() + 0.05 : m.spawnY();
        state = s != null ? new PlayerState(x, y, 0, s.hammerAngle(), s.hammerLen(), 0, 0) : new PlayerState(x, y, 0, 0.5, 1.6, 0, 0);
        reached = Math.max(0, checkpointIndex);
        snapCamera();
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
