package mommy.client.game.map;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.RouteBuilder;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;

/**
 * 경쟁 모드 스테이지 맵 "인형 공장 탑" (직접 설계한 좌표, 원작 맵을 쓰지 않음).
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 너비 22 m. 구간 5개가 번갈아 오른쪽·왼쪽으로 오른다. 한 구간 = 나무 계단 4칸 + 철판 굴뚝 6번 + 콘크리트 선반.
 *
 *    y
 *  66.5 ┃▓▓▓▓▓▓▓▓▓▓ 정상 ▓▓▓▓▓▓    ▒ ┃
 *       ┃        ●진자  ▄▄▀▀  ▒   ▒ ┃   굴뚝: 벽 철판(1.5 m 폭)과 떠 있는 철판(2.7 m 폭)을 0.8 m 틈을 두고 1.4 m 씩
 *       ┃     ▄▄▀▀       ▒   ▒  ▒   ┃   계단: 1.0 / 1.2 / 1.2 / 1.3 m
 *   1.0 ┃▓▓▓▓▓▓▓▓▓▓ 바닥 ▓▓▓▓▓▓▓▓▓▓▓▓┃
 *       0                         22  x
 *
 * 재미 요소: 구간마다 계단 위를 가로지르는 쇠공 진자 (pendulums()). 맞으면 옆으로 튕겨 나간다(RaceHazards).
 * 계단·굴뚝 높이는 피자가게 계단과 같은 크기(1.0~1.5 m)로 맞춰 등반 봇이 오를 수 있는지 본다(RaceMapClimbTest).
 *
 * 담당: 맵팀(경쟁 모드)
 */
public final class TowerMap {

    public static final double WIDTH = 22;
    public static final double HEIGHT = 74;
    static final double WALL = 1;
    public static final double FLOOR_TOP = 1;
    static final int SECTIONS = 5;

    static final double[] STAIR_RISES = {1.0, 1.2, 1.2, 1.3};
    /** 오른쪽으로 오르는 계단 앞면 x (왼쪽 구간은 WIDTH − x) */
    static final double[] STAIR_FRONT_X = {6.5, 8.8, 11.1, 13.4};
    static final int HOPS = 6;
    static final double HOP = 1.4;
    /** 벽 철판 x 범위, 떠 있는 철판 x 범위 (오른쪽 구간 기준) */
    static final double LEDGE_X0 = 19.5, ROCK_X0 = 16.0, ROCK_X1 = 18.7;
    static final double THICK = 0.5, SHELF_THICK = 0.6;
    static final double SECTION_RISE = 4.7 + HOPS * HOP;
    public static final double SUMMIT_TOP = FLOOR_TOP + SECTIONS * SECTION_RISE;
    static final double CHECK_ABOVE_TOP = -GameConfig.BODY_BOTTOM - 0.05;

    private TowerMap() {
    }

    /** 쇠공 진자 하나: 받침점(px, py), 줄 길이, 흔들 각(라디안), 한 번 왕복 시간(ms), 시작 위상 */
    public record Pendulum(double px, double py, double length, double amplitude, long periodMs, double phase) {
    }

