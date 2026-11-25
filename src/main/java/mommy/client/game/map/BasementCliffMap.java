package mommy.client.game.map;

import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;

import mommy.client.api.MapData;
import mommy.client.api.MapData.Checkpoint;
import mommy.client.api.MapData.Decor;
import mommy.common.GameConfig;

/**
 * 등반 맵 "피자가게 지하 낭떠러지" (새 맵, 맵팀이 직접 설계한 좌표).
 * 인형에게 밀려 무대 밑 낭떠러지로 떨어진 엄마·아빠가 지하 창고, 환풍구를 지나 새벽의 지상까지 기어오른다.
 *
 * <pre>
 *  y(m)                                                    너비 36 m, 높이 104 m (안쪽 x = 2 ~ 34)
 *  94 ┃              ╭──오버행     ▓▓▓▓▓ 정상(4) ▓▓▓▓▓┃  ④ 바위 절벽 → 지상
 *     ┃  ▓▓▓▓▓▓▓▓▓▓▓▓▓ 바위 띠 B8 (→ 오른쪽으로 오름)   ┃
 *  84 ┃▓L8 ←── 둥근 바위·자갈 비탈 B7 ▓▓▓▓▓▓▓▓▓▓▓▓    ┃
 *  70 ┃                                 ▓▓▓ 체크(3) ▓▓┃  ③ 환풍구·배관
 *     ┃  ▓▓▓ 사다리 철골 비탈 B6 (→) ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓┃
 *  61 ┃▓L6 ←── 큰 관·철망 비탈 B5 ▓▓▓▓▓▓▓▓▓▓▓▓▓       ┃
 *  47 ┃                                 ▓▓▓ 체크(2) ▓▓┃  ② 지하 창고
 *     ┃  ▓▓ 매달린 팔레트 ▓  틈  ▓▓ 창고 선반 B4 (→) ▓┃
 *  39 ┃▓L4 ←── 피자 상자 더미 B3 ▓▓▓▓▓▓▓▓▓▓▓▓▓        ┃
 *  24 ┃                                 ▓▓▓ 체크(1) ▓▓┃  ① 무너진 무대 밑
 *     ┃  ▓▓▓▓▓ 무대 바닥 B2 (→ 오른쪽으로 오름) ▓▓▓▓▓▓┃
 *  16 ┃▓L2 ←── 쓰러진 무대판 B1 ▓▓▓▓▓▓▓▓▓▓▓▓▓         ┃
 *   2 ┃ 엄마 아빠  둔덕  뚜껑  ──콘크리트 비탈──  L1 ▓┃
 *     0                                              36  x
 * </pre>
 *
 * <b>설계 원칙</b>
 * <ul>
 *   <li><b>지그재그 띠</b>: 구간마다 왼쪽·오른쪽으로 번갈아 오르는 두툼한 띠(B1~B8)가 있다. 띠의 높은 끝은 벽에 붙고,
 *       낮은 끝(혀끝)은 반대쪽 벽에서 4 m 넘게 떨어져 떠 있다. 아래 띠 끝의 착지턱(L, 체크포인트 턱)에 서서
 *       위 띠의 혀끝(착지턱보다 2.2 m 위)에 망치를 걸어 올라탄다.</li>
 *   <li><b>받쳐 주는 턱</b>: 띠 위에서는 혀끝으로만 떨어질 수 있고, 혀끝 바로 아래에는 아래 띠의 높은 끝이 있다.
 *       그래서 떨어져도 띠 하나(보통 한 구간 안)만 내려간다. 바닥까지 떨어지는 길은 없다.</li>
 *   <li><b>망치 끼임 방지</b>: 지형 조각끼리는 딱 붙이거나(같은 선을 공유) 0.6 m 넘게 띄운다. 오목한 모서리는
 *       모두 60도보다 넓고 대부분 둥글렸다. 혹·관·둥근 바위는 밑동이 바닥과 70도 넘게 만나도록 반쯤 묻는다.
 *       0.15~0.6 m 폭의 깊은 틈, 좁은 굴뚝, 0.1 m 보다 얇은 조각은 없다 (BasementCliffMapTest 가 격자로 훑어 확인).</li>
 *   <li><b>난이도</b>: 망치로 걸어 오르는 턱은 0.95~2.3 m, 걸어서 넘는 혹은 0.8 m 이하, 비탈은 40도 이하,
 *       틈 건너기 1번(1.4 m), 오버행 1번. 원작 초반 정도라 5~15분이면 오를 수 있게 잡았다.</li>
 *   <li>원작(Getting Over It) 산의 배치·모양은 따라 하지 않았다. 띠·소품·좌표 모두 우리 이야기에 맞춰 새로 정했다.</li>
 * </ul>
 * 오르는 길은 {@link #route()} 가 준다 (검증팀 등반 봇용). 그림 미리보기는 테스트가 build/map/*.png 로 저장한다.
 *
 * 담당: 맵팀
 */
public final class BasementCliffMap {

    // ---------------- 크기 ----------------
    /** 맵 너비 (m) */
    public static final double WIDTH = 36;
    /** 맵 높이 (m). 정상 윗면 위로 10 m 정도 하늘을 둔다 */
    public static final double HEIGHT = 104;
    /** 바깥 벽 두께. 안쪽 공간은 x = WALL ~ WIDTH - WALL */
    public static final double WALL = 2;
    /** 안쪽 공간 왼쪽·오른쪽 끝 x */
    static final double IN_L = WALL, IN_R = WIDTH - WALL;

    // ---------------- 높이 (지면 윗면) ----------------
    /** 맨 아래 바닥 윗면 */
    public static final double FLOOR_TOP = 2;
    /** 체크포인트 1~3 턱 윗면과 정상 윗면 */
    public static final double CP1_TOP = 24, CP2_TOP = 47, CP3_TOP = 70, SUMMIT_TOP = 94;
    /** 체크포인트 턱의 왼쪽 끝 x (턱은 여기서 오른쪽 벽까지) */
    public static final double CP_LEDGE_X0 = 27.6;
    /** 정상 평지의 왼쪽 끝 x (정상은 여기서 오른쪽 벽까지 12 m) */
    public static final double SUMMIT_X0 = 22.0;

