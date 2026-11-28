package mommy.client.fps;

import java.awt.Graphics2D;

/**
 * client.fps.model 패키지가 SurfaceArt(패키지 전용)의 그림 일부를 쓰게 하는 작은 다리.
 *
 * 담당: 허윤(화면)
 */
public final class SurfaceArtBridge {

    private SurfaceArtBridge() {
    }

    /** (x, y) 에 w×h 크기로 단추 눈·꿰맨 입 인형 얼굴 */
    public static void paintDollFace(Graphics2D g, int x, int y, int w, int h, int variant) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(x, y);
        SurfaceArt.paintDollFace(g2, w, h, variant);
        g2.dispose();
    }
}
