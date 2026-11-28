package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JTextField;

/**
 * 표지·로비·대기실이 함께 쓰는 그림 도구 (Grok 초안 이미지 스타일).
 *  - Cover   : 배경 그림(bg/*.jpg)을 화면에 "cover" 로 깔기. 크기별로 한 번만 늘려 캐시한다.
 *  - logo    : 뼈빛 글자에 피가 번진 "MOMMY" 로고 (단추 눈, 거친 털 가장자리, 핏물). 폭별로 캐시.
 *  - panel   : 반투명 어두운 판 + 낡은 갈색 테두리
 *  - 작은 선 아이콘(사람·서버·플러그·체크·문·새로고침·하트·렌치·시계·말풍선·입장)
 *  - LabeledField : 아이콘 + 이름이 안쪽에 그려진 입력칸
 *
 * 담당: 연출·UI팀
 */
final class ScreenArt {

    /** 초안의 낡은 종이·뼈 빛 글자색 */
    static final Color BONE = new Color(0xe9dfc8);
    static final Color BONE_DIM = new Color(0xa89c86);
    /** 판 테두리 (낡은 나무·가죽 갈색) */
    static final Color FRAME = new Color(0x6d5a47);
    static final Color FRAME_DARK = new Color(0x2e2620);
    /** 반투명 판 바탕 */
    static final Color PANEL_FILL = new Color(16, 12, 10, 214);
    /** 초안의 흐린 장밋빛 버튼 */
    static final Color ROSE = new Color(0x9c4f5a);
    static final Color BLOOD = new Color(0x8a1c22);
    static final Color READY_GREEN = new Color(0x3f6b3a);

    private static final Map<String, BufferedImage> IMAGES = new HashMap<>();
    private static final Map<Integer, BufferedImage> LOGOS = new HashMap<>();

    private ScreenArt() {
    }

    // ---------------- 배경 그림 ----------------

    /** bg/{name}.jpg 를 한 번만 읽는다. 없으면 null (그때는 단색 배경) */
    static synchronized BufferedImage image(String name) {
        if (IMAGES.containsKey(name)) return IMAGES.get(name);
        BufferedImage img = null;
        try (InputStream in = ScreenArt.class.getResourceAsStream("bg/" + name + ".jpg")) {
            if (in != null) img = ImageIO.read(in);
        } catch (Exception ignored) {
            // 그림이 없어도 화면은 떠야 한다
        }
        IMAGES.put(name, img);
        return img;
    }

    /**
     * 배경 그림을 비율 그대로 화면을 꽉 채우게(넘치는 쪽은 잘라 냄) 그린다.
     * 늘린 결과는 크기별로 캐시해서, paint 는 그림 한 장 찍기만 한다(창 크기가 바뀔 때만 다시 계산).
     */
    static final class Cover {
        private final String name;
        private final double focusX;
        private final float vignette;
        private BufferedImage cached;

        /** focusX: 잘라 낼 때 남길 가로 위치(0=왼쪽, 1=오른쪽), vignette: 가장자리 어둡게(0~1) */
        Cover(String name, double focusX, float vignette) {
            this.name = name;
            this.focusX = focusX;
            this.vignette = vignette;
        }

        void paint(Graphics2D g, int w, int h) {
            if (w <= 0 || h <= 0) return;
            if (cached == null || cached.getWidth() != w || cached.getHeight() != h) cached = render(w, h);
            g.drawImage(cached, 0, 0, null);
        }

