package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

import javax.imageio.ImageIO;

import mommy.common.GameConfig;

/**
 * 인형에게 붙잡힌 순간의 점프스케어 (12주차). GamePanel 이 EDT 에서만 쓴다.
 * 사용자 의견: "딱 잡혔을 때 그냥 띵 이게 아니고, 잠깐 어두워졌다가 개무서운 장면이 나와야 한다."
 *
 * 시간 흐름 (GameConfig.CATCH_SCARE_MS = 1.6초, 이 동안은 연타를 세지 않는다)
 *   0 ~ DARK_MS        : 등불이 꺼지듯 화면이 빠르게 새까매진다 (두 번 깜빡이며 꺼짐). 어둠 속에 눈빛 두 개
 *   DARK_MS            : 비명(catch1~3.wav)과 함께 인형 얼굴이 화면 가득 덮쳐 온다 (하얀 번쩍임, 크게 → 제자리로 쾅)
 *   그 뒤 ~ 끝         : 얼굴이 덜덜 떨리고 붉은·푸른 잔상이 어긋나며 화면 가장자리가 붉게 조여 온다
 *   끝                 : 연타 화면(MashOverlay)으로 바로 넘어간다
 *
 * 얼굴 그림: 리소스 scare/{RABBIT,PORCELAIN,SLICE,ROLYPOLY}.jpg (Grok 점프스케어 영상의 마지막 프레임). 없으면 CreepyDollArt 로 직접 그린 얼굴.
 * 소리: sound/scare_{종류}.wav (Grok 점프스케어 영상의 소리, 앞 0.35초 무음 → 비명). 붙잡힌 순간(0초)에 틀면 얼굴이 덮치는 때와 맞는다.
 *       없으면 DARK_MS 에 catch1~3.wav (효과음 라이브러리 스팅어).
 *
 * 담당: 팀장
 */
final class CatchScare {

    /** 어두워지는 시간 (ms) */
    static final int DARK_MS = 380;
    /** 얼굴이 덮쳐 와 제자리에 박히는 시간 (ms) */
    static final int SLAM_MS = 140;

    private long startAt = -1;
    private CreepyDollArt.Kind kind = CreepyDollArt.Kind.RABBIT;
    private final Random rnd = new Random();
    private final Map<CreepyDollArt.Kind, BufferedImage> faces = new EnumMap<>(CreepyDollArt.Kind.class);
    private final Map<CreepyDollArt.Kind, Boolean> tried = new EnumMap<>(CreepyDollArt.Kind.class);
    /** 그림 파일이 없을 때 직접 그린 얼굴 캐시 (크기별) */
    private BufferedImage drawn;
    private CreepyDollArt.Kind drawnKind;
    private int drawnW, drawnH;

    void start(CreepyDollArt.Kind kind, long now) {
        this.kind = kind != null ? kind : CreepyDollArt.Kind.RABBIT;
        startAt = now;
        face(this.kind); // 미리 읽어 둔다 (비명 순간에 디스크를 읽지 않게)
    }

    void clear() {
        startAt = -1;
    }

    /** 점프스케어 중인지 */
    boolean active(long now) {
        return startAt >= 0 && now - startAt < GameConfig.CATCH_SCARE_MS;
    }

    /** 얼굴이 터지는 순간이 지났는지 (비명 소리 타이밍) */
    boolean pastBurst(long now) {
        return startAt >= 0 && now - startAt >= DARK_MS;
    }

    /** 세상 흔들림 (px): 얼굴이 덮칠 때 크게, 점점 줄어듦 */
    Point2D.Double shake(long now) {
        if (!active(now) || now - startAt < DARK_MS) return new Point2D.Double();
        double k = Math.max(0, 1 - (now - startAt - DARK_MS) / (double) (GameConfig.CATCH_SCARE_MS - DARK_MS));
        double a = 26 * k * k + 3;
        return new Point2D.Double(Math.round((rnd.nextDouble() * 2 - 1) * a), Math.round((rnd.nextDouble() * 2 - 1) * a));
    }

    void paint(Graphics2D g0, int w, int h, long now) {
        if (!active(now)) return;
        long t = now - startAt;
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            if (t < DARK_MS) {
                // 등불이 꺼지듯: 두 번 깜빡이며 새까맣게
                double p = t / (double) DARK_MS;
                double a = Math.min(1, p * 1.6);
                if ((t > 90 && t < 130) || (t > 200 && t < 230)) a *= 0.35; // 깜빡
                g.setComposite(AlphaComposite.SrcOver.derive((float) a));
                g.setColor(Color.BLACK);
                g.fillRect(0, 0, w, h);
                if (p > 0.55) { // 어둠 속 눈빛 두 개
                    float ea = (float) Math.min(1, (p - 0.55) / 0.3);
                    g.setComposite(AlphaComposite.SrcOver.derive(ea));
                    double r = Math.max(6, h * 0.012);
                    for (int s = -1; s <= 1; s += 2) {
                        double ex = w / 2.0 + s * h * 0.06, ey = h * 0.42;
                        g.setPaint(new RadialGradientPaint(new Point2D.Double(ex, ey), (float) (r * 4),
                                new float[]{0f, 0.25f, 1f}, new Color[]{new Color(255, 255, 240), new Color(255, 230, 160, 160), new Color(255, 200, 120, 0)}));
                        g.fillOval((int) (ex - r * 4), (int) (ey - r * 4), (int) (r * 8), (int) (r * 8));
                    }
                }
                return;
            }
            long b = t - DARK_MS;
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, w, h);

