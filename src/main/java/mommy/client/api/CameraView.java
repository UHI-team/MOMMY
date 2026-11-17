package mommy.client.api;

import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;

/**
 * 카메라 한 순간의 값 (불변). 게임플레이팀이 매 틱 새로 만들어 내놓고, 연출·UI팀이 그릴 때 쓴다.
 *
 * 월드(m, y 위쪽 +) → 화면(px, y 아래쪽 +) 변환:
 *   sx = w/2 + (wx - centerX) * pixelsPerMeter
 *   sy = h/2 - (wy - centerY) * pixelsPerMeter
 *
 * 주의: worldToScreen() 변환을 Graphics2D 에 걸고 글자를 그리면 위아래가 뒤집힌다.
 *       글자는 toScreen() 으로 화면 좌표를 구한 뒤 변환 없이 그린다.
 *
 * @param centerX        화면 가운데에 오는 월드 x (m)
 * @param centerY        화면 가운데에 오는 월드 y (m)
 * @param pixelsPerMeter 1m 를 몇 픽셀로 그릴지
 *
 * 담당: 팀장
 */
public record CameraView(double centerX, double centerY, double pixelsPerMeter) {

    /** Graphics2D.transform() 에 걸 변환 (월드 좌표로 바로 그릴 때) */
    public AffineTransform worldToScreen(int width, int height) {
        AffineTransform t = new AffineTransform();
        t.translate(width / 2.0, height / 2.0);
        t.scale(pixelsPerMeter, -pixelsPerMeter);
        t.translate(-centerX, -centerY);
        return t;
    }

    /** 월드 좌표 → 화면 좌표 */
    public Point2D.Double toScreen(double wx, double wy, int width, int height) {
        return new Point2D.Double(
                width / 2.0 + (wx - centerX) * pixelsPerMeter,
                height / 2.0 - (wy - centerY) * pixelsPerMeter);
    }

    /** 화면 좌표 → 월드 좌표 */
    public Point2D.Double toWorld(double sx, double sy, int width, int height) {
        return new Point2D.Double(
                centerX + (sx - width / 2.0) / pixelsPerMeter,
                centerY - (sy - height / 2.0) / pixelsPerMeter);
    }
}