        private BufferedImage render(int w, int h) {
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setColor(new Color(0x0b0908));
            g.fillRect(0, 0, w, h);
            BufferedImage src = image(name);
            if (src != null) {
                double s = Math.max(w / (double) src.getWidth(), h / (double) src.getHeight());
                double dw = src.getWidth() * s, dh = src.getHeight() * s;
                double dx = (w - dw) * focusX, dy = (h - dh) / 2;
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.drawImage(src, (int) Math.round(dx), (int) Math.round(dy), (int) Math.ceil(dw), (int) Math.ceil(dh), null);
            }
            if (vignette > 0) {
                g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h / 2.0), (float) (Math.hypot(w, h) * 0.62),
                        new float[]{0.45f, 1f},
                        new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, Math.round(255 * vignette))}));
                g.fillRect(0, 0, w, h);
            }
            g.dispose();
            return out;
        }
    }

    // ---------------- 판·글자 ----------------

    /** 반투명 어두운 판 + 낡은 갈색 테두리(안쪽 가는 선 하나 더) */
    static void panel(Graphics2D g, double x, double y, double w, double h, double arc) {
        panel(g, x, y, w, h, arc, PANEL_FILL);
    }

    static void panel(Graphics2D g, double x, double y, double w, double h, double arc, Color fill) {
        Graphics2D g2 = (Graphics2D) g.create();
        UiStyle.smooth(g2);
        // 바깥 그림자
        g2.setColor(new Color(0, 0, 0, 90));
        g2.fill(new RoundRectangle2D.Double(x + 3, y + 5, w, h, arc, arc));
        RoundRectangle2D box = new RoundRectangle2D.Double(x, y, w, h, arc, arc);
        g2.setColor(fill);
        g2.fill(box);
        // 위쪽이 아주 조금 밝은 결
        g2.setPaint(new GradientPaint(0, (float) y, new Color(255, 230, 200, 14), 0, (float) (y + h), new Color(0, 0, 0, 30)));
        g2.fill(box);
        g2.setStroke(new BasicStroke(2f));
        g2.setColor(FRAME);
        g2.draw(box);
        g2.setStroke(new BasicStroke(1f));
        g2.setColor(new Color(FRAME.getRed(), FRAME.getGreen(), FRAME.getBlue(), 70));
        g2.draw(new RoundRectangle2D.Double(x + 5, y + 5, w - 10, h - 10, Math.max(0, arc - 6), Math.max(0, arc - 6)));
        g2.dispose();
    }

    /** 가운데 맞춤 제목 + 양옆 장식 선 ( ──◆ 방 목록 ◆── ) */
    static void ornamentTitle(Graphics2D g, String text, double cx, double baseline, Font font, double lineLen) {
        Graphics2D g2 = (Graphics2D) g.create();
        UiStyle.smooth(g2);
        g2.setFont(font);
        FontMetrics fm = g2.getFontMetrics();
        int tw = fm.stringWidth(text);
        double tx = cx - tw / 2.0;
        g2.setColor(new Color(0, 0, 0, 160));
        g2.drawString(text, (float) tx + 2, (float) baseline + 2);
        g2.setColor(BONE);
        g2.drawString(text, (float) tx, (float) baseline);
        double ly = baseline - fm.getAscent() * 0.36;
        g2.setStroke(new BasicStroke(1.4f));
        g2.setColor(BONE_DIM);
        for (int side = -1; side <= 1; side += 2) {
            double x0 = side < 0 ? tx - 14 : tx + tw + 14;
            double x1 = x0 + side * lineLen;
            g2.draw(new Line2D.Double(x0, ly, x1, ly));
            g2.draw(new Line2D.Double(x0 + side * lineLen * 0.25, ly - 3, x0 + side * lineLen * 0.75, ly - 3));
            Path2D d = new Path2D.Double();
            double dx = x0 + side * 4;
            d.moveTo(dx, ly - 4);
            d.lineTo(dx + side * 4, ly);
            d.lineTo(dx, ly + 4);
            d.lineTo(dx - side * 4, ly);
            d.closePath();
            g2.fill(d);
        }
        g2.dispose();
    }

    /** 그림자 있는 글자 */
    static void text(Graphics2D g, String s, double x, double baseline, Font font, Color color) {
        g.setFont(font);
        g.setColor(new Color(0, 0, 0, 170));
        g.drawString(s, (float) x + 1.5f, (float) baseline + 1.5f);
        g.setColor(color);
        g.drawString(s, (float) x, (float) baseline);
    }

    /** 글자가 maxW 를 넘으면 뒤를 "…" 로 줄인다 */
    static String ellipsize(String s, FontMetrics fm, int maxW) {
        if (s == null) return "";
        if (fm.stringWidth(s) <= maxW) return s;
        String dots = "…";
        int end = s.length();
        while (end > 0 && fm.stringWidth(s.substring(0, end) + dots) > maxW) end--;
        return s.substring(0, end) + dots;
    }

    /** 상태 알약 (대기 중·게임 중·준비 완료 등) */
    static void pill(Graphics2D g, String s, double x, double y, double w, double h, Color base, Font font) {
        Graphics2D g2 = (Graphics2D) g.create();
        UiStyle.smooth(g2);
        RoundRectangle2D r = new RoundRectangle2D.Double(x, y, w, h, 8, 8);
        g2.setColor(UiStyle.mix(new Color(0x14100e), base, 0.45));
        g2.fill(r);
        g2.setColor(UiStyle.mix(base, BONE, 0.25));
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(r);
        g2.setFont(font);
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(UiStyle.mix(base, BONE, 0.7));
        g2.drawString(s, (float) (x + (w - fm.stringWidth(s)) / 2), (float) (y + (h - fm.getHeight()) / 2 + fm.getAscent()));
        g2.dispose();
    }

    // ---------------- 로고 ----------------

    /** 폭 width 의 MOMMY 로고 그림 (투명 배경, 캐시) */
    static synchronized BufferedImage logo(int width) {
        width = Math.max(120, width);
        BufferedImage img = LOGOS.get(width);
        if (img == null) {
            if (LOGOS.size() > 8) LOGOS.clear();
            img = renderLogo(width);
            LOGOS.put(width, img);
        }
        return img;
    }

    /** 로고 그림의 높이/폭 비율 (자리 잡을 때 씀) */
    static double logoAspect() {
        BufferedImage l = logo(400);
        return l.getHeight() / (double) l.getWidth();
    }

    private static BufferedImage renderLogo(int width) {
        // 굵은 글꼴의 글자 모양을 세로로 늘려 쓴다
        Font font = UiFonts.bold(100f);
        FontRenderContext frc = new FontRenderContext(null, true, true);
        GlyphVector gv = font.createGlyphVector(frc, "MOMMY");
        Rectangle2D b = gv.getVisualBounds();
        double pad = width * 0.06;
        double s = (width - pad * 2) / b.getWidth();
        double sy = s * 1.38;
        AffineTransform at = new AffineTransform();
        at.translate(pad, pad * 0.9);
        at.scale(s, sy);
        at.translate(-b.getX(), -b.getY());
        Shape thin = at.createTransformedShape(gv.getOutline());
        // 획을 두껍게: 윤곽선을 굵은 펜으로 한 번 더 칠한 모양을 합친다
        Area thick = new Area(thin);
        thick.add(new Area(new BasicStroke((float) (width / 400.0 * 5.0), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                .createStrokedShape(thin)));
        Shape letters = thick;
        Shape firstO = at.createTransformedShape(gv.getGlyphOutline(1));
        Rectangle2D lb = letters.getBounds2D();
        int h = (int) Math.ceil(lb.getMaxY() + pad * 2.2);
        BufferedImage img = new BufferedImage(width, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        Random rnd = new Random(7341);
        double unit = width / 400.0; // 폭 400 기준 크기

        // 1) 거친 털 가장자리: 윤곽을 따라 바깥으로 삐친 가시
        Area rough = new Area(letters);
        GeneralPath spikes = new GeneralPath();
        List<double[]> pts = outlinePoints(letters, 2.2 * unit);
        for (int i = 0; i < pts.size(); i++) {
            if (rnd.nextDouble() > 0.55) continue;
            double[] p = pts.get(i);
            double[] q = pts.get((i + 1) % pts.size());
            double tx = q[0] - p[0], ty = q[1] - p[1];
            double len = Math.hypot(tx, ty);
            if (len < 1e-6) continue;
            double nx = -ty / len, ny = tx / len;
            if (letters.contains(p[0] + nx * 1.5, p[1] + ny * 1.5)) { nx = -nx; ny = -ny; }
            double spike = (1.2 + rnd.nextDouble() * (ny > 0.6 ? 7.5 : 3.6)) * unit;
            double half = (0.9 + rnd.nextDouble() * 1.4) * unit;
            double jitter = (rnd.nextDouble() - 0.5) * 0.8;
            spikes.moveTo(p[0] - tx / len * half, p[1] - ty / len * half);
            spikes.lineTo(p[0] + (nx + jitter * ny) * spike, p[1] + (ny - jitter * nx) * spike);
            spikes.lineTo(p[0] + tx / len * half, p[1] + ty / len * half);
            spikes.closePath();
        }
        rough.add(new Area(spikes));

        // 2) 뒤쪽 붉은 빛 번짐 + 그림자
        for (int i = 6; i >= 1; i--) {
            g.setColor(new Color(120, 8, 14, 12));
            g.setStroke(new BasicStroke((float) (i * 4.2 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(rough);
        }
        g.setColor(new Color(0, 0, 0, 200));
        g.fill(AffineTransform.getTranslateInstance(3 * unit, 4 * unit).createTransformedShape(rough));

        // 3) 핏물 (글자 아래로 흘러내림)
        GeneralPath drips = new GeneralPath();
        for (double[] p : pts) {
            if (rnd.nextDouble() > 0.10) continue;
            if (letters.contains(p[0], p[1] + 2.5 * unit) || !letters.contains(p[0], p[1] - 2.5 * unit)) continue;
            double dw = (1.6 + rnd.nextDouble() * 2.6) * unit;
            double dl = (6 + rnd.nextDouble() * rnd.nextDouble() * 34) * unit;
            drips.append(new RoundRectangle2D.Double(p[0] - dw / 2, p[1] - 3 * unit, dw, dl, dw, dw), false);
            drips.append(new Ellipse2D.Double(p[0] - dw * 0.75, p[1] + dl - 3 * unit - dw * 0.9, dw * 1.5, dw * 1.7), false);
        }
        g.setColor(new Color(0x5e0b10));
        g.fill(drips);
        g.setColor(new Color(0x9b1b22));
        g.fill(AffineTransform.getTranslateInstance(-0.6 * unit, 0).createTransformedShape(drips));

        // 4) 글자 몸통: 위는 뼈빛, 아래로 갈수록 피에 젖은 색
        g.setPaint(new GradientPaint(0, (float) lb.getY(), new Color(0xeee4cc), 0, (float) lb.getMaxY(), new Color(0xb9856e)));
        g.fill(rough);
        g.setPaint(new GradientPaint(0, (float) (lb.getY() + lb.getHeight() * 0.62), new Color(130, 20, 24, 0),
                0, (float) (lb.getMaxY() + 6 * unit), new Color(130, 20, 24, 210)));
        g.fill(rough);

        // 5) 긁힌 자국·얼룩 (글자 안쪽만)
        Graphics2D gs = (Graphics2D) g.create();
        gs.clip(rough);
        for (int i = 0; i < 260; i++) {
            double x = lb.getX() + rnd.nextDouble() * lb.getWidth();
            double y = lb.getY() + rnd.nextDouble() * lb.getHeight();
            double a = -0.4 + rnd.nextDouble() * 0.8 + (rnd.nextBoolean() ? Math.PI / 2 : 0);
            double l = (3 + rnd.nextDouble() * 14) * unit;
            gs.setStroke(new BasicStroke((float) ((0.4 + rnd.nextDouble() * 0.9) * unit)));
            gs.setColor(new Color(40, 22, 16, 40 + rnd.nextInt(90)));
            gs.draw(new Line2D.Double(x, y, x + Math.cos(a) * l, y + Math.sin(a) * l));
        }
        for (int i = 0; i < 40; i++) {
            double x = lb.getX() + rnd.nextDouble() * lb.getWidth();
            double y = lb.getY() + rnd.nextDouble() * lb.getHeight();
            double r = (1 + rnd.nextDouble() * 5) * unit;
            gs.setColor(new Color(70, 40, 28, 30 + rnd.nextInt(50)));
            gs.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 1.6));
        }
        // 바느질 자국 (가로 실밥)
        gs.setStroke(new BasicStroke((float) (1.3 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        gs.setColor(new Color(45, 24, 18, 200));
        for (int i = 0; i < 5; i++) {
            Rectangle2D gb = at.createTransformedShape(gv.getGlyphOutline(i)).getBounds2D();
            double y = gb.getY() + gb.getHeight() * (0.3 + rnd.nextDouble() * 0.4);
            double x0 = gb.getX() + gb.getWidth() * 0.15;
            for (double x = x0; x < gb.getMaxX() - gb.getWidth() * 0.15; x += 5.5 * unit) {
                gs.draw(new Line2D.Double(x, y - 2.4 * unit, x + 1.8 * unit, y + 2.4 * unit));
            }
        }
        gs.dispose();
        g.setStroke(new BasicStroke((float) (1.1 * unit)));
        g.setColor(new Color(60, 30, 22, 170));
        g.draw(rough);

        // 6) 첫 O 의 단추 눈 + 늘어진 실
        Rectangle2D ob = firstO.getBounds2D();
        double cx = ob.getCenterX(), cy = ob.getCenterY();
        double r = Math.min(ob.getWidth(), ob.getHeight()) * 0.30;
        g.setStroke(new BasicStroke((float) (1.2 * unit)));
        g.setColor(new Color(0x2a2522));
        Path2D thread = new Path2D.Double();
        thread.moveTo(cx + r * 0.1, cy + r * 0.2);
        thread.curveTo(cx + r * 0.5, cy + r * 1.6, cx - r * 0.2, cy + r * 2.4, cx + r * 0.25, cy + r * 3.4);
        g.draw(thread);
        g.setColor(new Color(0, 0, 0, 150));
        g.fill(new Ellipse2D.Double(cx - r + 2 * unit, cy - r + 3 * unit, r * 2, r * 2));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - r * 0.35, cy - r * 0.4), (float) (r * 1.6),
                new float[]{0f, 1f}, new Color[]{new Color(0x4a4643), new Color(0x0e0d0d)}));
        g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        g.setColor(new Color(0x6a6560));
        g.setStroke(new BasicStroke((float) (1.4 * unit)));
        g.draw(new Ellipse2D.Double(cx - r * 0.78, cy - r * 0.78, r * 1.56, r * 1.56));
        double hr = r * 0.15, ho = r * 0.32;
        for (int ix = -1; ix <= 1; ix += 2) {
            for (int iy = -1; iy <= 1; iy += 2) {
                g.setColor(new Color(0xc9bfae));
                g.fill(new Ellipse2D.Double(cx + ix * ho - hr, cy + iy * ho - hr, hr * 2, hr * 2));
                g.setColor(new Color(0x050404));
                g.fill(new Ellipse2D.Double(cx + ix * ho - hr * 0.7, cy + iy * ho - hr * 0.7, hr * 1.4, hr * 1.4));
            }
        }
        g.setColor(new Color(0x3b2a22));
        g.setStroke(new BasicStroke((float) (1.6 * unit)));
        g.draw(new Line2D.Double(cx - ho, cy - ho, cx + ho, cy + ho));
        g.draw(new Line2D.Double(cx - ho, cy + ho, cx + ho, cy - ho));
        g.dispose();
        return img;
    }

    /** 도형 윤곽을 따라 step 간격 점 목록 */
    private static List<double[]> outlinePoints(Shape s, double step) {
        List<double[]> out = new ArrayList<>();
        PathIterator it = s.getPathIterator(null, 0.6);
        double[] c = new double[6];
        double lx = 0, ly = 0, sx = 0, sy = 0;
        while (!it.isDone()) {
            int type = it.currentSegment(c);
            if (type == PathIterator.SEG_MOVETO) {
                lx = sx = c[0];
                ly = sy = c[1];
            } else {
                double tx = type == PathIterator.SEG_CLOSE ? sx : c[0];
                double ty = type == PathIterator.SEG_CLOSE ? sy : c[1];
                double len = Math.hypot(tx - lx, ty - ly);
                int n = Math.max(1, (int) (len / step));
                for (int i = 0; i < n; i++) {
                    double t = i / (double) n;
                    out.add(new double[]{lx + (tx - lx) * t, ly + (ty - ly) * t});
                }
                lx = tx;
                ly = ty;
            }
            it.next();
        }
        return out;
    }

    // ---------------- 작은 선 아이콘 ----------------

    enum Glyph { PERSON, SERVER, PLUG, CHECK, DOOR, REFRESH, HEART, WRENCH, CLOCK, CHAT, ENTER, PLUS, LOCK, UNLOCK }

    /** 선으로 그린 작은 아이콘 */
    static Icon icon(Glyph kind, int size, Color color) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                UiStyle.smooth(g);
                g.translate(x, y);
                Color col = c != null && !c.isEnabled() ? new Color(0x5c5463) : color;
                drawGlyph(g, kind, size, col);
                g.dispose();
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    static void drawGlyph(Graphics2D g, Glyph kind, double s, Color col) {
        g.setColor(col);
        g.setStroke(new BasicStroke((float) Math.max(1.4, s * 0.09), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (kind) {
            case PERSON -> {
                g.fill(new Ellipse2D.Double(s * 0.32, s * 0.08, s * 0.36, s * 0.36));
                g.fill(new RoundRectangle2D.Double(s * 0.14, s * 0.52, s * 0.72, s * 0.40, s * 0.36, s * 0.36));
            }
            case SERVER -> {
                for (int i = 0; i < 3; i++) {
                    double y = s * (0.1 + i * 0.28);
                    g.draw(new RoundRectangle2D.Double(s * 0.12, y, s * 0.76, s * 0.22, 4, 4));
                    g.fill(new Ellipse2D.Double(s * 0.22, y + s * 0.07, s * 0.08, s * 0.08));
                }
            }
            case PLUG -> {
                g.draw(new RoundRectangle2D.Double(s * 0.22, s * 0.30, s * 0.56, s * 0.34, 5, 5));
                g.draw(new Line2D.Double(s * 0.38, s * 0.30, s * 0.38, s * 0.10));
                g.draw(new Line2D.Double(s * 0.62, s * 0.30, s * 0.62, s * 0.10));
                g.draw(new Line2D.Double(s * 0.5, s * 0.64, s * 0.5, s * 0.92));
            }
            case CHECK -> {
                Path2D p = new Path2D.Double();
                p.moveTo(s * 0.14, s * 0.52);
                p.lineTo(s * 0.40, s * 0.78);
                p.lineTo(s * 0.88, s * 0.20);
                g.setStroke(new BasicStroke((float) Math.max(2, s * 0.14), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(p);
            }
            case DOOR -> {
                g.draw(new Line2D.Double(s * 0.12, s * 0.92, s * 0.88, s * 0.92));
                g.draw(new Rectangle2D.Double(s * 0.24, s * 0.08, s * 0.44, s * 0.84));
                Path2D p = new Path2D.Double();
                p.moveTo(s * 0.24, s * 0.08);
                p.lineTo(s * 0.52, s * 0.18);
                p.lineTo(s * 0.52, s * 0.98);
                p.lineTo(s * 0.24, s * 0.92);
                p.closePath();
                g.fill(p);
                g.fill(new Ellipse2D.Double(s * 0.58, s * 0.48, s * 0.07, s * 0.07));
            }
            case REFRESH -> {
                g.draw(new java.awt.geom.Arc2D.Double(s * 0.14, s * 0.14, s * 0.72, s * 0.72, 40, 150, java.awt.geom.Arc2D.OPEN));
                g.draw(new java.awt.geom.Arc2D.Double(s * 0.14, s * 0.14, s * 0.72, s * 0.72, 220, 150, java.awt.geom.Arc2D.OPEN));
                arrowHead(g, s * 0.78, s * 0.23, s * 0.18, -0.6);
                arrowHead(g, s * 0.22, s * 0.77, s * 0.18, Math.PI - 0.6);
            }
            case HEART -> {
                Path2D p = new Path2D.Double();
                p.moveTo(s * 0.5, s * 0.88);
                p.curveTo(s * 0.05, s * 0.55, s * 0.05, s * 0.12, s * 0.5, s * 0.30);
                p.curveTo(s * 0.95, s * 0.12, s * 0.95, s * 0.55, s * 0.5, s * 0.88);
                g.fill(p);
            }
            case WRENCH -> {
                g.setStroke(new BasicStroke((float) Math.max(2, s * 0.16), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(s * 0.22, s * 0.80, s * 0.58, s * 0.42));
                g.setStroke(new BasicStroke((float) Math.max(1.6, s * 0.12)));
                g.draw(new java.awt.geom.Arc2D.Double(s * 0.50, s * 0.12, s * 0.38, s * 0.38, 250, 280, java.awt.geom.Arc2D.OPEN));
            }
            case CLOCK -> {
                g.draw(new Ellipse2D.Double(s * 0.1, s * 0.1, s * 0.8, s * 0.8));
                g.draw(new Line2D.Double(s * 0.5, s * 0.5, s * 0.5, s * 0.26));
                g.draw(new Line2D.Double(s * 0.5, s * 0.5, s * 0.68, s * 0.6));
            }
            case CHAT -> {
                g.fill(new RoundRectangle2D.Double(s * 0.06, s * 0.14, s * 0.88, s * 0.58, s * 0.4, s * 0.4));
                Path2D p = new Path2D.Double();
                p.moveTo(s * 0.24, s * 0.66);
                p.lineTo(s * 0.18, s * 0.92);
                p.lineTo(s * 0.46, s * 0.70);
                g.fill(p);
                g.setColor(new Color(0x1a1512));
                for (int i = 0; i < 3; i++) g.fill(new Ellipse2D.Double(s * (0.26 + i * 0.18), s * 0.38, s * 0.1, s * 0.1));
            }
            case ENTER -> {
                g.draw(new Rectangle2D.Double(s * 0.46, s * 0.1, s * 0.42, s * 0.8));
                g.draw(new Line2D.Double(s * 0.08, s * 0.5, s * 0.6, s * 0.5));
                arrowHead(g, s * 0.62, s * 0.5, s * 0.2, 0);
            }
            case PLUS -> {
                g.setStroke(new BasicStroke((float) Math.max(2, s * 0.14), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(s * 0.5, s * 0.14, s * 0.5, s * 0.86));
                g.draw(new Line2D.Double(s * 0.14, s * 0.5, s * 0.86, s * 0.5));
            }
            case LOCK, UNLOCK -> {
                // 자물쇠: 고리(위) + 몸통. 풀린 자물쇠는 고리 한쪽이 들려 있다
                g.setStroke(new BasicStroke((float) Math.max(1.6, s * 0.11), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                double lift = kind == Glyph.UNLOCK ? s * 0.12 : 0;
                Path2D p = new Path2D.Double();
                p.moveTo(s * 0.32, s * 0.46);
                p.lineTo(s * 0.32, s * 0.30);
                p.curveTo(s * 0.32, s * 0.06, s * 0.68, s * 0.06, s * 0.68, s * 0.30);
                p.lineTo(s * 0.68, s * 0.46 - lift * 1.6);
                if (lift > 0) {
                    p = new Path2D.Double();
                    p.moveTo(s * 0.32, s * 0.46);
                    p.lineTo(s * 0.32, s * 0.22);
                    p.curveTo(s * 0.32, s * 0.0, s * 0.68, s * 0.0, s * 0.68, s * 0.20);
                }
                g.draw(p);
                g.fill(new RoundRectangle2D.Double(s * 0.18, s * 0.44, s * 0.64, s * 0.48, s * 0.12, s * 0.12));
                g.setColor(new Color(0x1a1512));
                g.fill(new Ellipse2D.Double(s * 0.45, s * 0.58, s * 0.10, s * 0.10));
                g.fill(new Rectangle2D.Double(s * 0.475, s * 0.64, s * 0.05, s * 0.14));
            }
        }
    }

    private static void arrowHead(Graphics2D g, double x, double y, double len, double angle) {
        Path2D p = new Path2D.Double();
        p.moveTo(x + Math.cos(angle) * len * 0.6, y + Math.sin(angle) * len * 0.6);
        p.lineTo(x + Math.cos(angle + 2.3) * len * 0.6, y + Math.sin(angle + 2.3) * len * 0.6);
        p.lineTo(x + Math.cos(angle - 2.3) * len * 0.6, y + Math.sin(angle - 2.3) * len * 0.6);
        p.closePath();
        g.fill(p);
    }

    // ---------------- 입력칸 ----------------

    /**
     * 초안의 입력칸: 둥근 어두운 칸 안 왼쪽에 아이콘 + 이름(닉네임·서버 IP…)을 그리고, 그 오른쪽에 값을 입력한다.
     * 이름을 비워 두면 값이 비었을 때만 흐린 안내 글자(placeholder)로 보인다.
     */
    static final class LabeledField extends JTextField {
        private final Glyph glyph;
        private final String name;
        private final boolean nameAsPlaceholder;

        LabeledField(String text, Glyph glyph, String name, int nameWidth, boolean nameAsPlaceholder) {
            super(text);
            this.glyph = glyph;
            this.name = name;
            this.nameAsPlaceholder = nameAsPlaceholder;
            setOpaque(false);
            setFont(UiFonts.plain(16));
            setForeground(BONE);
            setCaretColor(BONE);
            setSelectionColor(new Color(0x5a2a36));
            setSelectedTextColor(UiStyle.TEXT);
            int left = 14 + (glyph != null ? 26 : 0) + (nameAsPlaceholder ? 0 : nameWidth);
            setBorder(BorderFactory.createEmptyBorder(6, left, 6, 12));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            UiStyle.smooth(g);
            int w = getWidth(), h = getHeight();
            RoundRectangle2D box = new RoundRectangle2D.Double(0.5, 0.5, w - 1.5, h - 1.5, 10, 10);
            g.setColor(new Color(10, 8, 7, 225));
            g.fill(box);
            g.setColor(isFocusOwner() ? UiStyle.mix(FRAME, BONE, 0.35) : FRAME);
            g.setStroke(new BasicStroke(1.3f));
            g.draw(box);
            int x = 14;
            if (glyph != null) {
                g.translate(x, (h - 18) / 2.0);
                drawGlyph(g, glyph, 18, BONE_DIM);
                g.translate(-x, -(h - 18) / 2.0);
                x += 26;
            }
            Insets in = getInsets();
            g.setFont(UiFonts.plain(15));
            FontMetrics fm = g.getFontMetrics();
            int base = (h - fm.getHeight()) / 2 + fm.getAscent();
            if (name != null && !nameAsPlaceholder) {
                g.setColor(BONE_DIM);
                g.drawString(name, x, base);
                g.setColor(new Color(FRAME.getRed(), FRAME.getGreen(), FRAME.getBlue(), 140));
                g.drawLine(in.left - 10, 8, in.left - 10, h - 9);
            } else if (name != null && getText().isEmpty() && !isFocusOwner()) {
                g.setColor(new Color(0x7d7262));
                g.drawString(name, in.left, base);
            }
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /** 반투명 합성 (흐리게 그릴 때) */
    static void alpha(Graphics2D g, float a) {
        g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, a))));
    }
}
