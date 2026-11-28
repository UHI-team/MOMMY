package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import mommy.client.api.CameraView;
import mommy.client.api.MapData;

/**
 * 맵 장식(MapData.decor) 그리기. 부딪히지 않는 소품이라 지형보다 먼저(뒤에) 그린다.
 * 모든 그림은 이 클래스에서 Java2D 도형으로 직접 그린 원본이다(원작 게임 그림 없음).
 *
 * 장식 하나 = kind, 가운데 (x, y), 크기 w×h (m), 회전 angle(라디안, 반시계 +).
 * 그릴 때는 가운데로 옮기고 돌린 "장식 좌표"(가운데 원점, y 위쪽 +, 단위 m)에서
 * [-w/2, w/2] × [-h/2, h/2] 상자 안을 채운다.
 *
 *   pizza_box  피자 상자 더미 (h 에 맞춰 여러 장, 기름 얼룩, 빨간 도장)
 *   pipe       배관 (w ≥ h 면 가로, 아니면 세로. 이음 플랜지·볼트·녹)
 *   sign       간판 (네온 테두리가 가끔 깜빡임). 글자는 맵에서의 자리로 고른다(signTexts):
 *              세로로 긴 판 = 가게 간판 "해피 피자" / 문 3 m 안 = "출구" + 문 쪽 화살표 / 승강판(또는 그 발판) 3 m 안 =
 *              "화물 승강기" + 화살표 / 다리 3 m 안 = "추락 주의" / 그 밖은 구간 이름(무대 뒤 · 창고 · 환기실 · 출구 ↑).
 *              맵 없이 그릴 때(테스트 표)만 예전처럼 자리 값으로 PIZZA / 출구 / 직원 전용 / 파티룸 중 하나
 *   lamp       매달린 등 (줄 + 갓 + 전구, 어둠에 작은 빛)
 *   curtain    무대 커튼 (붉은 벨벳 주름, 금색 술, 살짝 흔들림)
 *   chair      어린이 파티 의자
 *   table      파티 탁자 (체크 식탁보, 고깔모자)
 *   arcade     오락기 (일반적인 모양: 화면에 픽셀 피자 그림, 조이스틱·버튼)
 *   poster     벽보 "찾습니다" (아이 그림, 찢어진 귀퉁이, 테이프)
 *   chain      늘어진 쇠사슬 (흔들림)
 *   crate      나무 상자 (판자 테두리 + X 받침)
 *   mushroom   빛나는 버섯 무리 (어둠에 푸른 빛)
 *   plant      화분 (시든 잎)
 *   window     창문 (새벽빛, 금 간 유리, 쇠창살)
 *   fan, vent, balloon, cable, cobweb  환풍기(보호망), 통풍구(나사·휜 살), 풍선, 늘어진 전선, 거미줄
 *   valve      밸브 손잡이 바퀴 (빨간 칠이 벗겨진 바퀴 + 배관 토막 + 압력계 + 매달린 꼬리표)
 *   ladder     철 사다리 (w 방향으로 긴 레일 두 줄 + 0.3 m 마다 가로대 + 볼트, 녹). 비탈에 눕혀 놓아도 됨
 *   fence      낡은 나무 울타리 (기둥 + 가로대 + 끝이 뾰족한 판자, 벗겨진 흰 칠, 빠진 판자·부러진 판자 하나)
 *   hazard     낡은 추락 경고판 (노랑·검정 줄무늬 테두리 삼각 표지 + 낭떠러지에서 떨어지는 사람 그림, 글자 없음.
 *              바랜 칠·녹물·찌그러진 귀퉁이·볼트, 아래로 2.6 m 박힌 쇠기둥은 땅에 가려짐)
 *   crack      금 간 자국 + 번진 기름 (긴 쪽을 따라 갈라진 금과 가지, 번진 얼룩, 아래로 흘러내린 줄, 희미한 기름 무지개 빛.
 *              w ≥ h 면 가로, 아니면 세로로 그림. 위치마다 금과 기름의 비율이 다름).
 *              지형과 20% 넘게 겹치는 crack(기름 비탈 등)은 지형에 가려 안 보이므로, 뒤에 그리지 않고
 *              TerrainPainter 가 지형을 칠한 뒤 paintSurfaceMarks 로 "지형 위에" 그 지형 모양 안에서만 번들거리는 기름으로 그린다.
 *              허공(뒤 벽 앞)에 놓인 crack 은 그대로 뒤에 그려 벽에 난 금·얼룩·흘러내린 자국이 된다.
 *   그 밖의 모르는 kind  어두운 둥근 덩어리 (무난한 실루엣)
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class DecorPainter {

    private static final Color OUTLINE = new Color(0x161210);

    private DecorPainter() {
    }

    /** 화면에 걸친 장식을 모두 그린다 (월드 변환이 걸린 Graphics2D) */
    static void paint(Graphics2D g, MapData map, CameraView cam, int w, int h, long now) {
        paint(g, map, cam, w, h, now, false);
    }

    /**
     * 장식 그리기. animatedOnly 면 움직이는 장식(isAnimated)만 그린다 —
     * 움직이지 않는 장식은 WorldTileCache 가 지형과 함께 미리 그려 둔 조각에 들어 있다(잔랙 해결).
     */
    static void paint(Graphics2D g, MapData map, CameraView cam, int w, int h, long now, boolean animatedOnly) {
        if (map == null || cam == null || map.decor().isEmpty()) return;
        Rectangle2D view = TerrainPainter.viewRect(cam, w, h, 0.5);
        Set<MapData.Decor> onSurface = surfaceMarks(map).keySet();
        Map<MapData.Decor, String> signs = signTexts(map);
        for (MapData.Decor d : map.decor()) {
            if (onSurface.contains(d)) continue; // 지형 위에 따로 그림 (paintSurfaceMarks)
            if (animatedOnly && !isAnimated(d.kind())) continue;
            double r = Math.max(d.w(), d.h()) * 0.75 + 0.3;
            if (d.x() + r < view.getMinX() || d.x() - r > view.getMaxX()
                    || d.y() + r < view.getMinY() || d.y() - r > view.getMaxY()) continue;
            paintOne(g, d, now, signs.get(d));
        }
    }

    /** 장식 하나 */
    /** 시간(now)에 따라 모양이 바뀌는 장식 종류 (깜빡임·흔들림·회전). 나머지는 미리 그려 둘 수 있다 */
    static boolean isAnimated(String kind) {
        if (kind == null) return false;
        return switch (kind) {
            // chain 은 흔들림이 아주 작은데 고리마다 선을 두 번 그어 비싸서(프로파일러로 그리기의 19%) 멈춘 채 미리 그린다
            case "sign", "lamp", "curtain", "arcade", "mushroom", "fan", "balloon", "cable" -> true;
            default -> false;
        };
    }

    /**
     * 움직이지 않는 장식만 그린다 (월드 변환이 걸린 Graphics2D, view = 그릴 월드 사각형).
     * WorldTileCache 가 조각(타일)을 미리 그릴 때 부른다. 지형 위 자국(crack)은 paintSurfaceMarks 가 따로 그린다.
     */
    static void paintStatic(Graphics2D g, MapData map, Rectangle2D view) {
        if (map == null || map.decor().isEmpty()) return;
        Set<MapData.Decor> onSurface = surfaceMarks(map).keySet();
        Map<MapData.Decor, String> signs = signTexts(map);
        for (MapData.Decor d : map.decor()) {
            if (onSurface.contains(d) || isAnimated(d.kind())) continue;
            double r = Math.max(d.w(), d.h()) * 0.75 + 0.3;
            if (d.x() + r < view.getMinX() || d.x() - r > view.getMaxX()
                    || d.y() + r < view.getMinY() || d.y() - r > view.getMaxY()) continue;
            paintOne(g, d, 0L, signs.get(d));
        }
    }

    static void paintOne(Graphics2D g, MapData.Decor d, long now) {
        paintOne(g, d, now, null);
    }

    /** 장식 하나 (signText = 간판 글자, null 이면 자리 값으로 고름) */
    static void paintOne(Graphics2D g, MapData.Decor d, long now, String signText) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.translate(d.x(), d.y());
            g2.rotate(d.angle());
            double w = Math.max(0.05, d.w()), h = Math.max(0.05, d.h());
            long seed = Double.doubleToLongBits(d.x() * 31.7 + d.y() * 7.3);
            String kind = d.kind() == null ? "" : d.kind();
            switch (kind) {
                case "pizza_box" -> pizzaBoxes(g2, w, h, seed);
                case "pipe" -> pipe(g2, w, h, seed);
                case "sign" -> sign(g2, w, h, seed, now, signText);
                case "lamp" -> lamp(g2, w, h, seed, now);
                case "curtain" -> curtain(g2, w, h, now);
                case "chair" -> chair(g2, w, h, seed);
                case "table" -> table(g2, w, h);
                case "arcade" -> arcade(g2, w, h, now);
                case "poster" -> poster(g2, w, h, seed);
                case "chain" -> chain(g2, w, h, seed, now);
                case "crate" -> crate(g2, w, h);
                case "mushroom" -> mushrooms(g2, w, h, seed, now);
                case "plant" -> plant(g2, w, h, seed);
                case "window" -> window(g2, w, h);
                case "fan" -> fan(g2, w, h, now);
                case "vent" -> vent(g2, w, h);
                case "balloon" -> balloon(g2, w, h, seed, now);
                case "cable" -> cable(g2, w, h, seed, now);
                case "cobweb" -> cobweb(g2, w, h);
                case "valve" -> valve(g2, w, h, seed);
                case "ladder" -> ladder(g2, w, h, seed);
                case "fence" -> fence(g2, w, h, seed);
                case "hazard" -> hazard(g2, w, h, seed);
                case "crack" -> crack(g2, w, h, seed, d.angle(), false);
                case "pillar" -> pillar(g2, w, h, seed);
                case "icicle" -> icicles(g2, w, h, seed);
                default -> unknown(g2, w, h);
            }
        } finally {
            g2.dispose();
        }
    }

    /**
     * 빛을 내는 장식(등, 버섯, 간판, 오락기, 창문)의 빛 → 어둠에 작은 구멍. 반지름은 m 로 정해 px 로 바꾼다.
     */
    static List<DarknessPainter.Light> lights(MapData map, CameraView cam, int w, int h, long now) {
        List<DarknessPainter.Light> out = new ArrayList<>();
        if (map == null || cam == null) return out;
        double ppm = cam.pixelsPerMeter();
        for (MapData.Decor d : map.decor()) {
            String k = d.kind() == null ? "" : d.kind();
            double radiusM;
            float strength;
            double ox = 0, oy = 0;
            switch (k) {
                case "lamp" -> {
                    radiusM = 1.8;
                    strength = 0.5f * flicker(now, d, 0.25);
                    oy = -d.h() / 2 + 0.15;
                }
                case "mushroom" -> {
                    radiusM = 1.0;
                    strength = 0.32f;
                }
                case "sign" -> {
                    radiusM = 1.3;
                    strength = 0.3f * flicker(now, d, 0.5);
                }
                case "arcade" -> {
                    radiusM = 1.2;
                    strength = 0.3f;
                    oy = d.h() * 0.15;
                }
                case "window" -> {
                    radiusM = 1.5;
                    strength = 0.28f;
                }
                default -> {
                    continue;
                }
            }
            double c = Math.cos(d.angle()), s = Math.sin(d.angle());
            Point2D.Double p = cam.toScreen(d.x() + ox * c - oy * s, d.y() + ox * s + oy * c, w, h);
            double rp = radiusM * ppm;
            if (p.x < -rp || p.x > w + rp || p.y < -rp || p.y > h + rp) continue;
            out.add(DarknessPainter.Light.meters(p.x, p.y, radiusM, ppm, strength));
        }
        return out;
    }

    /** 0~1 깜빡임 (가끔 뚝 꺼졌다 켜짐). rate 가 클수록 자주 */
    private static float flicker(long now, MapData.Decor d, double rate) {
        double t = now / 1000.0 + d.x() * 1.7 + d.y() * 0.9;
        double slow = Math.sin(t * 7.1) * Math.sin(t * 2.3 + 1);
        if (slow > 1 - rate * 0.4) return 0.25f; // 잠깐 꺼짐
        return (float) (0.88 + 0.12 * Math.sin(t * 23));
    }

    // ==================================================================
    // kind 별 그림 (장식 좌표: 가운데 원점, y 위쪽 +, m)
    // ==================================================================

    private static void pizzaBoxes(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        int n = Math.max(1, (int) Math.round(h / 0.075));
        double th = h / n;
        for (int i = 0; i < n; i++) {
            double y0 = -h / 2 + i * th;
            double off = (r.nextDouble() - 0.5) * w * 0.08;
            double bw = w * (0.94 + r.nextDouble() * 0.06);
            Rectangle2D box = new Rectangle2D.Double(-bw / 2 + off, y0, bw, th * 0.96);
            int v = r.nextInt(18) - 9;
            g.setColor(new Color(0xb0 + v, 0x86 + v, 0x52 + v / 2));
            g.fill(box);
            // 뚜껑 이음 선
            g.setColor(new Color(0x6a4a28));
            g.setStroke(new BasicStroke((float) (th * 0.08)));
            g.draw(new Line2D.Double(box.getMinX(), y0 + th * 0.62, box.getMaxX(), y0 + th * 0.62));
            // 옆면 빨간 띠 + 숨구멍
            g.setColor(new Color(0xa8302a));
            g.fill(new Rectangle2D.Double(box.getMinX() + bw * 0.08, y0 + th * 0.2, bw * 0.22, th * 0.22));
            g.setColor(new Color(0x3a2616));
            for (int k = 0; k < 3; k++) {
                g.fill(new Ellipse2D.Double(box.getCenterX() + bw * (0.1 + k * 0.08), y0 + th * 0.25, th * 0.16, th * 0.16));
            }
            // 기름 얼룩
            if (r.nextInt(3) == 0) {
                g.setColor(new Color(70, 40, 10, 70));
                g.fill(new Ellipse2D.Double(box.getMinX() + r.nextDouble() * bw * 0.7, y0, bw * 0.2, th * 0.8));
            }
            g.setColor(OUTLINE);
            g.setStroke(new BasicStroke((float) Math.min(0.02, th * 0.12)));
            g.draw(box);
        }
    }

    private static void pipe(Graphics2D g, double w, double h, long seed) {
        if (h > w) {
            // 세로 배관: 90° 돌려서 가로처럼 그린다
            g.rotate(Math.PI / 2);
            double t = w;
            w = h;
            h = t;
        }
        Random r = new Random(seed);
        double d = h;
        Color dark = new Color(0x2c3236), mid = new Color(0x56616a), light = new Color(0x9aa6b0);
        g.setPaint(new LinearGradientPaint(0, (float) (-d / 2), 0, (float) (d / 2), new float[]{0f, 0.3f, 0.55f, 1f},
                new Color[]{dark, mid, light, dark}));
        Rectangle2D body = new Rectangle2D.Double(-w / 2, -d / 2, w, d);
        g.fill(body);
        // 녹 줄
        for (int i = 0; i < Math.max(1, (int) (w / 0.8)); i++) {
            double x = -w / 2 + r.nextDouble() * w;
            g.setPaint(new LinearGradientPaint((float) x, (float) (-d / 2), (float) x, (float) (-d / 2 - 0.0001 + d), new float[]{0f, 1f},
                    new Color[]{new Color(0x8a4a24), new Color(138, 74, 36, 0)}));
            g.fill(new Rectangle2D.Double(x, -d / 2, 0.05 + r.nextDouble() * 0.08, d * 0.9));
        }
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke((float) Math.max(0.012, d * 0.06)));
        g.draw(new Line2D.Double(-w / 2, d / 2, w / 2, d / 2));
        g.draw(new Line2D.Double(-w / 2, -d / 2, w / 2, -d / 2));
        // 플랜지 (양 끝 + 1.6 m 마다)
        int joints = Math.max(1, (int) Math.round(w / 1.6));
        for (int i = 0; i <= joints; i++) {
            double x = -w / 2 + w * i / joints;
            double fw = Math.max(0.05, d * 0.28);
            RoundRectangle2D fl = new RoundRectangle2D.Double(x - fw / 2, -d / 2 - d * 0.14, fw, d * 1.28, fw * 0.4, fw * 0.4);
            g.setPaint(new LinearGradientPaint(0, (float) (-d / 2), 0, (float) (d / 2), new float[]{0f, 0.4f, 1f},
                    new Color[]{dark, light, dark}));
            g.fill(fl);
            g.setColor(OUTLINE);
            g.draw(fl);
            g.setColor(new Color(0xc0c8d0));
            double br = fw * 0.16;
            g.fill(new Ellipse2D.Double(x - br, d * 0.4 - br, br * 2, br * 2));
            g.fill(new Ellipse2D.Double(x - br, -d * 0.4 - br, br * 2, br * 2));
        }
    }

    /** 맵 없이 그릴 때(장식 표 테스트)의 간판 글자 */
    private static final String[] SIGN_TEXTS = {"PIZZA", "출구 →", "직원 전용", "파티룸"};
    /** 구간(도착한 체크포인트 수)마다 간판 글자: 무대 밑 · 창고 · 환풍구 · 바위 절벽 · 정상 */
    private static final String[] SECTION_SIGNS = {"무대 뒤", "창고", "환기실", "출구 ↑", "해피\n피자"};
    /** 장치·누르는 곳에서 이만큼 안이면 그 장치 표지 (m) */
    private static final double SIGN_NEAR_M = 3.0;

    private static MapData signsMap;
    private static Map<MapData.Decor, String> signs = Map.of();

    /** 간판마다 글자 (맵에서의 자리로 고름, 맵마다 한 번 계산). 규칙은 클래스 설명의 sign 참고 */
    static synchronized Map<MapData.Decor, String> signTexts(MapData map) {
        if (map == signsMap) return signs;
        Map<MapData.Decor, String> out = new HashMap<>();
        for (MapData.Decor d : map.decor()) {
            if ("sign".equals(d.kind())) out.put(d, signTextFor(map, d));
        }
        signsMap = map;
        signs = out;
        return out;
    }

    /** 간판 하나의 글자 (줄바꿈 \n 이면 두 줄) */
    static String signTextFor(MapData map, MapData.Decor d) {
        if (d.h() > d.w() * 1.3) return "해피\n피자"; // 세로로 긴 판 = 가게 간판
        // 가장 가까운 장치 (장치 모양 또는 그 장치의 버튼·발판 영역까지 거리)
        MapData.Device best = null;
        double bestDist = SIGN_NEAR_M;
        for (MapData.Device dev : map.devices()) {
            Rectangle2D b = null;
            for (Shape sh : new Shape[]{dev.offShape(), dev.onShape()}) {
                if (sh != null) b = b == null ? sh.getBounds2D() : b.createUnion(sh.getBounds2D());
            }
            if (b == null) continue;
            double dist = distance(b, d.x(), d.y());
            for (MapData.Trigger t : map.triggers()) {
                if (t.deviceId().equals(dev.id())) dist = Math.min(dist, distance(t.area(), d.x(), d.y()));
            }
            if (dist <= bestDist) {
                bestDist = dist;
                best = dev;
            }
        }
        if (best != null) {
            Rectangle2D b = (best.offShape() != null ? best.offShape() : best.onShape()).getBounds2D();
            double dx = b.getCenterX() - d.x();
            String arrow = Math.abs(dx) < 1.0 ? "" : (dx < 0 ? " ←" : " →");
            return switch (best.kind() == null ? "" : best.kind()) {
                case MapData.DEVICE_GATE -> "출구" + arrow;
                case MapData.DEVICE_LIFT -> "화물\n승강기" + arrow;
                default -> "추락 주의";
            };
        }
        if (map.checkpoints().isEmpty()) return SIGN_TEXTS[0];
        int section = 0;
        for (MapData.Checkpoint cp : map.checkpoints()) {
            if (cp.y() <= d.y() + 0.5) section++;
        }
        return SECTION_SIGNS[Math.min(SECTION_SIGNS.length - 1, section)];
    }

    /** 점에서 사각형까지 거리 (안이면 0) */
    private static double distance(Rectangle2D r, double x, double y) {
        double dx = Math.max(0, Math.max(r.getMinX() - x, x - r.getMaxX()));
        double dy = Math.max(0, Math.max(r.getMinY() - y, y - r.getMaxY()));
        return Math.hypot(dx, dy);
    }

    private static void sign(Graphics2D g, double w, double h, long seed, long now, String forced) {
        String text = forced != null ? forced : SIGN_TEXTS[(int) Math.floorMod(seed >>> 7, SIGN_TEXTS.length)];
        double in = Math.min(w, h) * 0.1;
        RoundRectangle2D board = new RoundRectangle2D.Double(-w / 2, -h / 2, w, h, in * 2.5, in * 2.5);
        g.setColor(new Color(0x1e1a1c));
        g.fill(board);
        boolean on = ((now / 97 + seed) % 23) != 0 && ((now / 1700 + seed) % 7) != 0;
        Color neon = text.startsWith("출구") ? new Color(0x63e07a)
                : text.startsWith("추락") || text.startsWith("화물") ? new Color(0xf2b84b) : new Color(0xff5a6e);
        RoundRectangle2D tube = new RoundRectangle2D.Double(-w / 2 + in, -h / 2 + in, w - in * 2, h - in * 2, in * 2, in * 2);
        if (on) {
            g.setColor(UiStyle.alpha(neon, 0.18));
            g.setStroke(new BasicStroke((float) (in * 2.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(tube);
        }
        g.setStroke(new BasicStroke((float) (in * 0.5), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(on ? neon : neon.darker().darker());
        g.draw(tube);
        // 글자 (줄바꿈이면 여러 줄, 위에서 아래로)
        String[] lines = text.split("\n");
        double inner = h - in * 4, lineH = inner / lines.length;
        for (int i = 0; i < lines.length; i++) {
            double cy = inner / 2 - lineH * (i + 0.5);
            text(g, lines[i], 0, cy, Math.min(lineH * 0.8, h * 0.42), on ? new Color(0xffe8d0) : new Color(0x6a5a50), w * 0.8);
        }
        // 매단 줄
        g.setColor(new Color(0x2a2a2a));
        g.setStroke(new BasicStroke(0.015f));
        g.draw(new Line2D.Double(-w * 0.35, h / 2, -w * 0.3, h / 2 + 0.25));
        g.draw(new Line2D.Double(w * 0.35, h / 2, w * 0.3, h / 2 + 0.25));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(board);
    }

    private static void lamp(Graphics2D g, double w, double h, long seed, long now) {
        double sway = Math.sin(now / 900.0 + seed % 10) * 0.04;
        g.rotate(sway, 0, h / 2);
        double shadeH = Math.min(h * 0.4, w * 0.6);
        double bottom = -h / 2;
        // 줄
        g.setColor(new Color(0x222222));
        g.setStroke(new BasicStroke(0.018f));
        g.draw(new Line2D.Double(0, h / 2, 0, bottom + shadeH));
        // 빛 번짐
        float fl = (float) (0.85 + 0.15 * Math.sin(now / 70.0 + seed % 13));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(0, bottom + 0.05), (float) (w * 1.6),
                new float[]{0f, 1f}, new Color[]{new Color(255, 205, 130, Math.round(120 * fl)), new Color(255, 205, 130, 0)}));
        g.fill(new Ellipse2D.Double(-w * 1.6, bottom + 0.05 - w * 1.6, w * 3.2, w * 3.2));
        // 전구
        g.setColor(new Color(0xfff0c0));
        g.fill(new Ellipse2D.Double(-w * 0.13, bottom - w * 0.05, w * 0.26, w * 0.26));
        // 갓
        Path2D shade = new Path2D.Double();
        shade.moveTo(-w * 0.12, bottom + shadeH);
        shade.lineTo(w * 0.12, bottom + shadeH);
        shade.lineTo(w * 0.5, bottom + 0.04);
        shade.lineTo(-w * 0.5, bottom + 0.04);
        shade.closePath();
        g.setPaint(new LinearGradientPaint((float) (-w / 2), 0, (float) (w / 2), 0, new float[]{0f, 0.4f, 1f},
                new Color[]{new Color(0x2a3a30), new Color(0x5e7a66), new Color(0x1c2620)}));
        g.fill(shade);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.018f));
        g.draw(shade);
    }

    private static void curtain(Graphics2D g, double w, double h, long now) {
        int folds = Math.max(3, (int) Math.round(w / 0.28));
        double fw = w / folds;
        double t = now / 1000.0;
        for (int i = 0; i < folds; i++) {
            double x0 = -w / 2 + i * fw;
            double sway = Math.sin(t * 0.8 + i * 0.7) * 0.03;
            Path2D fold = new Path2D.Double();
            fold.moveTo(x0, h / 2);
            fold.lineTo(x0 + fw, h / 2);
            fold.lineTo(x0 + fw + sway, -h / 2 + 0.08);
            fold.quadTo(x0 + fw / 2 + sway, -h / 2 - 0.06, x0 + sway, -h / 2 + 0.08);
            fold.closePath();
            g.setPaint(new LinearGradientPaint((float) x0, 0, (float) (x0 + fw), 0, new float[]{0f, 0.45f, 1f},
                    new Color[]{new Color(0x3c0a10), new Color(0x8e1c28), new Color(0x46101a)}));
            g.fill(fold);
        }
        // 금색 술 (아래 가장자리)
        g.setColor(new Color(0xb08a3a));
        g.setStroke(new BasicStroke(0.035f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D hem = new Path2D.Double();
        for (int i = 0; i < folds; i++) {
            double x0 = -w / 2 + i * fw, sway = Math.sin(t * 0.8 + i * 0.7) * 0.03;
            if (i == 0) hem.moveTo(x0 + sway, -h / 2 + 0.08);
            hem.quadTo(x0 + fw / 2 + sway, -h / 2 - 0.06, x0 + fw + sway, -h / 2 + 0.08);
        }
        g.draw(hem);
        // 커튼 봉
        g.setColor(new Color(0x6a5020));
        g.fill(new RoundRectangle2D.Double(-w / 2 - 0.08, h / 2 - 0.04, w + 0.16, 0.08, 0.06, 0.06));
        g.setColor(new Color(0xc8a050));
        g.fill(new Ellipse2D.Double(-w / 2 - 0.13, h / 2 - 0.06, 0.12, 0.12));
        g.fill(new Ellipse2D.Double(w / 2 + 0.01, h / 2 - 0.06, 0.12, 0.12));
    }

    private static void chair(Graphics2D g, double w, double h, long seed) {
        Color c = (seed & 1) == 0 ? new Color(0x2f7a78) : new Color(0xa8443a);
        double seatY = -h / 2 + h * 0.48;
        g.setColor(c.darker());
        g.setStroke(new BasicStroke((float) (w * 0.08), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-w * 0.4, -h / 2, -w * 0.36, seatY));
        g.draw(new Line2D.Double(w * 0.4, -h / 2, w * 0.36, seatY));
        g.setColor(c);
        g.fill(new RoundRectangle2D.Double(-w / 2, seatY - h * 0.05, w, h * 0.1, 0.05, 0.05));
        g.fill(new RoundRectangle2D.Double(-w / 2 + w * 0.04, seatY + h * 0.08, w * 0.14, h * 0.42, 0.05, 0.05));
        g.fill(new RoundRectangle2D.Double(-w / 2 + w * 0.04, h / 2 - h * 0.16, w * 0.75, h * 0.14, 0.06, 0.06));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.018f));
        g.draw(new RoundRectangle2D.Double(-w / 2, seatY - h * 0.05, w, h * 0.1, 0.05, 0.05));
        g.draw(new RoundRectangle2D.Double(-w / 2 + w * 0.04, h / 2 - h * 0.16, w * 0.75, h * 0.14, 0.06, 0.06));
    }

    private static void table(Graphics2D g, double w, double h) {
        double topY = h / 2 - 0.06;
        g.setColor(new Color(0x3a2818));
        g.setStroke(new BasicStroke(0.06f));
        g.draw(new Line2D.Double(-w * 0.38, -h / 2, -w * 0.38, topY));
        g.draw(new Line2D.Double(w * 0.38, -h / 2, w * 0.38, topY));
        // 체크 식탁보
        Path2D cloth = new Path2D.Double();
        cloth.moveTo(-w / 2, topY + 0.04);
        cloth.lineTo(w / 2, topY + 0.04);
        cloth.lineTo(w / 2 + 0.04, topY - h * 0.35);
        cloth.lineTo(-w / 2 - 0.04, topY - h * 0.35);
        cloth.closePath();
        g.setColor(new Color(0xe8ddd0));
        g.fill(cloth);
        Shape clip = g.getClip();
        g.clip(cloth);
        g.setColor(new Color(0xa83a36));
        double sq = 0.12;
        for (double x = -w / 2 - 0.1; x < w / 2 + 0.1; x += sq) {
            for (double y = topY - h * 0.4; y < topY + 0.1; y += sq) {
                if ((Math.round((x + 10) / sq) + Math.round((y + 10) / sq)) % 2 == 0) g.fill(new Rectangle2D.Double(x, y, sq, sq));
            }
        }
        g.setClip(clip);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.018f));
        g.draw(cloth);
        // 고깔모자
        Path2D hat = new Path2D.Double();
        hat.moveTo(w * 0.15, topY + 0.04);
        hat.lineTo(w * 0.3, topY + 0.04);
        hat.lineTo(w * 0.22, topY + 0.3);
        hat.closePath();
        g.setColor(new Color(0x4a78b8));
        g.fill(hat);
        g.setColor(new Color(0xf0d060));
        g.fill(new Ellipse2D.Double(w * 0.22 - 0.03, topY + 0.28, 0.06, 0.06));
        g.setColor(OUTLINE);
        g.draw(hat);
    }

    private static void arcade(Graphics2D g, double w, double h, long now) {
        // 몸통 (위가 조금 앞으로 나온 모양)
        Path2D body = new Path2D.Double();
        body.moveTo(-w / 2, -h / 2);
        body.lineTo(w / 2, -h / 2);
        body.lineTo(w / 2, h * 0.1);
        body.lineTo(w / 2 + w * 0.05, h * 0.42);
        body.lineTo(w / 2, h / 2);
        body.lineTo(-w / 2, h / 2);
        body.lineTo(-w / 2 - w * 0.05, h * 0.42);
        body.lineTo(-w / 2, h * 0.1);
        body.closePath();
        g.setColor(new Color(0x2a1f4a));
        g.fill(body);
        // 옆 줄무늬
        g.setColor(new Color(0xd0603a));
        g.fill(new Rectangle2D.Double(-w / 2, -h * 0.3, w, h * 0.04));
        g.setColor(new Color(0xe8b040));
        g.fill(new Rectangle2D.Double(-w / 2, -h * 0.36, w, h * 0.03));
        // 간판 (위)
        double t = now / 1000.0;
        g.setColor(new Color(0x10101a));
        g.fill(new Rectangle2D.Double(-w * 0.42, h * 0.36, w * 0.84, h * 0.1));
        for (int i = 0; i < 5; i++) {
            double a = 0.5 + 0.5 * Math.sin(t * 3 + i);
            g.setColor(new Color(255, 220, 120, (int) (120 + 120 * a)));
            double sx = -w * 0.32 + i * w * 0.16;
            star(g, sx, h * 0.41, h * 0.025);
        }
        // 화면 (빛남 + 주사선 + 픽셀 피자)
        Rectangle2D screen = new Rectangle2D.Double(-w * 0.36, h * 0.08, w * 0.72, h * 0.24);
        g.setColor(new Color(0x0c2a30));
        g.fill(screen);
        double px = screen.getWidth() / 12;
        int[][] slice = {{0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 1, 2, 1, 0, 0, 0, 0, 0},
                {0, 0, 0, 1, 2, 3, 2, 1, 0, 0, 0, 0}, {0, 0, 1, 2, 2, 2, 3, 2, 1, 0, 0, 0},
                {0, 1, 4, 4, 4, 4, 4, 4, 4, 1, 0, 0}};
        double bob = Math.round(Math.sin(t * 4)) * px * 0.5;
        for (int row = 0; row < slice.length; row++) {
            for (int col = 0; col < 12; col++) {
                int v = slice[row][col];
                if (v == 0) continue;
                g.setColor(switch (v) {
                    case 1 -> new Color(0xe0a040);
                    case 2 -> new Color(0xf0d070);
                    case 3 -> new Color(0xd03a30);
                    default -> new Color(0xb06a30);
                });
                double x = screen.getMinX() + col * px + px * 0.5;
                double y = screen.getMaxY() - (row + 1.2) * px + bob;
                g.fill(new Rectangle2D.Double(x, y, px, px));
            }
        }
        g.setColor(new Color(255, 255, 255, 18));
        for (double y = screen.getMinY(); y < screen.getMaxY(); y += px * 0.5) {
            g.fill(new Rectangle2D.Double(screen.getMinX(), y, screen.getWidth(), px * 0.18));
        }
        g.setColor(new Color(0x6a5a8a));
        g.setStroke(new BasicStroke(0.02f));
        g.draw(screen);
        // 조작판
        Path2D panel = new Path2D.Double();
        panel.moveTo(-w / 2 - w * 0.04, h * 0.02);
        panel.lineTo(w / 2 + w * 0.04, h * 0.02);
        panel.lineTo(w / 2, -h * 0.08);
        panel.lineTo(-w / 2, -h * 0.08);
        panel.closePath();
        g.setColor(new Color(0x3a3458));
        g.fill(panel);
        g.setColor(new Color(0x111111));
        g.setStroke(new BasicStroke(0.025f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-w * 0.25, -h * 0.03, -w * 0.27, h * 0.06));
        g.setColor(new Color(0xd03a30));
        g.fill(new Ellipse2D.Double(-w * 0.27 - 0.03, h * 0.06 - 0.03, 0.06, 0.06));
        g.setColor(new Color(0xe8c040));
        g.fill(new Ellipse2D.Double(w * 0.08, -h * 0.045, 0.06, 0.04));
        g.setColor(new Color(0x40a0e0));
        g.fill(new Ellipse2D.Double(w * 0.22, -h * 0.045, 0.06, 0.04));
        // 동전 넣는 곳
        g.setColor(new Color(0x15121e));
        g.fill(new Rectangle2D.Double(-w * 0.12, -h * 0.25, w * 0.24, h * 0.1));
        g.setColor(new Color(0xd04030));
        g.fill(new Rectangle2D.Double(-w * 0.02, -h * 0.23, w * 0.04, h * 0.06));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.022f));
        g.draw(body);
    }

    private static void star(Graphics2D g, double cx, double cy, double r) {
        Path2D s = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            double rr = i % 2 == 0 ? r : r * 0.45;
            if (i == 0) s.moveTo(cx + Math.cos(a) * rr, cy + Math.sin(a) * rr);
            else s.lineTo(cx + Math.cos(a) * rr, cy + Math.sin(a) * rr);
        }
        s.closePath();
        g.fill(s);
    }

    private static void poster(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        g.rotate((r.nextDouble() - 0.5) * 0.12);
        Path2D paper = new Path2D.Double();
        paper.moveTo(-w / 2, h / 2);
        paper.lineTo(w / 2, h / 2);
        paper.lineTo(w / 2, -h / 2 + h * 0.16);
        paper.lineTo(w / 2 - w * 0.1, -h / 2 + h * 0.08);  // 찢어진 귀퉁이
        paper.lineTo(w / 2 - w * 0.22, -h / 2 + h * 0.12);
        paper.lineTo(w / 2 - w * 0.3, -h / 2);
        paper.lineTo(-w / 2, -h / 2);
        paper.closePath();
        g.setColor(new Color(0xd8cfb8));
        g.fill(paper);
        // 얼룩
        g.setColor(new Color(120, 100, 60, 50));
        g.fill(new Ellipse2D.Double(-w * 0.4, -h * 0.4, w * 0.5, h * 0.3));
        text(g, "찾습니다", 0, h * 0.36, h * 0.11, new Color(0x8a1e1e), w * 0.85);
        // 아이 그림 (동그란 머리 + 몸)
        g.setColor(new Color(0x4a4038));
        g.fill(new Ellipse2D.Double(-w * 0.1, h * 0.06, w * 0.2, w * 0.2));
        Path2D body = new Path2D.Double();
        body.moveTo(-w * 0.18, -h * 0.12);
        body.quadTo(-w * 0.17, h * 0.08, 0, h * 0.08);
        body.quadTo(w * 0.17, h * 0.08, w * 0.18, -h * 0.12);
        body.closePath();
        g.fill(body);
        // 글줄
        g.setStroke(new BasicStroke((float) (h * 0.018)));
        g.setColor(new Color(0x6a6058));
        for (int i = 0; i < 3; i++) {
            double y = -h * 0.2 - i * h * 0.07;
            g.draw(new Line2D.Double(-w * 0.35, y, w * (0.35 - (i == 2 ? 0.25 : 0)), y));
        }
        // 테이프
        g.setColor(new Color(230, 220, 170, 170));
        g.fill(new Rectangle2D.Double(-w * 0.12, h / 2 - h * 0.05, w * 0.24, h * 0.09));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.012f));
        g.draw(paper);
    }

    private static void chain(Graphics2D g, double w, double h, long seed, long now) {
        double sway = Math.sin(now / 1300.0 + (seed % 17)) * 0.05;
        g.rotate(sway, 0, h / 2);
        double link = Math.max(0.1, Math.min(0.18, w * 1.2));
        int n = (int) (h / (link * 0.8));
        g.setStroke(new BasicStroke((float) (link * 0.22), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < n; i++) {
            double y = h / 2 - i * link * 0.8 - link / 2;
            g.setColor(new Color(0x15151a));
            if (i % 2 == 0) {
                g.draw(new Ellipse2D.Double(-link * 0.3, y - link / 2, link * 0.6, link));
                g.setColor(new Color(0x6a6e76));
                g.setStroke(new BasicStroke((float) (link * 0.1)));
                g.draw(new Ellipse2D.Double(-link * 0.3, y - link / 2, link * 0.6, link));
                g.setStroke(new BasicStroke((float) (link * 0.22), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            } else {
                g.draw(new Line2D.Double(0, y - link * 0.45, 0, y + link * 0.45));
                g.setColor(new Color(0x80848c));
                g.setStroke(new BasicStroke((float) (link * 0.1), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(0, y - link * 0.4, 0, y + link * 0.4));
                g.setStroke(new BasicStroke((float) (link * 0.22), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            }
        }
    }

    /**
     * 대개편(맵·난이도 팀): 기울어진 돌기둥 몸통 (얼음 동굴의 "기울어진 기둥 숲"). 세로 w × h, 월드 좌표(위 = +y).
     * 북 모양 돌덩이를 쌓은 기둥에 세로 홈, 이음매, 금, 위쪽에 서리. 밟는 머리(지형)는 따로 있고 이건 뒤 장식이다.
     */
    private static void pillar(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        Color stone = new Color(0x4d5560), stoneLight = new Color(0x7d8996), stoneDark = new Color(0x262b33);
        g.setPaint(new LinearGradientPaint((float) (-w / 2), 0, (float) (w / 2), 0, new float[]{0f, 0.35f, 0.7f, 1f},
                new Color[]{stoneDark, stoneLight, stone, stoneDark}));
        Rectangle2D body = new Rectangle2D.Double(-w / 2, -h / 2, w, h);
        g.fill(body);
        // 세로 홈
        g.setStroke(new BasicStroke((float) Math.max(0.01, w * 0.03)));
        for (int i = 1; i < 4; i++) {
            double x = -w / 2 + w * i / 4;
            g.setColor(new Color(20, 24, 30, 120));
            g.draw(new Line2D.Double(x, -h / 2, x, h / 2));
        }
        // 돌덩이 이음매 (0.6~0.9 m 마다), 이따금 깨진 모서리
        double y = -h / 2;
        while (y < h / 2 - 0.3) {
            y += 0.6 + r.nextDouble() * 0.3;
            if (y >= h / 2) break;
            g.setColor(stoneDark);
            g.setStroke(new BasicStroke((float) Math.max(0.015, w * 0.05)));
            g.draw(new Line2D.Double(-w / 2, y, w / 2, y));
            if (r.nextInt(3) == 0) {
                double side = r.nextBoolean() ? -1 : 1;
                Path2D chip = new Path2D.Double();
                chip.moveTo(side * w / 2, y - 0.12);
                chip.lineTo(side * (w / 2 - 0.1), y);
                chip.lineTo(side * w / 2, y + 0.1);
                chip.closePath();
                g.setColor(new Color(0x14171c));
                g.fill(chip);
            }
        }
        // 금 하나 (지그재그)
        Path2D crack = new Path2D.Double();
        double cx = -w / 4 + r.nextDouble() * w / 2, cy = -h / 2 + h * (0.2 + 0.5 * r.nextDouble());
        crack.moveTo(cx, cy);
        for (int i = 0; i < 4; i++) {
            cx += (r.nextDouble() - 0.5) * w * 0.4;
            cy += 0.15 + r.nextDouble() * 0.2;
            crack.lineTo(cx, cy);
        }
        g.setColor(new Color(10, 12, 16, 200));
        g.setStroke(new BasicStroke((float) Math.max(0.012, w * 0.03)));
        g.draw(crack);
        // 위쪽 서리 (얼음 동굴)
        g.setPaint(new LinearGradientPaint(0, (float) (h / 2), 0, (float) (h / 2 - Math.min(1.2, h * 0.4)),
                new float[]{0f, 1f}, new Color[]{new Color(200, 230, 255, 120), new Color(200, 230, 255, 0)}));
        g.fill(body);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(new Line2D.Double(-w / 2, -h / 2, -w / 2, h / 2));
        g.draw(new Line2D.Double(w / 2, -h / 2, w / 2, h / 2));
    }

    /** 대개편(맵·난이도 팀): 천장·턱 밑에 매달린 고드름 몇 개 (w × h 안, 위쪽이 붙은 쪽) */
    private static void icicles(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        int n = Math.max(2, (int) Math.round(w / 0.18));
        for (int i = 0; i < n; i++) {
            double x = -w / 2 + w * (i + 0.5) / n + (r.nextDouble() - 0.5) * 0.05;
            double len = h * (0.35 + 0.65 * r.nextDouble());
            double half = Math.min(0.06, w / n * 0.45);
            Path2D ice = new Path2D.Double();
            ice.moveTo(x - half, h / 2);
            ice.lineTo(x + half, h / 2);
            ice.lineTo(x + half * 0.2, h / 2 - len);
            ice.closePath();
            g.setPaint(new LinearGradientPaint((float) x, (float) (h / 2), (float) x, (float) (h / 2 - len),
                    new float[]{0f, 1f}, new Color[]{new Color(210, 235, 255, 230), new Color(150, 200, 240, 140)}));
            g.fill(ice);
            g.setColor(new Color(255, 255, 255, 170));
            g.setStroke(new BasicStroke(0.01f));
            g.draw(new Line2D.Double(x - half * 0.4, h / 2 - 0.02, x, h / 2 - len * 0.7));
        }
    }

    private static void crate(Graphics2D g, double w, double h) {
        Rectangle2D box = new Rectangle2D.Double(-w / 2, -h / 2, w, h);
        g.setColor(new Color(0x7a5532));
        g.fill(box);
        g.setColor(new Color(0x5e3f22));
        g.setStroke(new BasicStroke(0.01f));
        for (double y = -h / 2 + h / 4; y < h / 2; y += h / 4) g.draw(new Line2D.Double(-w / 2, y, w / 2, y));
        double b = Math.min(w, h) * 0.12;
        g.setColor(new Color(0x9a7046));
        g.setStroke(new BasicStroke((float) b, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.draw(new Rectangle2D.Double(-w / 2 + b / 2, -h / 2 + b / 2, w - b, h - b));
        g.draw(new Line2D.Double(-w / 2 + b, -h / 2 + b, w / 2 - b, h / 2 - b));
        g.setColor(new Color(0x2a2a2c));
        for (double sx : new double[]{-1, 1}) {
            for (double sy : new double[]{-1, 1}) {
                g.fill(new Ellipse2D.Double(sx * (w / 2 - b / 2) - 0.015, sy * (h / 2 - b / 2) - 0.015, 0.03, 0.03));
            }
        }
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(box);
    }

    private static void mushrooms(Graphics2D g, double w, double h, long seed, long now) {
        Random r = new Random(seed);
        int n = 3 + r.nextInt(2);
        double pulse = 0.75 + 0.25 * Math.sin(now / 800.0 + (seed % 7));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(0, -h * 0.1), (float) Math.max(w, h),
                new float[]{0f, 1f}, new Color[]{new Color(90, 230, 220, (int) (70 * pulse)), new Color(90, 230, 220, 0)}));
        g.fill(new Ellipse2D.Double(-Math.max(w, h), -h * 0.1 - Math.max(w, h), Math.max(w, h) * 2, Math.max(w, h) * 2));
        for (int i = 0; i < n; i++) {
            double x = -w / 2 + w * (i + 0.5) / n + (r.nextDouble() - 0.5) * w * 0.12;
            double sh = h * (0.45 + r.nextDouble() * 0.5);
            double cw = w / n * (0.9 + r.nextDouble() * 0.5);
            double base = -h / 2;
            g.setColor(new Color(0xd8d0c0));
            g.fill(new RoundRectangle2D.Double(x - cw * 0.12, base, cw * 0.24, sh, cw * 0.1, cw * 0.1));
            Path2D cap = new Path2D.Double();
            cap.moveTo(x - cw / 2, base + sh - cw * 0.05);
            cap.quadTo(x, base + sh + cw * 0.75, x + cw / 2, base + sh - cw * 0.05);
            cap.closePath();
            g.setColor(new Color(0x2aa8a0));
            g.fill(cap);
            g.setColor(new Color(170, 255, 245, (int) (200 * pulse)));
            g.fill(new Ellipse2D.Double(x - cw * 0.15, base + sh + cw * 0.1, cw * 0.12, cw * 0.1));
            g.fill(new Ellipse2D.Double(x + cw * 0.1, base + sh + cw * 0.04, cw * 0.09, cw * 0.08));
            g.setColor(OUTLINE);
            g.setStroke(new BasicStroke(0.012f));
            g.draw(cap);
        }
    }

    private static void plant(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        double potH = h * 0.32;
        Path2D pot = new Path2D.Double();
        pot.moveTo(-w * 0.32, -h / 2 + potH);
        pot.lineTo(w * 0.32, -h / 2 + potH);
        pot.lineTo(w * 0.24, -h / 2);
        pot.lineTo(-w * 0.24, -h / 2);
        pot.closePath();
        // 잎 (시들어 처진 잎)
        for (int i = 0; i < 7; i++) {
            double a = Math.PI / 2 + (i - 3) * 0.32 + (r.nextDouble() - 0.5) * 0.2;
            double len = h * (0.45 + r.nextDouble() * 0.25);
            double sx = (r.nextDouble() - 0.5) * w * 0.2, sy = -h / 2 + potH;
            double ex = sx + Math.cos(a) * len, ey = sy + Math.sin(a) * len * 0.8;
            double droop = (i - 3) * 0.06;
            Path2D leaf = new Path2D.Double();
            leaf.moveTo(sx, sy);
            leaf.quadTo((sx + ex) / 2 - 0.05, ey + 0.1, ex + droop, ey - len * 0.25);
            leaf.quadTo((sx + ex) / 2 + 0.05, ey - 0.02, sx, sy);
            g.setColor(i % 2 == 0 ? new Color(0x4a6a32) : new Color(0x6a6a30));
            g.fill(leaf);
            g.setColor(OUTLINE);
            g.setStroke(new BasicStroke(0.008f));
            g.draw(leaf);
        }
        g.setColor(new Color(0x9a5034));
        g.fill(pot);
        g.setColor(new Color(0x7a3c24));
        g.fill(new Rectangle2D.Double(-w * 0.34, -h / 2 + potH - 0.05, w * 0.68, 0.06));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.015f));
        g.draw(pot);
    }

    private static void window(Graphics2D g, double w, double h) {
        Rectangle2D frame = new Rectangle2D.Double(-w / 2, -h / 2, w, h);
        g.setPaint(new LinearGradientPaint(0, (float) (h / 2), 0, (float) (-h / 2), new float[]{0f, 0.6f, 1f},
                new Color[]{new Color(0x1a2a4a), new Color(0x4a4a6a), new Color(0xb07050)}));
        g.fill(frame);
        // 달
        g.setColor(new Color(230, 230, 210, 200));
        g.fill(new Ellipse2D.Double(w * 0.12, h * 0.15, w * 0.16, w * 0.16));
        // 금 간 유리
        g.setColor(new Color(255, 255, 255, 110));
        g.setStroke(new BasicStroke(0.008f));
        double cx = -w * 0.18, cy = h * 0.12;
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + 0.3;
            g.draw(new Line2D.Double(cx, cy, cx + Math.cos(a) * w * 0.22, cy + Math.sin(a) * h * 0.18));
        }
        // 창틀 + 십자 + 쇠창살
        g.setColor(new Color(0x2e2620));
        g.setStroke(new BasicStroke(0.05f));
        g.draw(frame);
        g.setStroke(new BasicStroke(0.035f));
        g.draw(new Line2D.Double(0, -h / 2, 0, h / 2));
        g.draw(new Line2D.Double(-w / 2, 0, w / 2, 0));
        g.setColor(new Color(0x1a1a1c));
        g.setStroke(new BasicStroke(0.02f));
        for (int i = 1; i < 6; i++) {
            double x = -w / 2 + w * i / 6;
            g.draw(new Line2D.Double(x, -h / 2, x, h / 2));
        }
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.015f));
        g.draw(new Rectangle2D.Double(-w / 2 - 0.03, -h / 2 - 0.03, w + 0.06, h + 0.06));
    }

    private static void fan(Graphics2D g, double w, double h, long now) {
        double r = Math.min(w, h) / 2;
        g.setColor(new Color(0x2a2e32));
        g.fill(new Rectangle2D.Double(-w / 2, -h / 2, w, h));
        g.setColor(new Color(0x0e1012));
        g.fill(new Ellipse2D.Double(-r * 0.92, -r * 0.92, r * 1.84, r * 1.84));
        double a = now / 1000.0 * 1.6;
        g.setColor(new Color(0x4c545c));
        for (int i = 0; i < 4; i++) {
            Graphics2D b = (Graphics2D) g.create();
            b.rotate(a + i * Math.PI / 2);
            Path2D blade = new Path2D.Double();
            blade.moveTo(0, 0);
            blade.quadTo(r * 0.4, r * 0.35, r * 0.85, r * 0.15);
            blade.quadTo(r * 0.6, -r * 0.1, 0, 0);
            b.fill(blade);
            b.dispose();
        }
        g.setColor(new Color(0x6a7078));
        g.fill(new Ellipse2D.Double(-r * 0.12, -r * 0.12, r * 0.24, r * 0.24));
        g.setColor(new Color(0x3a4046));
        g.setStroke(new BasicStroke((float) (r * 0.04)));
        for (int i = -3; i <= 3; i++) g.draw(new Line2D.Double(-r * 0.9, i * r * 0.25, r * 0.9, i * r * 0.25));
        // 둥근 보호망 테
        g.setColor(new Color(0x5a626a));
        g.setStroke(new BasicStroke((float) (r * 0.06)));
        g.draw(new Ellipse2D.Double(-r * 0.92, -r * 0.92, r * 1.84, r * 1.84));
        g.setStroke(new BasicStroke((float) (r * 0.03)));
        g.draw(new Ellipse2D.Double(-r * 0.5, -r * 0.5, r, r));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(new Rectangle2D.Double(-w / 2, -h / 2, w, h));
        for (double sx : new double[]{-1, 1}) {
            for (double sy : new double[]{-1, 1}) MaterialTextures.rivet(g, sx * (w / 2 - 0.06), sy * (h / 2 - 0.06));
        }
    }

    private static void vent(Graphics2D g, double w, double h) {
        g.setColor(new Color(0x3c4248));
        g.fill(new RoundRectangle2D.Double(-w / 2, -h / 2, w, h, 0.05, 0.05));
        int n = Math.max(3, (int) (h / 0.08));
        for (int i = 0; i < n; i++) {
            double y = -h / 2 + h * (i + 0.5) / n;
            g.setColor(new Color(0x0c0e10));
            g.fill(new Rectangle2D.Double(-w / 2 + 0.05, y - h / n * 0.3, w - 0.1, h / n * 0.45));
            g.setColor(new Color(0x7a828a));
            if (i == n / 3) {
                // 휜 살 하나 (가운데가 처짐 → 뒤의 어둠이 더 보임)
                Path2D bent = new Path2D.Double();
                bent.moveTo(-w / 2 + 0.05, y + h / n * 0.15);
                bent.quadTo(0, y - h / n * 0.5, w / 2 - 0.05, y + h / n * 0.15);
                g.setStroke(new BasicStroke((float) (h / n * 0.12)));
                g.draw(bent);
            } else {
                g.fill(new Rectangle2D.Double(-w / 2 + 0.05, y + h / n * 0.15, w - 0.1, h / n * 0.12));
            }
        }
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(0.02f));
        g.draw(new RoundRectangle2D.Double(-w / 2, -h / 2, w, h, 0.05, 0.05));
        // 네 귀퉁이 나사
        for (double sx : new double[]{-1, 1}) {
            for (double sy : new double[]{-1, 1}) MaterialTextures.rivet(g, sx * (w / 2 - 0.035), sy * (h / 2 - 0.035));
        }
    }

    private static void balloon(Graphics2D g, double w, double h, long seed, long now) {
        double bob = Math.sin(now / 700.0 + seed % 11) * 0.04;
        double br = w / 2;
        double cy = h / 2 - br * 1.15 + bob;
        g.setColor(new Color(0x4a4040));
        g.setStroke(new BasicStroke(0.008f));
        g.draw(new QuadCurve2D.Double(0, cy - br * 1.1, 0.06, (cy - h / 2) / 2 - h / 4, 0, -h / 2));
        Color c = (seed & 2) == 0 ? new Color(0xb0303a) : new Color(0x7a5aa0);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-br * 0.3, cy + br * 0.35), (float) (br * 1.3),
                new float[]{0f, 1f}, new Color[]{c.brighter(), c.darker()}));
        g.fill(new Ellipse2D.Double(-br, cy - br * 1.1, br * 2, br * 2.3));
        g.setColor(c.darker());
        Path2D knot = new Path2D.Double();
        knot.moveTo(-0.025, cy - br * 1.1);
        knot.lineTo(0.025, cy - br * 1.1);
        knot.lineTo(0, cy - br * 1.1 - 0.04);
        knot.closePath();
        g.fill(knot);
        g.setColor(new Color(255, 255, 255, 120));
        g.fill(new Ellipse2D.Double(-br * 0.5, cy + br * 0.3, br * 0.3, br * 0.5));
    }

    private static void cable(Graphics2D g, double w, double h, long seed, long now) {
        Random r = new Random(seed);
        for (int i = 0; i < 3; i++) {
            double sag = h * (0.5 + r.nextDouble() * 0.5) + Math.sin(now / 1500.0 + i) * 0.03;
            double y0 = h / 2 - r.nextDouble() * h * 0.2, y1 = h / 2 - r.nextDouble() * h * 0.2;
            g.setColor(i == 1 ? new Color(0x3a2a1a) : new Color(0x15151a));
            g.setStroke(new BasicStroke(0.025f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new QuadCurve2D.Double(-w / 2, y0, 0, h / 2 - sag * 2, w / 2, y1));
        }
    }

    private static void cobweb(Graphics2D g, double w, double h) {
        g.setColor(new Color(220, 220, 230, 70));
        g.setStroke(new BasicStroke(0.008f));
        double cx = -w / 2, cy = h / 2;
        for (int i = 0; i <= 5; i++) {
            double a = -Math.PI / 2 * i / 5;
            g.draw(new Line2D.Double(cx, cy, cx + Math.cos(a) * w, cy + Math.sin(a) * h));
        }
        for (int k = 1; k <= 4; k++) {
            Path2D ring = new Path2D.Double();
            for (int i = 0; i <= 5; i++) {
                double a = -Math.PI / 2 * i / 5;
                double rr = k / 4.5;
                double x = cx + Math.cos(a) * w * rr, y = cy + Math.sin(a) * h * rr;
                if (i == 0) ring.moveTo(x, y);
                else ring.quadTo(cx + Math.cos(a + 0.16) * w * rr * 0.85, cy + Math.sin(a + 0.16) * h * rr * 0.85, x, y);
            }
            g.draw(ring);
        }
    }

    /** 밸브: 뒤로 지나가는 배관 토막 + 빨간 칠이 벗겨진 손잡이 바퀴 + 작은 압력계 + 매달린 꼬리표 */
    private static void valve(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        double s = Math.min(w, h);
        // 배관 토막 (가로)
        g.setPaint(new LinearGradientPaint(0, (float) (-s * 0.12), 0, (float) (s * 0.12), new float[]{0f, 0.45f, 1f},
                new Color[]{new Color(0x2c3236), new Color(0x8a96a0), new Color(0x2c3236)}));
        g.fill(new Rectangle2D.Double(-w / 2, -s * 0.12, w, s * 0.24));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke((float) (s * 0.02)));
        g.draw(new Rectangle2D.Double(-w / 2, -s * 0.12, w, s * 0.24));
        // 몸통 (바퀴 아래 육각 덩어리)
        g.setColor(new Color(0x4a5058));
        g.fill(new RoundRectangle2D.Double(-s * 0.16, -s * 0.2, s * 0.32, s * 0.4, s * 0.08, s * 0.08));
        g.setColor(OUTLINE);
        g.draw(new RoundRectangle2D.Double(-s * 0.16, -s * 0.2, s * 0.32, s * 0.4, s * 0.08, s * 0.08));
        // 손잡이 바퀴 (살 5개, 살짝 돌아가 있음)
        double wr = s * 0.4, rot = r.nextDouble();
        Color red = new Color(0xa8302a), redDark = new Color(0x6a1c18);
        g.setStroke(new BasicStroke((float) (s * 0.05), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(redDark);
        for (int i = 0; i < 5; i++) {
            double a = rot + i * Math.PI * 2 / 5;
            g.draw(new Line2D.Double(0, 0, Math.cos(a) * wr * 0.9, Math.sin(a) * wr * 0.9));
        }
        g.setStroke(new BasicStroke((float) (s * 0.085)));
        g.setColor(red);
        g.draw(new Ellipse2D.Double(-wr, -wr, wr * 2, wr * 2));
        // 벗겨진 칠 (쇠가 보임) + 녹
        g.setStroke(new BasicStroke((float) (s * 0.05), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 3; i++) {
            double a0 = r.nextDouble() * Math.PI * 2, len = 0.3 + r.nextDouble() * 0.4;
            g.setColor(i == 0 ? new Color(0x7a828a) : new Color(0x7a4424));
            Path2D chip = new Path2D.Double();
            CharacterPainter.arc(chip, 0, 0, wr, wr, a0, a0 + len, 6, true);
            g.draw(chip);
        }
        g.setColor(new Color(255, 255, 255, 60));
        g.setStroke(new BasicStroke((float) (s * 0.015)));
        g.draw(new Ellipse2D.Double(-wr * 0.95, -wr * 0.95, wr * 1.9, wr * 1.9));
        g.setColor(new Color(0x3a3e44));
        g.fill(new Ellipse2D.Double(-s * 0.08, -s * 0.08, s * 0.16, s * 0.16));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke((float) (s * 0.02)));
        g.draw(new Ellipse2D.Double(-wr - s * 0.042, -wr - s * 0.042, (wr + s * 0.042) * 2, (wr + s * 0.042) * 2));
        // 압력계 (오른쪽 위)
        double gx = w / 2 - s * 0.16, gy = s * 0.3, gr = s * 0.12;
        g.setColor(new Color(0xd8d2c0));
        g.fill(new Ellipse2D.Double(gx - gr, gy - gr, gr * 2, gr * 2));
        g.setColor(new Color(0xa8302a));
        g.setStroke(new BasicStroke((float) (s * 0.015)));
        g.draw(new Line2D.Double(gx, gy, gx + gr * 0.7, gy + gr * 0.45));
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke((float) (s * 0.02)));
        g.draw(new Ellipse2D.Double(gx - gr, gy - gr, gr * 2, gr * 2));
        // 매달린 누런 꼬리표 (끈)
        double tx = -wr * 0.6, ty = -wr * 0.75;
        g.setColor(new Color(0x3a3020));
        g.setStroke(new BasicStroke((float) (s * 0.01)));
        g.draw(new Line2D.Double(-wr * 0.55, -wr * 0.55, tx, ty));
        Path2D tag = new Path2D.Double();
        tag.moveTo(tx - s * 0.06, ty);
        tag.lineTo(tx + s * 0.06, ty);
        tag.lineTo(tx + s * 0.06, ty - s * 0.16);
        tag.lineTo(tx - s * 0.06, ty - s * 0.16);
        tag.closePath();
        g.setColor(new Color(0xc8b48a));
        g.fill(tag);
        g.setColor(new Color(0x6a5a3a));
        g.draw(new Line2D.Double(tx - s * 0.035, ty - s * 0.07, tx + s * 0.035, ty - s * 0.07));
        g.draw(new Line2D.Double(tx - s * 0.035, ty - s * 0.11, tx + s * 0.02, ty - s * 0.11));
        g.setColor(OUTLINE);
        g.draw(tag);
    }

    /** 철 사다리: w 방향(길이)으로 레일 두 줄 + 0.3 m 마다 가로대. 비탈을 따라 돌려 놓으면 철골 비탈 난간이 된다 */
    private static void ladder(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        double rail = Math.min(0.06, h * 0.16), y0 = -h / 2 + rail / 2, y1 = h / 2 - rail / 2;
        Color steel = new Color(0x5c646c), steelDark = new Color(0x2e3338);
        // 가로대
        int n = Math.max(2, (int) Math.round(w / 0.3));
        for (int i = 0; i <= n; i++) {
            double x = -w / 2 + 0.08 + (w - 0.16) * i / n;
            g.setColor(steelDark);
            g.fill(new Rectangle2D.Double(x - 0.022, y0, 0.044, y1 - y0));
            g.setColor(steel);
            g.fill(new Rectangle2D.Double(x - 0.014, y0, 0.016, y1 - y0));
            if (r.nextInt(4) == 0) {
                g.setColor(new Color(0x7a4424));
                g.fill(new Rectangle2D.Double(x - 0.022, y0 + (y1 - y0) * r.nextDouble() * 0.6, 0.044, (y1 - y0) * 0.25));
            }
        }
        // 레일 두 줄 (가로대 위로)
        for (double y : new double[]{y0, y1}) {
            Rectangle2D rr = new Rectangle2D.Double(-w / 2, y - rail / 2, w, rail);
            g.setPaint(new LinearGradientPaint(0, (float) (y - rail / 2), 0, (float) (y + rail / 2), new float[]{0f, 0.5f, 1f},
                    new Color[]{steelDark, new Color(0x9aa4ae), steelDark}));
            g.fill(rr);
            g.setColor(OUTLINE);
            g.setStroke(new BasicStroke(0.012f));
            g.draw(rr);
            for (int i = 0; i <= n; i++) {
                double x = -w / 2 + 0.08 + (w - 0.16) * i / n;
                g.setColor(new Color(0xc0c8d0));
                g.fill(new Ellipse2D.Double(x - 0.012, y - 0.012, 0.024, 0.024));
            }
        }
        // 녹 흘러내림
        g.setColor(new Color(122, 68, 36, 110));
        for (int i = 0; i < Math.max(1, (int) (w / 1.2)); i++) {
            double x = -w / 2 + r.nextDouble() * w;
            g.fill(new Rectangle2D.Double(x, y0 - rail / 2, 0.03, rail * 2.2));
        }
    }

    /** 낡은 나무 울타리 (바닥 = -h/2): 기둥 + 가로대 두 줄 + 끝이 뾰족한 판자, 벗겨진 흰 칠, 빠진 판자·부러진 판자 */
    private static void fence(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        Color paint = new Color(0xcfc8b8), wood = new Color(0x7a6a52), shade = new Color(0x8f887a);
        // 가로대
        for (double fy : new double[]{-h / 2 + h * 0.28, -h / 2 + h * 0.68}) {
            g.setColor(wood);
            g.fill(new Rectangle2D.Double(-w / 2, fy - 0.035, w, 0.07));
            g.setColor(OUTLINE);
            g.setStroke(new BasicStroke(0.01f));
            g.draw(new Rectangle2D.Double(-w / 2, fy - 0.035, w, 0.07));
        }
        // 판자
        double step = 0.16, pw = 0.09;
        int n = (int) (w / step);
        int missing = 2 + r.nextInt(Math.max(1, n - 4)), broken = (missing + 3) % Math.max(1, n);
        for (int i = 0; i < n; i++) {
            if (i == missing) continue;
            double x = -w / 2 + step * (i + 0.5);
            double top = h / 2 - 0.08 - r.nextDouble() * 0.06;
            if (i == broken) top = -h / 2 + h * 0.55; // 부러져 짧음
            double lean = (r.nextDouble() - 0.5) * 0.06;
            Graphics2D gp = (Graphics2D) g.create();
            gp.rotate(lean, x, -h / 2);
            Path2D pk = new Path2D.Double();
            pk.moveTo(x - pw / 2, -h / 2);
            pk.lineTo(x - pw / 2, top);
            if (i == broken) {
                pk.lineTo(x - pw * 0.1, top + 0.05);
                pk.lineTo(x + pw * 0.15, top - 0.02);
                pk.lineTo(x + pw / 2, top + 0.04);
            } else {
                pk.lineTo(x, top + 0.07);
                pk.lineTo(x + pw / 2, top);
            }
            pk.lineTo(x + pw / 2, -h / 2);
            pk.closePath();
            gp.setColor(paint);
            gp.fill(pk);
            // 벗겨진 칠 (나무가 보임) + 아래쪽 때
            gp.setColor(wood);
            gp.fill(new Rectangle2D.Double(x - pw / 2, -h / 2 + h * (0.2 + r.nextDouble() * 0.5), pw * (0.4 + r.nextDouble() * 0.5), 0.08));
            gp.setColor(new Color(60, 50, 40, 90));
            gp.fill(new Rectangle2D.Double(x - pw / 2, -h / 2, pw, h * 0.15));
            gp.setColor(shade);
            gp.setStroke(new BasicStroke(0.008f));
            gp.draw(new Line2D.Double(x + pw * 0.2, -h / 2 + 0.05, x + pw * 0.2, top - 0.05));
            gp.setColor(OUTLINE);
            gp.setStroke(new BasicStroke(0.012f));
            gp.draw(pk);
            gp.dispose();
        }
        // 기둥 (양 끝 + 1.1 m 마다)
        int posts = Math.max(1, (int) Math.round(w / 1.1));
        for (int i = 0; i <= posts; i++) {
            double x = -w / 2 + 0.05 + (w - 0.1) * i / posts;
            Rectangle2D post = new Rectangle2D.Double(x - 0.05, -h / 2, 0.1, h * 0.98);
            g.setColor(new Color(0x6a5a44));
            g.fill(post);
            g.setColor(new Color(0x4a3e30));
            g.fill(new Rectangle2D.Double(x - 0.05, -h / 2 + h * 0.98 - 0.04, 0.1, 0.04));
            g.setColor(OUTLINE);
            g.setStroke(new BasicStroke(0.012f));
            g.draw(post);
        }
    }

    /**
     * 낡은 추락 경고판: 노랑·검정 사선 줄무늬 테두리의 삼각 표지 + 부서진 턱에서 거꾸로 떨어지는 사람 그림(글자 없음).
     * 칠이 바래고 녹물이 흘러내리고 한 귀퉁이가 찌그러졌다. 판 아래로 쇠기둥이 2.6 m 내려가는데,
     * 장식은 지형보다 먼저 그리므로 땅속 부분은 지형에 가려 "땅에 박힌 기둥"처럼 보인다. 조금 비뚤게 서 있다.
     */
    private static void hazard(Graphics2D g, double w, double h, long seed) {
        Random r = new Random(seed);
        g.rotate((r.nextDouble() - 0.5) * 0.22);
        double s = Math.min(w, h);
        Color yellow = new Color(0xb4973c), yellowDark = new Color(0x7c6628), black = new Color(0x17140f);
        // 쇠기둥 (판 뒤, 아래로)
        g.setColor(new Color(0x3a3a3c));
        g.fill(new Rectangle2D.Double(-s * 0.04, -h / 2 - POST_M, s * 0.08, POST_M + h * 0.6));
        g.setColor(new Color(0x7a4424));
        g.fill(new Rectangle2D.Double(-s * 0.04, -h / 2 - 0.6, s * 0.08, 0.25));
        // 삼각 판: 바깥 = 줄무늬 테두리, 안 = 바랜 노랑
        Path2D outer = triangle(s * 0.5);
        Path2D inner = triangle(s * 0.36);
        g.setColor(black);
        g.fill(outer);
        Graphics2D gs = (Graphics2D) g.create();
        gs.clip(outer);
        gs.setColor(yellowDark);
        for (double x = -s; x < s; x += s * 0.16) {
            Path2D band = new Path2D.Double();
            band.moveTo(x, -s);
            band.lineTo(x + s * 0.08, -s);
            band.lineTo(x + s * 0.08 + s * 1.2, s);
            band.lineTo(x + s * 1.2, s);
            band.closePath();
            gs.fill(band);
        }
        gs.dispose();
        g.setColor(yellow);
        g.fill(inner);
        Graphics2D gi = (Graphics2D) g.create();
        gi.clip(inner);
        // 바랜 칠 (밝은 얼룩) + 때
        for (int i = 0; i < 5; i++) {
            gi.setColor(i % 2 == 0 ? new Color(230, 220, 170, 50) : new Color(60, 40, 20, 70));
            gi.fill(new Ellipse2D.Double((r.nextDouble() - 0.5) * s * 0.6, (r.nextDouble() - 0.6) * s * 0.6, s * 0.25, s * 0.15));
        }
        // 그림: 왼쪽 아래 부서진 턱 + 거꾸로 떨어지는 사람
        gi.setColor(black);
        Path2D ledge = new Path2D.Double();
        ledge.moveTo(-s * 0.4, -s * 0.3);
        ledge.lineTo(-s * 0.08, -s * 0.3);
        ledge.lineTo(-s * 0.05, -s * 0.24);
        ledge.lineTo(-s * 0.1, -s * 0.2);
        ledge.lineTo(-s * 0.06, -s * 0.15);
        ledge.lineTo(-s * 0.4, -s * 0.15);
        ledge.closePath();
        gi.fill(ledge);
        gi.setStroke(new BasicStroke((float) (s * 0.035), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double fx = s * 0.08, fy = -s * 0.02;
        gi.fill(new Ellipse2D.Double(fx - s * 0.035, fy - s * 0.12, s * 0.07, s * 0.07)); // 머리 (아래쪽)
        gi.draw(new Line2D.Double(fx, fy - s * 0.06, fx + s * 0.03, fy + s * 0.08));       // 몸통
        gi.draw(new Line2D.Double(fx + s * 0.03, fy + s * 0.08, fx - s * 0.03, fy + s * 0.16)); // 다리
        gi.draw(new Line2D.Double(fx + s * 0.03, fy + s * 0.08, fx + s * 0.09, fy + s * 0.15));
        gi.draw(new Line2D.Double(fx + s * 0.01, fy - s * 0.01, fx - s * 0.07, fy - s * 0.04)); // 팔
        gi.draw(new Line2D.Double(fx + s * 0.01, fy - s * 0.01, fx + s * 0.09, fy - s * 0.05));
        gi.setStroke(new BasicStroke((float) (s * 0.015)));
        gi.draw(new Line2D.Double(fx + s * 0.13, fy + s * 0.12, fx + s * 0.13, fy + s * 0.02)); // 떨어지는 줄
        gi.draw(new Line2D.Double(fx - s * 0.12, fy + s * 0.08, fx - s * 0.12, fy - s * 0.02));
        gi.dispose();
        // 녹물: 볼트에서 아래로 흘러내림
        double[][] bolts = {{0, s * 0.3}, {-s * 0.26, -s * 0.33}, {s * 0.26, -s * 0.33}};
        for (double[] b : bolts) {
            g.setPaint(new LinearGradientPaint((float) b[0], (float) b[1], (float) b[0], (float) (b[1] - s * 0.3),
                    new float[]{0f, 1f}, new Color[]{new Color(122, 62, 28, 170), new Color(122, 62, 28, 0)}));
            g.fill(new Rectangle2D.Double(b[0] - s * 0.018, b[1] - s * 0.3, s * 0.036, s * 0.3));
            g.setColor(new Color(0x2a2622));
            g.fill(new Ellipse2D.Double(b[0] - s * 0.025, b[1] - s * 0.025, s * 0.05, s * 0.05));
        }
        // 찌그러져 접힌 오른쪽 아래 귀퉁이
        Path2D fold = new Path2D.Double();
        fold.moveTo(s * 0.5 * 0.96 - s * 0.14, -s * 0.5 * 0.8);
        fold.lineTo(s * 0.5 * 0.96, -s * 0.5 * 0.8);
        fold.lineTo(s * 0.5 * 0.96 - s * 0.06, -s * 0.5 * 0.8 + s * 0.1);
        fold.closePath();
        g.setColor(new Color(0x4a4236));
        g.fill(fold);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke((float) (s * 0.02), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(outer);
    }

    /** 경고판 쇠기둥 길이 (m). 판 밑에서 땅까지 2 m 안팎이라 넉넉히 → 땅속 부분은 지형에 가려진다 */
    private static final double POST_M = 2.6;

    /** 꼭짓점이 위인 정삼각형 (반지름 r, 가운데 원점, y 위쪽 +) */
    private static Path2D triangle(double r) {
        Path2D t = new Path2D.Double();
        t.moveTo(0, r * 0.95);
        t.lineTo(r * 0.96, -r * 0.8);
        t.lineTo(-r * 0.96, -r * 0.8);
        t.closePath();
        return t;
    }

    /**
     * 금 간 자국 + 번진 기름. 긴 쪽(w ≥ h 면 가로, 아니면 세로)을 따라 지그재그로 갈라진 금과 가지.
     * onSurface = false (허공·뒤 벽): 반투명 갈색 얼룩 + 금 + 아래(월드 기준)로 길게 흘러내린 자국.
     * onSurface = true (지형 위, 지형 모양으로 잘라서 그림): 검고 번들거리는 기름 막 + 무지개 빛 + 금.
     *
     * @param angle 장식의 회전 (흘러내린 자국을 월드 아래쪽으로 내리려고)
     */
    private static void crack(Graphics2D g, double w, double h, long seed, double angle, boolean onSurface) {
        double turn = angle;
        if (h > w) {
            g.rotate(Math.PI / 2);
            turn += Math.PI / 2;
            double t = w;
            w = h;
            h = t;
        }
        Random r = new Random(seed);
        double oil = 0.45 + r.nextDouble() * 0.55;
        // 장식 좌표에서 본 월드 아래 방향
        double dx = -Math.sin(turn), dy = -Math.cos(turn);
        // 1) 번진 얼룩 (벽: 흐린 갈색 / 지형 위: 검은 기름 막)
        int blobs = 5 + r.nextInt(3);
        for (int i = 0; i < blobs; i++) {
            double x = -w / 2 + w * (i + 0.5) / blobs + (r.nextDouble() - 0.5) * w * 0.1;
            double bw = w / blobs * (1.3 + r.nextDouble() * 0.8), bh = h * (0.6 + r.nextDouble() * 0.7);
            int a = onSurface ? (int) (120 + 80 * oil * r.nextDouble()) : (int) (45 + 45 * r.nextDouble());
            g.setColor(onSurface ? new Color(14, 11, 9, a) : new Color(52, 38, 26, a));
            g.fill(new Ellipse2D.Double(x - bw / 2, (r.nextDouble() - 0.5) * h * 0.3 - bh / 2, bw, bh));
        }
        // 2) 흘러내린 자국 (월드 아래로, 끝이 방울)
        int drips = 3 + r.nextInt(3);
        for (int i = 0; i < drips; i++) {
            double x0 = -w * 0.4 + r.nextDouble() * w * 0.8, y0 = (r.nextDouble() - 0.5) * h * 0.4;
            double len = (onSurface ? 0.15 : 0.35 + r.nextDouble() * 0.9) * (0.6 + oil * 0.6);
            double x1 = x0 + dx * len, y1 = y0 + dy * len;
            g.setPaint(new LinearGradientPaint((float) x0, (float) y0, (float) x1, (float) y1, new float[]{0f, 1f},
                    new Color[]{new Color(30, 22, 16, onSurface ? 170 : 120), new Color(30, 22, 16, 0)}));
            g.setStroke(new BasicStroke(0.022f + (float) (r.nextDouble() * 0.015), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(x0, y0, x1, y1));
        }
        // 3) 기름 무지개 빛 + 번들거림
        double sheen = onSurface ? 1 : 0.45;
        g.setPaint(new LinearGradientPaint((float) (-w / 2), 0f, (float) (w / 2), 0f, new float[]{0f, 0.35f, 0.7f, 1f},
                new Color[]{new Color(120, 60, 160, 0), new Color(60, 130, 120, (int) (55 * oil * sheen)),
                        new Color(150, 110, 40, (int) (45 * oil * sheen)), new Color(120, 60, 160, 0)}));
        g.fill(new Ellipse2D.Double(-w * 0.35, -h * 0.15, w * 0.7, h * 0.35));
        g.setColor(new Color(205, 215, 225, (int) (70 * oil * sheen)));
        g.setStroke(new BasicStroke(0.014f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(-w * 0.25, h * 0.1, 0, h * 0.2, w * 0.2, h * 0.06));
        // 4) 갈라진 금: 긴 쪽을 따라 지그재그 + 가지 (밝은 테두리를 살짝 비껴 그려 깊이감)
        Path2D main = new Path2D.Double();
        double x = -w / 2, y = (r.nextDouble() - 0.5) * h * 0.3;
        main.moveTo(x, y);
        int seg = Math.max(6, (int) (w / 0.16));
        g.setColor(new Color(10, 8, 8, 210));
        g.setStroke(new BasicStroke(0.012f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 1; i <= seg; i++) {
            x = -w / 2 + w * i / seg;
            y = Math.max(-h * 0.45, Math.min(h * 0.45, y + (r.nextDouble() - 0.5) * h * 0.5));
            main.lineTo(x, y);
            if (r.nextInt(3) == 0) {
                double a = (r.nextBoolean() ? 1 : -1) * (0.5 + r.nextDouble() * 0.8);
                double len = h * (0.5 + r.nextDouble() * 0.9);
                Path2D br = new Path2D.Double();
                br.moveTo(x, y);
                br.lineTo(x + Math.cos(a) * len * 0.35, y + Math.sin(a) * len * 0.5 + (r.nextDouble() - 0.5) * 0.03);
                br.lineTo(x + Math.cos(a) * len * 0.6, y + Math.sin(a) * len);
                g.draw(br);
            }
        }
        g.setColor(new Color(200, 190, 170, onSurface ? 45 : 60));
        g.setStroke(new BasicStroke(0.034f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Graphics2D gl = (Graphics2D) g.create();
        gl.translate(0.012, -0.014);
        gl.draw(main);
        gl.dispose();
        g.setColor(new Color(8, 6, 6, 240));
        g.setStroke(new BasicStroke(0.03f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(main);
    }

    // ------------------------------------------------------------------
    // 지형 위 자국 (지형과 겹치는 crack)
    // ------------------------------------------------------------------

    private static MapData marksMap;
    private static Map<MapData.Decor, Area> marks = Map.of();

    /**
     * 지형과 20% 넘게 겹치는 crack 장식 → 그 둘레 지형 모양(clip). 맵마다 한 번 계산한다.
     * (장식은 지형 뒤에 그려서, 이런 자국은 지형에 가려 안 보이기 때문)
     */
    static synchronized Map<MapData.Decor, Area> surfaceMarks(MapData map) {
        if (map == marksMap) return marks;
        Map<MapData.Decor, Area> out = new HashMap<>();
        for (MapData.Decor d : map.decor()) {
            if (!"crack".equals(d.kind())) continue;
            double c = Math.cos(d.angle()), sn = Math.sin(d.angle());
            int n = 0, in = 0;
            for (int i = 0; i <= 20; i++) {
                for (int k = 0; k <= 8; k++) {
                    double u = -d.w() / 2 + d.w() * i / 20, v = -d.h() / 2 + d.h() * k / 8;
                    double x = d.x() + u * c - v * sn, y = d.y() + u * sn + v * c;
                    n++;
                    for (Shape t : map.terrain()) {
                        if (t.contains(x, y)) {
                            in++;
                            break;
                        }
                    }
                }
            }
            if (in < n * 0.2) continue;
            double rr = Math.max(d.w(), d.h()) * 0.75 + 0.3;
            Rectangle2D near = new Rectangle2D.Double(d.x() - rr, d.y() - rr, rr * 2, rr * 2);
            Area clip = new Area();
            for (Shape t : map.terrain()) {
                if (t.getBounds2D().intersects(near)) clip.add(new Area(t));
            }
            out.put(d, clip);
        }
        marksMap = map;
        marks = out;
        return out;
    }

    /**
     * 지형 위에 그리는 자국 (월드 변환이 걸린 Graphics2D). TerrainPainter.paintTerrain 이 지형을 다 칠한 뒤 부른다.
     * 그 둘레 지형 모양 안에서만 그려서, 비탈·바닥 면에 기름이 번들거리고 금이 간 것처럼 보인다.
     */
    static void paintSurfaceMarks(Graphics2D g, MapData map, CameraView cam, int w, int h) {
        if (map == null || cam == null) return;
        paintSurfaceMarks(g, map, TerrainPainter.viewRect(cam, w, h, 0.5));
    }

    /** 지형 위 자국 (view = 그릴 월드 사각형). WorldTileCache 가 조각마다 부른다 */
    static void paintSurfaceMarks(Graphics2D g, MapData map, Rectangle2D view) {
        if (map == null || map.decor().isEmpty()) return;
        Map<MapData.Decor, Area> m = surfaceMarks(map);
        if (m.isEmpty()) return;
        for (Map.Entry<MapData.Decor, Area> e : m.entrySet()) {
            MapData.Decor d = e.getKey();
            double r = Math.max(d.w(), d.h()) * 0.75 + 0.3;
            if (d.x() + r < view.getMinX() || d.x() - r > view.getMaxX()
                    || d.y() + r < view.getMinY() || d.y() - r > view.getMaxY()) continue;
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.clip(e.getValue());
                g2.translate(d.x(), d.y());
                g2.rotate(d.angle());
                long seed = Double.doubleToLongBits(d.x() * 31.7 + d.y() * 7.3);
                crack(g2, Math.max(0.05, d.w()), Math.max(0.05, d.h()), seed, d.angle(), true);
            } finally {
                g2.dispose();
            }
        }
    }

    /** 모르는 kind: 어둠 속 둥근 덩어리 (무엇인지 모를 잡동사니) */
    private static void unknown(Graphics2D g, double w, double h) {
        RoundRectangle2D blob = new RoundRectangle2D.Double(-w / 2, -h / 2, w, h, Math.min(w, h) * 0.5, Math.min(w, h) * 0.5);
        g.setPaint(new LinearGradientPaint(0, (float) (h / 2), 0, (float) (-h / 2), new float[]{0f, 1f},
                new Color[]{new Color(0x3a3436), new Color(0x1e1a1c)}));
        g.fill(blob);
        g.setColor(new Color(255, 255, 255, 25));
        g.setStroke(new BasicStroke(0.02f));
        g.draw(new Line2D.Double(-w * 0.3, h * 0.38, w * 0.3, h * 0.38));
        g.setColor(OUTLINE);
        g.draw(blob);
    }

    // ------------------------------------------------------------------

    /** 장식 좌표에 글자 쓰기 (y 위쪽 + 라서 글자만 뒤집어 그린다). 가운데 (cx, cy), 글자 높이 size m, 최대 너비 maxW m */
    private static void text(Graphics2D g, String s, double cx, double cy, double size, Color c, double maxW) {
        Graphics2D t = (Graphics2D) g.create();
        t.translate(cx, cy);
        Font f = UiFonts.bold(100f);
        FontMetrics fm = t.getFontMetrics(f);
        double sc = size / 100.0;
        double tw = fm.stringWidth(s) * sc;
        if (tw > maxW) sc *= maxW / tw;
        t.scale(sc, -sc);
        t.setFont(f);
        t.setColor(c);
        t.drawString(s, -fm.stringWidth(s) / 2f, fm.getAscent() * 0.36f);
        t.dispose();
    }

    /** 그림 확인용: 장식 kind 목록 (테스트·미리보기에서 씀) */
    static final String[] KNOWN_KINDS = {"pizza_box", "pipe", "sign", "lamp", "curtain", "chair", "table", "arcade",
            "poster", "chain", "crate", "mushroom", "plant", "window", "fan", "vent", "balloon", "cable", "cobweb",
            "valve", "ladder", "fence", "hazard", "crack", "pillar", "icicle"};
}
