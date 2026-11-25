package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * 어둠·시야 제한 (P2).
 *
 * 방법: 투명 이미지(마스크)를 하나 두고 매 프레임
 *   1) 마스크 전체를 거의 불투명한 검정으로 칠한다 (strength 0.94 → 94% 가려짐)
 *   2) 빛마다 "가운데는 진하고 가장자리로 갈수록 0" 인 원형 그라데이션을
 *      AlphaComposite.DstOut 으로 칠한다. DstOut 은 "칠한 만큼 원래 그림의 불투명도를 깎는다" 는 뜻이라
 *      빛이 있는 곳만 검정에 구멍이 뚫린다. 가장자리가 부드럽게 흐려지는 것도 그라데이션 덕분.
 *   3) 구멍 뚫린 마스크를 게임 화면 위에 덮는다.
 * 빛이 여러 개 겹쳐도(나, 상대, 등불, 장식 등) 구멍이 자연스럽게 합쳐진다.
 *
 * 빛 반지름은 게임 화면에서 m 단위로 정한다(GamePanel.LIGHT_RADIUS_M 등). 화면 세로에 약 9 m 가 보이므로
 * 창 크기가 바뀌어도 빛이 덮는 "세상 크기" 는 같다. Light.meters() 가 m → px 로 바꿔 준다.
 *
 * 마스크 해상도: 절반 해상도로 만들어 늘려 덮는 방법도 재 봤지만, 소프트웨어 렌더링에서는
 * 늘려 그리는 비용이 더 커서(1024×720 한 장 8 ms → 13 ms) 화면과 1:1 로 둔다(RESOLUTION = 1).
 *
 * 담당: 연출·UI팀(그래픽)
 */
class DarknessPainter {

    /** 마스크 해상도 (화면 대비). 1 = 화면과 같은 크기 */
    static final double RESOLUTION = 1.0;

    /**
     * 빛 하나 (화면 좌표).
     *
     * @param x        가운데 x (px)
     * @param y        가운데 y (px)
     * @param radius   반지름 (px)
     * @param strength 가운데에서 어둠을 얼마나 걷어 낼지 (1 = 완전히 밝게, 0.5 = 반만)
     */
    record Light(double x, double y, double radius, float strength) {

        /** 반지름을 m 로 정한 빛 (ppm = 1 m 가 몇 px 인가) */
        static Light meters(double x, double y, double radiusM, double ppm, float strength) {
            return new Light(x, y, radiusM * ppm, strength);
        }
    }

    private static final Color NIGHT = new Color(3, 2, 8);

    private BufferedImage mask;

    /** 어둠을 그린다. strength 는 빛이 없는 곳의 어둠 정도(0~1) */
    void paint(Graphics2D g, int w, int h, List<Light> lights, float strength) {
        if (w <= 0 || h <= 0 || strength <= 0f) return;
        int mw = Math.max(1, (int) Math.ceil(w * RESOLUTION)), mh = Math.max(1, (int) Math.ceil(h * RESOLUTION));
        if (mask == null || mask.getWidth() != mw || mask.getHeight() != mh) {
            mask = new BufferedImage(mw, mh, BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D m = mask.createGraphics();
        try {
            UiStyle.smooth(m);
            // 1) 전체를 어둡게
            m.setComposite(AlphaComposite.Src);
            m.setColor(new Color(NIGHT.getRed(), NIGHT.getGreen(), NIGHT.getBlue(), Math.round(255 * Math.min(1f, strength))));
            m.fillRect(0, 0, mw, mh);
            // 2) 빛 자리에 구멍 뚫기 (화면 좌표를 마스크 해상도로 줄여서)
            if (mw != w || mh != h) m.scale(mw / (double) w, mh / (double) h);
            m.setComposite(AlphaComposite.DstOut);
            for (Light l : lights) {
                if (l.radius() < 2) continue;
                int a = Math.round(255 * Math.max(0f, Math.min(1f, l.strength())));
                m.setPaint(new RadialGradientPaint(new Point2D.Double(l.x(), l.y()), (float) l.radius(),
                        new float[]{0f, 0.42f, 0.75f, 1f},
                        new Color[]{new Color(0, 0, 0, a), new Color(0, 0, 0, Math.round(a * 0.88f)),
                                new Color(0, 0, 0, Math.round(a * 0.38f)), new Color(0, 0, 0, 0)}));
                m.fill(new Ellipse2D.Double(l.x() - l.radius(), l.y() - l.radius(), l.radius() * 2, l.radius() * 2));
            }
        } finally {
            m.dispose();
        }
        // 3) 덮기 (해상도를 줄였으면 부드럽게 늘려서)
        if (mw == w && mh == h) {
            g.drawImage(mask, 0, 0, null);
        } else {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(mask, 0, 0, w, h, null);
            g2.dispose();
        }
    }
}