    /**
     * 몸 기준점이 지면에서 떠 있는 높이 (몸 상자 아래쪽 0.9265 m 보다 살짝 크게).
     * 서 있는 자리 (x, y) = (x, 지면 + STAND).
     */
    public static final double STAND = 0.93;

    /** 구간 이름 (1~4) */
    static final String[] SECTION_NAMES = {"", "무너진 무대 밑", "지하 창고", "환풍구·배관", "바위 절벽"};

    private BasementCliffMap() {
    }

    // =====================================================================
    // 맵 만들기
    // =====================================================================

    /** 맵 전체를 만든다. 부를 때마다 새로 만든다(불변 객체). */
    public static MapData create() {
        Builder b = new Builder();
        frame(b);
        stageUnderside(b);
        storeroom(b);
        ventShaft(b);
        rockCliff(b);

        List<Checkpoint> cps = List.of(
                new Checkpoint(1, "무너진 무대", 30.8, CP1_TOP + STAND),
                new Checkpoint(2, "지하 창고", 30.8, CP2_TOP + STAND),
                new Checkpoint(3, "환풍구", 30.8, CP3_TOP + STAND),
                new Checkpoint(GameConfig.SUMMIT_INDEX, "정상", 28.0, SUMMIT_TOP + STAND));
        // 엄마는 왼쪽, 아빠는 오른쪽. 둘 다 맨 아래 바닥 위
        return new MapData(WIDTH, HEIGHT, b.terrain, b.kinds, b.decor, cps, 4.4, 6.6, FLOOR_TOP + STAND);
    }

    // ---------------------------------------------------------------------
    // 바깥 틀: 바닥과 양쪽 벽 (구간마다 재질이 다르다)
    // ---------------------------------------------------------------------
    private static void frame(Builder b) {
        b.add(MapData.KIND_CONCRETE, Outline.box(0, 0, WIDTH, FLOOR_TOP, 0));
        double[] cuts = {FLOOR_TOP, CP1_TOP, CP2_TOP, CP3_TOP, HEIGHT};
        String[] kinds = {MapData.KIND_CONCRETE, MapData.KIND_CONCRETE, MapData.KIND_METAL, MapData.KIND_ROCK};
        for (int i = 0; i < 4; i++) {
            b.add(kinds[i], Outline.box(0, cuts[i], WALL, cuts[i + 1], 0));
            b.add(kinds[i], Outline.box(IN_R, cuts[i], WIDTH, cuts[i + 1], 0));
        }
    }

    // ---------------------------------------------------------------------
    // ① 무너진 무대 밑 (바닥 y 2 → 체크포인트 1, y 24)
    //    바닥(→) : 잔해 둔덕, 무대 뚜껑, 콘크리트 잔해 비탈, L1 턱
    //    B1 (←)  : 쓰러진 무대판. 부서진 판 턱, 떨어진 조명, 쓰러진 기둥, 기울어진 판 비탈, L2 턱
    //    B2 (→)  : 무대 바닥. 말린 커튼, 무대 앞 턱, 무대 단, 모래주머니, 체크포인트 1 턱
    // ---------------------------------------------------------------------
    private static void stageUnderside(Builder b) {
        // 잔해 둔덕 (높이 0.75): 반타원이라 바닥과 직각으로 만난다
        b.add(MapData.KIND_ROCK, new Outline().arc(10.6, FLOOR_TOP, 1.7, 0.75, 0, 180, 10));
        // 떨어진 무대 뚜껑 (높이 1.3)
        b.add(MapData.KIND_WOOD, new Outline().sharp(13.8, FLOOR_TOP).p(13.8, 3.3, 0.25)
                .p(16.6, 3.3, 0.25).sharp(16.6, FLOOR_TOP));
        // 오른쪽 콘크리트 잔해 비탈(21도) → 평지(4.6) → 1.6 m 턱 → L1 (6.2)
        b.add(MapData.KIND_CONCRETE, new Outline()
                .sharp(18.6, FLOOR_TOP).p(25.3, 4.6, 1.2).p(28.8, 4.6, 0.15).p(29.2, 6.2, 0.25)
                .sharp(IN_R, 6.2).sharp(IN_R, FLOOR_TOP));

        // B1: 쓰러진 무대판 (오른쪽 혀끝 → 왼쪽 벽으로 오름). 아랫면에 장선 3개
        Outline b1 = new Outline()
                .p(29.0, 8.4, 0.28)                        // 혀끝 윗모서리 (L1 보다 2.2 m 위)
                .p(25.6, 9.2, 0.12)                        // 부서진 판 턱 아래
                .p(25.35, 10.15, 0.2)                      // 턱 위 (0.95 m)
                .p(21.6, 10.85, 0.3)
                .p(17.8, 11.55, 0.3)
                .bump(17.8, 11.55, 12.8, 12.45, 16.0, 0.85, 0.6, 8) // 쓰러진 무대 기둥 (혹 0.6 m)
                .p(12.8, 12.45, 0.4)
                .p(10.3, 13.55, 0.4)                       // 기울어진 판 비탈 (24도)
                .p(6.25, 13.95, 0.12)                      // L2 턱 아래
                .p(5.85, 15.6, 0.22)                       // L2 (1.65 m 턱)
                .sharp(IN_L, 15.6).sharp(IN_L, 11.2);
        for (double jx : new double[] {9.0, 16.0, 23.0}) b1.hang(IN_L, 11.2, 29.0, 7.8, jx, 0.35, 0.5, 0);
        b1.p(29.0, 7.8, 0.28);                             // 혀끝 아랫모서리 (두께 0.6)
        b.add(MapData.KIND_WOOD, b1);
        // B1 위에 떨어진 무대 조명 (반지름 0.45, 혹 0.35 m). 아래쪽은 판 속에 묻혀 잘린 활꼴
        double lampY = lineY(21.6, 10.85, 17.8, 11.55, 20.7);
        b.add(MapData.KIND_METAL, Outline.cap(20.7, lampY - 0.1, 0.45, lampY - 0.35, 12));

        // B2: 무대 바닥 (왼쪽 혀끝 → 오른쪽 벽으로 오름). 오른쪽 끝이 체크포인트 1 턱
        Outline b2 = new Outline()
                .p(6.1, 17.8, 0.28)                        // 혀끝 (L2 보다 2.2 m 위)
                .p(9.6, 18.4, 0.25)
                .bump(9.6, 18.4, 14.3, 19.17, 11.6, 0.75, 0.5, 8) // 말린 커튼 (혹 0.5 m)
                .p(14.3, 19.17, 0.12)                      // 무대 앞 턱 아래
                .p(14.55, 20.4, 0.22)                      // 턱 위 (1.2 m)
                .p(18.4, 20.8, 0.25)
                .p(22.0, 21.15, 0.25)
                .bump(22.0, 21.15, 27.2, 22.4, 24.0, 0.9, 0.55, 8) // 모래주머니 더미 (혹 0.55 m)
                .p(27.2, 22.4, 0.12)                       // 체크포인트 1 턱 아래
                .p(CP_LEDGE_X0, CP1_TOP, 0.25)             // 체크포인트 1 턱 (1.6 m)
                .sharp(IN_R, CP1_TOP).sharp(IN_R, 19.0);
        for (double jx : new double[] {24.0, 15.0}) b2.hang(IN_R, 19.0, 6.1, 17.2, jx, 0.4, 0.5, 0);
        b2.p(6.1, 17.2, 0.28);
        b.add(MapData.KIND_WOOD, b2);
        // 무대 단(라이저): B2 위에 놓인 0.7 m 상자
        b.add(MapData.KIND_WOOD, new Outline().sharp(18.9, 20.6).p(18.9, 21.55, 0.15).p(20.5, 21.55, 0.15)
                .sharp(20.5, 20.6));

        // ---- 장식: 찢어진 커튼, 떨어진 조명, 사슬, 쓰러진 간판, 포스터 ----
        b.decor("curtain", 3.6, 7.4, 2.6, 6.8, 0);
        b.decor("poster", 7.6, 6.4, 1.0, 1.4, 0.05);
        b.decorOn("chair", 13.05, FLOOR_TOP, 0.6, 0.85, 0.3);
        b.decorOn("pizza_box", 20.6, 2.6, 0.55, 0.1, 0.37);
        b.decorOn("pizza_box", 22.4, 3.3, 0.55, 0.1, 0.37);
        b.decor("chain", 17.0, 8.1, 0.15, 2.4, 0);
        b.decor("chain", 25.5, 7.45, 0.15, 1.6, 0.06);
        b.decor("lamp", 6.0, 10.1, 0.9, 0.7, -0.6);
        b.decorOn("sign", 27.2, 4.6, 1.4, 0.8, 0.15);
        b.decor("poster", 12.0, 8.0, 0.9, 1.2, -0.04);
        b.decor("curtain", 31.6, 13.6, 2.2, 6.0, 0);
        b.decor("curtain", 21.8, 15.7, 2.0, 4.0, 0);
        b.decor("poster", 16.4, 15.4, 0.9, 1.2, -0.06);
        b.decor("lamp", 12.2, 17.1, 0.7, 0.5, 0.4);
        b.decor("chain", 26.0, 16.9, 0.15, 3.0, 0);
        b.decorOn("pizza_box", 8.3, 18.1, 0.55, 0.1, 0.17);
        b.decor("sign", 32.6, 27.0, 1.4, 0.7, 0);
        b.decorOn("crate", 32.9, 6.2, 1.0, 1.0, 0.08);
    }

