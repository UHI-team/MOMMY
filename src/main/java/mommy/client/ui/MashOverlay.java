package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * 인형에게 붙잡혔을 때의 "스페이스 연타" 화면 (12주차). GamePanel 이 등반 화면 위에 덮어 그린다. EDT 에서만 쓴다.
 *
 * 시간 흐름
 *   show      : 0~0.65초 "우왁" — 인형이 아래에서 팔을 활짝 벌리고 입을 벌린 채 화면 가득 달려든다.
 *               하얗게 번쩍 + 화면 흔들림(+ GamePanel 이 점프스케어 소리).
 *   그 뒤      : 인형이 화면 가운데에서 덜덜 떨며 버틴다. 게이지가 찰수록 인형이 뒤로 밀려 작아지고,
 *               시간이 줄수록 다시 다가온다. 위에 "스페이스 연타!" + 눌리는 [SPACE] 키 그림,
 *               아래에 잡힌 사람 이름, 큰 게이지(두 사람 합 / 필요), 남은 시간 막대.
 *   end(true) : 인형이 빙글 돌며 튕겨 날아가고 금빛 번쩍 + "밀어냈다!" → 서서히 사라짐 (1.3초)
 *   end(false): 인형이 화면을 덮을 만큼 다가오고 붉게 어두워짐 + "놓쳤다…" (곧 PUSHED 컷신으로 바뀜)
 *
 * 내가 스페이스를 누를 때마다 pressed() → 키 그림이 눌리고 게이지가 살짝 튀며 인형이 움찔한다(눌렀다는 느낌).
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class MashOverlay {

    static final int INTRO_MS = 650;
    static final int END_OK_MS = 1300;
    static final int END_FAIL_MS = 1600;
    /** endMash 가 끝내 안 와도 이만큼 지나면 숨긴다 (제한 시간 뒤 여유) */
    static final int SAFETY_MS = 4000;

    private boolean shown;
    private String name = "";
    private boolean targetIsMe;
    private int required = 1;
    private int count;
    private int durationMs = 5000;
    private long startAt;
    private long endAt = -1;
    private boolean success;
    private long lastPressAt = -1;
    private long lastCountAt = -1;
    private CreepyDollArt.Kind kind = CreepyDollArt.Kind.RABBIT;
    // 우왁 인형 그림 캐시 (dollImage)
    private final BufferedImage[] dollCache = new BufferedImage[2];
    private CreepyDollArt.Kind cacheKind;
    private int cacheW = -1, cacheH = -1;
    private boolean cacheMe;
    /** 화면 가장자리 붉은 박동 (가장자리 띠만 캐시해서 빠르게) */
    private final EdgeGlow edge = new EdgeGlow(new Color(170, 0, 14));

    void show(String targetName, boolean isMe, int required, int durationMs, CreepyDollArt.Kind kind, long now) {
        shown = true;
        this.name = targetName != null ? targetName : "상대";
        this.targetIsMe = isMe;
        this.required = Math.max(1, required);
        this.durationMs = Math.max(500, durationMs);
        this.kind = kind != null ? kind : CreepyDollArt.Kind.RABBIT;
        count = 0;
        startAt = now;
        endAt = -1;
        lastPressAt = -1;
        lastCountAt = -1;
    }

    void update(int count, int required, long now) {
        if (!shown) return;
        if (count > this.count) lastCountAt = now;
        this.count = Math.max(0, count);
        this.required = Math.max(1, required);
    }

    void end(boolean success, long now) {
        if (!shown || endAt >= 0) return;
        this.success = success;
        endAt = now;
        if (success) count = Math.max(count, required);
    }

    /** 내가 스페이스를 눌렀다 (눈에 보이는 반응만. 실제 수는 서버의 MASH_PROGRESS 로 온다) */
    void pressed(long now) {
        if (accepting(now)) lastPressAt = now;
    }

    /** 연타를 받는 중인지 (시작했고 아직 끝나지 않음) */
    boolean accepting(long now) {
        return shown && endAt < 0 && now >= startAt && now - startAt < durationMs + SAFETY_MS;
    }

    /** 화면에 보이는지 (끝난 뒤 연출 시간 포함) */
    boolean visible(long now) {
        if (!shown || (endAt < 0 && now < startAt)) return false; // 아직 점프스케어 중
        if (endAt < 0) return now - startAt < durationMs + SAFETY_MS;
        return now - endAt < (success ? END_OK_MS : END_FAIL_MS);
    }

    void clear() {
        shown = false;
        endAt = -1;
        dollCache[0] = dollCache[1] = null; // 큰 그림이라 메모리를 돌려준다
    }

    int count() {
        return count;
    }

    int required() {
        return required;
    }

    /** 화면 흔들림 (px, 정수). 등반 화면 전체를 이만큼 옮겨 그린다 */
    Point2D.Double shake(long now) {
        if (!visible(now)) return new Point2D.Double();
        if (!visible(now)) return new Point2D.Double();
        long age = now - startAt;
        double amp;
        if (endAt >= 0) {
            long e = now - endAt;
            amp = success ? 9 * Math.max(0, 1 - e / 400.0) : 10 * Math.max(0.3, 1 - e / (double) END_FAIL_MS);
        } else if (age < INTRO_MS) {
            amp = 18 * (1 - age / (double) INTRO_MS) + 4;
        } else {
            amp = 2.5 + (lastPressAt >= 0 && now - lastPressAt < 90 ? 4 : 0);
        }
        // 정수 px 로 반올림: 소수점만큼 옮기면 배경·어둠 같은 화면 크기 그림을 붙일 때마다 보간이 걸려 몇 배 느려진다
        return new Point2D.Double(Math.round(Math.sin(now * 0.091) * amp + Math.sin(now * 0.23) * amp * 0.4),
                Math.round(Math.cos(now * 0.077) * amp * 0.7));
    }

    // ==================================================================
    // 그리기
    // ==================================================================

    void paint(Graphics2D g0, int w, int h, long now) {
        if (!visible(now)) return;
        if (!visible(now)) return;
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            long age = now - startAt;
            double intro = Math.min(1, age / (double) INTRO_MS);
            double endK = endAt >= 0 ? Math.min(1, (now - endAt) / (double) (success ? END_OK_MS : END_FAIL_MS)) : 0;
            float fade = endAt >= 0 && success ? (float) Math.max(0, Math.min(1, (1 - endK) / 0.35)) : 1f;
            g.setComposite(AlphaComposite.SrcOver.derive(fade));

            // 1) 어둡게 + 붉은 테두리 박동
            double beat = DollChase.beat(now);
            int dim = (int) Math.round(120 * Math.min(1, age / 200.0) + (endAt >= 0 && !success ? 110 * endK : 0));
            g.setColor(new Color(4, 2, 6, Math.min(240, dim)));
            g.fillRect(0, 0, w, h);
            edge.paint(g, w, h, (float) ((110 + 110 * beat) / 255.0));

            // 2) 위쪽 어두운 띠: 등반 화면의 알림 토스트("박사의 인형이 나를 쫓아온다…")가 제목 뒤로 비치지 않게 가린다
            int band = HudPainter.TOP_BAR_H + 200;
            g.setPaint(new LinearGradientPaint(0, 0, 0, band, new float[]{0f, 0.6f, 1f},
                    new Color[]{new Color(4, 2, 6, 248), new Color(4, 2, 6, 235), new Color(4, 2, 6, 0)}));
            g.fillRect(0, 0, w, band);

            // 3) 인형
            paintDoll(g, w, h, now, age, intro, endK);

            // 4) 처음 "우왁" 하얀 번쩍 / 성공 금빛 번쩍
            if (age < 110) {
                g.setColor(new Color(255, 255, 255, (int) (220 * (1 - age / 110.0))));
                g.fillRect(0, 0, w, h);
            }
            if (endAt >= 0 && success && now - endAt < 160) {
                g.setColor(new Color(255, 225, 150, (int) (170 * (1 - (now - endAt) / 160.0))));
                g.fillRect(0, 0, w, h);
            }

            // 5) 글·게이지 (우왁이 끝날 무렵부터 나타남)
            float ui = (float) Math.max(0, Math.min(1, (age - INTRO_MS * 0.6) / 250.0));
            if (endAt >= 0) {
                paintResult(g, w, h, now);
                if (!success) ui *= (float) Math.max(0, 1 - endK * 2);
            }
            if (ui > 0.01f) {
                Graphics2D gu = (Graphics2D) g.create();
                gu.setComposite(AlphaComposite.SrcOver.derive(ui * fade));
                paintPanel(gu, w, h, now, age);
                gu.dispose();
            }
        } finally {
            g.dispose();
        }
    }

    /**
     * 달려드는·버티는·튕겨 나가는·덮치는 인형. 점프스케어 그림처럼 얼굴이 화면을 꽉 채우게 크게 그린다
     * (얼굴 높이 ≈ 화면 높이의 62%, 상대가 잡혔으면 50%). 우왁 동안에는 가운데에서 바깥으로 속도선이 터진다.
     */
    private void paintDoll(Graphics2D g, int w, int h, long now, long age, double intro, double endK) {
        double frac = Math.min(1, count / (double) required);
        double timeFrac = Math.min(1, Math.max(0, (age - INTRO_MS) / (double) durationMs));
        double faceH = h * (targetIsMe ? 0.62 : 0.5);
        double base = faceH / CreepyDollArt.faceSize(kind);
        double size, cx = w / 2.0, faceCy;
        CreepyDollArt.Pose pose;
        double rot = 0;
        if (age < INTRO_MS) {
            // 어둠 속 한 점에서 튀어나오며 커짐 (살짝 넘쳤다가 자리 잡음)
            double s = easeOutBack(intro);
            size = base * (0.25 + 0.8 * s);
            faceCy = h * (0.6 - 0.16 * s);
            pose = CreepyDollArt.Pose.lunge(Math.min(1, intro * 1.4));
        } else {
            // 게이지가 찰수록 뒤로 밀리고(작아짐), 시간이 갈수록 다시 다가옴(커짐)
            size = base * (1.0 + 0.15 * timeFrac - 0.4 * frac);
            faceCy = h * (0.44 - 0.05 * frac);
            pose = CreepyDollArt.Pose.lunge(0.82 + 0.18 * Math.sin(now / 130.0));
            boolean hit = lastPressAt >= 0 && now - lastPressAt < 120;
            if (hit) {
                size *= 0.965;
                faceCy -= h * 0.012;
            }
            cx += Math.sin(now * 0.06) * 3 + (hit ? Math.sin(now * 0.9) * 7 : 0);
            rot = Math.sin(now / 230.0) * 0.05;
        }
        if (endAt >= 0) {
            if (success) {
                // 빙글 돌며 위쪽 옆으로 튕겨 날아감
                double k = Math.min(1, endK * 1.4);
                cx += w * 0.6 * k * k;
                faceCy -= h * 0.55 * k;
                size *= 1 - 0.65 * k;
                rot += 9 * k;
            } else {
                // 얼굴이 화면을 덮을 만큼 다가옴
                size *= 1 + 1.4 * endK;
                faceCy += h * 0.05 * endK;
            }
        }
        // 속도선 (우왁 때 가장 세고, 버티는 동안은 희미하게)
        double rush = age < INTRO_MS ? 1 : (endAt >= 0 && !success ? 0.8 : 0.25);
        paintSpeedLines(g, w, h, cx, faceCy, now, rush);
        // 인형(+ 뒤의 검붉은 기운)은 미리 그려 둔 그림을 크기·기울기만 바꿔 붙인다.
        // 이렇게 크게 매번 그리면 한 장에 20 ms 넘게 걸려서, 우왁 자세 두 장(입을 덜·다 벌림)을 한 번만 그려 두고
        // 130 ms 마다 번갈아 보여 준다 → 턱이 덜컥덜컥 씹는 것처럼 보인다
        int frame = pose.mouth() > 0.9 || age < INTRO_MS ? 1 : 0;
        BufferedImage img = dollImage(frame, w, h, base, faceH);
        double sc = size / base;
        Graphics2D gd = (Graphics2D) g.create();
        gd.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        gd.translate(cx, faceCy);
        gd.rotate(rot);
        gd.scale(sc, sc);
        gd.drawImage(img, (int) Math.round(-img.getWidth() / 2.0), (int) Math.round(-h * CACHE_UP), null);
        gd.dispose();
        // 아래에서 비추는 차가운 손전등 빛 + 위쪽 어둠 (얼굴 아래가 밝고 이마 위가 어두움)
        g.setPaint(new GradientPaint(0, (float) (faceCy - faceH * 0.9), new Color(0, 0, 0, 150),
                0, (float) (faceCy - faceH * 0.2), new Color(0, 0, 0, 0)));
        g.fillRect(0, 0, w, (int) Math.max(0, faceCy - faceH * 0.2));
    }

    /** 미리 그린 인형 그림이 덮는 범위 (화면 크기 비율): 얼굴 가운데에서 좌우 0.9, 위 0.75, 아래 1.0 */
    private static final double CACHE_X = 0.9, CACHE_UP = 0.75, CACHE_DOWN = 1.0;

    /**
     * 우왁 자세 인형 그림 (frame 0 = 입을 덜 벌림, 1 = 다 벌림). 종류·화면 크기·잡힌 사람이 바뀔 때만 다시 그린다.
     * 얼굴 가운데가 그림의 (가운데, h × CACHE_UP) 에 온다.
     */
    private BufferedImage dollImage(int frame, int w, int h, double base, double faceH) {
        if (cacheKind != kind || cacheW != w || cacheH != h || cacheMe != targetIsMe) {
            dollCache[0] = dollCache[1] = null;
            cacheKind = kind;
            cacheW = w;
            cacheH = h;
            cacheMe = targetIsMe;
        }
        if (dollCache[frame] == null) {
            int iw = (int) Math.ceil(w * CACHE_X * 2), ih = (int) Math.ceil(h * (CACHE_UP + CACHE_DOWN));
            BufferedImage img = new BufferedImage(Math.max(1, iw), Math.max(1, ih), BufferedImage.TYPE_INT_ARGB);
            Graphics2D c = img.createGraphics();
            try {
                UiStyle.smooth(c);
                double fx = iw / 2.0, fy = h * CACHE_UP;
                double aura = faceH * 1.1;
                c.setPaint(new RadialGradientPaint(new Point2D.Double(fx, fy), (float) aura, new float[]{0f, 1f},
                        new Color[]{new Color(90, 0, 12, 150), new Color(90, 0, 12, 0)}));
                c.fill(new java.awt.geom.Ellipse2D.Double(fx - aura, fy - aura, aura * 2, aura * 2));
                double cy = fy - CreepyDollArt.faceY(kind) * base;
                CreepyDollArt.draw(c, kind, fx, cy, base, 0.78, 1.0, CreepyDollArt.Pose.lunge(frame == 1 ? 1.0 : 0.72));
            } finally {
                c.dispose();
            }
            dollCache[frame] = img;
        }
        return dollCache[frame];
    }

    /** 가운데에서 바깥으로 터지는 속도선 (검붉은 줄 + 흐린 흰 줄) */
    private static void paintSpeedLines(Graphics2D g, int w, int h, double cx, double cy, long now, double strength) {
        if (strength <= 0.01) return;
        java.util.Random r = new java.util.Random(77 + (now / 70) % 5); // 70ms 마다 조금씩 바뀜
        double inner = Math.min(w, h) * 0.32, outer = Math.hypot(w, h) * 0.7;
        for (int i = 0; i < 50; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double r0 = inner * (0.8 + r.nextDouble() * 0.6), r1 = outer * (0.8 + r.nextDouble() * 0.4);
            boolean red = r.nextInt(3) > 0;
            int alpha = (int) ((red ? 90 + r.nextInt(90) : 25 + r.nextInt(40)) * strength);
            g.setColor(red ? new Color(110, 0, 10, alpha) : new Color(210, 200, 190, alpha));
            g.setStroke(new BasicStroke((float) (1.5 + r.nextDouble() * 4), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new java.awt.geom.Line2D.Double(cx + Math.cos(a) * r0, cy + Math.sin(a) * r0, cx + Math.cos(a) * r1, cy + Math.sin(a) * r1));
        }
    }

    /** 위: "스페이스 연타!" + [SPACE] 키 / 아래: 누가 잡혔는지, 게이지, 남은 시간 */
    private void paintPanel(Graphics2D g, int w, int h, long now, long age) {
        // 제목 (박동에 맞춰 살짝 커졌다 작아짐)
        double pulse = 1 + 0.05 * Math.sin(now / 95.0);
        String title = "스페이스 연타!";
        float size = (float) (Math.min(54, Math.max(34, w / 19.0)) * pulse);
        g.setFont(UiFonts.bold(size));
        FontMetrics fm = g.getFontMetrics();
        int ty = HudPainter.TOP_BAR_H + 18 + fm.getAscent();
        int tx = (w - fm.stringWidth(title)) / 2;
        g.setColor(new Color(0, 0, 0, 200));
        g.drawString(title, tx + 3, ty + 3);
        g.setPaint(new GradientPaint(0, ty - fm.getAscent(), new Color(0xfff1c8), 0, ty, new Color(0xff8a5a)));
        g.drawString(title, tx, ty);

        // [SPACE] 키 그림 (누르면 내려감)
        boolean down = lastPressAt >= 0 && now - lastPressAt < 90;
        int kw = 210, kh = 40, kx = (w - kw) / 2, ky = ty + 14 + (down ? 4 : 0);
        if (!down) {
            g.setColor(new Color(60, 52, 70));
            g.fill(new RoundRectangle2D.Double(kx, ky + 6, kw, kh, 12, 12));
        }
        g.setColor(down ? new Color(0xe8c170) : new Color(0xd8d2e0));
        g.fill(new RoundRectangle2D.Double(kx, ky, kw, kh, 12, 12));
        g.setColor(new Color(30, 24, 36));
        g.setStroke(new BasicStroke(2f));
        g.draw(new RoundRectangle2D.Double(kx, ky, kw, kh, 12, 12));
        g.setFont(UiFonts.bold(17));
        fm = g.getFontMetrics();
        g.drawString("SPACE", kx + (kw - fm.stringWidth("SPACE")) / 2, ky + (kh + fm.getAscent()) / 2 - 3);

        // 아래 상자
        int pw = Math.min(640, w - 80), ph = 128;
        int px = (w - pw) / 2, py = h - HudPainter.BOTTOM_BAR_H - ph - 22;
        g.setColor(new Color(12, 8, 14, 215));
        g.fill(new RoundRectangle2D.Double(px, py, pw, ph, 18, 18));
        g.setStroke(new BasicStroke(2f));
        g.setColor(UiStyle.mix(new Color(0xb3343f), new Color(0xff6a6a), DollChase.beat(now)));
        g.draw(new RoundRectangle2D.Double(px, py, pw, ph, 18, 18));
        // 누가 잡혔는지
        String who = targetIsMe ? "인형이 나를 붙잡았다!" : name + "이(가) 인형에게 붙잡혔다!";
        g.setFont(UiFonts.bold(20));
        fm = g.getFontMetrics();
        g.setColor(targetIsMe ? new Color(0xff7a7a) : UiStyle.TEXT);
        g.drawString(who, px + 22, py + 12 + fm.getAscent());
        g.setFont(UiFonts.plain(14));
        String hint = "둘이 같이 누를수록 빨리 찬다";
        FontMetrics fm2 = g.getFontMetrics();
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString(hint, px + pw - 22 - fm2.stringWidth(hint), py + 12 + fm.getAscent());

        // 게이지 (두 사람 합 / 필요)
        double frac = Math.min(1, count / (double) required);
        boolean bump = lastCountAt >= 0 && now - lastCountAt < 120;
        int gx = px + 22, gy = py + 52, gw = pw - 44, gh = 34 + (bump ? 2 : 0);
        if (bump) gy -= 1;
        g.setColor(new Color(255, 255, 255, 30));
        g.fill(new RoundRectangle2D.Double(gx, gy, gw, gh, 14, 14));
        if (frac > 0) {
            g.setPaint(new LinearGradientPaint(gx, 0, gx + gw, 0, new float[]{0f, 0.6f, 1f},
                    new Color[]{new Color(0xe8c170), new Color(0xff9a4a), new Color(0xff5a3a)}));
            g.fill(new RoundRectangle2D.Double(gx, gy, Math.max(gh, gw * frac), gh, 14, 14));
            g.setColor(new Color(255, 255, 255, bump ? 120 : 60));
            g.fill(new RoundRectangle2D.Double(gx + 4, gy + 3, Math.max(0, gw * frac - 8), gh * 0.35, 10, 10));
        }
        g.setColor(new Color(0, 0, 0, 120));
        for (int i = 1; i < 4; i++) {
            int x = gx + gw * i / 4;
            g.fillRect(x - 1, gy + 4, 2, gh - 8);
        }
        g.setColor(new Color(255, 255, 255, 120));
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new RoundRectangle2D.Double(gx, gy, gw, gh, 14, 14));
        String num = count + " / " + required;
        g.setFont(UiFonts.bold(18));
        fm = g.getFontMetrics();
        int nx = gx + gw - fm.stringWidth(num) - 12, ny = gy + (gh + fm.getAscent()) / 2 - 3;
        g.setColor(new Color(0, 0, 0, 170));
        g.drawString(num, nx + 1, ny + 1);
        g.setColor(Color.WHITE);
        g.drawString(num, nx, ny);

        // 남은 시간 막대
        double left = endAt >= 0 ? 0 : Math.max(0, 1 - Math.max(0, age - INTRO_MS * 0.6) / (double) durationMs);
        int by = gy + gh + 14;
        g.setColor(new Color(255, 255, 255, 30));
        g.fill(new RoundRectangle2D.Double(gx, by, gw, 8, 8, 8));
        g.setColor(UiStyle.mix(new Color(0xff4040), new Color(0xe8c170), left));
        g.fill(new RoundRectangle2D.Double(gx, by, gw * left, 8, 8, 8));
        g.setFont(UiFonts.plain(13));
        String sec = String.format("남은 시간 %.1f초", left * durationMs / 1000.0);
        g.setColor(left < 0.3 ? new Color(0xff8080) : UiStyle.TEXT_DIM);
        g.drawString(sec, gx, by + 24);
    }

    /** 끝난 뒤 큰 글: "밀어냈다!" / "놓쳤다…" */
    private void paintResult(Graphics2D g, int w, int h, long now) {
        long e = now - endAt;
        float a = (float) Math.min(1, e / 150.0);
        String s = success ? "밀어냈다!" : "놓쳤다…";
        g.setFont(UiFonts.bold(64));
        FontMetrics fm = g.getFontMetrics();
        int x = (w - fm.stringWidth(s)) / 2, y = h / 2;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setComposite(AlphaComposite.SrcOver.derive(a * (success ? 1f : 0.95f)));
        g2.setColor(new Color(0, 0, 0, 200));
        g2.drawString(s, x + 4, y + 4);
        g2.setColor(success ? UiStyle.GOLD : new Color(0xff5a5a));
        g2.drawString(s, x, y);
        g2.dispose();
    }

    private static double easeOutBack(double t) {
        double c1 = 1.70158, c3 = c1 + 1;
        return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
    }
}
