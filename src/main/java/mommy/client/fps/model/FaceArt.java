package mommy.client.fps.model;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import javax.imageio.ImageIO;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;

/**
 * 대체 모델의 겉그림 (Java2D 로 그려 JavaFX 이미지로). 회전체 머리의 그림은 가로 = 둘레(가운데 u 0.5 가 얼굴 앞),
 * 세로 = 위 → 아래 (맨 위가 정수리).
 *   - 사람(엄마·아빠): 피부, 눈·눈썹·코·입, 뒤·위는 머리카락
 *   - 인형: 도자기/천 바탕 + 앞에 점프스케어 그림(scare/종류.jpg)의 얼굴 부분을 붙임
 *   - 해피 박사: 창백한 대머리, 옆머리, 귀까지 찢어진 고른 이 웃음 (둥근 안경은 따로 빛나는 판)
 *   - 옷: 색 + 결·때·솔기
 * 원작 게임 캐릭터 그림은 쓰지 않는다.
 *
 * 담당: 허윤(화면)
 */
public final class FaceArt {

    private FaceArt() {
    }

    static final int W = 512, H = 256;
    private static final Map<String, Image> CACHE = new HashMap<>();

    private static Graphics2D g(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        return g;
    }

    private static Image fx(BufferedImage img) {
        return SwingFXUtils.toFXImage(img, null);
    }