    // ---------------------------------------------------------------------
    // ② 지하 창고 (체크포인트 1, y 24 → 체크포인트 2, y 47)
    //    B3 (←)  : 창고 중이층 판 위에 쌓인 피자 상자 더미. 상자 턱 5개(1.1~1.6 m)와 무너진 상자 비탈, L4 턱
    //    B4 (→)  : 사슬에 매달린 팔레트 → 1.4 m 틈 → 창고 선반, 상자 턱, 체크포인트 2 턱
    // ---------------------------------------------------------------------
    private static void storeroom(Builder b) {
        // B3 바탕: 나무 중이층 판 (혀끝 → 왼쪽 벽). 아랫면에 장선 2개
        Outline slab = new Outline()
                .p(27.3, 26.2, 0.28)                       // 혀끝 (체크포인트 1 보다 2.2 m 위)
                .sharp(24.8, 26.52)                        // 여기부터 왼쪽은 상자 더미가 덮는다
                .sharp(IN_L, 31.9)
                .sharp(IN_L, 30.0);
        for (double jx : new double[] {10.0, 18.0}) slab.hang(IN_L, 30.0, 27.3, 25.6, jx, 0.4, 0.45, 0);
        slab.p(27.3, 25.6, 0.28);
        b.add(MapData.KIND_WOOD, slab);
        // B3 위 피자 상자 더미 (바닥 선은 중이층 판 윗면과 똑같은 선 → 틈 없음)
        b.add(MapData.KIND_BOX, new Outline()
                .sharp(24.8, 26.52)
                .p(24.8, 27.8, 0.15)                       // 1단 (1.3 m)
                .p(22.1, 28.0, 0.12)
                .p(21.9, 29.5, 0.18)                       // 2단 (1.5 m)
                .p(17.8, 31.3, 0.12)                       // 무너진 상자 비탈 (24도)
                .p(17.6, 32.55, 0.18)                      // 나무 상자 (1.25 m)
                .p(14.2, 32.8, 0.12)
                .p(14.0, 34.4, 0.18)                       // 3단 (1.6 m)
                .p(10.2, 35.2, 0.12)
                .p(10.0, 36.3, 0.18)                       // 4단 (1.1 m)
                .p(6.25, 37.4, 0.12)                       // L4 턱 아래
                .p(5.85, 39.0, 0.22)                       // L4 (1.6 m)
                .sharp(IN_L, 39.0)
                .sharp(IN_L, 31.9));

        // B4 왼쪽: 사슬에 매달린 팔레트 (L4 보다 2.2 m 위)
        b.add(MapData.KIND_WOOD, new Outline()
                .p(6.1, 41.2, 0.28).p(12.6, 41.7, 0.25).p(12.6, 40.9, 0.25).p(6.1, 40.6, 0.28));
        // B4 오른쪽: 창고 선반. 팔레트와 1.4 m 틈. 오른쪽 끝이 체크포인트 2 턱
        Outline shelf = new Outline()
                .p(14.0, 42.0, 0.28)                       // 틈 건너편 끝
                .p(18.9, 42.75, 0.12)
                .p(19.15, 44.1, 0.2)                       // 선반 위 상자 턱 (1.35 m)
                .p(23.6, 44.6, 0.3)
                .p(27.2, 45.4, 0.12)
                .p(CP_LEDGE_X0, CP2_TOP, 0.25)             // 체크포인트 2 턱 (1.6 m)
                .sharp(IN_R, CP2_TOP).sharp(IN_R, 42.6);
        for (double jx : new double[] {29.0, 21.5}) shelf.hang(IN_R, 42.6, 14.0, 41.4, jx, 0.4, 0.45, 0);
        shelf.p(14.0, 41.4, 0.28);
        b.add(MapData.KIND_WOOD, shelf);

        // ---- 장식: 피자 상자 더미, 나무 상자, 오락기, 탁자·의자, 전구, 팔레트 사슬 ----
        b.boxStack(33.0, CP1_TOP, 9);
        b.boxStack(32.3, CP1_TOP, 5);
        b.decor("sign", 29.0, 30.5, 1.6, 0.8, 0);
        b.decor("poster", 20.5, 36.5, 1.0, 1.3, 0.04);
        b.decor("poster", 3.4, 43.6, 1.0, 1.4, 0);
        b.decor("window", 4.4, 46.0, 1.4, 0.9, 0);
        b.decorOn("crate", 4.3, 39.0, 0.8, 0.8, -0.05);
        b.decorOn("pizza_box", 23.3, 27.8, 0.55, 0.12, 0.05);
        b.decorOn("pizza_box", 19.6, 30.3, 0.55, 0.12, 0.41);
        b.decorOn("pizza_box", 12.0, 34.8, 0.55, 0.12, 0.2);
        b.decorOn("pizza_box", 8.0, 36.9, 0.55, 0.12, 0.28);
        b.decorOn("crate", 3.0, 39.0, 1.1, 1.1, 0);
        b.decor("lamp", 9.4, 40.0, 0.4, 0.6, 0);
        b.decor("lamp", 21.0, 41.1, 0.4, 0.6, 0);
        b.decor("lamp", 15.0, 38.2, 0.4, 0.6, 0);
        b.decor("chain", 7.0, 47.3, 0.15, 11.2, 0);
        b.decor("chain", 12.0, 46.8, 0.15, 10.2, 0);
        b.decorOn("pizza_box", 9.6, 41.5, 0.55, 0.12, 0.08);
        b.decorOn("table", 22.2, 44.4, 1.6, 0.9, 0);
        b.decorOn("chair", 24.2, 44.6, 0.6, 0.9, 0);
        b.decorOn("chair", 16.4, 42.5, 0.6, 0.9, 1.35);
        b.decorOn("arcade", 32.9, CP2_TOP, 0.9, 1.9, 0);
        b.decorOn("arcade", 31.8, CP2_TOP, 0.9, 1.9, 0);
    }

