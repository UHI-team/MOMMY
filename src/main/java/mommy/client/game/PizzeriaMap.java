package mommy.client.game;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

import mommy.client.api.MapData;
import mommy.common.GameConfig;

/**
 * 등반 맵 "피자가게 지하 낭떠러지"를 만든다 (직접 설계한 좌표).
 * (조작 로직 출처는 griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0 이지만
 *  이 맵은 원작 맵을 쓰지 않고 우리가 직접 만든 것이다)
 *
 * 맵 모양 (너비 24 m, 높이 60 m, 정상 평지 윗면 53.8 m). 숫자는 선반 윗면 높이.
 *
 *    y
 *  53.8 ┃    ▓▓▓▓▓▓▓▓ 정상 ▓▓▓▓▓▓▓▓▓┃   4 정상
 *       ┃▒ ▓        ←── 계단        ┃   D 구간: 계단(왼쪽으로) + 왼쪽 굴뚝
 *  40.6 ┃▓▓▓▓▓▓▓▓ 환풍구 ▓▓▓▓▓▓   ▒ ┃   3 환풍구
 *       ┃        계단 ──→     ▓  ▒  ┃   C 구간: 계단(오른쪽으로) + 오른쪽 굴뚝
 *  27.4 ┃▒   ▓▓▓▓▓ 피자 상자 ▓▓▓▓▓▓▓┃   2 피자 상자 더미
 *       ┃▒ ▓   ←── 계단             ┃   B 구간: 계단(왼쪽으로) + 왼쪽 굴뚝
 *  14.2 ┃▓▓▓▓▓▓▓ 무너진 무대 ▓▓   ▒ ┃   1 무너진 무대
 *       ┃ 엄마 아빠 ──→ 바위 계단 ▒ ┃   A 구간: 계단(오른쪽으로) + 오른쪽 굴뚝
 *   1.0 ┃▓▓▓▓▓▓▓▓▓▓ 바닥 ▓▓▓▓▓▓▓▓▓▓▓┃
 *       0                          24  x
 *
 * - 한 구간(13.2 m) = 계단 6칸(1.0~1.5 m 씩) + 굴뚝 4번(벽 턱과 떠 있는 바위를 번갈아 1.4 m 씩).
 * - 구간마다 넓은 선반(체크포인트)이 있어서 떨어져도 바닥까지 다 떨어지지 않는다.
 *   계단에서 떨어지면 아래 칸으로, 굴뚝에서 떨어지면 계단 꼭대기로 떨어진다(최대 3~4 m).
 * - 지형 조각은 모두 볼록 다각형이다(TerrainCollider 가 그대로 충돌 모양으로 쓴다).
 * - 11주차 dyn4j 힘 방식에 맞춰 설계한 맵이다. 12주차 원본 조작(ScratchClimber)으로 바뀌면서 캐릭터 크기가
 *   원본 기준(몸 상자 0.42 x 1.24 m, 망치 0.65~2.55 m)으로 바뀌었다. 맵팀의 새 맵이 오기 전까지 쓰는 임시 맵이다.
 *   (맵을 바꾸는 곳은 GameMaps.current() 한 곳)
 *
 * 담당: 게임플레이팀(조작)
 */
final class PizzeriaMap {

    static final double WIDTH = 24;
    static final double HEIGHT = 60;
    /** 벽 두께. 안쪽 공간은 x = 1 ~ 23 */
    static final double WALL = 1;
    /** 바닥 윗면 높이 */
    static final double FLOOR_TOP = 1;

    /** 계단 칸마다 오르는 높이 (m) */
    static final double[] STAIR_RISES = {1.0, 1.2, 1.2, 1.3, 1.4, 1.5};
    /** 오른쪽으로 오르는 계단 칸의 앞면 x. 왼쪽으로 오를 때는 좌우를 뒤집는다(24 - x) */
    static final double[] STAIR_FRONT_X = {7.0, 9.3, 11.6, 13.9, 16.2, 18.6};
    /** 굴뚝 턱 높이 차이: 계단 꼭대기 → 벽 턱 → 떠 있는 바위 → 벽 턱 → 선반 */
    static final double[] CHIMNEY_RISES = {1.4, 1.4, 1.4, 1.4};
    /** 굴뚝: 벽에 붙은 턱 x 범위, 떠 있는 바위 x 범위 (오른쪽 굴뚝 기준) */
    static final double WALL_LEDGE_X0 = 21.5, ROCK_X0 = 18.0, ROCK_X1 = 20.7;
    /** 떠 있는 턱·선반 두께 */
    static final double LEDGE_THICK = 0.5, SHELF_THICK = 0.6;