    /** 사람 머리 (mom = true 엄마) */
    public static synchronized Image human(boolean mom) {
        return CACHE.computeIfAbsent(mom ? "MOM" : "DAD", k -> {
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = g(img);
            Color skin = new Color(0xe3b99c), hair = mom ? new Color(0x3a2216) : new Color(0x1e1916);
            g.setColor(skin);
            g.fillRect(0, 0, W, H);
            // 머리카락: 위쪽 띠 + 뒤쪽 (u < 0.3, u > 0.7)
            g.setColor(hair);
            g.fillRect(0, 0, W, mom ? 70 : 58);
            g.fillRect(0, 0, (int) (W * 0.3), mom ? H : 150);
            g.fillRect((int) (W * 0.7), 0, (int) (W * 0.3), mom ? H : 150);
            // 앞머리
            Path2D bangs = new Path2D.Double();
            bangs.moveTo(W * 0.3, 40);
            bangs.quadTo(W * 0.5, mom ? 110 : 85, W * 0.7, 40);
            bangs.lineTo(W * 0.7, 0);
            bangs.lineTo(W * 0.3, 0);
            g.fill(bangs);
            // 귀
            g.setColor(skin.darker());
            g.fill(new Ellipse2D.Double(W * 0.25 - 10, 110, 20, 34));
            g.fill(new Ellipse2D.Double(W * 0.75 - 10, 110, 20, 34));
            double cx = W * 0.5;
            // 눈썹
            g.setColor(hair);
            g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine((int) (cx - 46), 104, (int) (cx - 18), 100);
            g.drawLine((int) (cx + 18), 100, (int) (cx + 46), 104);
            // 눈 (걱정스러운 눈)
            for (int s = -1; s <= 1; s += 2) {
                double ex = cx + s * 32;
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Double(ex - 13, 112, 26, 15));
                g.setColor(new Color(0x3a2a1c));
                g.fill(new Ellipse2D.Double(ex - 6, 113, 12, 13));
                g.setColor(Color.BLACK);
                g.fill(new Ellipse2D.Double(ex - 3, 116, 6, 7));
                g.setColor(new Color(0x7a5040));
                g.setStroke(new BasicStroke(2));
                g.draw(new Ellipse2D.Double(ex - 13, 112, 26, 15));
            }
            // 코·입·볼
            g.setColor(skin.darker());
            g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine((int) cx, 128, (int) cx - 6, 150);
            g.drawLine((int) cx - 6, 150, (int) cx + 4, 152);
            g.setColor(mom ? new Color(0xb04a52) : new Color(0x8a4a42));
            Path2D mouth = new Path2D.Double();
            mouth.moveTo(cx - 18, 172);
            mouth.quadTo(cx, 166, cx + 18, 172);
            g.draw(mouth);
            g.setColor(new Color(230, 140, 140, 70));
            g.fill(new Ellipse2D.Double(cx - 58, 140, 30, 18));
            g.fill(new Ellipse2D.Double(cx + 28, 140, 30, 18));
            if (!mom) { // 아빠: 수염 자국
                g.setColor(new Color(60, 50, 45, 60));
                g.fill(new Ellipse2D.Double(cx - 50, 150, 100, 70));
            }
            g.dispose();
            return fx(img);
        });
    }

    /** 인형 머리: 바탕 + 점프스케어 그림의 얼굴 */
    public static synchronized Image doll(String kind) {
        return CACHE.computeIfAbsent("DOLL_" + kind, k -> {
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = g(img);
            Color base = switch (kind) {
                case "RABBIT" -> new Color(0x8a6a74);
                case "PORCELAIN" -> new Color(0xe6dccc);
                case "SLICE" -> new Color(0xe0a840);
                default -> new Color(0x8aa0d8);
            };
            g.setColor(base);
            g.fillRect(0, 0, W, H);
            Random r = new Random(kind.hashCode());
            for (int i = 0; i < 400; i++) { // 천 결·때
                g.setColor(new Color(0, 0, 0, 10 + r.nextInt(20)));
                g.fillRect(r.nextInt(W), r.nextInt(H), 2 + r.nextInt(6), 1 + r.nextInt(3));
            }
            g.setColor(new Color(40, 20, 20, 120)); // 꿰맨 자국
            g.setStroke(new BasicStroke(3));
            for (int i = 0; i < 10; i++) g.drawLine(W / 2 - 40 + i * 8, 30, W / 2 - 36 + i * 8, 40);
            BufferedImage src = null;
            try (InputStream in = FaceArt.class.getResourceAsStream("/mommy/client/ui/scare/" + kind + ".jpg")) {
                if (in != null) src = ImageIO.read(in);
            } catch (Exception e) {
                src = null;
            }
            if (src != null) {
                int side = Math.min(src.getWidth(), src.getHeight());
                int sx = (src.getWidth() - side) / 2;
                // 얼굴 칸: u 0.3~0.7, v 0.12~0.92 (머리 둘레의 앞 40%)
                int fx0 = (int) (W * 0.29), fw = (int) (W * 0.42), fy0 = (int) (H * 0.1), fh = (int) (H * 0.84);
                g.drawImage(src, fx0, fy0, fx0 + fw, fy0 + fh, sx, 0, sx + side, side, null);
                // 가장자리를 바탕색으로 부드럽게
                for (int i = 0; i < 18; i++) {
                    g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), 200 - i * 11));
                    g.setStroke(new BasicStroke(2));
                    g.drawRect(fx0 + i, fy0 + i, fw - 2 * i, fh - 2 * i);
                }
            } else {
                mommy.client.fps.SurfaceArtBridge.paintDollFace(g, W / 2 - 80, 40, 160, 180, Math.abs(kind.hashCode()) % 4);
            }
            g.dispose();
            return fx(img);
        });
    }

    /** 해피 박사 머리: 창백한 대머리, 옆머리, 웃음 */
    public static synchronized Image doctor() {
        return CACHE.computeIfAbsent("DOCTOR", k -> {
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = g(img);
            g.setPaint(new GradientPaint(0, 0, new Color(0xe6d4b8), 0, H, new Color(0xc0a888)));
            g.fillRect(0, 0, W, H);
            // 옆머리 (부스스한 회색)
            Random r = new Random(7);
            g.setColor(new Color(0x9a9a9a));
            for (int i = 0; i < 260; i++) {
                double u = (r.nextBoolean() ? 0.2 : 0.8) + r.nextGaussian() * 0.06;
                double v = 0.35 + r.nextGaussian() * 0.1;
                g.fill(new Ellipse2D.Double(u * W, v * H, 3 + r.nextInt(5), 6 + r.nextInt(10)));
            }
            // 주름·얼룩
            g.setColor(new Color(120, 90, 70, 70));
            g.setStroke(new BasicStroke(2));
            for (int i = 0; i < 4; i++) g.drawArc(W / 2 - 60, 30 + i * 9, 120, 30, 20, 140);
            double cx = W * 0.5;
            // 귀까지 찢어진 웃음
            Path2D smile = new Path2D.Double();
            smile.moveTo(cx - 105, 150);
            smile.quadTo(cx, 245, cx + 105, 150);
            smile.quadTo(cx, 190, cx - 105, 150);
            g.setColor(new Color(0x1a0a08));
            g.fill(smile);
            g.setColor(new Color(0xece4d0));
            for (int i = 0; i < 16; i++) {
                double t = i / 15.0;
                double x = cx - 92 + t * 184;
                double y = 158 + Math.sin(t * Math.PI) * 30;
                g.fillRect((int) x - 5, (int) y, 10, 14);
            }
            // 눈가 그늘 (안경 판이 그 위에 붙는다)
            g.setColor(new Color(40, 25, 20, 120));
            g.fill(new Ellipse2D.Double(cx - 70, 88, 56, 44));
            g.fill(new Ellipse2D.Double(cx + 14, 88, 56, 44));
            g.dispose();
            return fx(img);
        });
    }

    /** 옷감: 색 + 결·솔기·때. pattern 0 민무늬, 1 체크, 2 줄무늬(앞치마), 3 얼룩 가운 */
    public static synchronized Image cloth(String key, Color base, int pattern) {
        return CACHE.computeIfAbsent("CLOTH_" + key, k -> {
            BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = g(img);
            g.setColor(base);
            g.fillRect(0, 0, 256, 256);
            Random r = new Random(key.hashCode());
            if (pattern == 1) {
                g.setColor(new Color(255, 255, 255, 40));
                for (int i = 0; i < 256; i += 32) {
                    g.fillRect(i, 0, 8, 256);
                    g.fillRect(0, i, 256, 8);
                }
            } else if (pattern == 2) { // 가운 앞 (u 0.38~0.62): 빨강·크림 세로줄 앞치마
                for (int x = (int) (256 * 0.38); x < 256 * 0.62; x += 12) {
                    g.setColor(((x / 12) & 1) == 0 ? new Color(0xa8423a) : new Color(0xe8dcc0));
                    g.fillRect(x, 60, 12, 196);
                }
                g.setColor(new Color(0xe2b04a)); // 줄자
                g.fillRect((int) (256 * 0.4), 0, 6, 150);
                g.fillRect((int) (256 * 0.58), 0, 6, 150);
            }
            if (pattern == 2 || pattern == 3) {
                for (int i = 0; i < 14; i++) {
                    int d = 10 + r.nextInt(40);
                    g.setColor(new Color(120, 100, 60, 40 + r.nextInt(50)));
                    g.fill(new Ellipse2D.Double(r.nextInt(256), r.nextInt(256), d, d * 0.7));
                }
            }
            for (int i = 0; i < 900; i++) { // 결
                g.setColor(new Color(0, 0, 0, 8 + r.nextInt(14)));
                g.fillRect(r.nextInt(256), r.nextInt(256), 1 + r.nextInt(3), 1);
            }
            g.setColor(new Color(0, 0, 0, 50)); // 솔기
            g.drawLine(128, 0, 128, 256);
            g.dispose();
            return fx(img);
        });
    }
}