    // ---------------------------------------------------------------------
    // ③ 환풍구·배관 (체크포인트 2, y 47 → 체크포인트 3, y 70)
    //    B5 (←)  : 환풍구 덕트. 큰 관(지름 2.3 m) 넘기, 덕트 턱, 30도 철망 비탈, 턱 2개, L6 턱
    //    B6 (→)  : 철골 통로. 가로지른 관, 발판 달린 사다리 철골 비탈(35도), 밸브 상자, 체크포인트 3 턱
    // ---------------------------------------------------------------------
    private static void ventShaft(Builder b) {
        // B5: 환풍구 덕트. 아랫면에 이음새(플랜지) 3개
        Outline b5 = new Outline()
                .p(27.3, 49.2, 0.28)                       // 혀끝 (체크포인트 2 보다 2.2 m 위)
                .p(23.6, 50.15, 0.25)
                .p(19.4, 51.25, 0.12)
                .p(19.15, 52.75, 0.2)                      // 덕트 턱 (1.5 m)
                .p(14.6, 55.35, 0.5)                       // 철망 비탈 (30도)
                .p(13.3, 55.5, 0.12)
                .p(13.05, 56.9, 0.2)                       // 턱 (1.4 m)
                .p(8.85, 57.5, 0.12)
                .p(8.6, 58.75, 0.2)                        // 턱 (1.25 m)
                .p(6.25, 59.4, 0.12)
                .p(5.85, 61.0, 0.22)                       // L6 (1.6 m)
                .sharp(IN_L, 61.0).sharp(IN_L, 54.0);
        for (double fx : new double[] {9.0, 16.0, 23.0}) b5.hang(IN_L, 54.0, 27.3, 48.6, fx, 0.3, 0.3, 0);
        b5.p(27.3, 48.6, 0.28);
        b.add(MapData.KIND_METAL, b5);
        // 덕트 위에 가로누운 큰 관 (반은 덕트에 묻힘 → 혹 1.15 m, 밑동 직각)
        double pipeY = lineY(23.6, 50.15, 19.4, 51.25, 22.0);
        b.add(MapData.KIND_METAL, Outline.cap(22.0, pipeY, 1.15, pipeY - 0.45, 20));

        // B6: 철골 통로 (왼쪽 혀끝 → 오른쪽 벽). 아랫면에 플랜지 3개
        Outline b6 = new Outline()
                .p(6.1, 63.2, 0.28)                        // 혀끝 (L6 보다 2.2 m 위)
                .p(11.7, 63.72, 0.35);
        // 사다리 철골 비탈: 35도, 0.98 m 마다 발판(높이 0.14 m)
        double rx0 = 11.7, ry0 = 63.72, rx1 = 16.6, ry1 = 67.1;
        for (double t : new double[] {0.2, 0.4, 0.6, 0.8}) {
            b6.bump(rx0, ry0, rx1, ry1, rx0 + (rx1 - rx0) * t, 0.16, 0.14, 4);
        }
        b6.p(rx1, ry1, 0.4)
                .bump(16.6, 67.1, 27.2, 68.4, 21.6, 0.6, 0.55, 8) // 밸브 상자 (혹 0.55 m)
                .p(27.2, 68.4, 0.12)
                .p(CP_LEDGE_X0, CP3_TOP, 0.25)             // 체크포인트 3 턱 (1.6 m)
                .sharp(IN_R, CP3_TOP).sharp(IN_R, 65.6);
        for (double fx : new double[] {27.0, 20.0, 13.0}) b6.hang(IN_R, 65.6, 6.1, 62.6, fx, 0.3, 0.3, 0);
        b6.p(6.1, 62.6, 0.28);
        b.add(MapData.KIND_METAL, b6);
        // 통로를 가로지르는 관 (반지름 0.55, 혹 0.4 m)
        double pipe2Y = lineY(6.1, 63.2, 11.7, 63.72, 9.0);
        b.add(MapData.KIND_METAL, Outline.cap(9.0, pipe2Y - 0.15, 0.55, pipe2Y - 0.4, 12));

        // ---- 장식: 배관, 환풍구 창살, 환풍기, 밸브, 경고판, 비상등, 사다리 철골 ----
        b.decor("pipe", 3.2, 50.5, 0.5, 6.5, 0);
        b.decor("pipe", 32.8, 57.0, 0.6, 17.0, 0);
        b.decor("pipe", 17.0, 60.2, 9.0, 0.5, 0);
        b.decor("pipe", 25.0, 57.5, 0.45, 5.0, 0);
        b.decor("pipe", 9.5, 45.6, 0.45, 6.0, 0);
        b.decor("pipe", 21.0, 63.1, 10.0, 0.4, 0);
        b.decor("vent", 10.0, 49.6, 1.8, 1.2, 0);
        b.decor("fan", 24.0, 61.8, 1.6, 1.6, 0);
        b.decor("valve", 13.8, 60.2, 0.7, 0.7, 0);
        b.decor("sign", 30.2, 51.5, 1.2, 0.8, 0);
        b.decor("lamp", 15.0, 58.6, 0.5, 0.4, 0);
        b.decor("lamp", 30.5, 64.7, 0.5, 0.4, 0);
        b.decor("ladder", 14.15, 65.62, 5.9, 0.5, Math.atan2(ry1 - ry0, rx1 - rx0));
        b.decor("chain", 4.6, 66.0, 0.15, 5.0, 0);
        b.decor("sign", 20.0, 69.6, 1.2, 0.7, 0);
        b.decorOn("pizza_box", 29.5, CP2_TOP, 0.55, 0.1, 0.0);
    }

