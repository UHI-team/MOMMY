package mommy.client.fps;

import java.awt.AWTException;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

import javax.swing.SwingUtilities;

import javafx.application.Platform;

/**
 * 마우스로 둘러보기 (오버워치처럼). Swing EDT 에서 쓴다.
 *
 * 잡기(capture): 화면을 클릭하면 커서를 숨기고, 마우스가 움직인 만큼 시선을 돌린다.
 *   Esc·창 비활성·채팅 열기 → 풀기(release), 커서가 다시 보인다.
 *
 * 커서를 가운데로 되돌리는 방법 (가장자리에 닿아도 계속 돌 수 있게)
 *   1. WARP + JavaFX Robot (javafx.scene.robot.Robot): 가운데에서 RECENTER_FRACTION 만큼 벗어나면 가운데로 옮긴다.
 *   2. WARP + AWT Robot: 1 이 안 되는 환경이면.
 *   3. EDGE (가장자리 회전): 둘 다 안 되면 되돌리지 않는다. 창 안에서는 움직인 만큼 돌고,
 *      커서가 창 가장자리 띠(EDGE_BAND)에 들어가거나 창 밖으로 나가면 그쪽으로 계속 돈다(깊을수록 빠르게).
 *   처음 세 번 되돌릴 때 진짜로 옮겨졌는지 커서 위치로 확인해서 다음 방법으로 내려간다.
 *
 * 맥 확인 (2026-11-28, macOS 27.2, Apple M4, 3D팀_결과.md):
 *   패키지 MOMMY.app 을 open 으로 따로 띄우면 AWT Robot.mouseMove 는 커서를 못 옮긴다(0/5, 손쉬운 사용 권한이 없어서
 *   CGEventPost 가 막힘). JavaFX Robot 은 권한 창 없이 옮겨진다(3/3). 그래서 JavaFX Robot 을 먼저 쓴다.
 *   (터미널·개발 도구에서 띄운 JVM 은 그 앱의 권한을 물려받아 AWT Robot 도 되므로 시험은 꼭 open 으로 해야 한다.)
 *
 * 되돌린 순간의 "가운데로 튄" 움직임은 세지 않는다. 되돌리는 사이에 온 이벤트는 버리지 않고 나눠 센다:
 *   직전 위치에 더 가까우면 되돌리기 전 움직임(직전 위치 기준), 가운데에 더 가까우면 되돌린 뒤 움직임(가운데 기준).
 *   (예전에는 0.2초까지 버려서, 빨리 돌릴 때 되돌릴 때마다 시선이 툭툭 끊겼다)
 * 맥은 커서를 옮긴 뒤 0.25초 동안 마우스를 멈추게 해서, 옮긴 바로 뒤 MacCursor.afterWarp() 로 그 멈춤을 푼다.
 *
 * 담당: 허윤(조작)
 */
final class MouseLook {

    enum Mode { WARP, EDGE }

    /** 마우스 1 px 당 도는 각도 (도). [ ] 키로 바꾼다 */
    static final double DEFAULT_SENSITIVITY = 0.12;
    /** 가운데에서 이만큼(패널 크기 비율) 벗어나면 되돌린다 */
    static final double RECENTER_FRACTION = 0.22;
    /** EDGE: 가장자리 띠 너비 (패널 크기 비율), 가장 깊을 때 초당 도는 각도 */
    static final double EDGE_BAND = 0.1, EDGE_MAX_YAW = 200, EDGE_MAX_PITCH = 90;

    interface Sink {
        void look(double dyaw, double dpitch);
    }

    private final Component area;
    private final Sink sink;
    private Robot awtRobot;
    private javafx.scene.robot.Robot fxRobot;
    /** 0 = JavaFX Robot, 1 = AWT Robot */
    private int backend;
    private Mode mode = Mode.WARP;
    private boolean captured;
    private double sensitivity = DEFAULT_SENSITIVITY;
    private boolean invertY;

    private int lastX, lastY;
    private boolean haveLast;
    private boolean awaitingWarp;
    private long warpAt;
    private int warpX, warpY;
    private int warpChecks, warpFailures;
    private final Cursor blank;
    private Runnable onModeChange = () -> { };

