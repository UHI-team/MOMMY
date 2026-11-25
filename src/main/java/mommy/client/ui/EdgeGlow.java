package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * 화면 가장자리 붉은 빛(맥동)을 빠르게 그리는 도구 (12주차).
 * 화면 전체에 RadialGradientPaint 를 칠하면 소프트웨어 렌더링에서 한 장에 수 ms(부하가 있으면 9 ms)가 걸려서,
 * 화면 크기마다 가장자리 띠 그림을 한 번만 만들어 두고(cache) 위·아래·왼쪽·오른쪽 네 조각만 투명도를 바꿔 붙인다
 * (같은 조건에서 약 4배 빠름). 띠 안쪽(가운데)은 아예 그리지 않는다.
 *
 * 투명도: 가장자리에서 띠 너비(화면 짧은 변의 21%)만큼 들어오며 0 이 되고, 두 변이 만나는 모서리는 더 진하다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class EdgeGlow {

    private final Color color;
    private BufferedImage img;
    private int band;

    EdgeGlow(Color color) {
        this.color = color;
    }

    /** alpha 0 ~ 1 (가장 바깥 가장자리의 진하기) */
    void paint(Graphics2D g, int w, int h, float alpha) {
        if (w <= 0 || h <= 0 || alpha <= 0.005f) return;
        ensure(w, h);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, alpha)));
            int b = band;
            g2.drawImage(img, 0, 0, w, b, 0, 0, w, b, null);
            g2.drawImage(img, 0, h - b, w, h, 0, h - b, w, h, null);
            g2.drawImage(img, 0, b, b, h - b, 0, b, b, h - b, null);
            g2.drawImage(img, w - b, b, w, h - b, w - b, b, w, h - b, null);
        } finally {
            g2.dispose();
        }
    }

    private void ensure(int w, int h) {
        if (img != null && img.getWidth() == w && img.getHeight() == h) return;
        band = Math.max(8, Math.min(Math.min(w, h) / 2, (int) (Math.min(w, h) * 0.21)));
        img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int rgb = color.getRGB() & 0xffffff;
        for (int y = 0; y < h; y++) {
            double ky = Math.max(0, 1 - Math.min(y, h - 1 - y) / (double) band);
            for (int x = 0; x < w; x++) {
                if (ky <= 0 && x >= band && x < w - band) {
                    x = w - band - 1; // 가운데는 비워 둔다
                    continue;
                }
                double kx = Math.max(0, 1 - Math.min(x, w - 1 - x) / (double) band);
                double k = 1 - (1 - kx * kx) * (1 - ky * ky);
                int a = (int) Math.round(255 * k);
                if (a > 0) img.setRGB(x, y, (a << 24) | rgb);
            }
        }
    }
}