    // ---------------------------------------------------------------------
    // ④ 바위 절벽 → 지상 (체크포인트 3, y 70 → 정상, y 94)
    //    B7 (←)  : 바위 턱. 둥근 바위, 40도 자갈 비탈, 바위 턱 2개, L8 턱
    //    B8 (→)  : 바위 띠. 작은 둥근 바위, 오버행(밑에 높이 2 m 굴), 풀 비탈, 정상 턱 → 새벽의 지상
    // ---------------------------------------------------------------------
    private static void rockCliff(Builder b) {
        // B7: 아랫면에 둥근 바위 덩이 2개가 처져 있다
        Outline b7 = new Outline()
                .p(27.3, 72.2, 0.3)                        // 혀끝 (체크포인트 3 보다 2.2 m 위)
                .p(24.0, 73.0, 0.5)
                .p(18.6, 74.3, 0.3);
        // [검증팀 수정] 자갈 비탈(40도)에 박힌 돌 3개 (사다리 발판과 같은 크기: 높이 0.14 m, 폭 0.32 m).
        // 이유: 매끈한 40도 비탈은 원본 조작에서 ① 서 있으면 ±1 px 비켜 보기(hammer tick)로 미끄러져 내려가고
        //       ② 비탈 위쪽으로 몸을 밀 때 망치의 1 px 시험 이동(hammer wall?)이 비탈 속으로 0.12 px 밖에 안 들어가
        //       박힘 판정이 잘 안 난다. 등반 봇(걸음 63, 손마다 30번)이 돌 없이 느린 손 0/30 · 보통 25/30(평균 17 초)으로
        //       경로 전체에서 홀로 낮았고, 돌을 박은 뒤 느린·보통·빠른 손 모두 30/30 (15 · 8 · 5 초) 이 됐다.
        //       발판을 단 35도 사다리 비탈(모두 30/30)과 같은 방법이다. 비탈 각도·위치는 그대로 두었다.
        for (double t : new double[] {0.28, 0.52, 0.76}) {
            b7.bump(18.6, 74.3, 15.4, 77.0, 18.6 + (15.4 - 18.6) * t, 0.16, 0.14, 4);
        }
        b.add(MapData.KIND_ROCK, b7
                .p(15.4, 77.0, 0.7)                        // 자갈 비탈 (40도) 꼭대기
                .p(12.4, 77.6, 0.12)
                .p(12.15, 79.1, 0.2)                       // 바위 턱 (1.5 m)
                .p(9.0, 80.0, 0.12)
                .p(8.75, 81.4, 0.2)                        // 바위 턱 (1.4 m)
                .p(6.25, 82.4, 0.12)
                .p(5.85, 84.0, 0.22)                       // L8 (1.6 m)
                .sharp(IN_L, 84.0).sharp(IN_L, 77.0)
                .bump(IN_L, 77.0, 27.3, 71.6, 11.0, 1.3, -0.6, 8)
                .bump(IN_L, 77.0, 27.3, 71.6, 20.0, 1.1, -0.5, 8)
                .p(27.3, 71.6, 0.3));
        // 둥근 바위 (반지름 1.35, 0.35 m 묻힘 → 혹 1.0 m, 밑동 75도)
        double rockY = lineY(24.0, 73.0, 18.6, 74.3, 21.4);
        b.add(MapData.KIND_ROCK, Outline.cap(21.4, rockY - 0.35, 1.35, rockY - 0.5, 18));

        // B8: 아랫면에 바위 덩이 2개
        b.add(MapData.KIND_ROCK, new Outline()
                .p(6.1, 86.2, 0.3)                         // 혀끝 (L8 보다 2.2 m 위)
                .p(11.4, 87.35, 0.4)
                .p(14.3, 87.8, 0.15)
                .p(15.8, 87.85, 0.25)                      // 오버행 밑 굴 (깊이 0.8, 높이 1.75)
                .p(15.8, 89.6, 0.25)
                .p(15.0, 89.6, 0.2)
                .p(15.0, 90.1, 0.2)                        // 오버행 끝 (굴 바닥보다 2.25 m 위)
                .p(20.6, 91.8, 0.4)                        // 풀 비탈
                .p(21.6, 92.4, 0.12)
                .p(SUMMIT_X0, SUMMIT_TOP, 0.25)            // 정상 턱 (1.6 m)
                .sharp(IN_R, SUMMIT_TOP).sharp(IN_R, 89.0)
                .bump(IN_R, 89.0, 6.1, 85.6, 24.0, 1.4, -0.7, 8)
                .bump(IN_R, 89.0, 6.1, 85.6, 12.5, 1.0, -0.5, 8)
                .p(6.1, 85.6, 0.3));
        // 작은 둥근 바위 (반지름 0.85, 0.25 m 묻힘 → 혹 0.6 m)
        double rock2Y = lineY(6.1, 86.2, 11.4, 87.35, 9.5);
        b.add(MapData.KIND_ROCK, Outline.cap(9.5, rock2Y - 0.25, 0.85, rock2Y - 0.45, 14));
        // 절벽 벽면의 둥근 바위 덩이 (길과 떨어진 곳, 벽과 직각으로 만남)
        b.add(MapData.KIND_ROCK, new Outline().arc(IN_R, 80.5, 1.4, 2.2, 90, 270, 12));
        b.add(MapData.KIND_ROCK, new Outline().arc(IN_L, 96.5, 1.2, 1.8, -90, 90, 10));

        // ---- 장식: 빛나는 버섯, 늘어진 뿌리, 지상(풀, 가로등, 가게 간판, 울타리) ----
        b.decorOn("mushroom", 25.6, 72.9, 0.35, 0.3, 0);
        b.decorOn("mushroom", 17.4, 75.5, 0.3, 0.25, -0.6);
        b.decorOn("mushroom", 10.6, 79.6, 0.35, 0.3, 0);
        b.decorOn("mushroom", 3.0, CP3_TOP + 14.0, 0.4, 0.35, 0);
        b.decorOn("mushroom", 13.0, 87.6, 0.35, 0.3, 0);
        b.decorOn("mushroom", 30.4, CP3_TOP, 0.3, 0.25, 0);
        b.decor("plant", 20.0, 86.0, 0.7, 2.6, 0);
        b.decor("plant", 11.5, 85.1, 0.6, 2.2, 0);
        b.decor("plant", 28.0, 86.7, 0.8, 3.0, 0);
        b.decorOn("plant", 18.5, 91.2, 0.9, 0.6, 0.27);
        b.decorOn("plant", 23.4, SUMMIT_TOP, 1.2, 0.7, 0);
        b.decorOn("sign", 25.2, SUMMIT_TOP, 1.4, 2.2, 0);
        b.decorOn("plant", 29.6, SUMMIT_TOP, 1.0, 0.6, 0);
        b.decorOn("fence", 31.6, SUMMIT_TOP, 3.4, 1.0, 0);
        b.decorOn("lamp", 33.4, SUMMIT_TOP, 0.4, 4.4, 0);
    }