    public static MapData create() {
        List<Shape> t = new ArrayList<>();
        List<String> k = new ArrayList<>();
        add(t, k, box(0, 0, WIDTH, FLOOR_TOP), MapData.KIND_CONCRETE);
        add(t, k, box(0, 0, WALL, HEIGHT), MapData.KIND_CONCRETE);
        add(t, k, box(WIDTH - WALL, 0, WIDTH, HEIGHT), MapData.KIND_CONCRETE);
        double base = FLOOR_TOP;
        double[] shelf = new double[SECTIONS];
        for (int s = 0; s < SECTIONS; s++) {
            base = section(t, k, base, s % 2 == 0);
            shelf[s] = base;
        }
        double cy = CHECK_ABOVE_TOP;
        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "첫 선반", 17.0, shelf[0] + cy),
                new MapData.Checkpoint(2, "조립 라인", WIDTH - 17.0, shelf[1] + cy),
                new MapData.Checkpoint(3, "도색실", WIDTH - 17.0, shelf[3] + cy),
                new MapData.Checkpoint(GameConfig.SUMMIT_INDEX, "정상", 17.0, shelf[4] + cy));
        double spawnY = FLOOR_TOP - GameConfig.BODY_BOTTOM + 1 / GameConfig.SCRATCH_PX_PER_M;
        return new MapData(WIDTH, HEIGHT, t, k, decor(shelf), cps, 3.5, 5.5, spawnY);
    }

    /** 구간 하나. 다음 구간이 시작할 선반 윗면 높이를 돌려준다 */
    private static double section(List<Shape> t, List<String> k, double base, boolean right) {
        double top = base;
        for (int i = 0; i < STAIR_RISES.length; i++) {
            top += STAIR_RISES[i];
            add(t, k, mbox(STAIR_FRONT_X[i], base, WIDTH - WALL, top, right), MapData.KIND_WOOD);
        }
        double y = top + HOP;
        add(t, k, mbox(LEDGE_X0, top, WIDTH - WALL, y, right), MapData.KIND_METAL); // 계단 꼭대기 위 벽 철판
        for (int h = 1; h < HOPS - 1; h++) {
            y += HOP;
            if (h % 2 == 1) add(t, k, mbox(ROCK_X0, y - THICK, ROCK_X1, y, right), MapData.KIND_METAL);
            else add(t, k, mbox(LEDGE_X0, y - THICK, WIDTH - WALL, y, right), MapData.KIND_METAL);
        }
        double shelf = y + HOP;
        add(t, k, mbox(WALL, shelf - SHELF_THICK, ROCK_X1, shelf, right), MapData.KIND_CONCRETE);
        return shelf;
    }

    /** 구간마다 계단 위를 가로지르는 쇠공 진자 */
    public static List<Pendulum> pendulums() {
        List<Pendulum> out = new ArrayList<>();
        double base = FLOOR_TOP;
        for (int s = 0; s < SECTIONS; s++) {
            boolean right = s % 2 == 0;
            double x = right ? 10.0 : WIDTH - 10.0;
            out.add(new Pendulum(x, base + 9.0, 5.0, Math.toRadians(26), 3400 + 300L * s, s * 1.7));
            base += SECTION_RISE;
        }
        return out;
    }

    /** 오르는 길 (등반 봇 검사용) */
    public static List<RouteStep> route() {
        MapData map = create();
        RouteBuilder r = new RouteBuilder(map);
        double base = FLOOR_TOP;
        for (int s = 0; s < SECTIONS; s++) {
            boolean right = s % 2 == 0;
            r.section(s + 1);
            if (s == 0) r.start("시작 바닥", 3.5, FLOOR_TOP);
            double top = base;
            for (int i = 0; i < STAIR_RISES.length; i++) {
                double fx = STAIR_FRONT_X[i];
                double prevTop = top;
                top += STAIR_RISES[i];
                if (i == 0) r.walk("계단 앞까지", mx(fx - 0.6, right), prevTop);
                r.hook("나무 계단 " + (i + 1), mx(fx + 0.5, right), top, mx(fx + 0.15, right), top);
            }
            r.walk("계단 꼭대기 끝", mx(LEDGE_X0 - 0.5, right), top);
            double y = top + HOP;
            r.hook("벽 철판 1", mx(LEDGE_X0 + 0.6, right), y, mx(LEDGE_X0 + 0.15, right), y);
            for (int h = 1; h < HOPS - 1; h++) {
                y += HOP;
                if (h % 2 == 1) r.hook("떠 있는 철판 " + h, mx(ROCK_X1 - 0.6, right), y, mx(ROCK_X1 - 0.15, right), y);
                else r.hook("벽 철판 " + h, mx(LEDGE_X0 + 0.6, right), y, mx(LEDGE_X0 + 0.15, right), y);
            }
            double shelf = y + HOP;
            r.hook("선반 오르기", mx(ROCK_X1 - 0.6, right), shelf, mx(ROCK_X1 - 0.15, right), shelf);
            if (s == SECTIONS - 1) r.checkpoint("정상", GameConfig.SUMMIT_INDEX, mx(17.0, right), shelf);
            base = shelf;
        }
        return r.steps();
    }

    private static List<MapData.Decor> decor(double[] shelf) {
        List<MapData.Decor> d = new ArrayList<>();
        for (int s = 0; s < shelf.length; s++) {
            boolean right = s % 2 == 0;
            double x = mx(4.0, !right);
            for (int i = 0; i < 3; i++) d.add(new MapData.Decor("pizza_box", x + i * 0.1, shelf[s] + 0.06 + i * 0.12, 0.55, 0.12, 0));
        }
        return d;
    }

    private static double mx(double x, boolean right) {
        return right ? x : WIDTH - x;
    }

    private static void add(List<Shape> t, List<String> k, Shape s, String kind) {
        t.add(s);
        k.add(kind);
    }

    private static Shape mbox(double x0, double y0, double x1, double y1, boolean right) {
        return right ? box(x0, y0, x1, y1) : box(WIDTH - x1, y0, WIDTH - x0, y1);
    }

    private static Shape box(double x0, double y0, double x1, double y1) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x0, y0);
        p.lineTo(x1, y0);
        p.lineTo(x1, y1);
        p.lineTo(x0, y1);
        p.closePath();
        return p;
    }
}