            // 얼굴: 크게 → 제자리로 쾅, 그 뒤 덜덜
            double slam = Math.min(1, b / (double) SLAM_MS);
            double scale = 1.55 - 0.55 * (1 - Math.pow(1 - slam, 3)) + 0.04 * Math.sin(b / 23.0);
            BufferedImage face = face(kind);
            if (face == null) face = drawnFace(w, h);
            double fw = w * 1.08 * scale, fh = fw * face.getHeight() / face.getWidth();
            if (fh < h * 1.08 * scale) {
                fh = h * 1.08 * scale;
                fw = fh * face.getWidth() / face.getHeight();
            }
            double jx = (rnd.nextDouble() * 2 - 1) * 6, jy = (rnd.nextDouble() * 2 - 1) * 6;
            double fx = (w - fw) / 2 + jx, fy = (h - fh) / 2 + jy - h * 0.02;
            // 붉은·푸른 잔상 (어긋남)
            double split = 10 * Math.max(0.25, 1 - b / 600.0);
            g.setComposite(AlphaComposite.SrcOver.derive(0.35f));
            g.drawImage(tinted(face, true), (int) (fx - split), (int) fy, (int) fw, (int) fh, null);
            g.drawImage(tinted(face, false), (int) (fx + split), (int) fy, (int) fw, (int) fh, null);
            g.setComposite(AlphaComposite.SrcOver);
            g.drawImage(face, (int) fx, (int) fy, (int) fw, (int) fh, null);

            // 가끔 한 프레임 꺼짐 (형광등 나가듯)
            if (b > 300 && rnd.nextDouble() < 0.07) {
                g.setComposite(AlphaComposite.SrcOver.derive(0.75f));
                g.setColor(Color.BLACK);
                g.fillRect(0, 0, w, h);
                g.setComposite(AlphaComposite.SrcOver);
            }
            // 가장자리 붉은 조임
            g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h / 2.0), (float) (Math.max(w, h) * 0.75),
                    new float[]{0.45f, 1f}, new Color[]{new Color(120, 0, 0, 0), new Color(110, 0, 8, 210)}));
            g.fillRect(0, 0, w, h);
            // 덮치는 순간 하얀 번쩍임
            if (b < 110) {
                g.setComposite(AlphaComposite.SrcOver.derive((float) (0.85 * (1 - b / 110.0))));
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, w, h);
            }
            // 끝 무렵 검게 → 연타 화면으로
            long left = GameConfig.CATCH_SCARE_MS - t;
            if (left < 140) {
                g.setComposite(AlphaComposite.SrcOver.derive((float) (1 - left / 140.0) * 0.6f));
                g.setColor(Color.BLACK);
                g.fillRect(0, 0, w, h);
            }
        } finally {
            g.dispose();
        }
    }

    // ------------------------------------------------------------------

    /** 리소스 scare/{KIND}.png. 없으면 null (한 번만 찾아봄) */
    private BufferedImage face(CreepyDollArt.Kind k) {
        if (Boolean.TRUE.equals(tried.get(k))) return faces.get(k);
        tried.put(k, true);
        String file = CatchScare.class.getResource("scare/" + k.name() + ".jpg") != null ? ".jpg" : ".png";
        try (InputStream in = CatchScare.class.getResourceAsStream("scare/" + k.name() + file)) {
            if (in != null) {
                BufferedImage img = ImageIO.read(in);
                if (img != null) faces.put(k, img);
            }
        } catch (Exception e) {
            System.err.println("[UI] 점프스케어 그림 읽기 실패 (" + k + "): " + e.getMessage());
        }
        return faces.get(k);
    }

    /** 그림 파일이 없을 때: 직접 그린 인형 얼굴을 화면 크기로 (크기·종류가 바뀔 때만 다시 그림) */
    private BufferedImage drawnFace(int w, int h) {
        if (drawn == null || drawnKind != kind || drawnW != w || drawnH != h) {
            drawn = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = drawn.createGraphics();
            UiStyle.smooth(g);
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, w, h);
            CreepyDollArt.draw(g, kind, w / 2.0, h * 0.95, h * 2.6, 1.0, 1.0, CreepyDollArt.Pose.lunge(1));
            g.dispose();
            drawnKind = kind;
            drawnW = w;
            drawnH = h;
        }
        return drawn;
    }

    private final Map<BufferedImage, BufferedImage[]> tints = new java.util.IdentityHashMap<>();

    /** 붉은(red=true)/푸른 잔상용으로 색을 입힌 그림 (그림마다 한 번) */
    private BufferedImage tinted(BufferedImage src, boolean red) {
        BufferedImage[] pair = tints.computeIfAbsent(src, s -> new BufferedImage[2]);
        int i = red ? 0 : 1;
        if (pair[i] == null) {
            int sw = Math.max(1, Math.min(src.getWidth(), 640)), sh = Math.max(1, src.getHeight() * sw / Math.max(1, src.getWidth()));
            BufferedImage out = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.drawImage(src, 0, 0, sw, sh, null);
            g.setComposite(AlphaComposite.SrcAtop);
            g.setColor(red ? new Color(255, 30, 30) : new Color(40, 200, 255));
            g.fillRect(0, 0, sw, sh);
            g.dispose();
            pair[i] = out;
        }
        return pair[i];
    }
}