    // =====================================================================
    // 의도한 오르는 길 (검증팀 등반 봇용)
    // =====================================================================

    /** 한 걸음을 어떻게 가는지 */
    public enum Move {
        /** 시작 자리 */
        START,
        /** 완만한 비탈·평지·0.8 m 이하 혹을 망치로 밀며 지나가기 (망치 걸 곳 없음) */
        WALK,
        /** 40도 안팎 가파른 비탈을 망치로 짚어 밀어 오르기 (망치 걸 곳 없음) */
        CLIMB,
        /** 높은 턱(0.9~2.6 m) 윗면 모서리에 망치를 걸어 몸을 끌어올리기 */
        HOOK,
        /** 틈 건너편 모서리에 망치를 걸어 건너가기 */
        GAP
    }

    /**
     * 오르는 길 한 걸음.
     *
     * @param index      0 부터 순서
     * @param section    구간 1~4
     * @param name       설명 (한국어)
     * @param move       가는 방법
     * @param x          이 걸음을 마친 뒤 서 있는 몸 기준점 x
     * @param y          이 걸음을 마친 뒤 서 있는 몸 기준점 y (= 지면 + {@link #STAND})
     * @param hookX      HOOK·GAP 일 때 망치 머리를 걸 곳 x (지형 윗면 바로 위). 없으면 NaN
     * @param hookY      망치 머리를 걸 곳 y (지형 윗면 + 0.12). 없으면 NaN
     * @param dir        앞 걸음에서 이 걸음으로 가는 방향 (+1 오른쪽, -1 왼쪽)
     * @param checkpoint 이 걸음이 체크포인트 자리면 그 번호(1~3, 4 = 정상), 아니면 0
     */
    public record RouteStep(int index, int section, String name, Move move, double x, double y,
                            double hookX, double hookY, int dir, int checkpoint) {
        /** 망치 걸 곳이 있는지 */
        public boolean hasHook() {
            return !Double.isNaN(hookX);
        }

        /** 서 있는 지면 높이 */
        public double groundY() {
            return y - STAND;
        }
    }

