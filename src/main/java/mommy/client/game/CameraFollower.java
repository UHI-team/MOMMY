package mommy.client.game;

import mommy.client.api.CameraView;

/**
 * 내 항아리를 부드럽게 따라가는 카메라. 매 틱 update() 로 새 CameraView(불변)를 만든다.
 *
 *  - 확대: 화면 세로에 VIEW_HEIGHT_M(15 m)이 들어오도록 pixelsPerMeter = 화면 높이 / 15.
 *  - 따라가기: 목표(항아리 + 위쪽으로 조금)와의 차이를 매 틱 일정 비율만큼 줄인다.
 *        center += (목표 - center) · (1 - e^(-FOLLOW_RATE · dt))
 *    → 프레임 수와 상관없이 약 1/FOLLOW_RATE 초 만에 대부분 따라붙는다.
 *  - 경계: 화면이 맵 밖을 비추지 않게 가운데 좌표를 맵 안쪽으로 자른다
 *    (맵이 화면보다 좁으면 맵 가운데에 고정).
 *
 * 게임 루프 스레드에서만 쓴다.
 *
 * 담당: 게임플레이팀
 */
final class CameraFollower {

    /** 화면 세로에 보이는 월드 높이 (m) */
    static final double VIEW_HEIGHT_M = 15;
    /** 따라가는 빠르기 (1/s) */
    static final double FOLLOW_RATE = 5.0;
    /** 위쪽을 조금 더 보여 준다 (오를 곳이 보이게) */
    static final double LOOK_UP_M = 1.5;

    private final double mapWidth;
    private final double mapHeight;
    private double cx;
    private double cy;

    CameraFollower(double mapWidth, double mapHeight) {
        this.mapWidth = mapWidth;
        this.mapHeight = mapHeight;
    }

    /** 부드럽게 따라가지 않고 바로 (x, y) 를 비춘다 (게임 시작 때) */
    void snapTo(double x, double y, int viewW, int viewH) {
        cx = x;
        cy = y + LOOK_UP_M;
        clamp(viewW, viewH);
    }

    /** 한 틱 진행하고 새 카메라 값을 돌려준다 */
    CameraView update(double targetX, double targetY, double dt, int viewW, int viewH) {
        double k = 1 - Math.exp(-FOLLOW_RATE * dt);
        cx += (targetX - cx) * k;
        cy += (targetY + LOOK_UP_M - cy) * k;
        clamp(viewW, viewH);
        return current(viewH);
    }

    /** 지금 카메라 값 */
    CameraView current(int viewH) {
        return new CameraView(cx, cy, pixelsPerMeter(viewH));
    }

    static double pixelsPerMeter(int viewH) {
        return Math.max(1, viewH) / VIEW_HEIGHT_M;
    }

    /** 화면 가장자리가 맵 밖으로 나가지 않게 가운데를 자른다 */
    private void clamp(int viewW, int viewH) {
        double ppm = pixelsPerMeter(viewH);
        double halfW = Math.max(1, viewW) / ppm / 2;
        double halfH = Math.max(1, viewH) / ppm / 2;
        cx = (mapWidth <= 2 * halfW) ? mapWidth / 2 : Math.max(halfW, Math.min(mapWidth - halfW, cx));
        cy = (mapHeight <= 2 * halfH) ? mapHeight / 2 : Math.max(halfH, Math.min(mapHeight - halfH, cy));
    }
}
