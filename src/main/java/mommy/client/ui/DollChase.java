package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import mommy.client.api.CameraView;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 등반 화면의 "박사의 인형 추격" 연출 (12주차). GamePanel 이 EDT 에서만 쓴다.
 *
 * 받는 것
 *   update(DOLL)  : 서버가 초당 10번(DOLL_UPDATE_HZ) 보내는 위치. 그릴 때는 마지막 두 위치로 빠르기를 짐작해
 *                   조금 앞을 내다본 자리로 지수 감쇠하며 따라가서, 0.1초마다 툭툭 끊기지 않고 부드럽게 움직인다.
 *   setMode(DOLL 상태): WINDUP = 그 자리에서 부들부들 떨며 커지고 머리 위에 "!" (곧 덤벼든다 — 피할 때)
 *                       LUNGE  = 잔상을 남기며 빠르게 덤벼듦
 *   remove(DOLL_GONE): PUSHED  = 밀려나 빙글빙글 돌며 튕겨 날아가다 사라짐 (약 1초)
 *                      DODGED  = 덤벼들다 빗나가 그대로 날아가며 빙글 돌고 사라짐 (PUSHED 와 같은 시간)
 *                      ESCAPED = 어둠 속으로 스르륵 가라앉으며 사라지고, 눈빛만 조금 더 남았다가 꺼짐 (약 1.4초)
 *                      RESET   = 바로 없앰
 *
 * 그리는 것 (GamePanel.render 순서에 맞춰 두 번에 나눔)
 *   paintBodies   : 어둠을 덮기 전. 인형 몸(기어오르는 애니메이션: 팔다리가 번갈아 뻗고 몸이 흔들림)
 *   paintOverDark : 어둠을 덮은 뒤. 빛나는 눈(어둠 속에서도 보임), 희미한 실루엣, "나를 쫓는다!" 표,
 *                   화면 밖 인형의 가장자리 경고(방향 + 거리 m + 누구를 쫓는지), 화면 가장자리 붉은 맥동(심장 박동 주기),
 *                   인형이 처음 나타날 때 어둠 속 멀리서 번쩍이는 박사의 안경 두 개
 *
 * 쫓기는 사람이 나면 붉은 맥동이 더 세고 표가 빨강, 상대면 표·경고가 상대 역할 색이다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class DollChase {

    /** 밀려나 날아가는 시간 (ms) */
    static final int PUSH_MS = 1000;
    /** 어둠으로 사라지는 시간 (ms) */
    static final int ESCAPE_MS = 1400;
    /** 박사 안경이 번쩍이는 시간 (ms) */
    static final int GLINT_MS = 1700;
    /** 심장 박동 주기 (ms) = 소리 HEARTBEAT 길이와 같게 */
    static final int BEAT_MS = 950;

    /** 인형 하나의 그리기 상태 */
    static final class Doll {
        final int id;
        CreepyDollArt.Kind kind;
        boolean targetIsMe;
        String targetName;
        Color targetColor;
        // 서버가 보낸 마지막 위치·짐작한 빠르기 (m, m/s)
        double tx, ty, vx, vy;
        long lastUpdate;
        // 화면에 그리는 위치 (m)
        double x, y;
        double phase;
        long bornAt;
        // 덤벼들기 상태 (서버 DOLL 덧붙임 값: CHASE / WINDUP 멈춰 떪 / LUNGE 덤벼듦), 바뀐 시각
        String mode = "CHASE";
        long modeAt;
        // 사라지는 중
        long goneAt = -1;
        String goneReason;
        double flyVx, flyVy, spin, angle;

        Doll(int id) {
            this.id = id;
        }

        boolean active() {
            return goneAt < 0;
        }
    }

    private final Map<Integer, Doll> dolls = new LinkedHashMap<>();
    /** 화면 가장자리 붉은 맥동 (가장자리 띠만 캐시해서 빠르게) */
    private final EdgeGlow edge = new EdgeGlow(new Color(160, 0, 12));
    private long lastStep = -1;
    private long glintAt = -1;
    /** 박사 안경이 번쩍일 화면 자리 (처음 그릴 때 두 캐릭터에서 가장 먼 어두운 구석으로 정함) */
    private Point2D.Double glintPos;

    /**
     * 위치 갱신 (처음 보는 id 면 새로 나타남).
     *
     * @return 새로 나타난 인형이면 true (소리·박사 안경 연출용)
     */
    boolean update(int id, String kind, double x, double y, boolean targetIsMe, String targetName, Color targetColor, long now) {
        Doll d = dolls.get(id);
        boolean fresh = d == null || !d.active();
        if (fresh) {
            d = new Doll(id);
            d.x = d.tx = x;
            d.y = d.ty = y;
            d.bornAt = now;
            d.phase = id * 1.7;
            dolls.put(id, d);
            glintAt = now;
            glintPos = null;
        } else {
            double dts = Math.max(0.05, Math.min(0.5, (now - d.lastUpdate) / 1000.0));
            double nvx = (x - d.tx) / dts, nvy = (y - d.ty) / dts;
            if (Math.hypot(x - d.tx, y - d.ty) > 3) {
                // 순간이동(다시 시작 등)은 따라가지 않고 바로 옮긴다
                d.x = x;
                d.y = y;
                nvx = nvy = 0;
            }
            d.vx = d.vx * 0.4 + nvx * 0.6;
            d.vy = d.vy * 0.4 + nvy * 0.6;
            d.tx = x;
            d.ty = y;
        }
        d.kind = CreepyDollArt.Kind.of(kind);
        d.targetIsMe = targetIsMe;
        d.targetName = targetName;
        d.targetColor = targetColor;
        d.lastUpdate = now;
        return fresh;
    }

    /**
     * 덤벼들기 상태 바꾸기.
     *
     * @return 이번에 막 멈춰 떨기(WINDUP) 시작했으면 true (경고 소리·알림용)
     */
    boolean setMode(int id, String mode, long now) {
        Doll d = dolls.get(id);
        if (d == null || !d.active() || mode == null || mode.equals(d.mode)) return false;
        d.mode = mode;
        d.modeAt = now;
        return "WINDUP".equals(mode);
    }

    /** 그 인형이 나를 쫓는지 (없으면 false) */
    boolean targetsMe(int id) {
        Doll d = dolls.get(id);
        return d != null && d.targetIsMe;
    }

    /** 테스트용: 인형의 덤벼들기 상태 (없으면 null) */
    String modeOf(int id) {
        Doll d = dolls.get(id);
        return d == null ? null : d.mode;
    }

    /**
     * 인형 사라짐.
     *
     * @param meX  내 x (모르면 NaN), oppX 상대 x. 밀려날 때는 쫓던 사람의 반대쪽으로 날아간다
     */
    void remove(int id, String reason, double meX, double oppX, long now) {
        Doll d = dolls.get(id);
        if (d == null || !d.active()) return;
        double awayFromX = d.targetIsMe ? meX : oppX;
        if (reason == null || "RESET".equals(reason)) {
            dolls.remove(id);
            return;
        }
        d.goneAt = now;
        d.goneReason = reason;
        if ("DODGED".equals(reason)) {
            // 덤벼들던 방향 그대로 지나쳐 날아가며 빙글 돈다
            double sp = Math.hypot(d.vx, d.vy);
            double dx = sp > 0.5 ? d.vx / sp : ((id & 1) == 0 ? 1 : -1), dy = sp > 0.5 ? d.vy / sp : 0;
            d.flyVx = dx * 8.0;
            d.flyVy = dy * 8.0 + 3.0;
            d.spin = (dx >= 0 ? -1 : 1) * 9.0;
        } else if ("PUSHED".equals(reason)) {
            double side = Double.isNaN(awayFromX) || Math.abs(d.x - awayFromX) < 0.05 ? ((id & 1) == 0 ? 1 : -1) : Math.signum(d.x - awayFromX);
            d.flyVx = side * 7.0;
            d.flyVy = 6.5;
            d.spin = -side * 7.5; // 화면 좌표 회전(+ = 시계 방향)이라 오른쪽으로 날면 반시계로 돈다
        }
    }

    void clear() {
        dolls.clear();
        glintAt = -1;
        glintPos = null;
        lastStep = -1;
    }

    /** 쫓고 있는(사라지는 중이 아닌) 인형이 있는지 */
    boolean hasActive() {
        for (Doll d : dolls.values()) {
            if (d.active()) return true;
        }
        return false;
    }

    /** 가장 최근에 나타난, 쫓고 있는 인형 (연타 화면에서 어떤 인형이 달려드는지 고를 때). 없으면 null */
    Doll primary() {
        Doll best = null;
        for (Doll d : dolls.values()) {
            if (d.active() && (best == null || d.bornAt >= best.bornAt)) best = d;
        }
        return best;
    }

    /**
     * 붙잡은 인형 고르기 (대개편: 한 번에 여러 마리): 쫓기는 사람(targetIsMe)을 쫓던 인형 중 (x, y) 에 가장 가까운 것.
     * 서버는 붙잡은 인형을 잡힌 사람 자리에 붙이므로 가장 가까운 것이 붙잡은 인형이다. 위치를 모르면 그 사람을 쫓던 가장 최근 인형,
     * 그것도 없으면 {@link #primary()}.
     */
    Doll catcherOf(boolean targetIsMe, double x, double y) {
        Doll best = null;
        double bestD = Double.MAX_VALUE;
        for (Doll d : dolls.values()) {
            if (!d.active() || d.targetIsMe != targetIsMe) continue;
            double dist = Double.isNaN(x) ? -d.bornAt : Math.hypot(d.tx - x, d.ty - y);
            if (dist < bestD) {
                bestD = dist;
                best = d;
            }
        }
        return best != null ? best : primary();
    }

    /** 지금부터 ms 안에 나타난(쫓고 있는) 인형 수 — 한꺼번에 여러 마리가 나올 때 소리·알림을 한 번만 내려고 */
    int bornWithin(long now, long ms) {
        int n = 0;
        for (Doll d : dolls.values()) {
            if (d.active() && now - d.bornAt <= ms) n++;
        }
        return n;
    }

    /** 테스트용: 그리는 위치 */
    Point2D.Double displayPos(int id) {
        Doll d = dolls.get(id);
        return d == null ? null : new Point2D.Double(d.x, d.y);
    }

    int count() {
        return dolls.size();
    }

    /** 시간 진행: 부드럽게 따라가기, 기어오르는 박자, 사라지는 애니메이션 */
    void step(long now) {
        double dt = lastStep < 0 ? 0 : Math.max(0, Math.min(0.1, (now - lastStep) / 1000.0));
        lastStep = now;
        Iterator<Doll> it = dolls.values().iterator();
        while (it.hasNext()) {
            Doll d = it.next();
            if (d.active()) {
                boolean lunging = "LUNGE".equals(d.mode);
                double lead = Math.min(lunging ? 0.1 : 0.12, Math.max(0, (now - d.lastUpdate) / 1000.0));
                double px = d.tx + d.vx * lead, py = d.ty + d.vy * lead;
                if ("WINDUP".equals(d.mode)) { // 멈춰 있음: 짐작한 빠르기로 미끄러지지 않게
                    px = d.tx;
                    py = d.ty;
                }
                double k = 1 - Math.exp(-(lunging ? 30 : 12) * dt);
                d.x += (px - d.x) * k;
                d.y += (py - d.y) * k;
                double speed = Math.hypot(d.vx, d.vy);
                d.phase += dt * (3.5 + 2.5 * Math.min(2, speed));
            } else {
                long age = now - d.goneAt;
                if (flies(d)) {
                    d.flyVy -= 14 * dt;
                    d.x += d.flyVx * dt;
                    d.y += d.flyVy * dt;
                    d.angle += d.spin * dt;
                    if (age > PUSH_MS) it.remove();
                } else {
                    d.y -= 0.45 * dt; // 아래 어둠으로 가라앉음
                    d.phase += dt * 1.5;
                    if (age > ESCAPE_MS) it.remove();
                }
            }
        }
    }

    // ==================================================================
    // 그리기
    // ==================================================================

    /** 어둠을 덮기 전: 인형 몸 (화면 좌표로 그림, 화면에서 멀리 벗어난 인형은 건너뜀) */
    void paintBodies(Graphics2D g, CameraView cam, int w, int h, long now) {
        if (cam == null || dolls.isEmpty()) return;
        double ppm = cam.pixelsPerMeter();
        for (Doll d : dolls.values()) {
            double size = d.kind.heightM * ppm * scaleOf(d, now);
            Point2D.Double p = cam.toScreen(d.x, d.y, w, h);
            if (p.x < -size || p.x > w + size || p.y < -size || p.y > h + size) continue;
            float a = bodyAlpha(d, now);
            if (a <= 0.01f) continue;
            boolean windup = d.active() && "WINDUP".equals(d.mode);
            boolean lunge = d.active() && "LUNGE".equals(d.mode);
            if (windup) { // 부들부들 떨림 (곧 덤벼든다)
                p = new Point2D.Double(p.x + Math.sin(now * 0.11) * size * 0.06, p.y + Math.cos(now * 0.13) * size * 0.03);
            }
            Graphics2D g2 = (Graphics2D) g.create();
            if (lunge) { // 덤벼드는 잔상 (빠르기 반대쪽으로 세 번)
                double sp = Math.hypot(d.vx, d.vy);
                if (sp > 0.5) {
                    for (int i = 3; i >= 1; i--) {
                        double back = i * 0.22;
                        Point2D.Double q = cam.toScreen(d.x - d.vx / sp * back, d.y - d.vy / sp * back, w, h);
                        Graphics2D gg = (Graphics2D) g2.create();
                        gg.setComposite(AlphaComposite.SrcOver.derive(a * (0.32f - i * 0.08f)));
                        CreepyDollArt.draw(gg, d.kind, q.x, q.y, size, 0.82, 0.9, CreepyDollArt.Pose.lunge(0.9));
                        gg.dispose();
                    }
                }
            }
            g2.setComposite(AlphaComposite.SrcOver.derive(a));
            // 몸 뒤 검붉은 기운 (떨 때·덤빌 때는 더 붉고 크게)
            int glowA = windup || lunge ? 170 : 90;
            double glowR = size * (windup || lunge ? 1.0 : 0.8);
            g2.setPaint(new RadialGradientPaint(p, (float) glowR, new float[]{0f, 1f},
                    new Color[]{new Color(120, 0, 10, glowA), new Color(120, 0, 10, 0)}));
            g2.fill(new Ellipse2D.Double(p.x - glowR, p.y - glowR, glowR * 2, glowR * 2));
            g2.rotate(d.angle, p.x, p.y);
            CreepyDollArt.draw(g2, d.kind, p.x, p.y, size, 0.82, 0.9, poseOf(d, now));
            g2.dispose();
        }
    }

    /**
     * 어둠에 뚫을 희미한 빛: 인형 몸 자리에 약하게 구멍을 내서, 어둠 속에서도 실루엣이 어렴풋이 보이게 한다
     * (몸을 어둠 위에 한 번 더 그리는 것보다 훨씬 싸다).
     */
    List<DarknessPainter.Light> lights(CameraView cam, int w, int h, long now) {
        List<DarknessPainter.Light> out = new ArrayList<>();
        if (cam == null) return out;
        double ppm = cam.pixelsPerMeter();
        for (Doll d : dolls.values()) {
            Point2D.Double p = cam.toScreen(d.x, d.y, w, h);
            double r = d.kind.heightM * 0.75 * ppm * scaleOf(d, now);
            if (p.x < -r || p.x > w + r || p.y < -r || p.y > h + r) continue;
            out.add(new DarknessPainter.Light(p.x, p.y, r, (d.targetIsMe ? 0.3f : 0.22f) * bodyAlpha(d, now)));
        }
        return out;
    }

    /**
     * 어둠을 덮은 뒤: 눈·표·화면 밖 경고·붉은 맥동·박사 안경.
     *
     * @param me    내 상태 (거리 계산용, null 가능)
     * @param avoid 화면 밖 경고가 피해야 할 상자들 (알림 토스트 등)
     */
    void paintOverDark(Graphics2D g, CameraView cam, int w, int h, long now, PlayerState me, PlayerState opp,
                       List<Rectangle2D> avoid) {
        if (cam == null) return;
        double ppm = cam.pixelsPerMeter();
        double beat = beat(now);

        // 1) 화면 가장자리 붉은 맥동 (가장 위험한 인형 기준)
        double danger = 0;
        for (Doll d : dolls.values()) {
            if (!d.active()) continue;
            double dist = me != null ? Math.hypot(d.x - me.x(), d.y - me.y()) : GameConfig.DOLL_SPAWN_BELOW_M;
            double close = Math.max(0, Math.min(1, 1 - dist / GameConfig.DOLL_GIVE_UP_M));
            danger = Math.max(danger, (d.targetIsMe ? 0.6 : 0.32) * (0.35 + 0.65 * close));
        }
        if (danger > 0) edge.paint(g, w, h, (float) (danger * (90 + 140 * beat) / 255.0));

        // 2) 인형마다: 빛나는 눈, 화면 안이면 표, 밖이면 가장자리 경고 (몸 실루엣은 lights() 의 희미한 빛으로 보임)
        //    여러 마리가 같은 쪽 화면 밖에 있으면 경고 원이 겹치지 않게 앞에 그린 것을 피해서 놓는다(placed)
        List<Rectangle2D> placed = new ArrayList<>(avoid != null ? avoid : List.of());
        for (Doll d : dolls.values()) {
            double size = d.kind.heightM * ppm * scaleOf(d, now);
            Point2D.Double p = cam.toScreen(d.x, d.y, w, h);
            boolean inside = p.x > 0 && p.x < w && p.y > HudPainter.TOP_BAR_H && p.y < h - HudPainter.BOTTOM_BAR_H;
            CreepyDollArt.Pose pose = poseOf(d, now);
            if (p.x > -size && p.x < w + size && p.y > -size && p.y < h + size) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.rotate(d.angle, p.x, p.y);
                CreepyDollArt.drawEyes(g2, d.kind, p.x, p.y, size, eyeAlpha(d, now), pose);
                g2.dispose();
            }
            if (!d.active()) continue;
            if ("WINDUP".equals(d.mode) && inside) paintWarnMark(g, d, p.x, p.y - size * 0.62, now);
            if (inside) {
                paintTag(g, d, p.x, p.y + size * 0.55 + 16);
            } else {
                double dist = me != null ? Math.hypot(d.x - me.x(), d.y - me.y()) : Double.NaN;
                Rectangle2D box = paintEdgeWarning(g, d, p, w, h, dist, beat, placed);
                placed.add(box);
            }
        }

        // 3) 인형이 나타날 때 어둠 속 멀리서 박사의 안경이 두 번 번쩍
        if (glintAt >= 0) {
            long t = now - glintAt;
            double a;
            if (t < 0 || t > GLINT_MS) a = 0;
            else if (t < 120) a = t / 120.0;
            else if (t < 520) a = 1;
            else if (t < 640) a = 0.08;
            else if (t < 760) a = 1;
            else a = Math.max(0, 1 - (t - 760) / (double) (GLINT_MS - 760));
            if (a > 0.01) {
                if (glintPos == null) glintPos = darkCorner(cam, w, h, me, opp);
                DoctorArt.glasses(g, glintPos.x, glintPos.y, Math.max(4, ppm * 0.06), a * 0.85);
            }
            if (t > GLINT_MS) glintAt = -1;
        }
    }

    /** 화면 가장자리 후보 중 나·상대(얼굴 높이)에서 가장 먼 곳 (박사 안경이 캐릭터 눈처럼 보이지 않게) */
    private static Point2D.Double darkCorner(CameraView cam, int w, int h, PlayerState me, PlayerState opp) {
        double top = HudPainter.TOP_BAR_H, bottom = h - HudPainter.BOTTOM_BAR_H;
        double[][] cand = {{0.12, 0.14}, {0.88, 0.14}, {0.3, 0.1}, {0.7, 0.1}, {0.1, 0.62}, {0.88, 0.62}};
        List<Point2D.Double> faces = new ArrayList<>();
        faces.add(new Point2D.Double(w / 2.0, h / 2.0));
        for (PlayerState s : new PlayerState[]{me, opp}) {
            if (s != null) faces.add(cam.toScreen(s.x(), s.y() + 0.3, w, h));
        }
        Point2D.Double best = null;
        double bestScore = -1;
        for (double[] c : cand) {
            Point2D.Double p = new Point2D.Double(w * c[0], top + (bottom - top) * c[1]);
            double score = Double.MAX_VALUE;
            for (Point2D.Double f : faces) score = Math.min(score, p.distance(f));
            if (score > bestScore) {
                bestScore = score;
                best = p;
            }
        }
        return best;
    }

    /** 멈춰 떠는 인형 머리 위의 깜빡이는 "!" (곧 덤벼든다) */
    private static void paintWarnMark(Graphics2D g0, Doll d, double x, double y, long now) {
        Graphics2D g = (Graphics2D) g0.create();
        double pulse = 0.5 + 0.5 * Math.sin((now - d.modeAt) / 45.0);
        g.setFont(UiFonts.bold(34));
        FontMetrics fm = g.getFontMetrics();
        String s = "!";
        int tw = fm.stringWidth(s);
        int bx = (int) Math.round(x - tw / 2.0), by = (int) Math.round(y);
        g.setColor(new Color(0, 0, 0, 180));
        g.drawString(s, bx + 2, by + 2);
        g.setColor(new Color(255, (int) (60 + 120 * pulse), 40));
        g.drawString(s, bx, by);
        g.dispose();
    }

    /** 화면 안 인형 밑의 표: "나를 쫓는다!" (빨강) / "이성수 쫓는 중" (상대 색). 멈춰 떨 때는 "피해!" */
    private static void paintTag(Graphics2D g, Doll d, double x, double y) {
        boolean windup = "WINDUP".equals(d.mode) || "LUNGE".equals(d.mode);
        String text = windup ? (d.targetIsMe ? "덤벼든다! 피해!" : (d.targetName != null ? d.targetName : "상대") + "에게 덤벼든다!")
                : d.targetIsMe ? "나를 쫓는다!" : (d.targetName != null ? d.targetName : "상대") + " 쫓는 중";
        Color c = d.targetIsMe ? new Color(0xff6a6a) : (d.targetColor != null ? d.targetColor : UiStyle.TEXT);
        g.setFont(UiFonts.bold(13));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(text);
        int bx = (int) Math.round(x - tw / 2.0 - 8), by = (int) Math.round(y - fm.getAscent() - 3);
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRoundRect(bx, by, tw + 16, fm.getHeight() + 4, 10, 10);
        g.setColor(UiStyle.alpha(c, 0.9));
        g.drawRoundRect(bx, by, tw + 16, fm.getHeight() + 4, 10, 10);
        g.drawString(text, bx + 8, by + 2 + fm.getAscent());
    }

    /**
     * 화면 밖 인형: 가장자리에 붉은 경고 원(빛나는 두 눈 + 방향 화살표) + "인형 9m" + 누구를 쫓는지.
     *
     * @param avoid 피해야 할 상자들 (알림 토스트, 앞서 그린 다른 인형의 경고)
     * @return 이 경고가 차지한 상자 (다음 인형의 경고가 피하도록)
     */
    private static Rectangle2D paintEdgeWarning(Graphics2D g0, Doll d, Point2D.Double p, int w, int h, double dist,
                                                double beat, List<Rectangle2D> avoid) {
        double margin = 46;
        double top = HudPainter.TOP_BAR_H + margin, bottom = h - HudPainter.BOTTOM_BAR_H - margin;
        double ex = Math.max(margin, Math.min(w - margin - 34, p.x));
        double ey = Math.max(top, Math.min(bottom, p.y));
        // 알림 토스트·다른 인형 경고와 겹치면 비켜 놓는다: 위·아래 가장자리면 옆으로, 아니면 아래로 (몇 번까지)
        if (avoid != null) {
            boolean horizontalEdge = ey <= top + 1 || ey >= bottom - 1;
            for (int tries = 0; tries < 4; tries++) {
                Rectangle2D hit = null;
                for (Rectangle2D r : avoid) {
                    if (r.intersects(ex - 70, ey - 30, 140, 90)) {
                        hit = r;
                        break;
                    }
                }
                if (hit == null) break;
                if (horizontalEdge) {
                    double right = hit.getMaxX() + 72, left = hit.getMinX() - 72;
                    ex = right <= w - margin - 34 ? right : Math.max(margin, left);
                } else {
                    ey = Math.min(bottom, Math.max(ey, hit.getMaxY() + 34));
                }
            }
        }
        double ang = Math.atan2(p.y - ey, p.x - ex);
        Color main = d.targetIsMe ? new Color(0xff5a5a) : (d.targetColor != null ? d.targetColor : new Color(0xff8a6a));
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        double r = 20 + 3 * beat;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(ex, ey), (float) (r * 2.2), new float[]{0f, 1f},
                new Color[]{new Color(200, 0, 20, (int) (90 + 80 * beat)), new Color(200, 0, 20, 0)}));
        g.fill(new Ellipse2D.Double(ex - r * 2.2, ey - r * 2.2, r * 4.4, r * 4.4));
        g.setColor(new Color(24, 4, 8, 230));
        g.fill(new Ellipse2D.Double(ex - r, ey - r, r * 2, r * 2));
        g.setStroke(new BasicStroke(2.2f));
        g.setColor(main);
        g.draw(new Ellipse2D.Double(ex - r, ey - r, r * 2, r * 2));
        // 방향 화살표 (원 바깥)
        Graphics2D ga = (Graphics2D) g.create();
        ga.translate(ex, ey);
        ga.rotate(ang);
        Path2D tri = new Path2D.Double();
        tri.moveTo(r + 13, 0);
        tri.lineTo(r + 2, -8);
        tri.lineTo(r + 2, 8);
        tri.closePath();
        ga.fill(tri);
        ga.dispose();
        // 원 안: 작은 빛나는 두 눈 (인형 종류마다 눈빛 색)
        Color eye = switch (d.kind) {
            case RABBIT -> new Color(0xff9a9a);
            case PORCELAIN -> new Color(0xbfe0ff);
            case SLICE -> new Color(0xffd27a);
            case ROLYPOLY -> new Color(0xf4f4ff);
        };
        for (int s = -1; s <= 1; s += 2) {
            double x = ex + s * 6.5, y = ey - 1;
            g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), 7f, new float[]{0f, 1f},
                    new Color[]{UiStyle.alpha(eye, 0.9), UiStyle.alpha(eye, 0)}));
            g.fill(new Ellipse2D.Double(x - 7, y - 7, 14, 14));
            g.setColor(eye);
            g.fill(new Ellipse2D.Double(x - 2.6, y - 2.6, 5.2, 5.2));
        }
        // 글: "인형 9m" + 누구를 쫓는지
        String l1 = "인형" + (Double.isNaN(dist) ? "" : " " + Math.round(dist) + "m");
        String l2 = d.targetIsMe ? "나를 쫓는다" : (d.targetName != null ? d.targetName : "상대") + " 쫓는 중";
        g.setFont(UiFonts.bold(14));
        FontMetrics fm = g.getFontMetrics();
        g.setFont(UiFonts.plain(12));
        FontMetrics fm2 = g.getFontMetrics();
        int tw = Math.max(fm.stringWidth(l1), fm2.stringWidth(l2));
        boolean right = ex < w / 2.0;
        // 글은 원 옆 (화면 가운데 쪽)
        int tx = (int) (right ? ex + r + 18 : ex - r - 18 - tw);
        int ty = (int) (ey - 4);
        tx = Math.max(6, Math.min(w - tw - 6, tx));
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRoundRect(tx - 6, ty - fm.getAscent() - 3, tw + 12, fm.getHeight() + fm2.getHeight() + 4, 8, 8);
        g.setFont(UiFonts.bold(14));
        g.setColor(main);
        g.drawString(l1, tx, ty);
        g.setFont(UiFonts.plain(12));
        g.setColor(UiStyle.TEXT);
        g.drawString(l2, tx, ty + fm2.getHeight());
        g.dispose();
        return new Rectangle2D.Double(Math.min(ex - r * 2.2, tx - 6), ey - r * 2.2,
                Math.max(ex + r * 2.2, tx + tw + 6) - Math.min(ex - r * 2.2, tx - 6), r * 4.4);
    }

    // ------------------------------------------------------------------

    /** 0 ~ 1 심장 박동 (쿵-쿵 두 번, BEAT_MS 주기) */
    static double beat(long now) {
        double t = (now % BEAT_MS) / (double) BEAT_MS;
        double b1 = Math.exp(-Math.pow((t - 0.05) / 0.05, 2));
        double b2 = 0.7 * Math.exp(-Math.pow((t - 0.32) / 0.05, 2));
        return Math.min(1, b1 + b2);
    }

    /** 쫓는 중이면 기어오르는 자세, 밀려 날아가는 중이면 팔다리를 활짝 벌려 버둥거림 */
    private static CreepyDollArt.Pose poseOf(Doll d, long now) {
        if (d.active() && "LUNGE".equals(d.mode)) return CreepyDollArt.Pose.lunge(0.9);
        if (!d.active() && flies(d)) {
            return CreepyDollArt.Pose.lunge(0.6 + 0.3 * Math.sin((now - d.goneAt) / 60.0));
        }
        return CreepyDollArt.Pose.climb(d.phase);
    }

    /** 날아가며 사라지는지 (밀려남·덤벼들다 빗나감) */
    private static boolean flies(Doll d) {
        return "PUSHED".equals(d.goneReason) || "DODGED".equals(d.goneReason);
    }

    private static double scaleOf(Doll d, long now) {
        if (d.active()) {
            double t = Math.min(1, (now - d.bornAt) / 500.0);
            double grow = "WINDUP".equals(d.mode) ? 1 + 0.12 * Math.min(1, (now - d.modeAt) / 300.0) : 1;
            return (0.6 + 0.4 * (1 - Math.pow(1 - t, 3))) * grow;
        }
        long age = now - d.goneAt;
        if (flies(d)) return 1 - 0.4 * Math.min(1, age / (double) PUSH_MS);
        return 1 - 0.15 * Math.min(1, age / (double) ESCAPE_MS);
    }

    private static float bodyAlpha(Doll d, long now) {
        if (d.active()) return (float) Math.min(1, (now - d.bornAt) / 400.0);
        double k = (now - d.goneAt) / (double) (flies(d) ? PUSH_MS : ESCAPE_MS);
        if (flies(d)) return (float) Math.max(0, Math.min(1, (1 - k) / 0.4));
        return (float) Math.max(0, 1 - k * 1.4);
    }

    private static double eyeAlpha(Doll d, long now) {
        if (d.active()) return Math.min(1, (now - d.bornAt) / 250.0);
        double k = (now - d.goneAt) / (double) (flies(d) ? PUSH_MS : ESCAPE_MS);
        if (flies(d)) return Math.max(0, 1 - k);
        // 도망: 몸이 먼저 사라지고 눈은 조금 남았다가 한 번 깜빡이고 꺼짐
        if (k < 0.65) return 1 - k * 0.4;
        if (k < 0.75) return 0.1;
        return Math.max(0, (1 - k) / 0.25 * 0.6);
    }

    /** 미리보기·테스트용: 지금 있는 인형 id 목록 */
    List<Integer> ids() {
        return new ArrayList<>(dolls.keySet());
    }
}