    /**
     * 의도한 오르는 길 (아래 → 위). 서 있는 자리와 망치 걸 곳은 지형에서 실제 윗면 높이를 찾아 넣는다.
     * 앞 걸음 자리에서 망치 걸 곳까지 거리는 망치 최대 길이(2.55 m)보다 짧다 (테스트가 확인).
     */
    public static List<RouteStep> route() {
        RouteBuilder r = new RouteBuilder(create().terrain());

        // ---- ① 무너진 무대 밑 ----
        r.section(1);
        r.start("바닥에서 출발", 5.5, FLOOR_TOP);
        r.walk("잔해 둔덕 넘기", 13.2, FLOOR_TOP);
        r.hook("떨어진 무대 뚜껑 오르기", 15.2, 3.3, 14.25, 3.3);
        r.walk("콘크리트 비탈 오르기", 28.2, 4.6);
        r.hook("L1 턱 오르기", 29.9, 6.2, 29.55, 6.2);
        r.hook("쓰러진 무대판 혀끝에 걸기", 28.0, 8.65, 28.6, 8.5);
        r.walk("부서진 판 턱 밑까지", 26.0, 9.15);
        r.hook("부서진 판 턱", 24.6, 10.3, 25.0, 10.25);
        r.walk("떨어진 조명 넘기", 18.6, 11.4);
        r.walk("쓰러진 기둥 넘기", 13.4, 12.35);
        r.walk("기울어진 판 비탈", 9.0, 13.68);
        r.walk("L2 턱 밑까지", 6.8, 13.9);
        r.hook("L2 턱 오르기", 5.2, 15.6, 5.45, 15.6);
        r.hook("무대 바닥 혀끝에 걸기", 7.0, 17.95, 6.5, 17.86);
        r.walk("말린 커튼 넘기", 13.8, 19.1);
        r.hook("무대 앞 턱", 15.3, 20.48, 14.95, 20.44);
        r.walk("무대 단 넘기", 21.4, 21.1);
        r.walk("모래주머니 넘기", 26.7, 22.28);
        r.hook("체크포인트 1 턱 오르기", 28.4, CP1_TOP, 28.0, CP1_TOP);
        r.checkpoint("체크포인트 1: 무너진 무대", 1, 30.8, CP1_TOP);

        // ---- ② 지하 창고 ----
        r.section(2);
        r.walk("턱 끝으로", 28.2, CP1_TOP);
        r.hook("중이층 판 혀끝에 걸기", 26.5, 26.35, 26.9, 26.25);
        r.walk("상자 더미 밑까지", 25.3, 26.45);
        r.hook("상자 1단", 24.0, 27.82, 24.4, 27.8);
        r.walk("1단 위", 22.6, 27.95);
        r.hook("상자 2단", 21.2, 29.8, 21.6, 29.6);
        r.walk("무너진 상자 비탈", 18.3, 31.1);
        r.hook("나무 상자", 16.9, 32.6, 17.25, 32.6);
        r.walk("나무 상자 위", 14.6, 32.75);
        r.hook("상자 3단", 13.3, 34.55, 13.7, 34.45);
        r.walk("3단 위", 10.6, 35.1);
        r.hook("상자 4단", 9.4, 36.45, 9.7, 36.35);
        r.walk("L4 턱 밑까지", 6.8, 37.25);
        r.hook("L4 턱 오르기", 5.2, 39.0, 5.45, 39.0);
        r.hook("매달린 팔레트 혀끝에 걸기", 7.0, 41.27, 6.5, 41.25);
        r.walk("팔레트 끝까지", 12.2, 41.68);
        r.gap("1.4 m 틈 건너기", 14.9, 42.14, 14.4, 42.08);
        r.walk("선반 따라 오른쪽으로", 18.5, 42.68);
        r.hook("선반 위 상자 턱", 19.9, 44.18, 19.5, 44.15);
        r.walk("탁자 지나기", 26.7, 45.3);
        r.hook("체크포인트 2 턱 오르기", 28.4, CP2_TOP, 28.0, CP2_TOP);
        r.checkpoint("체크포인트 2: 지하 창고", 2, 30.8, CP2_TOP);

        // ---- ③ 환풍구·배관 ----
        r.section(3);
        r.walk("턱 끝으로", 28.2, CP2_TOP);
        r.hook("덕트 혀끝에 걸기", 26.5, 49.4, 26.9, 49.3);
        r.walk("큰 관 밑까지", 23.6, 50.15);
        r.hook("큰 관 넘기", 20.2, 51.05, 21.9, 51.8);
        r.hook("덕트 턱", 18.6, 52.95, 19.0, 52.8);
        r.climb("철망 비탈 (30도)", 14.3, 55.4);
        r.hook("철망 위 턱", 12.4, 57.0, 12.8, 56.95);
        r.walk("턱 위", 9.3, 57.45);
        r.hook("덕트 턱", 8.0, 58.9, 8.4, 58.8);
        r.walk("L6 턱 밑까지", 6.8, 59.25);
        r.hook("L6 턱 오르기", 5.2, 61.0, 5.45, 61.0);
        r.hook("철골 통로 혀끝에 걸기", 7.0, 63.27, 6.5, 63.25);
        r.walk("가로지른 관 넘기", 11.2, 63.68);
        r.climb("사다리 철골 비탈 (35도, 발판)", 16.9, 67.15);
        r.walk("밸브 상자 넘기", 26.7, 68.3);
        r.hook("체크포인트 3 턱 오르기", 28.4, CP3_TOP, 28.0, CP3_TOP);
        r.checkpoint("체크포인트 3: 환풍구", 3, 30.8, CP3_TOP);

        // ---- ④ 바위 절벽 → 지상 ----
        r.section(4);
        r.walk("턱 끝으로", 28.2, CP3_TOP);
        r.hook("바위 혀끝에 걸기", 26.5, 72.4, 26.9, 72.3);
        r.walk("둥근 바위 밑까지", 23.1, 73.25);
        r.hook("둥근 바위 넘기", 19.2, 74.2, 21.4, 74.7);
        r.climb("자갈 비탈 (40도)", 15.6, 76.95);
        r.walk("바위 턱 밑까지", 12.8, 77.55);
        r.hook("바위 턱", 11.5, 79.25, 11.85, 79.15);
        r.walk("턱 위", 9.4, 79.98);
        r.hook("바위 턱", 8.2, 81.6, 8.45, 81.45);
        r.walk("L8 턱 밑까지", 6.8, 82.2);
        r.hook("L8 턱 오르기", 5.2, 84.0, 5.45, 84.0);
        r.hook("바위 띠 혀끝에 걸기", 7.0, 86.4, 6.5, 86.25);
        r.walk("작은 둥근 바위 넘기", 14.3, 87.8);
        r.hook("오버행 넘기", 15.6, 90.3, 15.3, 90.2);
        r.walk("풀 비탈 따라 정상 턱 밑까지", 21.1, 92.15);
        r.hook("정상 턱 오르기", 22.8, SUMMIT_TOP, 22.3, SUMMIT_TOP);
        r.checkpoint("정상", GameConfig.SUMMIT_INDEX, 28.0, SUMMIT_TOP);
        return List.copyOf(r.steps);
    }