    MouseLook(Component area, Sink sink) {
        this.area = area;
        this.sink = sink;
        try {
            awtRobot = new Robot();
        } catch (AWTException | SecurityException e) {
            awtRobot = null;
        }
        if (Boolean.getBoolean("mommy.fps.edge")) mode = Mode.EDGE; // 개발용: -Dmommy.fps.edge=true
        if (Boolean.getBoolean("mommy.fps.awtRobot")) backend = 1;  // 개발용: AWT Robot 먼저
        blank = Toolkit.getDefaultToolkit().createCustomCursor(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB),
                new Point(0, 0), "blank");
    }

    /** F4: 가운데 되돌리기 ↔ 가장자리 회전 바꾸기 (되돌린 직후 시선이 끊겨 느껴지는 사람용) */
    void toggleMode() {
        boolean was = captured;
        release();
        mode = mode == Mode.WARP ? Mode.EDGE : Mode.WARP;
        warpChecks = 0;
        warpFailures = 0;
        if (was) capture();
    }

    void setOnModeChange(Runnable r) {
        onModeChange = r != null ? r : () -> { };
    }

    Mode mode() {
        return mode;
    }

    boolean isCaptured() {
        return captured;
    }

    double sensitivity() {
        return sensitivity;
    }

    void setSensitivity(double s) {
        sensitivity = Math.max(0.03, Math.min(0.5, s));
    }

    void toggleInvertY() {
        invertY = !invertY;
    }

    /** 잡기 시작 (클릭) */
    void capture() {
        if (!area.isShowing()) return;
        captured = true;
        area.setCursor(blank);
        haveLast = false;
        if (mode == Mode.WARP) warpToCenter();
    }

    void release() {
        captured = false;
        awaitingWarp = false;
        area.setCursor(Cursor.getDefaultCursor());
    }

    /** mouseMoved / mouseDragged (EDT) */
    void moved(MouseEvent e) {
        if (!captured) return;
        int x = e.getXOnScreen(), y = e.getYOnScreen();
        if (mode == Mode.WARP && awaitingWarp) {
            long dc = sq(x - warpX) + sq(y - warpY), dl = haveLast ? sq(x - lastX) + sq(y - lastY) : Long.MAX_VALUE;
            if (dc <= dl) { // 되돌린 뒤: 가운데에서 움직인 만큼
                awaitingWarp = false;
                emit(x - warpX, y - warpY);
                lastX = x;
                lastY = y;
                haveLast = true;
                return;
            }
            if (System.currentTimeMillis() - warpAt > 250) awaitingWarp = false; // 되돌리기가 안 먹음 → 평소처럼
            // 되돌리기 전: 아래에서 평소처럼 센다 (다시 되돌리지는 않는다)
            if (haveLast) emit(x - lastX, y - lastY);
            lastX = x;
            lastY = y;
            haveLast = true;
            return;
        }
        if (haveLast) emit(x - lastX, y - lastY);
        lastX = x;
        lastY = y;
        haveLast = true;
        if (mode == Mode.WARP) {
            Point c = centerOnScreen();
            if (c == null) return;
            int rx = (int) (area.getWidth() * RECENTER_FRACTION), ry = (int) (area.getHeight() * RECENTER_FRACTION);
            if (Math.abs(x - c.x) > rx || Math.abs(y - c.y) > ry) warpToCenter();
        }
    }

    /**
     * EDGE 모드에서 프레임마다 (EDT 타이머, dt 초): 커서가 가장자리 띠나 창 밖이면 그쪽으로 계속 돈다.
     * 창 밖에서는 마우스 이벤트가 안 오므로 커서 위치를 직접 읽어 마지막 위치도 맞춘다.
     */
    void edgeTick(double dt) {
        if (!captured || mode != Mode.EDGE || !area.isShowing()) return;
        PointerInfo pi = MouseInfo.getPointerInfo();
        if (pi == null) return;
        Point p = pi.getLocation(), o = area.getLocationOnScreen();
        double nx = (p.x - o.x) / (double) Math.max(1, area.getWidth());
        double ny = (p.y - o.y) / (double) Math.max(1, area.getHeight());
        double yawRate = 0, pitchRate = 0;
        if (nx < EDGE_BAND) yawRate = -EDGE_MAX_YAW * Math.min(1, (EDGE_BAND - nx) / EDGE_BAND);
        else if (nx > 1 - EDGE_BAND) yawRate = EDGE_MAX_YAW * Math.min(1, (nx - (1 - EDGE_BAND)) / EDGE_BAND);
        if (ny < EDGE_BAND) pitchRate = EDGE_MAX_PITCH * Math.min(1, (EDGE_BAND - ny) / EDGE_BAND);
        else if (ny > 1 - EDGE_BAND) pitchRate = -EDGE_MAX_PITCH * Math.min(1, (ny - (1 - EDGE_BAND)) / EDGE_BAND);
        if (invertY) pitchRate = -pitchRate;
        if (yawRate != 0 || pitchRate != 0) sink.look(yawRate * dt, pitchRate * dt);
        boolean outside = nx < 0 || nx > 1 || ny < 0 || ny > 1;
        if (outside) { // 창 밖에서 움직인 것은 위에서 돈 것으로 치고, 돌아올 때 튀지 않게 기준만 옮긴다
            lastX = p.x;
            lastY = p.y;
            haveLast = true;
        }
    }

    private static long sq(int v) {
        return (long) v * v;
    }

    private void emit(int dx, int dy) {
        if (dx == 0 && dy == 0) return;
        if (Math.abs(dx) > 400 || Math.abs(dy) > 400) return; // 창 이동·되돌림 경합으로 튄 값
        sink.look(dx * sensitivity, (invertY ? dy : -dy) * sensitivity);
    }

    // ------------------------------------------------------------------
    // 가운데로 되돌리기
    // ------------------------------------------------------------------

    private void warpToCenter() {
        Point c = centerOnScreen();
        if (c == null) return;
        warpX = c.x;
        warpY = c.y;
        warpAt = System.currentTimeMillis();
        awaitingWarp = true;
        boolean check = warpChecks < 3;
        if (check) warpChecks++;
        if (backend == 0) {
            Platform.runLater(() -> {
                boolean ok;
                try {
                    if (fxRobot == null) fxRobot = new javafx.scene.robot.Robot();
                    fxRobot.mouseMove(c.x, c.y);
                    MacCursor.afterWarp(); // 맥: 옮긴 뒤 0.25초 멈춤 풀기
                    ok = !check || arrivedAt(c);
                } catch (Throwable e) {
                    ok = false;
                }
                boolean fok = ok;
                if (check || !fok) SwingUtilities.invokeLater(() -> warpChecked(fok));
            });
        } else {
            boolean ok = false;
            if (awtRobot != null) {
                awtRobot.mouseMove(c.x, c.y);
                MacCursor.afterWarp();
                ok = !check || arrivedAt(c);
            }
            if (check || !ok) warpChecked(ok);
        }
    }

    private static boolean arrivedAt(Point c) {
        PointerInfo pi = MouseInfo.getPointerInfo();
        Point now = pi != null ? pi.getLocation() : null;
        return now != null && Math.abs(now.x - c.x) <= 3 && Math.abs(now.y - c.y) <= 3;
    }

    /** 되돌림이 먹었는지 결과 (EDT). 두 번 실패하면 다음 방법으로 */
    private void warpChecked(boolean ok) {
        if (ok) return;
        warpFailures++;
        if (warpFailures < 2) return;
        warpFailures = 0;
        warpChecks = 0;
        awaitingWarp = false;
        if (backend == 0 && awtRobot != null) {
            backend = 1;
            System.err.println("[3D] JavaFX Robot 으로 커서를 못 옮겨서 AWT Robot 으로 바꿉니다");
        } else {
            mode = Mode.EDGE;
            System.err.println("[3D] 커서를 가운데로 되돌릴 수 없어(권한?) 가장자리 회전으로 바꿉니다");
            onModeChange.run();
        }
    }

    private Point centerOnScreen() {
        if (!area.isShowing()) return null;
        Point p = area.getLocationOnScreen();
        return new Point(p.x + area.getWidth() / 2, p.y + area.getHeight() / 2);
    }
}
