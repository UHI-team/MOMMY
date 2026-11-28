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

/**
 * 마우스로 둘러보기 (오버워치처럼). Swing EDT 에서만 쓴다.
 *
 * 잡기(capture) 모드: 화면을 클릭하면 커서를 숨기고, 마우스가 움직인 만큼 시선을 돌린다.
 *   커서가 화면 가장자리에 닿으면 더 못 움직이므로, 가운데에서 RECENTER_FRACTION 만큼 벗어나면
 *   java.awt.Robot 으로 커서를 다시 가운데로 옮긴다. 그 순간 생기는 "되돌림" 움직임은 세지 않는다
 *   (되돌린 뒤 가운데 근처에서 온 첫 이벤트부터 다시 센다).
 *   Esc·창 비활성·채팅 열기 → 풀기(release), 커서가 다시 보인다.
 *
 * 맥 확인 (2026-11-28, macOS 27, Apple M4): Robot.mouseMove 가 권한 창 없이 동작했다
 *   (Claude 앱에서 띄운 JVM, 패키지 MOMMY.app 을 open 으로 띄운 경우 둘 다 — 3D팀_결과.md 참고).
 *   되돌림이 안 먹는 환경(권한 거부 등)이면 처음 몇 번 되돌림 뒤 커서 위치를 확인해서 DRAG 모드로 바꾼다:
 *   마우스 버튼을 누른 채 끌면 둘러보고, 커서는 보인다. ← → 키로도 돌 수 있다(EscapePanel).
 *
 * 담당: 허윤(조작)
 */
final class MouseLook {

    enum Mode { ROBOT, DRAG }

    /** 마우스 1 px 당 도는 각도 (도). [ ] 키로 바꾼다 */
    static final double DEFAULT_SENSITIVITY = 0.12;
    /** 가운데에서 이만큼(패널 크기 비율) 벗어나면 되돌린다 */
    static final double RECENTER_FRACTION = 0.22;

    interface Sink {
        void look(double dyaw, double dpitch);
    }

    private final Component area;
    private final Sink sink;
    private Robot robot;
    private Mode mode = Mode.ROBOT;
    private boolean captured;
    private double sensitivity = DEFAULT_SENSITIVITY;
    private boolean invertY;

    // 마지막으로 본 커서 위치 (화면 좌표)
    private int lastX, lastY;
    private boolean haveLast;
    /** 되돌린 직후: 가운데 근처 이벤트가 올 때까지 움직임을 세지 않음 */
    private boolean awaitingWarp;
    private long warpAt;
    private int warpX, warpY;
    // 되돌림이 먹는지 확인
    private int warpChecks;
    private int warpFailures;
    private boolean dragging;
    private final Cursor blank;

    MouseLook(Component area, Sink sink) {
        this.area = area;
        this.sink = sink;
        try {
            robot = new Robot();
        } catch (AWTException | SecurityException e) {
            robot = null;
            mode = Mode.DRAG;
            System.err.println("[3D] Robot 을 쓸 수 없어 끌어서 둘러보기로: " + e);
        }
        if (Boolean.getBoolean("mommy.fps.drag")) mode = Mode.DRAG; // 개발용: -Dmommy.fps.drag=true
        blank = Toolkit.getDefaultToolkit().createCustomCursor(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB),
                new Point(0, 0), "blank");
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

    boolean invertY() {
        return invertY;
    }

    /** 잡기 시작 (클릭). DRAG 모드면 아무것도 안 함 */
    void capture() {
        if (mode != Mode.ROBOT || !area.isShowing()) return;
        captured = true;
        area.setCursor(blank);
        haveLast = false;
        warpToCenter();
    }

    void release() {
        captured = false;
        dragging = false;
        area.setCursor(Cursor.getDefaultCursor());
    }

    /** mouseMoved / mouseDragged */
    void moved(MouseEvent e) {
        int x = e.getXOnScreen(), y = e.getYOnScreen();
        if (mode == Mode.DRAG) {
            if (dragging && haveLast) emit(x - lastX, y - lastY);
            lastX = x;
            lastY = y;
            haveLast = true;
            return;
        }
        if (!captured) return;
        Point c = centerOnScreen();
        if (c == null) return;
        if (awaitingWarp) {
            boolean arrived = Math.abs(x - warpX) <= 2 && Math.abs(y - warpY) <= 2;
            if (!arrived && System.currentTimeMillis() - warpAt < 120) return; // 되돌리기 전 이벤트 → 버림
            awaitingWarp = false;
            lastX = x;
            lastY = y;
            haveLast = true;
            return;
        }
        if (haveLast) emit(x - lastX, y - lastY);
        lastX = x;
        lastY = y;
        haveLast = true;
        int rx = (int) (area.getWidth() * RECENTER_FRACTION), ry = (int) (area.getHeight() * RECENTER_FRACTION);
        if (Math.abs(x - c.x) > rx || Math.abs(y - c.y) > ry) warpToCenter();
    }

    void pressed(MouseEvent e) {
        if (mode == Mode.DRAG) {
            dragging = true;
            lastX = e.getXOnScreen();
            lastY = e.getYOnScreen();
            haveLast = true;
        }
    }

    void releasedButton() {
        dragging = false;
    }

    private void emit(int dx, int dy) {
        if (dx == 0 && dy == 0) return;
        // 한 번에 너무 크게 튀는 값(창 이동·되돌림 경합)은 버린다
        if (Math.abs(dx) > 400 || Math.abs(dy) > 400) return;
        sink.look(dx * sensitivity, (invertY ? dy : -dy) * sensitivity);
    }

    private void warpToCenter() {
        Point c = centerOnScreen();
        if (c == null || robot == null) return;
        robot.mouseMove(c.x, c.y);
        warpX = c.x;
        warpY = c.y;
        warpAt = System.currentTimeMillis();
        awaitingWarp = true;
        if (warpChecks < 3) { // 처음 몇 번은 진짜로 옮겨졌는지 확인한다
            warpChecks++;
            PointerInfo pi = MouseInfo.getPointerInfo();
            Point now = pi != null ? pi.getLocation() : null;
            if (now == null || Math.abs(now.x - c.x) > 3 || Math.abs(now.y - c.y) > 3) {
                warpFailures++;
                if (warpFailures >= 2) {
                    System.err.println("[3D] 마우스를 가운데로 되돌릴 수 없어(권한?) 끌어서 둘러보기로 바꿉니다");
                    mode = Mode.DRAG;
                    release();
                }
            }
        }
    }

    private Point centerOnScreen() {
        if (!area.isShowing()) return null;
        Point p = area.getLocationOnScreen();
        return new Point(p.x + area.getWidth() / 2, p.y + area.getHeight() / 2);
    }
}