    // =====================================================================
    // 도구
    // =====================================================================

    /** (x0,y0)-(x1,y1) 직선에서 x 일 때 y */
    static double lineY(double x0, double y0, double x1, double y1, double x) {
        return y0 + (y1 - y0) * (x - x0) / (x1 - x0);
    }

    /** 점 (x, y) 가 지형 안인지 */
    static boolean inside(List<Shape> terrain, double x, double y) {
        for (Shape s : terrain) {
            if (s.contains(x, y)) return true;
        }
        return false;
    }

    /**
     * x 에서 fromY 부터 아래로 내려가며 처음 만나는 지형 윗면 높이 (정밀도 0.001 m).
     * fromY 가 지형 안이면 IllegalArgumentException, 끝까지 땅이 없으면 NaN.
     */
    static double surfaceBelow(List<Shape> terrain, double x, double fromY) {
        if (inside(terrain, x, fromY)) {
            throw new IllegalArgumentException(String.format("(%.2f, %.2f) 는 지형 안이다", x, fromY));
        }
        for (double y = fromY - 0.02; y > -0.5; y -= 0.02) {
            if (inside(terrain, x, y)) {
                double lo = y, hi = y + 0.02; // lo 는 지형 안, hi 는 밖
                for (int i = 0; i < 20; i++) {
                    double mid = (lo + hi) / 2;
                    if (inside(terrain, x, mid)) lo = mid;
                    else hi = mid;
                }
                return hi;
            }
        }
        return Double.NaN;
    }

    /** 지형·장식을 모으는 도구 */
    private static final class Builder {
        final List<Shape> terrain = new ArrayList<>();
        final List<String> kinds = new ArrayList<>();
        final List<Decor> decor = new ArrayList<>();

        void add(String kind, Outline o) {
            terrain.add(o.toPath());
            kinds.add(kind);
        }

        void decor(String kind, double x, double y, double w, double h, double angle) {
            decor.add(new Decor(kind, x, y, w, h, angle));
        }

        /** 지금까지 만든 지형 윗면(groundHint 근처) 위에 세워 놓는 장식. 밑변이 지면에 2 cm 묻힌다 */
        void decorOn(String kind, double x, double groundHint, double w, double h, double angle) {
            double g = surfaceBelow(terrain, x, groundHint + 0.6);
            decor(kind, x, g + h / 2 - 0.02, w, h, angle);
        }

        /** 피자 상자 n 개를 조금씩 비뚤게 쌓는다 (바닥 윗면 groundY) */
        void boxStack(double x, double groundY, int n) {
            for (int i = 0; i < n; i++) {
                double wobble = ((i * 37) % 7 - 3) * 0.03;
                decor("pizza_box", x + wobble, groundY + 0.06 + i * 0.12, 0.55, 0.12, wobble * 0.5);
            }
        }
    }

    /** route() 를 적는 도구: 서 있는 자리·망치 걸 곳의 y 를 지형 윗면에 맞춘다 */
    private static final class RouteBuilder {
        final List<Shape> terrain;
        final List<RouteStep> steps = new ArrayList<>();
        int section = 1;

        RouteBuilder(List<Shape> terrain) {
            this.terrain = terrain;
        }

        void section(int s) {
            section = s;
        }

        /** groundHint 근처(위로 0.8 m 까지)에서 아래로 찾은 지면 */
        double ground(double x, double groundHint) {
            double g = surfaceBelow(terrain, x, groundHint + 0.8);
            if (Double.isNaN(g) || Math.abs(g - groundHint) > 0.6) {
                throw new IllegalStateException(String.format("길 위치 (%.2f, %.2f) 근처에 땅이 없다 (찾은 높이 %.2f)",
                        x, groundHint, g));
            }
            return g;
        }

        /** 몸 상자 폭(기준점 왼쪽 0.26 ~ 오른쪽 0.16) 아래 지면 중 가장 높은 곳 (비탈에서도 상자가 안 묻히게) */
        double footGround(double x, double groundHint) {
            double g = ground(x, groundHint);
            for (double dx = GameConfig.BODY_LEFT; dx <= GameConfig.BODY_RIGHT + 1e-9; dx += 0.02) {
                g = Math.max(g, surfaceBelow(terrain, x + dx, g + 0.8));
            }
            return g;
        }

        void add(String name, Move move, double x, double groundHint, double hx, double hHint, int cp) {
            double y = footGround(x, groundHint) + STAND;
            double hy = Double.NaN;
            if (!Double.isNaN(hx)) hy = ground(hx, hHint) + 0.12;
            int dir = steps.isEmpty() ? 1 : (x >= steps.get(steps.size() - 1).x() ? 1 : -1);
            steps.add(new RouteStep(steps.size(), section, name, move, x, y, hx, hy, dir, cp));
        }

        void start(String name, double x, double g) {
            add(name, Move.START, x, g, Double.NaN, Double.NaN, 0);
        }

        void walk(String name, double x, double g) {
            add(name, Move.WALK, x, g, Double.NaN, Double.NaN, 0);
        }

        void climb(String name, double x, double g) {
            add(name, Move.CLIMB, x, g, Double.NaN, Double.NaN, 0);
        }

        void hook(String name, double x, double g, double hx, double hg) {
            add(name, Move.HOOK, x, g, hx, hg, 0);
        }

        void gap(String name, double x, double g, double hx, double hg) {
            add(name, Move.GAP, x, g, hx, hg, 0);
        }

        void checkpoint(String name, int index, double x, double g) {
            add(name, Move.WALK, x, g, Double.NaN, Double.NaN, index);
        }
    }
}