    /** 한 구간이 오르는 높이 = 계단 + 굴뚝 */
    static final double SECTION_RISE = sum(STAIR_RISES) + sum(CHIMNEY_RISES);

    /** 정상 평지 윗면 높이 */
    static final double SUMMIT_TOP = FLOOR_TOP + 4 * SECTION_RISE;
    /** 정상 평지 x 범위 (정상 도착 시 항아리를 이 범위 안에 세운다) */
    static final double SUMMIT_X0 = WIDTH - ROCK_X1, SUMMIT_X1 = WIDTH - WALL;

    /** 체크포인트 판정 높이 = 선반 윗면 + 이 값 (몸이 서면 기준점은 윗면 + 몸 상자 아래 길이 0.93 m) */
    static final double CHECK_ABOVE_TOP = -GameConfig.BODY_BOTTOM - 0.05;

    private PizzeriaMap() {
    }

    /** 오르는 길의 한 단계(아래 면 → 위 턱). 테스트와 문서에서 쓴다 */
    record Step(String name, double fromTop, double faceX, double toTop, int dir) {
        /** 오르는 높이 */
        double rise() {
            return toTop - fromTop;
        }
    }

    /** 맵 만들기 */
    static MapData create() {
        List<Shape> t = new ArrayList<>();

        // ---- 바깥 틀: 바닥과 양쪽 벽 ----
        t.add(box(0, 0, WIDTH, FLOOR_TOP));
        t.add(box(0, 0, WALL, HEIGHT));
        t.add(box(WIDTH - WALL, 0, WIDTH, HEIGHT));

        double base = FLOOR_TOP;
        double[] shelfTop = new double[4];
        for (int s = 0; s < 4; s++) {
            boolean toRight = (s % 2 == 0); // A, C 구간은 오른쪽으로, B, D 구간은 왼쪽으로
            boolean rocky = (s == 0);       // A 구간 계단은 모서리를 깎은 바위
            base = addSection(t, base, toRight, rocky);
            shelfTop[s] = base;
        }

        // ---- 장식 겸 지형: 테마 조각 (길을 막지 않는 곳에만) ----
        addDecorations(t, shelfTop);

        double cy = CHECK_ABOVE_TOP;
        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "무너진 무대", 18.6, shelfTop[0] + cy),
                new MapData.Checkpoint(2, "피자 상자 더미", WIDTH - 18.6, shelfTop[1] + cy),
                new MapData.Checkpoint(3, "환풍구", 18.6, shelfTop[2] + cy),
                new MapData.Checkpoint(GameConfig.SUMMIT_INDEX, "정상", WIDTH - 18.6, shelfTop[3] + cy));

        // 몸 상자 바닥이 바닥 윗면보다 1 px(1/40 m) 위에 오게
        double spawnY = FLOOR_TOP - GameConfig.BODY_BOTTOM + 1 / GameConfig.SCRATCH_PX_PER_M;
        return new MapData(WIDTH, HEIGHT, t, cps, 3.5, 5.5, spawnY);
    }

    /**
     * 구간 하나: 계단 6칸 + 굴뚝 + 위 선반. 다음 구간이 시작할 선반 윗면 높이를 돌려준다.
     * toRight 이면 왼쪽에서 오른쪽으로 계단을 오르고 오른쪽 굴뚝으로 올라간다.
     */
    private static double addSection(List<Shape> t, double base, boolean toRight, boolean rocky) {
        double top = base;
        // 계단: 앞면 x 부터 벽까지 꽉 찬 덩어리. 칸마다 조금씩 높아진다
        for (int i = 0; i < STAIR_RISES.length; i++) {
            top += STAIR_RISES[i];
            double fx = STAIR_FRONT_X[i], b = rocky ? 0.12 : 0; // 바위는 앞 윗모서리를 비스듬히 깎는다
            t.add(mirrorPoly(toRight, fx, base, WIDTH - WALL, base, WIDTH - WALL, top, fx + b, top, fx, top - b));
        }
        // 굴뚝 1: 계단 꼭대기 위 벽에 붙은 턱
        double y1 = top + CHIMNEY_RISES[0];
        t.add(mirrorBox(WALL_LEDGE_X0, top, WIDTH - WALL, y1, toRight));
        // 굴뚝 2: 떠 있는 바위 (세게 넘어와도 덜 떨어지게 넓게)
        double y2 = y1 + CHIMNEY_RISES[1];
        t.add(mirrorBox(ROCK_X0, y2 - LEDGE_THICK, ROCK_X1, y2, toRight));
        // 굴뚝 3: 벽에 붙은 턱
        double y3 = y2 + CHIMNEY_RISES[2];
        t.add(mirrorBox(WALL_LEDGE_X0, y3 - LEDGE_THICK, WIDTH - WALL, y3, toRight));
        // 위 선반: 반대쪽 벽에서 굴뚝 바위 끝까지
        double shelf = y3 + CHIMNEY_RISES[3];
        t.add(mirrorBox(WALL, shelf - SHELF_THICK, ROCK_X1, shelf, toRight));
        return shelf;
    }

    /**
     * 테마 조각들. 모두 오르는 길(계단 앞 공간, 굴뚝, 체크포인트 자리)에서 떨어진 곳에 둔다.
     * 지형이라 충돌은 하지만 길을 막지 않게 두었다.
     */
    private static void addDecorations(List<Shape> t, double[] shelfTop) {
        // ---- A 구간 (바닥 ~ 무너진 무대): 낭떠러지 바닥 돌무더기, 무대 밑에 매달린 부서진 판자 ----
        t.add(poly(1.0, 1.0, 2.5, 1.0, 1.9, 1.7, 1.0, 2.3));
        double stageUnder = shelfTop[0] - SHELF_THICK;
        t.add(plank(2.6, stageUnder + 0.1, 5.8, stageUnder - 1.7, 0.22));
        t.add(plank(9.2, stageUnder + 0.1, 12.4, stageUnder - 1.3, 0.22));

        // ---- B 구간 (무대 ~ 피자 상자 더미): 선반 밑에 끼어 있는 피자 상자들 ----
        double boxUnder = shelfTop[1] - SHELF_THICK;
        t.add(box(8.0, boxUnder - 0.40, 9.6, boxUnder + 0.05));
        t.add(box(9.4, boxUnder - 0.50, 11.2, boxUnder + 0.05));
        t.add(box(11.0, boxUnder - 0.35, 12.4, boxUnder + 0.05));
        t.add(rotatedBox(14.2, boxUnder - 0.12, 1.4, 0.4, Math.toRadians(-14)));

        // ---- C 구간 (피자 상자 더미 ~ 환풍구): 왼쪽 벽 선반 위 뒤집힌 의자, 벽에 기댄 탁자 상판 ----
        double c = shelfTop[1];
        t.add(box(WALL, c + 5.4, 2.6, c + 5.6));               // 벽 선반
        t.add(box(1.4, c + 5.6, 2.2, c + 5.72));               // 의자 앉는 판
        t.add(box(1.4, c + 5.72, 1.5, c + 6.4));               // 의자 등받이
        t.add(plank(WALL, c + 8.0, 2.4, c + 9.6, 0.15));         // 기대 세운 탁자 상판

        // ---- D 구간 (환풍구 ~ 정상): 환풍구 덕트 이음새, 오른쪽 벽 세로 덕트 ----
        double ventUnder = shelfTop[2] - SHELF_THICK;
        for (double x = 4.5; x < 16; x += 4) {
            t.add(box(x, ventUnder - 0.18, x + 0.25, ventUnder + 0.05)); // 덕트 이음새(플랜지)
        }
        double d = shelfTop[2];
        t.add(box(22.4, d + 2.5, WIDTH - WALL, d + 8.5));      // 세로 덕트
        t.add(box(22.2, d + 4.4, WIDTH - WALL, d + 4.6));      // 덕트 이음새
        t.add(box(22.2, d + 6.4, WIDTH - WALL, d + 6.6));

        // ---- 정상: 오른쪽 끝 난간 기둥 ----
        t.add(box(22.6, shelfTop[3], WIDTH - WALL, shelfTop[3] + 1.0));
    }

    /** 오르는 길 전체 (아래에서 위로). 테스트가 단계마다 실제로 오를 수 있는지 확인한다 */
    static List<Step> route() {
        List<Step> r = new ArrayList<>();
        double base = FLOOR_TOP;
        String[] names = {"A", "B", "C", "D"};
        for (int s = 0; s < 4; s++) {
            boolean toRight = (s % 2 == 0);
            int dir = toRight ? 1 : -1;
            double top = base;
            for (int i = 0; i < STAIR_RISES.length; i++) {
                r.add(new Step(names[s] + " 계단" + (i + 1), top, mx(STAIR_FRONT_X[i], toRight),
                        top + STAIR_RISES[i], dir));
                top += STAIR_RISES[i];
            }
            double y1 = top + CHIMNEY_RISES[0];
            r.add(new Step(names[s] + " 굴뚝1", top, mx(WALL_LEDGE_X0, toRight), y1, dir));
            double y2 = y1 + CHIMNEY_RISES[1];
            r.add(new Step(names[s] + " 굴뚝2", y1, mx(ROCK_X1, toRight), y2, -dir));
            double y3 = y2 + CHIMNEY_RISES[2];
            r.add(new Step(names[s] + " 굴뚝3", y2, mx(WALL_LEDGE_X0, toRight), y3, dir));
            double shelf = y3 + CHIMNEY_RISES[3];
            r.add(new Step(names[s] + " 선반", y3, mx(ROCK_X1, toRight), shelf, -dir));
            base = shelf;
        }
        return r;
    }

    // ------------------------------------------------------------------
    // 모양 만들기 도우미
    // ------------------------------------------------------------------

    /** 오른쪽으로 오르는 구간 기준 x 를, 왼쪽 구간이면 좌우 뒤집는다 */
    private static double mx(double x, boolean toRight) {
        return toRight ? x : WIDTH - x;
    }

    private static Shape mirrorBox(double x0, double y0, double x1, double y1, boolean toRight) {
        if (toRight) return box(x0, y0, x1, y1);
        return box(WIDTH - x1, y0, WIDTH - x0, y1);
    }

    /** 오른쪽 구간 기준 꼭짓점들을, 왼쪽 구간이면 좌우 뒤집어서 다각형으로 */
    private static Shape mirrorPoly(boolean toRight, double... xy) {
        double[] p = xy.clone();
        if (!toRight) {
            for (int i = 0; i < p.length; i += 2) p[i] = WIDTH - p[i];
        }
        return poly(p);
    }

    /** 두 점 (x0,y0)-(x1,y1) 을 잇는 두께 thick 의 판자 (기울어진 직사각형) */
    static Shape plank(double x0, double y0, double x1, double y1, double thick) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        double nx = -(y1 - y0) / len * thick / 2, ny = (x1 - x0) / len * thick / 2;
        return poly(x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, x0 + nx, y0 + ny);
    }

    /** 가운데 (cx,cy), 너비 w, 높이 h 인 상자를 angle 라디안 돌린 것 */
    static Shape rotatedBox(double cx, double cy, double w, double h, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        double[] xy = new double[8];
        double[][] corners = {{-w / 2, -h / 2}, {w / 2, -h / 2}, {w / 2, h / 2}, {-w / 2, h / 2}};
        for (int i = 0; i < 4; i++) {
            xy[2 * i] = cx + corners[i][0] * c - corners[i][1] * s;
            xy[2 * i + 1] = cy + corners[i][0] * s + corners[i][1] * c;
        }
        return poly(xy);
    }

    /** 직사각형 (x0,y0)~(x1,y1) */
    static Shape box(double x0, double y0, double x1, double y1) {
        return poly(x0, y0, x1, y0, x1, y1, x0, y1);
    }

    /** 볼록 다각형. 꼭짓점을 x, y, x, y, ... 순서로 준다 */
    static Shape poly(double... xy) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.closePath();
        return p;
    }

    private static double sum(double[] a) {
        double s = 0;
        for (double v : a) s += v;
        return s;
    }
}
