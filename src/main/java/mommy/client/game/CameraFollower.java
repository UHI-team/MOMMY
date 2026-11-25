package mommy.client.game;

import mommy.client.api.CameraView;
import mommy.common.GameConfig;

/**
 * 카메라: 원본 "Get Scroll" 블록으로 망치 쥔 점을 부드럽게 따라간다.
 * (출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0 의
 *  Player 스프라이트 "t = Get Scroll d divide cap" 과 Tick Player 의 카메라 부분을 옮김)
 *
 *   매 원본 프레임(1/30 초):  _camera += GetScroll(목표 - _camera, 1500, 40)
 *     · 차이 d 가 3 px 이하면 움직이지 않는다(작은 흔들림 무시)
 *     · d 가 클수록 더 큰 비율로 따라간다: 비율 = (|d| + 25) / 1500 (1 을 넘으면 1)
 *     · 한 프레임에 최대 40 px(=1 m), sin 곡선으로 부드럽게 줄인다
 *
 * 화면 크기: 원본 무대 세로 360 px = 9 m 가 패널 높이에 꼭 맞게 pixelsPerMeter = 패널 높이 / 9.
 * 경계: 원본은 CAMERA Y ≥ 0 만 막았다. 우리는 맵 바깥(아래·옆·위)을 비추지 않게 내놓는 값만 자른다
 *       (따라가는 상태 _camera 자체는 자르지 않는다 — 원본과 같다).
 *
 * 내부 단위는 원본 px. 게임 루프 스레드에서만 쓴다.
 *
 * 담당: 게임플레이팀(조작)
 */
final class CameraFollower {

    /** 원본 Get Scroll 의 divide, cap */
    static final double SCROLL_DIVIDE = 1500, SCROLL_CAP = 40;
    /** 원본 무대 크기 (px) */
    static final double STAGE_W = 480, STAGE_H = 360;
    /** 화면 세로에 보이는 월드 높이 (m) = 무대 세로 360 px ÷ 40 = 9 m */
    static final double VIEW_HEIGHT_M = STAGE_H / GameConfig.SCRATCH_PX_PER_M;

    /** 원본 _camera x, _camera y (px) */
    private double camX, camY;

    /** 바로 (x, y) px 를 비춘다. 원본 Game Loop 처음: _camera x = PLAYER X */
    void snapTo(double x, double y) {
        camX = x;
        camY = y;
    }

    /** 원본 Tick Player 의 카메라 부분. 목표(망치 쥔 점 PLAYER + (cox, coy))를 한 프레임 따라간다 */
    void follow(double targetX, double targetY) {
        camX += getScroll(targetX - camX, SCROLL_DIVIDE, SCROLL_CAP);
        camY += getScroll(targetY - camY, SCROLL_DIVIDE, SCROLL_CAP);
    }

    double x() {
        return camX;
    }

    double y() {
        return camY;
    }

    /**
     * 원본: define t = Get Scroll (d, divide, cap). 이번 프레임에 카메라가 움직일 양(px).
     */
    static double getScroll(double d, double divide, double cap) {
        if (Math.abs(d) > 3) {
            double tx = (Math.abs(d) + 25) / divide;
            double t;
            if (tx > 1) {
                t = d * 1;
            } else {
                t = d * tx;
            }
            if (Math.abs(t) > cap) {
                t = cap * (t / Math.abs(t));
            }
            t = cap * Math.sin(Math.toRadians((Math.abs(t) / cap) * 90)); // Scratch 의 sin 은 도(degree) 단위
            if (d < 0) {
                t = 0 - t;
            }
            return t;
        }
        return 0;
    }

    static double pixelsPerMeter(int viewH) {
        return Math.max(1, viewH) / VIEW_HEIGHT_M;
    }

    /**
     * 카메라 px 위치 (camPxX, camPxY) → 화면에 내놓을 CameraView (m).
     * 화면 가장자리가 맵 밖으로 나가지 않게 가운데를 자른다 (맵이 화면보다 작으면 맵 가운데).
     */
    static CameraView view(double camPxX, double camPxY, int viewW, int viewH, double mapW, double mapH) {
        double ppm = pixelsPerMeter(viewH);
        double halfW = Math.max(1, viewW) / ppm / 2;
        double halfH = Math.max(1, viewH) / ppm / 2;
        double cx = camPxX / GameConfig.SCRATCH_PX_PER_M;
        double cy = camPxY / GameConfig.SCRATCH_PX_PER_M;
        cx = (mapW <= 2 * halfW) ? mapW / 2 : Math.max(halfW, Math.min(mapW - halfW, cx));
        cy = (mapH <= 2 * halfH) ? mapH / 2 : Math.max(halfH, Math.min(mapH - halfH, cy));
        return new CameraView(cx, cy, ppm);
    }
}
