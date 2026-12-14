package mommy.client.game.map;

import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import mommy.client.api.MapData;
import mommy.client.api.MapData.Checkpoint;
import mommy.client.api.MapData.Decor;
import mommy.client.api.MapData.Device;
import mommy.client.api.MapData.HardZone;
import mommy.client.api.MapData.Trigger;
import mommy.common.GameConfig;

/**
 * 등반 맵 "피자가게 지하 낭떠러지" (12주차 새 판, 맵팀이 직접 설계한 좌표).
 * 인형에게 밀려 무대 밑 낭떠러지로 떨어진 엄마·아빠가 무너진 무대 밑 → 지하 창고 → 환풍구 → 바위 절벽을 지나
 * 새벽의 뒷골목(정상)까지 기어오른다. 망치 최대 길이 1.93 m(77 px)에 맞췄다.
 *
 * <pre>
 *  y(m)  너비 40 m, 높이 102 m (안쪽 x = 2 ~ 38). 왼쪽 띠 LS = x 2~9, 오른쪽 띠 RS = x 31~38
 *  92 ┃LS┃▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓ 정상(4) 해 뜨는 뒷골목 ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓┃
 *     ┃사다리 ┃문4┃══ T4 바위 띠 ════════════════════════ ↖바위 기둥(어려움)┃RS 낭떠러지
 *     ┃   ┃              ▓ M4 바위 턱 ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓      ┃
 *  70 ┃▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓ 체크(3) 바위 바닥 ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓┃RS 사다리
 *     ┃LS 낭떠러지 ↗기름 비탈(어려움)═다리3═ T3 철골 통로 ══════════════════┃
 *     ┃         ▓▓▓▓ M3 철골 ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓                        ┃
 *  48 ┃LS┃▓▓▓▓▓▓▓▓ 체크(2) 환풍구 바닥 ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓┃
 *     ┃사다리 ═══ T2 윗선반 ═════════════════════════ ↖매달린 팔레트(어려움)┃RS 낭떠러지
 *     ┃      [발판]   ▓승강판2▓ ▓ M2 선반 ▓▓▓▓▓▓▓▓▓▓▓▓▓▓                     ┃
 *  26 ┃▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓ 체크(1) 창고 바닥 ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓┃RS 사다리
 *     ┃                                       M1┃문1┃ (문 너머 갱도)       ┃
 *     ┃                             ▓▓ 무대 둔덕 ▓▓┃  ┃                      ┃
 *   4 ┃엄마 아빠 ▓▓▓▓▒트러스 토막 A~D▒(구덩이·어려움) ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓┃
 *     0                                                                40  x
 * </pre>
 *
 * <b>설계 원칙</b>
 * <ul>
 *   <li><b>방 4개를 쌓았다.</b> 구간마다 바닥(= 세이브 포인트 턱)이 방 전체를 받친다. 그래서 방 안 어디서 떨어져도
 *       그 구간 세이브 포인트 바닥(또는 그 위의 턱)에 받쳐진다. 위층 바닥은 한쪽 띠(LS 또는 RS)가 뚫려 있어서, 그 띠를 따라 올라와
 *       다음 바닥 끝에 망치를 걸어 올라선다. 뚫린 띠는 층마다 왼쪽·오른쪽을 번갈아 둔다.</li>
 *   <li><b>뚝 떨어지는 곳(어려운 곳)</b>: 아래층에서 올라오는 뚫린 띠가 그 위층에서는 "아래가 뻥 뚫린 낭떠러지"가 된다.
 *       어려운 곳(구간마다 한 묶음)은 이 낭떠러지 위에 있어서, 실수하면 받쳐 주는 턱 없이 아래층까지 떨어진다
 *       = 세이브 포인트 y − 1.5 m 아래 → 게임오버. 그 영역을 {@link HardZone} 으로 표시했다.
 *       ① 구덩이 위 부러진 트러스 토막 ② 낭떠러지 위 매달린 팔레트 ③ 낭떠러지 위 좁은 받침·기름 묻은 철판 비탈
 *       ④ 낭떠러지 위 좁은 바위 기둥.</li>
 *   <li><b>협동 장치</b>(구간마다 하나, 장치를 켜는 곳은 앞쪽·뒤쪽에 하나씩): ① 무대 셔터 문 gate1(버튼),
 *       ② 화물 승강판 lift2(발판·버튼), ③ 낭떠러지 위 접이식 다리 bridge3(발판), ④ 뒷골목 철문 gate4(버튼).
 *       누르는 곳은 장치에서 4 m 넘게 떨어져 있어 혼자서는 누른 채 지나갈 수 없다. 먼저 간 사람이 뒤쪽 것을 눌러
 *       남은 사람을 데려오므로 둘 다 끝까지 갈 수 있다(소프트락 없음, MapCoopTest 가 그래프로 확인).</li>
 *   <li><b>망치 1.93 m</b>: 망치를 거는 곳은 서는 자리 몸 기준점에서 1.65 m 안(대부분 1.2~1.6 m), 오르는 높이는 한 번에
 *       1.2~1.8 m(가장 높은 곳 2.2 m). 떠 있는 받침 사이는 0.6~1.0 m 띄웠다.</li>
 *   <li><b>망치 끼임 방지</b>: 조각끼리는 딱 붙이거나(같은 선 공유) 0.6 m 넘게 띄운다. 0.15~0.6 m 폭의 깊은 틈,
 *       0.1 m 보다 얇은 조각은 없다(장치 켜짐·꺼짐 두 경우 모두 테스트가 격자로 훑어 확인).</li>
 *   <li>원작(Getting Over It) 산의 배치·모양은 따라 하지 않았다. 방·띠·장치·좌표 모두 우리 이야기에 맞춰 새로 정했다.</li>
 * </ul>
 * 오르는 길은 {@link #route()}, 협동 순서는 {@link #coopPlan()} 이 준다. 그림 미리보기는 테스트가 build/map/*.png 로 저장한다.
 *
 * 담당: 맵팀
 */
public final class BasementCliffMap {

    // ---------------- 크기 ----------------
    /** 맵 너비 (m) */
    public static final double WIDTH = 40;
    /** 맵 높이 (m). 정상 윗면 위로 10 m 하늘 */
    public static final double HEIGHT = 102;
    /** 바깥 벽 두께. 안쪽 공간은 x = WALL ~ WIDTH - WALL */
    public static final double WALL = 2;
    /** 안쪽 공간 왼쪽·오른쪽 끝 x */
    static final double IN_L = WALL, IN_R = WIDTH - WALL;
    /** 왼쪽 띠(LS) 오른쪽 끝 x, 오른쪽 띠(RS) 왼쪽 끝 x. 층 바닥이 번갈아 이 띠를 비워 둔다 */
    public static final double LS_R = 9, RS_L = 31;

    // ---------------- 높이 (바닥 윗면) ----------------
    /** 맨 아래 시작 바닥 윗면 (= 세이브 포인트 0) */
    public static final double FLOOR_TOP = 4;
    /** 체크포인트 1~3 바닥 윗면과 정상 윗면 */
    public static final double CP1_TOP = 26, CP2_TOP = 48, CP3_TOP = 70, SUMMIT_TOP = 92;
    /** 층 바닥(슬래브) 두께 */
    static final double SLAB = 1.2;
    /** 정상 평지의 왼쪽 끝 x (정상은 여기서 오른쪽 벽까지) */
    public static final double SUMMIT_X0 = LS_R;

    // ---------------- 대개편: 잡기 구간 (처마 + 낮은 통로) ----------------
    // 아래 사람은 천장이 낮은(1.5 m) 통로 끝(F)에 서 있고, 그 위 층 바닥이 F 보다 2.6 m 앞(E)까지 처마처럼 튀어나와 있다.
    // 천장이 낮아 위로 튕겨 오를 수 없고, F 에서 E 까지 2.6 m 는 바닥이 없어(낭떠러지) 처마 끝 밖으로 나가 위층에 망치를 걸 수 없다.
    // 위 사람은 E 끝에 서서 망치를 내밀면(E, 2.6 m) 처마 아래로 F 근처까지 닿는다 → 아래 사람이 잡고(F) 끌려 나와 올라간다.
    /** 낮은 통로 천장 높이 (통로 바닥에서, m). 몸 1.24 m 가 겨우 지나간다 */
    public static final double PULL_CLEARANCE = 1.5;
    /**
     * 처마(위층 바닥) 두께 (m). 위 사람(처마 끝 안쪽 0.3 m 에 섬)이 내민 망치(2.6 m)가 처마 밑으로 들어가
     * 통로 끝에 선 아래 사람 손에 0.4 m 까지 닿는 두께 (0.8 m 면 잡는 반경 0.8 m 에 겨우 걸린다)
     */
    public static final double PULL_SLAB = 0.6;
    /** 처마가 통로 끝보다 앞으로 나온 길이 (m). 2.2 m 아래면 혼자 튕겨 나가 걸 수 있다(FlingSearch 로 확인) */
    public static final double PULL_OVERHANG = 2.6;
    /** ① 처마 끝 E = 체크포인트 2 바닥 왼쪽 끝, 통로 끝 F, 통로 바닥 높이 */
    public static final double PULL2_E = LS_R, PULL2_F = PULL2_E + PULL_OVERHANG,
            PULL2_FLOOR = CP2_TOP - PULL_SLAB - PULL_CLEARANCE;
    /** ① 들창 자리 (체크포인트 2 바닥의 구멍) */
    static final double HATCH2_X0 = 14.2, HATCH2_X1 = 16.6;
    /** ② 처마 끝 E = 바위 띠 T4 오른쪽 끝, 갱도 끝 F, 갱도 바닥 높이 (T4 두께 0.6 = 처마 두께) */
    public static final double PULL4_E = 32.6, PULL4_F = PULL4_E - PULL_OVERHANG,
            PULL4_FLOOR = 84.0 - PULL_SLAB - PULL_CLEARANCE;

    /**
     * 몸 기준점이 지면에서 떠 있는 높이 (몸 상자 아래쪽 0.9265 m 보다 살짝 크게).
     * 서 있는 자리 (x, y) = (x, 지면 + STAND).
     */
    public static final double STAND = 0.93;

    // ---------------- 협동 장치 id (프로토콜 SWITCH·DEVICE 에 그대로 쓰임) ----------------
    /** ① 무대 셔터 문 (버튼) */
    public static final String GATE1 = "gate1";
    /** ② 화물 승강판 (발판·버튼) */
    public static final String LIFT2 = "lift2";
    /** ③ 낭떠러지 위 접이식 다리 (발판) */
    public static final String BRIDGE3 = "bridge3";
    /** ④ 뒷골목 철문 (버튼) */
    public static final String GATE4 = "gate4";
    /** ② 대개편: 낮은 통로 천장의 들창 (버튼이 통로 안쪽에만 있다 → 남은 사람은 잡기로) */
    public static final String HATCH2 = "hatch2";
    /** ④ 대개편: 무너진 갱도 끝 도개교 (발판이 갱도 안쪽에만 있다 → 남은 사람은 잡기로) */
    public static final String BRIDGE4 = "bridge4";

    /** 구간 이름 (1~4) */
    static final String[] SECTION_NAMES = {"", "무너진 무대 밑", "지하 창고", "환풍구·배관", "얼음 동굴"};

    /** 버튼 영역: 받침 윗면 아래 0.05 m ~ 위 0.25 m (망치 머리 반지름 0.1 m 가 윗면에 얹히면 겹친다) */
    static final double BUTTON_BELOW = 0.05, BUTTON_ABOVE = 0.25;
    /** 발판 영역: 윗면 아래 0.05 m ~ 위 0.3 m (몸 상자 아래쪽이 윗면 바로 위) */
    static final double PLATE_BELOW = 0.05, PLATE_ABOVE = 0.3;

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
                new Checkpoint(1, "무너진 무대", 28.0, CP1_TOP + STAND),
                new Checkpoint(2, "지하 창고", 12.0, CP2_TOP + STAND),
                new Checkpoint(3, "환풍구", 28.0, CP3_TOP + STAND),
                new Checkpoint(GameConfig.SUMMIT_INDEX, "정상", 16.0, SUMMIT_TOP + STAND));
        // 엄마는 왼쪽, 아빠는 오른쪽. 둘 다 맨 아래 시작 바닥 위
        return new MapData(WIDTH, HEIGHT, b.terrain, b.kinds, b.decor, b.devices, b.triggers, b.zones, cps,
                4.5, 6.5, FLOOR_TOP + STAND);
    }

    /**
     * 몸·망치가 부딪히는 모양 전부: 지형 + 장치마다 지금 상태의 모양(켜짐이면 onShape, 꺼짐이면 offShape, null 은 없음).
     * 검증팀 봇·맵 테스트가 "이 장치를 누가 눌러 주고 있을 때"의 지형을 만들 때 쓴다.
     *
     * @param onDevices 켜져 있는 장치 id 들 (나머지는 꺼짐)
     */
    public static List<Shape> solids(MapData map, Collection<String> onDevices) {
        List<Shape> out = new ArrayList<>(map.terrain());
        for (Device d : map.devices()) {
            Shape s = onDevices.contains(d.id()) ? d.onShape() : d.offShape();
            if (s != null) out.add(s);
        }
        return out;
    }

    // ---------------------------------------------------------------------
    // 바깥 틀: 양쪽 벽 (구간마다 재질이 다르다)
    // ---------------------------------------------------------------------
    private static void frame(Builder b) {
        double[] cuts = {0, CP1_TOP, CP2_TOP, CP3_TOP, HEIGHT};
        String[] kinds = {MapData.KIND_CONCRETE, MapData.KIND_CONCRETE, MapData.KIND_METAL, MapData.KIND_ROCK};
        for (int i = 0; i < 4; i++) {
            b.add(kinds[i], Outline.box(0, cuts[i], WALL, cuts[i + 1], 0));
            b.add(kinds[i], Outline.box(IN_R, cuts[i], WIDTH, cuts[i + 1], 0));
        }
    }

    // ---------------------------------------------------------------------
    // ① 무너진 무대 밑 (시작 바닥 y 4 → 체크포인트 1, y 26). 세이브 포인트 0 = 시작 바닥
    //    시작 바닥(x 2~13.5) → [어려움] 구덩이 위 트러스 토막 A~D → 무대 둔덕(y 8.8)
    //    → 무대 단 R1·R2 → 발코니 M1 → [문1] → 문 너머 갱도(RS) 사다리 → 체크포인트 1 바닥
    // ---------------------------------------------------------------------
    private static void stageUnderside(Builder b) {
        // 맨 아래 콘크리트: 시작 바닥, 구덩이(바닥 0.6, 왼쪽에 빠져나올 계단 2.0), 무대 둔덕(8.8) — 한 덩어리
        b.add(MapData.KIND_CONCRETE, new Outline()
                .sharp(IN_L, FLOOR_TOP).p(13.5, FLOOR_TOP, 0.2)     // 구덩이 가장자리 (시작 바닥 끝)
                .p(13.5, 2.0, 0.12).p(15.0, 2.0, 0.15)              // 구덩이 안 계단 (빠져나오기용)
                .p(15.0, 0.6, 0.3).p(20.3, 0.6, 0.3)                // 구덩이 바닥
                .p(20.3, 8.8, 0.25)                                 // 무대 둔덕 왼쪽 벽 (8.2 m)
                .sharp(IN_R, 8.8).sharp(IN_R, 0).sharp(IN_L, 0));
        // 시작 바닥 위 잔해 둔덕 (높이 0.45, 밑동 직각)과 무대 잔해 상자 (높이 0.75, 걸어서 오름 — 트러스 A 에 거는 발판)
        b.add(MapData.KIND_ROCK, new Outline().arc(8.0, FLOOR_TOP, 0.9, 0.45, 0, 180, 10));
        b.add(MapData.KIND_WOOD, new Outline().sharp(10.4, FLOOR_TOP).p(10.4, 4.75, 0.12).p(11.6, 4.75, 0.12)
                .sharp(11.6, FLOOR_TOP));

        // [어려움] 구덩이 위 부러진 조명 트러스 토막 A~D (폭 1.0~1.4 m, 두께 0.4, 사이 0.8~1.1 m).
        // A 는 시작 바닥 끝 위(구덩이 가장자리 x 13.5 보다 왼쪽)라 첫 망치 걸기(잔해 상자 위에서)에서 미끄러지면 바닥에 떨어진다.
        // A 아랫면은 바닥에서 1.8 m 위: 구덩이에서 가장자리로 기어 나오는 몸(1.24 m)이 A 밑을 0.56 m 여유로 지나간다
        b.add(MapData.KIND_METAL, Outline.box(12.2, 5.8, 13.2, 6.2, 0.08));
        b.add(MapData.KIND_METAL, Outline.box(14.0, 6.6, 15.0, 7.0, 0.08));
        b.add(MapData.KIND_METAL, Outline.box(15.9, 7.2, 16.9, 7.6, 0.08));
        b.add(MapData.KIND_METAL, Outline.box(18.0, 7.8, 19.4, 8.2, 0.08));

        // 무대 단: R1 (둔덕 위 상자), R2 (떠 있는 무대판)
        b.add(MapData.KIND_WOOD, new Outline().sharp(26.4, 8.8).p(26.4, 10.6, 0.12).p(28.2, 10.6, 0.12)
                .sharp(28.2, 8.8));
        b.add(MapData.KIND_WOOD, Outline.box(24.2, 11.9, 25.8, 12.4, 0.08));

        // 발코니 M1 + 칸막이 벽 아래쪽 + 문 너머 받침 D (한 덩어리, 윗면 14.2). 칸막이 밑 x 30.2~31 은 높이 1.8 m 빠져나가는 구멍
        b.add(MapData.KIND_CONCRETE, new Outline()
                .p(26.4, 14.2, 0.1).sharp(33.0, 14.2).p(33.0, 13.6, 0.1).sharp(31.0, 13.6)
                .sharp(31.0, 10.6).sharp(30.2, 10.6).sharp(30.2, 13.6).p(26.4, 13.6, 0.1));
        // 체크포인트 1 바닥 + 칸막이 벽 위쪽 + 갱도 마지막 받침 G1 (한 덩어리)
        b.add(MapData.KIND_CONCRETE, new Outline()
                .sharp(IN_L, CP1_TOP).p(RS_L, CP1_TOP, 0.2)          // 체크포인트 1 바닥 오른쪽 끝
                .p(RS_L, 23.8, 0.05).p(32.6, 23.8, 0.1).p(32.6, 23.3, 0.1)   // G1 받침 (윗면 23.8)
                .sharp(RS_L, 23.3).sharp(RS_L, 16.8).sharp(30.2, 16.8)       // 칸막이 위쪽 (문 위)
                .sharp(30.2, CP1_TOP - SLAB).sharp(IN_L, CP1_TOP - SLAB));
        // 문 너머 갱도 사다리 (RS, 두 줄 + 벽 받침)
        b.add(MapData.KIND_WOOD, Outline.box(33.4, 15.3, 35.0, 15.8, 0.08));
        b.add(MapData.KIND_WOOD, wallLedge(35.6, 16.9, 17.4, false));
        b.add(MapData.KIND_WOOD, Outline.box(33.4, 18.5, 35.0, 19.0, 0.08));
        b.add(MapData.KIND_WOOD, wallLedge(35.6, 20.1, 20.6, false));
        b.add(MapData.KIND_WOOD, Outline.box(33.4, 21.7, 35.0, 22.2, 0.08));

        // 문1: 무대 셔터. 꺼짐 = 문간을 막은 셔터, 켜짐 = 열림
        b.device(GATE1, MapData.DEVICE_GATE, Outline.box(30.2, 14.2, RS_L, 16.8, 0).toPath(), null);
        // 앞쪽 버튼: 둔덕 위 (문에서 8 m 넘게 떨어짐). 뒤쪽 버튼: 문 너머 받침 D 위
        b.button(GATE1, 23.2, 23.9, 8.8);
        b.button(GATE1, 32.1, 32.8, 14.2);

        // 어려운 곳: 트러스 토막 위와 둔덕 왼쪽 끝 (세이브 0 = 시작 바닥 4.93 보다 위). 떨어지면 구덩이 바닥 → 게임오버
        b.zone(0, 12.0, 5.6, 21.6, 10.4);

        // ---- 장식: 찢어진 커튼, 풍선, 무대 조명, 사슬, 경고판, 금 ----
        b.decor("curtain", 4.0, 14.0, 3.0, 9.0, 0);
        b.decor("curtain", 10.5, 16.5, 2.4, 6.0, 0);
        b.decor("poster", 8.6, 8.0, 1.0, 1.4, 0.05);
        b.decorOn("chair", 3.2, FLOOR_TOP, 0.6, 0.85, 0.3);
        b.decorOn("pizza_box", 10.9, 4.75, 0.55, 0.1, 0.1);
        b.decorOn("pizza_box", 2.6, FLOOR_TOP, 0.55, 0.1, -0.2);
        b.decor("balloon", 6.2, 11.0, 0.7, 1.6, 0.1);
        b.decor("balloon", 12.0, 13.5, 0.6, 1.4, -0.15);
        b.decor("lamp", 14.0, 20.0, 0.9, 0.7, -0.6);
        b.decor("chain", 12.7, 15.5, 0.12, 18.6, 0);     // 트러스 토막을 매단 사슬 (위층 바닥에서)
        b.decor("chain", 14.5, 15.9, 0.12, 17.8, 0);
        b.decor("chain", 16.4, 16.2, 0.12, 17.2, 0);
        b.decor("chain", 18.7, 16.5, 0.12, 16.6, 0);
        b.decor("hazard", 9.6, 5.3, 0.6, 0.6, 0);          // 구덩이 앞 경고판
        b.decor("crack", 17.6, 1.4, 2.4, 0.4, 0);
        b.decor("cobweb", 3.0, 23.6, 1.6, 1.6, 0);
        b.decor("sign", 24.0, 12.6, 1.4, 0.8, 0.1);
        b.decorOn("crate", 29.2, 8.8, 0.9, 0.9, 0.06);
        b.decor("chain", 25.0, 18.6, 0.12, 12.4, 0);      // R2 를 매단 사슬
        b.decor("curtain", 28.3, 19.7, 2.6, 5.6, 0);
        b.decor("lamp", 29.6, 18.0, 0.5, 0.4, 0);
        b.decor("chain", 34.2, 23.6, 0.12, 2.6, 0);
        b.decor("chain", 34.2, 20.2, 0.12, 2.4, 0);
        b.decor("pipe", 36.9, 13.0, 0.45, 7.0, 0);
        b.decor("lamp", 32.4, 21.0, 0.5, 0.4, 0);
        b.decor("cable", 22.0, 24.2, 7.0, 0.6, 0);
    }

    // ---------------------------------------------------------------------
    // ② 지하 창고 (체크포인트 1, y 26 → 체크포인트 2, y 48). 세이브 포인트 1
    //    체크포인트 1 → 나무 상자 C1 → [승강판2] → 선반 M2 → [어려움] 낭떠러지(RS) 위 매달린 팔레트 P1~P5
    //    → 윗선반 T2 (왼쪽으로 22 m) → LS 팔레트 사다리 → 체크포인트 2 바닥
    // ---------------------------------------------------------------------
    private static void storeroom(Builder b) {
        // 체크포인트 2 바닥 (환풍구 층 바닥, x 9 ~ 38). 대개편: 두께 0.6 (아래 낮은 통로의 천장), 들창 자리(x 14.2 ~ 16.6)를 비운 두 조각.
        // 왼쪽 끝 x 9 는 낮은 통로 끝(F, x 11.6)보다 2.6 m 앞으로 튀어나온 처마 = 잡기 구간 ①
        b.add(MapData.KIND_METAL, new Outline().p(LS_R, CP2_TOP, 0.2).sharp(HATCH2_X0, CP2_TOP)
                .sharp(HATCH2_X0, CP2_TOP - PULL_SLAB).p(LS_R, CP2_TOP - PULL_SLAB, 0.1));
        b.add(MapData.KIND_METAL, new Outline().sharp(HATCH2_X1, CP2_TOP).sharp(IN_R, CP2_TOP)
                .sharp(IN_R, CP2_TOP - PULL_SLAB).sharp(HATCH2_X1, CP2_TOP - PULL_SLAB));
        // 나무 상자 C1 (높이 1.8)
        b.add(MapData.KIND_BOX, new Outline().sharp(17.0, CP1_TOP).p(17.0, 27.8, 0.12).p(19.0, 27.8, 0.12)
                .sharp(19.0, CP1_TOP));
        // 선반 M2 (오른쪽 끝 x 31~32.6 은 낭떠러지 위)
        b.add(MapData.KIND_WOOD, Outline.box(22.4, 30.8, 32.6, 31.4, 0.1));
        // [어려움] 매달린 팔레트 (폭 1.2, 두 줄로 지그재그)
        double[][] pallets = {{33.4, 33.0}, {35.4, 34.6}, {33.4, 36.2}, {35.4, 37.8}, {33.4, 39.4}};
        for (double[] p : pallets) b.add(MapData.KIND_WOOD, Outline.box(p[0], p[1] - 0.5, p[0] + 1.2, p[1], 0.08));
        // 대개편: 윗선반 T2 (x 23.4 ~ 32.6) + 창고 계단 K1·K2 + 창고 벽(낮은 통로 바닥, 윗면 45.7, x 11.6 ~ 21.6) 한 덩어리.
        // 창고 벽 아래(x 11.6 ~ 21.6, 40.4 아래)는 막혀 있지 않지만 벽이 위를 막아서, 아래에서 처마 쪽으로 튕겨 나갈 길이 없다
        b.add(MapData.KIND_WOOD, new Outline()
                .p(PULL2_F, PULL2_FLOOR, 0.1).p(21.6, PULL2_FLOOR, 0.08)       // 낮은 통로 바닥 (왼쪽 끝 = F)
                .sharp(21.6, 44.3).p(22.5, 44.3, 0.08)                            // 계단 K2
                .sharp(22.5, 42.6).p(23.4, 42.6, 0.08)                            // 계단 K1 (윗선반에서 1.6, K2 1.7, 통로 1.6 m 씩)
                .sharp(23.4, 41.0).p(32.6, 41.0, 0.1).p(32.6, 40.4, 0.1)          // 윗선반 T2 (오른쪽 끝 = 팔레트에서 거는 곳)
                .p(PULL2_F, 40.4, 0.1));

        // 들창 hatch2: 꺼짐 = 닫힘(바닥 조각), 켜짐 = 열림. 버튼은 낮은 통로 안쪽에만 (들창에서 3.6 m) → 한 사람이 누르고 한 사람이 올라간다.
        // 위로 간 사람 쪽에는 버튼이 없다 → 남은 사람은 처마 끝(x 9)에서 위 사람이 망치를 내밀어(E) 잡아(F) 끌어올린다
        b.device(HATCH2, MapData.DEVICE_GATE, Outline.box(HATCH2_X0, CP2_TOP - PULL_SLAB, HATCH2_X1, CP2_TOP, 0).toPath(), null);
        b.button(HATCH2, 20.2, 20.9, PULL2_FLOOR);

        // 승강판2: 꺼짐 = 바닥에 내려앉은 판, 켜짐 = 상자 C1 옆 2.8 m 위 (그걸 밟아야 선반 M2 에 망치가 닿음)
        b.device(LIFT2, MapData.DEVICE_LIFT, Outline.box(19.8, CP1_TOP, 21.8, CP1_TOP + 0.4, 0.05).toPath(),
                Outline.box(19.8, 29.2, 21.8, 29.6, 0.05).toPath());
        // 앞쪽 발판: 체크포인트 1 바닥 왼쪽 (승강판에서 5.6 m). 뒤쪽 버튼: 선반 M2 위 (승강판에서 4.4 m)
        b.plate(LIFT2, 12.4, 14.2, CP1_TOP);
        b.button(LIFT2, 26.2, 26.9, 31.4);

        // 어려운 곳: M2 오른쪽 끝 ~ 팔레트 ~ T2 오른쪽 끝 (낭떠러지 RS 위)
        b.zone(1, 30.6, 31.6, IN_R, 42.4);
        // 낮은 통로 끝(F)에서 떨어지면 창고 바닥(체크포인트 1)까지 떨어진다 — 세이브 포인트 그 자리라 게임오버는 아니다

        // ---- 장식: 피자 상자, 나무 상자, 오락기, 사슬, 전구, 경고판 ----
        b.boxStack(5.0, CP1_TOP, 8);
        b.boxStack(5.7, CP1_TOP, 5);
        b.decorOn("crate", 3.4, CP1_TOP, 1.1, 1.1, 0);
        b.decorOn("arcade", 24.6, CP1_TOP, 0.9, 1.9, 0);
        b.decorOn("arcade", 25.7, CP1_TOP, 0.9, 1.9, 0);
        b.decorOn("table", 9.6, CP1_TOP, 1.6, 0.9, 0);
        b.decorOn("chair", 11.2, CP1_TOP, 0.6, 0.9, 1.35);
        b.decorOn("pizza_box", 18.0, 27.8, 0.55, 0.12, 0.05);
        b.decorOn("pizza_box", 29.0, 31.4, 0.55, 0.12, 0.2);
        b.decor("sign", 13.3, 28.4, 1.4, 0.8, 0);          // "발판을 밟아 주세요" 그림 표지 (글자는 그래픽팀)
        b.decor("chain", 20.8, 35.0, 0.12, 10.8, 0);        // 승강판을 끌어올리는 줄 (윗선반 T2 까지)
        b.decor("chain", 23.0, 36.0, 0.12, 9.6, 0);         // 선반 M2 를 매단 사슬
        b.decor("chain", 31.8, 36.0, 0.12, 9.6, 0);
        for (double[] p : pallets) {                          // 팔레트를 매단 사슬 (위층 바닥까지)
            double cx = p[0] + 0.6, top = p[1];
            b.decor("chain", cx, (top + CP2_TOP - SLAB) / 2, 0.12, CP2_TOP - SLAB - top, 0);
        }
        b.decor("hazard", 30.2, 33.6, 0.6, 0.6, 0);
        b.decor("crack", 33.0, 42.0, 2.2, 0.5, 0.2);
        b.decor("lamp", 15.0, 38.6, 0.4, 0.6, 0);
        b.decor("lamp", 27.0, 38.6, 0.4, 0.6, 0);
        b.decor("poster", 3.4, 33.0, 1.0, 1.4, 0);
        b.decor("window", 4.4, 38.2, 1.4, 0.9, 0);
        b.decorOn("pizza_box", 27.0, 41.0, 0.55, 0.12, 0.1);
        b.decorOn("crate", 30.0, 41.0, 0.8, 0.8, -0.05);
        b.decor("cobweb", 36.6, 45.8, 1.6, 1.6, 0);
        // 낮은 통로: 천장 배관, 비상등, 들창 표지, 처마 끝 경고판·끊어진 사다리(장식)
        b.decor("pipe", 16.5, 47.2, 9.0, 0.25, 0);
        b.decor("lamp", 20.6, 47.15, 0.4, 0.3, 0);
        b.decor("sign", 15.4, 46.75, 0.9, 0.5, 0);          // 들창 표지 "위로" (글자는 그래픽팀)
        b.decor("hazard", 12.4, 46.4, 0.5, 0.5, 0);         // 통로 끝 낭떠러지
        b.decor("ladder", 5.6, 44.0, 3.0, 0.6, 1.3);        // 떨어져 기울어진 사다리 (장식, 잡을 수 없음)
        b.decor("cable", 10.2, 47.1, 2.4, 0.5, 0);
        b.decor("chain", 7.2, 45.0, 0.12, 5.8, 0);          // 처마에서 늘어진 사슬 (위 사람이 망치를 내미는 자리)
    }

    // ---------------------------------------------------------------------
    // ③ 환풍구·배관 (체크포인트 2, y 48 → 체크포인트 3, y 70). 세이브 포인트 2
    //    체크포인트 2 → 덕트 상자 V1~V3 (뒤에 거대한 환풍기) → 철골 M3 (왼쪽 끝은 낭떠러지 LS 위)
    //    → [어려움] 좁은 받침 H1·벽 받침 H2·기름 묻은 철판 비탈 → 비탈 꼭대기 Wt → [다리3] → 철골 통로 T3
    //    → RS 사다리 → 체크포인트 3 바닥
    // ---------------------------------------------------------------------
    private static void ventShaft(Builder b) {
        // 체크포인트 3 바닥 + 오른쪽 끝 받침 G3 (한 덩어리, x 2 ~ 31)
        b.add(MapData.KIND_ROCK, new Outline()
                .sharp(IN_L, CP3_TOP).p(RS_L, CP3_TOP, 0.2)
                .p(RS_L, 68.1, 0.05).p(32.6, 68.1, 0.1).p(32.6, 67.6, 0.1)
                .sharp(30.2, 67.6).sharp(30.2, CP3_TOP - SLAB).sharp(IN_L, CP3_TOP - SLAB));
        // 덕트 상자 V1 (바닥 위), V2·V3 (떠 있는 덕트 토막). 대개편: 뒤에 멈춘 거대한 환풍기 그림(fan)
        // (날개 모양 받침도 해 봤지만 기운 아랫면에 망치가 걸려 서툰 손 봇이 더 떨어져서 받침은 그대로 두었다)
        b.add(MapData.KIND_METAL, new Outline().sharp(21.0, CP2_TOP).p(21.0, 49.8, 0.12).p(22.8, 49.8, 0.12)
                .sharp(22.8, CP2_TOP));
        b.add(MapData.KIND_METAL, Outline.box(23.6, 51.1, 25.2, 51.6, 0.08));
        b.add(MapData.KIND_METAL, Outline.box(21.4, 52.9, 23.0, 53.4, 0.08));
        // 철골 M3 (x 7 ~ 9 는 낭떠러지 위)
        b.add(MapData.KIND_METAL, Outline.box(7.0, 54.6, 20.8, 55.2, 0.1));
        // [어려움] 좁은 받침 H1, 벽 받침 H2
        b.add(MapData.KIND_METAL, Outline.box(4.6, 56.3, 6.2, 56.8, 0.08));
        b.add(MapData.KIND_METAL, wallLedge(3.8, 57.8, 58.3, true));
        // [어려움] 떠 있는 작은 디딤판 L(폭 0.8) → 기름 묻은 철판 비탈 (30도, 길이 3.2 m, 가운데 리벳 하나뿐) → 꼭대기 Wt.
        // 비탈에서 미끄러지면 디딤판으로, 디딤판을 지나치면 왼쪽 허공(낭떠러지)으로 떨어진다
        b.add(MapData.KIND_METAL, new Outline()
                .p(4.4, 60.1, 0.06).p(5.2, 60.1, 0.1)
                .bump(5.2, 60.1, 8.0, 61.7, 6.6, 0.16, 0.14, 4)       // 리벳 하나 (비탈 가운데 유일한 발 디딜 곳)
                .p(8.0, 61.7, 0.15).p(9.4, 61.7, 0.08).p(9.4, 61.25, 0.08)
                .p(8.04, 61.25, 0.1).p(5.40, 59.7, 0.1).p(4.4, 59.7, 0.06));
        // 철골 통로 T3 (오른쪽 끝 x 31~32.6 은 RS 위)와 그 위를 가로지르는 관 (혹 0.5 m)
        b.add(MapData.KIND_METAL, Outline.box(12.0, 61.1, 32.6, 61.7, 0.1));
        b.add(MapData.KIND_METAL, Outline.cap(22.0, 61.35, 0.65, 61.4, 12));
        // RS 사다리 (U1 → U2 벽 받침 → U3 → G3)
        b.add(MapData.KIND_METAL, Outline.box(33.2, 62.8, 34.8, 63.3, 0.08));
        b.add(MapData.KIND_METAL, wallLedge(35.4, 64.4, 64.9, false));
        b.add(MapData.KIND_METAL, Outline.box(33.2, 66.0, 34.8, 66.5, 0.08));

        // 다리3: 꺼짐 = 없음 (2.6 m 틈, 아래는 낭떠러지), 켜짐 = 비탈 꼭대기 Wt 와 통로 T3 를 잇는 철판
        b.device(BRIDGE3, MapData.DEVICE_BRIDGE, null, Outline.box(9.4, 61.3, 12.0, 61.7, 0).toPath());
        // 앞쪽 발판: 철골 M3 위 (다리에서 6 m 아래), 뒤쪽 발판: 통로 T3 위 (다리 끝에서 3 m)
        b.plate(BRIDGE3, 14.6, 16.4, 55.2);
        b.plate(BRIDGE3, 14.8, 16.6, 61.7);

        // 어려운 곳: M3 왼쪽 끝 ~ H1 ~ H2 ~ 비탈 ~ 다리 (낭떠러지 LS 위)
        b.zone(2, IN_L, 55.6, 12.4, 63.0);

        // ---- 장식: 배관, 환풍구 창살, 환풍기, 경고판, 비상등, 기름 자국 ----
        b.decor("pipe", 30.0, 57.0, 0.6, 16.0, 0);
        b.decor("pipe", 18.0, 59.2, 12.0, 0.5, 0);
        b.decor("pipe", 26.0, 52.0, 0.45, 6.0, 0);
        b.decor("pipe", 36.8, 56.0, 0.5, 14.0, 0);
        b.decor("vent", 14.0, 51.0, 1.8, 1.2, 0);
        b.decor("fan", 23.3, 52.2, 3.6, 3.6, 0);           // 대개편: 덕트 토막 뒤 거대한 환풍기
        b.decor("fan", 27.0, 65.0, 1.6, 1.6, 0);
        b.decor("fan", 17.0, 65.5, 1.6, 1.6, 0);
        b.decor("hazard", 8.0, 56.0, 0.6, 0.6, 0);          // 낭떠러지 앞 경고판
        b.decor("hazard", 13.2, 62.6, 0.6, 0.6, 0);         // 다리 앞
        b.decor("crack", 6.6, 60.85, 2.0, 0.35, Math.atan2(1.6, 2.8)); // 기름 번진 비탈
        b.decor("cable", 5.6, 63.6, 4.4, 0.6, 0);
        b.decor("lamp", 10.0, 66.5, 0.5, 0.4, 0);
        b.decor("lamp", 24.0, 66.5, 0.5, 0.4, 0);
        b.decor("sign", 33.6, 52.0, 1.2, 0.8, 0);
        b.decorOn("pizza_box", 12.8, CP2_TOP, 0.55, 0.1, 0.0);
        b.decorOn("crate", 16.0, CP2_TOP, 0.9, 0.9, 0.05);
        b.decor("chain", 5.4, 58.0, 0.12, 2.4, 0);
        b.decor("chain", 34.2, 64.7, 0.12, 2.4, 0);
        b.decor("chain", 34.2, 67.7, 0.12, 2.2, 0);
        b.decor("cobweb", 3.0, 67.6, 1.6, 1.6, 0);
    }

    // ---------------------------------------------------------------------
    // ④ 얼음 동굴 → 지상 (체크포인트 3, y 70 → 정상, y 92). 세이브 포인트 3. 대개편: 처음 보는 것들
    //    체크포인트 3 (갱도 아래 낮은 길) → 얼음 비탈(31도) → 얼음 턱 L1 → 기울어진 기둥 숲 C1~C4 (두 줄 번갈아) → 갱도 바위 턱
    //    → 무너진 갱도(낮은 통로, 천장 1.5 m) → [도개교4: 발판은 갱도 안쪽에만] → 바위 띠 T4 끝
    //    → 남은 사람은 [잡기 구간 ②] T4 끝 처마에서 끌어올림 → [문4] → LS 바위 사다리 → 정상(해 뜨는 뒷골목)
    //    동굴 왼쪽 벽 W4 가 T4 까지 막아서, 동굴 안에서는 T4 위로 올라갈 길이 갱도 끝 처마뿐이다.
    // ---------------------------------------------------------------------
    private static void rockCliff(Builder b) {
        // 정상 + 문4 위 벽 + 마지막 받침 G (한 덩어리). 정상 윗면 x 9 ~ 38 — 정상 부분은 흐름 팀 자리라 그대로 둔다
        b.add(MapData.KIND_ROCK, new Outline()
                .p(LS_R, SUMMIT_TOP, 0.2).sharp(IN_R, SUMMIT_TOP).sharp(IN_R, SUMMIT_TOP - SLAB)
                .sharp(10.4, SUMMIT_TOP - SLAB).sharp(10.4, 86.6).sharp(9.6, 86.6)  // 문4 위 벽
                .sharp(9.6, 89.8).p(7.4, 89.8, 0.1).p(7.4, 90.3, 0.1).p(LS_R, 90.3, 0.05)); // G 받침 (윗면 90.3)
        // 바위 띠 T4 (x 8 ~ 32.6, 두께 0.6 = 갱도 천장·처마). 왼쪽 끝 x 8 ~ 9.6 은 문4 너머 받침 Z0. 가운데 둥근 바위 (혹 0.5 m)
        b.add(MapData.KIND_ROCK, Outline.box(8.0, 83.4, PULL4_E, 84.0, 0.12));
        b.add(MapData.KIND_ROCK, Outline.cap(22.0, 83.65, 0.85, 83.7, 14));
        // 동굴 왼쪽 벽 W4 (T4 밑까지 막음). 바닥 쪽 2.4 m 는 뚫려 있어 왼쪽 굴(LS)로 걸어 나갈 수 있다(떨어진 사람이 돌아오는 길)
        b.add(MapData.KIND_ROCK, Outline.box(8.0, 72.4, 8.6, 83.4, 0));
        // LS 바위 사다리 (Za → 벽 받침 Zw → Zb → G)
        b.add(MapData.KIND_ROCK, Outline.box(5.4, 85.2, 7.2, 85.7, 0.1));
        b.add(MapData.KIND_ROCK, wallLedge(4.6, 86.9, 87.4, true));
        b.add(MapData.KIND_ROCK, Outline.box(5.4, 88.6, 6.8, 89.1, 0.1));

        // 무너진 갱도 바닥 (윗면 81.9, x 19 ~ 30 = F) + 그 아래 바위 덩어리 (밑면 73.1) + 왼쪽 벽의 턱 (윗면 80.8, x 17.85 ~ 19).
        // 밑은 체크포인트 3 의 낮은 길(높이 3.1 m)
        b.add(MapData.KIND_ROCK, new Outline()
                .p(19.0, PULL4_FLOOR, 0.08).p(PULL4_F, PULL4_FLOOR, 0.1)
                .p(PULL4_F, 73.1, 0.12).p(19.0, 73.1, 0.12)
                .sharp(19.0, 80.2).p(17.85, 80.2, 0.08).p(17.85, 80.8, 0.08).sharp(19.0, 80.8));
        // [새] 얼음 비탈 (31도, 길이 4.2 m, 발 디딜 얼음 혹 둘) + 얼음 턱 L1 (윗면 72.2, x 12.8 ~ 14.8) + 왼쪽 계단
        b.add(MapData.KIND_ICE, new Outline()
                .sharp(18.4, CP3_TOP)
                .bump(18.4, CP3_TOP, 16.6, 71.1, 17.6, 0.13, 0.12, 4)
                .bump(16.6, 71.1, 14.8, 72.2, 15.6, 0.13, 0.12, 4)
                .p(14.8, 72.2, 0.12).p(12.8, 72.2, 0.08)
                // 왼쪽은 0.7 m 계단 둘 (턱 왼쪽 바닥으로 떨어져도 걸어서 다시 올라온다)
                .sharp(12.8, 71.5).p(12.1, 71.5, 0.08).sharp(12.1, 70.8).p(11.4, 70.8, 0.08).sharp(11.4, CP3_TOP));
        // [새] 기울어진 기둥 숲: 부러진 바위 기둥 머리 4개 (두께 0.3~0.35, 오른쪽으로 0.15 m 기울어짐. 기둥 몸통은 뒤 장식 "pillar").
        // 두 줄(x 14.95 ~ 16.1, 16.65 ~ 17.95)을 1.3~1.7 m 씩 번갈아 오른다. 같은 줄 위아래는 3.4 m 띄워, 머리에 서서 옆 기둥으로 오를 때
        // 위 기둥에 몸이 걸리지 않는다. 마지막은 갱도 바위 왼쪽 벽의 턱(porch)으로
        double[][] cols = {{14.95, 74.4}, {16.8, 75.7}, {14.95, 77.4}, {16.65, 79.1}};
        for (double[] c : cols) b.add(MapData.KIND_ROCK, pillarCap(c[0], c[1], c[1] < 75 ? 0.3 : 0.35));

        // 도개교4: 꺼짐 = 없음 (갱도 끝 F 밖은 낭떠러지), 켜짐 = F 에서 오른쪽으로 4.6 m 내려온 다리 (처마 끝 E 밖 2 m 까지)
        b.device(BRIDGE4, MapData.DEVICE_BRIDGE, null, Outline.box(PULL4_F, PULL4_FLOOR - 0.4, PULL4_F + 4.6, PULL4_FLOOR, 0).toPath());
        // 발판은 갱도 안쪽에만 (다리에서 3.8 m): 한 사람이 올라서 있고 한 사람이 건너간다. 건너간 쪽에는 발판이 없다
        b.plate(BRIDGE4, 24.4, 26.2, PULL4_FLOOR);

        // 문4: 뒷골목 철문. 꺼짐 = 바위 띠 위 문간을 막은 철문, 켜짐 = 열림
        b.device(GATE4, MapData.DEVICE_GATE, Outline.box(9.6, 84.0, 10.4, 86.6, 0).toPath(), null);
        // 앞쪽 버튼: 바위 띠 T4 위 (문에서 4 m), 뒤쪽 버튼: 문 너머 받침 Z0 위
        b.button(GATE4, 14.4, 15.1, 84.0);
        b.button(GATE4, 8.2, 8.8, 84.0);

        // 어려운 곳: 갱도 끝 2.2 m ~ 도개교 ~ T4 오른쪽 끝 (낭떠러지 RS 위). 떨어지면 환풍구 사다리까지 → 체크포인트 3 아래 → 게임오버
        b.zone(3, PULL4_F - 2.2, PULL4_FLOOR - 0.2, IN_R, 85.4);

        // ---- 장식: 고드름·얼음 금, 빛나는 버섯, 늘어진 뿌리, 갱도 버팀목, 경고판, 지상(풀, 가로등, 가게 간판, 울타리) ----
        b.decorOn("mushroom", 25.6, CP3_TOP, 0.35, 0.3, 0);
        b.decorOn("mushroom", 6.0, CP3_TOP, 0.4, 0.35, 0);
        b.decorOn("mushroom", 13.3, 72.6, 0.3, 0.25, 0);
        b.decor("crack", 16.3, 71.2, 2.0, 0.4, Math.atan2(2.6, 4.4));   // 얼음 비탈 금
        for (double[] c : cols) {                                        // 기울어진 기둥 몸통 (머리 밑에서 바닥까지, 장식)
            double h = c[1] - 0.35 - CP3_TOP;
            b.decor("pillar", c[0] + PILLAR_CAP_W / 2 - h * 0.06, CP3_TOP + h / 2, 0.7, h, -0.12);
        }
        b.decor("icicle", 12.0, 83.1, 2.2, 0.6, 0);                     // 바위 띠 밑 고드름
        b.decor("icicle", 16.0, 83.15, 1.6, 0.5, 0);
        b.decor("icicle", 13.8, 71.95, 1.4, 0.4, 0);                     // 얼음 턱 밑
        b.decor("icicle", 35.4, 83.1, 1.8, 0.6, 0);                     // T4 끝 너머 (낭떠러지 위)
        b.decor("chain", 16.4, 82.2, 0.12, 2.4, 0);
        b.decor("plant", 10.2, 80.6, 0.6, 2.2, 0);                       // 늘어진 뿌리
        b.decor("plant", 17.0, 77.6, 0.7, 2.6, 0);
        b.decor("cable", 24.0, 83.15, 9.0, 0.4, 0);                     // 갱도 천장 전선
        b.decor("lamp", 21.5, 83.1, 0.4, 0.3, 0);
        b.decor("lamp", 27.8, 83.1, 0.4, 0.3, 0);
        b.decor("sign", 25.3, 82.75, 0.9, 0.5, 0);                      // 발판 표지 "밟아"
        b.decor("hazard", 29.4, 82.4, 0.5, 0.5, 0);                     // 갱도 끝 낭떠러지
        b.decor("chain", 33.0, 86.5, 0.12, 9.0, 0);                     // 도개교를 끌어올리는 사슬
        b.decor("crack", 34.0, 80.6, 1.0, 1.4, 0.3);
        b.decor("cable", 34.6, 88.0, 5.0, 0.6, 0);
        b.decor("sign", 12.6, 85.2, 1.2, 0.8, 0);           // 철문 표지
        b.decor("plant", 4.0, 84.6, 0.6, 2.4, 0);
        b.decorOn("mushroom", 18.0, 84.0, 0.35, 0.3, 0);
        b.decorOn("mushroom", 6.3, 85.7, 0.3, 0.25, 0);
        b.decorOn("plant", 20.0, SUMMIT_TOP, 1.2, 0.7, 0);
        b.decorOn("sign", 24.0, SUMMIT_TOP, 1.4, 2.2, 0);   // 가게 간판 (글자 없음)
        b.decorOn("plant", 28.6, SUMMIT_TOP, 1.0, 0.6, 0);
        b.decorOn("fence", 32.6, SUMMIT_TOP, 3.4, 1.0, 0);
        b.decorOn("lamp", 36.4, SUMMIT_TOP, 0.4, 4.4, 0);
        b.decorOn("pizza_box", 13.0, SUMMIT_TOP, 0.55, 0.1, 0.1);
    }

    /** 부러진 기둥 머리: 윗면 (x0 ~ x0 + 1.15, top) 평평, 두께 t, 아래가 왼쪽으로 0.15 m (기둥이 오른쪽으로 기운 모양) */
    private static Outline pillarCap(double x0, double top, double t) {
        return new Outline().p(x0, top, 0.06).p(x0 + PILLAR_CAP_W, top, 0.06)
                .p(x0 + PILLAR_CAP_W - 0.15, top - t, 0.06).p(x0 - 0.15, top - t, 0.06);
    }

    /** 기둥 머리 폭 (m) */
    private static final double PILLAR_CAP_W = 1.15;

    /** 벽에 붙은 받침 (left = 왼쪽 벽 x 2 에서 x 까지, 아니면 x 에서 오른쪽 벽 x 38 까지). 벽 쪽 모서리는 뾰족 */
    private static Outline wallLedge(double x, double bottom, double top, boolean left) {
        if (left) {
            return new Outline().sharp(IN_L, bottom).p(x, bottom, 0.08).p(x, top, 0.08).sharp(IN_L, top);
        }
        return new Outline().p(x, top, 0.08).p(x, bottom, 0.08).sharp(IN_R, bottom).sharp(IN_R, top);
    }

    /** 떠 있는 좁은 바위 기둥 (윗면 가운데가 0.06 m 높은 완만한 둥근 꼭대기, 두께 0.5) */
    private static Outline spire(double x0, double x1, double top) {
        double cx = (x0 + x1) / 2;
        return new Outline().p(x0, top - 0.5, 0.1).p(x1, top - 0.5, 0.1).p(x1, top - 0.06, 0.08)
                .sharp(cx, top).p(x0, top - 0.06, 0.08);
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
        /** 30~40도 가파른 비탈을 망치로 짚어 밀어 오르기 (망치 걸 곳 없음) */
        CLIMB,
        /** 대개편: 천장이 낮은(1.5 m) 통로를 망치로 바닥을 밀며 기어가기 (망치 걸 곳 없음, 튕겨 오를 수 없음) */
        CRAWL,
        /** 높은 턱(0.9~2.2 m) 윗면 모서리에 망치를 걸어 몸을 끌어올리기 */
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
     * @param device     이 걸음을 하는 동안 켜져 있어야 하는 협동 장치 id (상대가 눌러 줌, {@link #coopPlan()}). 없으면 null
     * @param hard       이 걸음을 마친 자리가 어려운 곳(HardZone) 안인지 (실수하면 세이브 포인트 아래로 떨어짐)
     */
    public record RouteStep(int index, int section, String name, Move move, double x, double y,
                            double hookX, double hookY, int dir, int checkpoint, String device, boolean hard) {
        /** 망치 걸 곳이 있는지 */
        public boolean hasHook() {
            return !Double.isNaN(hookX);
        }

        /** 서 있는 지면 높이 */
        public double groundY() {
            return y - STAND;
        }

        /** 상대가 장치를 눌러 줘야 하는 걸음인지 */
        public boolean needsDevice() {
            return device != null;
        }
    }

    /**
     * 의도한 오르는 길 (아래 → 위, 한 사람이 가는 길). 서 있는 자리와 망치 걸 곳은 지형에서 실제 윗면 높이를 찾아 넣는다.
     * 장치 걸음(device != null)은 그 장치를 켠 지형(켜짐 모양)에서 높이를 찾는다.
     * 앞 걸음 자리에서 망치 걸 곳까지 거리는 1.65 m 이하다 (망치 최대 1.93 m, 테스트가 확인).
     */
    public static List<RouteStep> route() {
        MapData map = create();
        RouteBuilder r = new RouteBuilder(map);

        // ---- ① 무너진 무대 밑 ----
        r.section(1);
        r.start("시작 바닥에서 출발", 5.5, FLOOR_TOP);
        r.walk("잔해 둔덕 넘어 무대 잔해 상자 위로", 11.4, 4.75);
        r.hook("트러스 토막 A", 13.0, 6.2, 12.45, 6.2);
        r.hook("트러스 토막 B", 14.8, 7.0, 14.25, 7.0);
        r.hook("트러스 토막 C", 16.7, 7.6, 16.15, 7.6);
        r.hook("트러스 토막 D", 19.2, 8.2, 18.25, 8.2);
        r.hook("무대 둔덕 오르기", 21.2, 8.8, 20.55, 8.8);
        r.walk("무대 단 R1 앞까지", 26.0, 8.8);
        r.hook("무대 단 R1", 26.75, 10.6, 26.65, 10.6);
        r.hook("떠 있는 무대판 R2", 25.5, 12.4, 25.55, 12.4);
        r.hook("발코니 M1", 26.9, 14.2, 26.65, 14.2);
        r.walk("셔터 문 앞까지", 29.8, 14.2);
        r.device(GATE1).walk("열린 셔터 문 지나기", 32.6, 14.2);
        r.hook("갱도 받침 1", 34.8, 15.8, 33.65, 15.8);
        r.hook("갱도 벽 받침 1", 35.9, 17.4, 35.85, 17.4);
        r.hook("갱도 받침 2", 34.8, 19.0, 34.75, 19.0);
        r.hook("갱도 벽 받침 2", 35.9, 20.6, 35.85, 20.6);
        r.hook("갱도 받침 3", 33.7, 22.2, 34.75, 22.2);
        r.hook("갱도 마지막 받침 G1", 31.3, 23.8, 32.35, 23.8);
        r.hook("체크포인트 1 바닥 오르기", 30.2, CP1_TOP, 30.7, CP1_TOP);
        r.checkpoint("체크포인트 1: 무너진 무대", 1, 28.0, CP1_TOP);

        // ---- ② 지하 창고 ----
        r.section(2);
        r.walk("나무 상자 C1 옆까지", 19.4, CP1_TOP);
        r.hook("나무 상자 C1", 18.8, 27.8, 18.75, 27.8);
        r.device(LIFT2).hook("올라온 승강판", 21.6, 29.6, 20.05, 29.6);
        r.device(LIFT2).hook("선반 M2", 23.0, 31.4, 22.65, 31.4);
        r.walk("선반 끝 낭떠러지 앞까지", 32.35, 31.4);
        r.hook("매달린 팔레트 1", 34.4, 33.0, 33.65, 33.0);
        r.hook("매달린 팔레트 2", 35.7, 34.6, 35.65, 34.6);
        r.hook("매달린 팔레트 3", 34.4, 36.2, 34.35, 36.2);
        r.hook("매달린 팔레트 4", 35.7, 37.8, 35.65, 37.8);
        r.hook("매달린 팔레트 5", 33.7, 39.4, 34.35, 39.4);
        r.hook("윗선반 T2", 32.0, 41.0, 32.35, 41.0);
        r.walk("윗선반 따라 창고 계단 앞까지", 24.2, 41.0);
        r.hook("창고 계단 K1", 22.95, 42.6, 23.15, 42.6);
        r.hook("창고 계단 K2", 22.05, 44.3, 22.25, 44.3);
        r.hook("낮은 통로 입구", 21.0, PULL2_FLOOR, 21.35, PULL2_FLOOR);
        r.crawl("낮은 통로 기어가기 (들창 아래까지)", 14.7, PULL2_FLOOR);
        r.device(HATCH2).hook("열린 들창으로 올라가기", 13.4, CP2_TOP, 14.05, CP2_TOP);
        r.checkpoint("체크포인트 2: 지하 창고", 2, 12.0, CP2_TOP);

        // ---- ③ 환풍구·배관 ----
        r.section(3);
        r.walk("덕트 상자 V1 앞까지", 20.6, CP2_TOP);
        r.hook("덕트 상자 V1", 22.6, 49.8, 21.25, 49.8);
        r.hook("덕트 토막 V2", 23.9, 51.6, 23.85, 51.6);
        r.hook("덕트 토막 V3", 21.7, 53.4, 22.75, 53.4);
        r.hook("철골 M3", 20.0, 55.2, 20.55, 55.2);
        r.walk("철골 가운데까지", 14.0, 55.2);
        r.walk("철골 왼쪽 끝 낭떠러지 앞까지", 7.3, 55.2);
        r.hook("좁은 받침 H1", 4.9, 56.8, 5.95, 56.8);
        r.hook("벽 받침 H2", 3.6, 58.3, 3.55, 58.3);
        r.hook("작은 디딤판 L", 4.85, 60.1, 4.65, 60.1);
        r.climb("기름 비탈 오르기 (30도)", 8.4, 61.7);
        r.device(BRIDGE3).walk("접이식 다리 건너기", 12.6, 61.7);
        r.walk("철골 통로 따라 관 앞까지", 20.6, 61.7);
        r.walk("가로지른 관 넘기", 23.6, 61.7);
        r.walk("철골 통로 오른쪽 끝까지", 32.1, 61.7);
        r.hook("RS 받침 U1", 34.6, 63.3, 33.45, 63.3);
        r.hook("RS 벽 받침 U2", 35.7, 64.9, 35.65, 64.9);
        r.hook("RS 받침 U3", 33.5, 66.5, 34.55, 66.5);
        r.hook("마지막 받침 G3", 31.3, 68.1, 32.35, 68.1);
        r.hook("체크포인트 3 바닥 오르기", 30.2, CP3_TOP, 30.7, CP3_TOP);
        r.checkpoint("체크포인트 3: 환풍구", 3, 28.0, CP3_TOP);

        // ---- ④ 얼음 동굴 → 지상 ----
        r.section(4);
        r.walk("갱도 아래 낮은 길 따라 왼쪽으로", 18.7, CP3_TOP);
        r.climb("얼음 비탈 오르기 (31도)", 14.5, 72.2);
        r.hook("기울어진 기둥 1", 15.75, 74.4, 15.2, 74.4);
        r.hook("기울어진 기둥 2", 17.1, 75.7, 17.0, 75.7);
        r.hook("기울어진 기둥 3", 15.6, 77.4, 15.8, 77.4);
        r.hook("기울어진 기둥 4", 17.1, 79.1, 16.9, 79.1);
        r.hook("갱도 바위 턱", 18.5, 80.8, 18.1, 80.8);
        r.hook("무너진 갱도 입구", 19.6, PULL4_FLOOR, 19.3, PULL4_FLOOR);
        r.crawl("갱도 기어가기 (갱도 끝 앞까지)", 29.2, PULL4_FLOOR);
        r.device(BRIDGE4).crawl("내려온 도개교로 나가기", 33.4, PULL4_FLOOR);
        r.device(BRIDGE4).hook("바위 띠 T4 끝 오르기", 32.0, 84.0, 32.45, 84.0);
        r.walk("바위 띠 따라 둥근 바위 앞까지", 23.4, 84.0);
        r.walk("둥근 바위 넘기", 20.4, 84.0);
        r.walk("바위 띠 따라 버튼 옆까지", 15.8, 84.0);
        r.walk("바위 띠 따라 철문 앞까지", 10.8, 84.0);
        r.device(GATE4).walk("열린 철문 지나기", 8.3, 84.0);
        r.hook("바위 사다리 Za", 5.7, 85.7, 6.95, 85.7);
        r.hook("벽 받침 Zw", 4.4, 87.4, 4.35, 87.4);
        r.hook("바위 사다리 Zb", 6.6, 89.1, 5.65, 89.1);
        r.hook("마지막 받침 G", 8.5, 90.3, 7.65, 90.3);
        r.hook("정상 오르기", 10.2, SUMMIT_TOP, 9.3, SUMMIT_TOP);
        r.checkpoint("정상", GameConfig.SUMMIT_INDEX, 16.0, SUMMIT_TOP);
        return List.copyOf(r.steps);
    }

    // =====================================================================
    // 대개편: 반드시 잡기로만 넘는 곳
    // =====================================================================

    /**
     * 잡기 구간 하나 (처마 + 낮은 통로). 먼저 간 사람(위)이 처마 끝 E 에 서서 망치를 내밀고(E 키, 2.6 m),
     * 통로 끝 F 에 선 아래 사람이 잡으면(F 키) 위 사람이 끌어 처마 밖으로 빼낸 뒤 위층에 내려놓는다.
     *
     * @param section   구간 1~4
     * @param name      이름 (한국어)
     * @param deviceId  먼저 가는 사람을 보내는 장치. 누르는 곳은 아래(통로) 쪽에만 있다
     * @param edgeX     처마 끝 E (위층 바닥의 끝 x)
     * @param topY      위층 윗면 높이
     * @param floorEndX 통로 끝 F (아래 사람이 서는 바닥의 끝 x)
     * @param floorY    통로 바닥 윗면 높이 (천장은 PULL_CLEARANCE 위)
     * @param dir       F 에서 E 로 가는 방향 (-1 왼쪽, +1 오른쪽) = 처마가 튀어나온 쪽
     */
    public record PullSpot(int section, String name, String deviceId, double edgeX, double topY, double floorEndX,
                           double floorY, int dir) {
        /** 아래 사람이 서는 자리 x (통로 끝에서 안쪽 0.05 m, 몸 기준점) */
        public double lowerX() {
            return floorEndX - dir * 0.05;
        }

        /** 아래 사람 몸 기준점 y */
        public double lowerY() {
            return floorY + STAND;
        }

        /** 위 사람이 서는 자리 x (처마 끝에서 안쪽 0.3 m. 더 끝에 서면 둥근 모서리에서 미끄러진다) */
        public double helperX() {
            return edgeX - dir * 0.3;
        }

        /** 위 사람 몸 기준점 y */
        public double helperY() {
            return topY + STAND;
        }

        /** 끌어올린 뒤 내려놓을 자리 x (처마 끝에서 안쪽 1.2 m) */
        public double landX() {
            return edgeX - dir * 1.2;
        }

        /** 통로 천장(처마 밑면) 높이 */
        public double ceilingY() {
            return floorY + PULL_CLEARANCE;
        }
    }

    /** 반드시 잡기로만 넘는 곳들 (아래 → 위). docs/map.md 의 "잡기 구간" 과 같다 */
    public static List<PullSpot> pullSpots() {
        return List.of(
                new PullSpot(2, "창고 처마 (들창 통로 끝)", HATCH2, PULL2_E, CP2_TOP, PULL2_F, PULL2_FLOOR, -1),
                new PullSpot(4, "바위 띠 처마 (도개교 갱도 끝)", BRIDGE4, PULL4_E, 84.0, PULL4_F, PULL4_FLOOR, +1));
    }

    // =====================================================================
    // 협동 순서
    // =====================================================================

    /**
     * 장치 하나를 두 사람이 쓰는 순서.
     *
     * @param section    구간 1~4
     * @param deviceId   장치 id
     * @param deviceKind DEVICE_GATE / DEVICE_LIFT / DEVICE_BRIDGE
     * @param name       장치 이름 (한국어)
     * @param steps      route() 에서 이 장치가 켜져 있어야 하는 걸음 번호들
     * @param order      순서 (먼저 가는 사람 = "앞사람", 남는 사람 = "뒷사람". 엄마·아빠 누구든 된다)
     */
    public record CoopPlan(int section, String deviceId, String deviceKind, String name, List<Integer> steps,
                           List<String> order) {
    }

    /** 구간마다 협동 장치를 쓰는 순서 (docs/map.md 5절과 같은 내용) */
    public static List<CoopPlan> coopPlan() {
        List<RouteStep> route = route();
        return List.of(
                new CoopPlan(1, GATE1, MapData.DEVICE_GATE, "무대 셔터 문", stepsOf(route, GATE1), List.of(
                        "앞사람: 발코니 M1 의 셔터 앞까지 오른다",
                        "뒷사람: 무대 둔덕 왼쪽(x 23.5)의 버튼을 망치로 누르고 있는다 → 셔터가 열린다",
                        "앞사람: 셔터를 지나 받침 D 에 선다",
                        "앞사람: 받침 D 의 버튼(x 32.4)을 망치로 누르고 있는다",
                        "뒷사람: 무대 단을 올라 열린 셔터를 지난다 (떨어지면 둔덕으로, 처음부터 다시)")),
                new CoopPlan(2, LIFT2, MapData.DEVICE_LIFT, "화물 승강판", stepsOf(route, LIFT2), List.of(
                        "뒷사람: 체크포인트 1 바닥 왼쪽(x 13.3)의 발판에 올라선다 → 승강판이 2.8 m 위로 올라온다",
                        "앞사람: 나무 상자 C1 → 올라온 승강판 → 선반 M2 로 오른다 (발판에서 내려오면 승강판이 내려가 떨어진다)",
                        "앞사람: 선반 M2 의 버튼(x 26.5)을 망치로 누르고 있는다",
                        "뒷사람: 같은 길로 선반 M2 까지 오른다",
                        "둘 다: 낭떠러지 위 매달린 팔레트(어려운 곳)로")),
                new CoopPlan(2, HATCH2, MapData.DEVICE_GATE, "낮은 통로 들창 (잡기 구간 ①)", stepsOf(route, HATCH2), List.of(
                        "둘 다: 창고 계단을 올라 낮은 통로(천장 1.5 m)로 기어 들어간다",
                        "뒷사람: 통로 안쪽 버튼(x 20.5)을 망치로 누르고 있는다 → 천장 들창(x 14.2 ~ 16.6)이 열린다",
                        "앞사람: 들창 밑으로 기어가 체크포인트 2 바닥으로 올라간다. 위에는 버튼이 없어 들창을 다시 열어 줄 수 없다",
                        "뒷사람: 통로 끝(F, x 11.6)까지 기어간다. 위층 바닥이 2.6 m 앞으로 튀어나온 처마라 혼자서는 못 오른다",
                        "앞사람: 처마 끝 안쪽(x 9.3)에 서서 E 로 망치를 내밀어 처마 밑으로 넣는다 → 뒷사람이 손이 닿으면 F 로 잡는다",
                        "앞사람: 마우스로 망치를 처마 밖으로 빼고, 위로 들고, 바닥 안쪽으로 옮긴다 → 뒷사람 F(또는 앞사람 E)로 놓기")),
                new CoopPlan(3, BRIDGE3, MapData.DEVICE_BRIDGE, "접이식 다리", stepsOf(route, BRIDGE3), List.of(
                        "뒷사람: 철골 M3 가운데(x 15.5)의 발판에 올라서 있는다 → 비탈 꼭대기와 통로 T3 사이에 다리가 펼쳐진다",
                        "앞사람: 낭떠러지 위 받침·기름 비탈(어려운 곳)을 올라 다리를 건넌다 (건너는 중에 발판에서 내리면 낭떠러지로)",
                        "앞사람: 통로 T3 의 발판(x 15.7)에 올라서 있는다",
                        "뒷사람: 같은 어려운 길을 올라 다리를 건넌다")),
                new CoopPlan(4, BRIDGE4, MapData.DEVICE_BRIDGE, "갱도 도개교 (잡기 구간 ②)", stepsOf(route, BRIDGE4), List.of(
                        "둘 다: 얼음 비탈·기울어진 기둥을 올라 무너진 갱도(천장 1.5 m)로 기어 들어간다",
                        "뒷사람: 갱도 안쪽 발판(x 25.3)에 올라서 있는다 → 갱도 끝(F, x 30)에서 도개교가 내려온다",
                        "앞사람: 갱도 끝을 지나 다리 끝(x 33.4)까지 나가 바위 띠 T4 끝에 망치를 걸어 올라간다. 위에는 발판이 없다",
                        "뒷사람: 발판에서 내려(다리가 걷힘) 갱도 끝까지 기어간다. T4 가 2.6 m 앞으로 나온 처마라 혼자서는 못 오른다",
                        "앞사람: T4 끝 안쪽(x 32.3)에 서서 E 로 망치를 처마 밑으로 → 뒷사람 F 로 잡기 → 끌어 빼내 T4 위로",
                        "둘 다: 바위 띠를 따라 철문으로")),
                new CoopPlan(4, GATE4, MapData.DEVICE_GATE, "뒷골목 철문", stepsOf(route, GATE4), List.of(
                        "앞사람: 바위 띠 T4 의 철문 앞까지 간다",
                        "뒷사람: 바위 띠 T4 의 버튼(x 14.8)을 망치로 누르고 있는다 → 철문이 열린다",
                        "앞사람: 철문을 지나 받침 Z0 에 선다",
                        "앞사람: 받침 Z0 의 버튼(x 8.5)을 망치로 누르고 있는다",
                        "뒷사람: 열린 철문을 지난다 → 둘이 바위 사다리를 올라 정상으로")));
    }

    private static List<Integer> stepsOf(List<RouteStep> route, String device) {
        List<Integer> out = new ArrayList<>();
        for (RouteStep s : route) {
            if (device.equals(s.device())) out.add(s.index());
        }
        return List.copyOf(out);
    }

    // =====================================================================
    // 도구
    // =====================================================================

    /** (x0,y0)-(x1,y1) 직선에서 x 일 때 y */
    static double lineY(double x0, double y0, double x1, double y1, double x) {
        return y0 + (y1 - y0) * (x - x0) / (x1 - x0);
    }

    /** 점 (x, y) 가 모양들 안인지 */
    static boolean inside(List<Shape> shapes, double x, double y) {
        for (Shape s : shapes) {
            if (s.contains(x, y)) return true;
        }
        return false;
    }

    /**
     * x 에서 fromY 부터 아래로 내려가며 처음 만나는 윗면 높이 (정밀도 0.001 m).
     * fromY 가 지형 안이면 IllegalArgumentException, 끝까지 땅이 없으면 NaN.
     */
    static double surfaceBelow(List<Shape> shapes, double x, double fromY) {
        if (inside(shapes, x, fromY)) {
            throw new IllegalArgumentException(String.format("(%.2f, %.2f) 는 지형 안이다", x, fromY));
        }
        for (double y = fromY - 0.02; y > -0.5; y -= 0.02) {
            if (inside(shapes, x, y)) {
                double lo = y, hi = y + 0.02; // lo 는 지형 안, hi 는 밖
                for (int i = 0; i < 20; i++) {
                    double mid = (lo + hi) / 2;
                    if (inside(shapes, x, mid)) lo = mid;
                    else hi = mid;
                }
                return hi;
            }
        }
        return Double.NaN;
    }

    /** 지형·장식·장치를 모으는 도구 */
    private static final class Builder {
        final List<Shape> terrain = new ArrayList<>();
        final List<String> kinds = new ArrayList<>();
        final List<Decor> decor = new ArrayList<>();
        final List<Device> devices = new ArrayList<>();
        final List<Trigger> triggers = new ArrayList<>();
        final List<HardZone> zones = new ArrayList<>();

        void add(String kind, Outline o) {
            terrain.add(o.toPath());
            kinds.add(kind);
        }

        void device(String id, String kind, Shape off, Shape on) {
            devices.add(new Device(id, kind, off, on));
        }

        /** 받침 윗면(top) 위 x0 ~ x1 에 망치로 누르는 버튼 */
        void button(String deviceId, double x0, double x1, double top) {
            triggers.add(new Trigger(deviceId, MapData.TRIGGER_BUTTON,
                    new Rectangle2D.Double(x0, top - BUTTON_BELOW, x1 - x0, BUTTON_BELOW + BUTTON_ABOVE)));
        }

        /** 받침 윗면(top) 위 x0 ~ x1 에 올라서는 발판 */
        void plate(String deviceId, double x0, double x1, double top) {
            triggers.add(new Trigger(deviceId, MapData.TRIGGER_PLATE,
                    new Rectangle2D.Double(x0, top - PLATE_BELOW, x1 - x0, PLATE_BELOW + PLATE_ABOVE)));
        }

        /** 어려운 구간 (몸 기준점이 들어가는 영역) */
        void zone(int savePoint, double x0, double y0, double x1, double y1) {
            zones.add(new HardZone(savePoint, new Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0)));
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

    /** route() 를 적는 도구: 서 있는 자리·망치 걸 곳의 y 를 지형 윗면에 맞춘다 (경쟁 맵들도 씀) */
    public static final class RouteBuilder {
        final MapData map;
        final List<RouteStep> steps = new ArrayList<>();
        int section = 1;
        /** 다음 걸음 하나에만 쓰는 장치 id */
        String nextDevice;

        /** 지금까지 적은 걸음 */
        public List<RouteStep> steps() {
            return List.copyOf(steps);
        }

        /** 틈 건너편 모서리에 망치를 걸어 건너가기 */
        public void gap(String name, double x, double g, double hx, double hg) {
            add(name, Move.GAP, x, g, hx, hg, 0);
        }

        public RouteBuilder(MapData map) {
            this.map = map;
        }

        public void section(int s) {
            section = s;
        }

        /** 다음 걸음은 이 장치가 켜진 채로 간다 */
        public RouteBuilder device(String id) {
            nextDevice = id;
            return this;
        }

        List<Shape> shapes(String device) {
            return solids(map, device == null ? List.of() : List.of(device));
        }

        /** groundHint 근처(위로 0.8 m 까지)에서 아래로 찾은 지면 */
        double ground(List<Shape> sh, double x, double groundHint) {
            double g = surfaceBelow(sh, x, groundHint + 0.8);
            if (Double.isNaN(g) || Math.abs(g - groundHint) > 0.6) {
                throw new IllegalStateException(String.format("길 위치 (%.2f, %.2f) 근처에 땅이 없다 (찾은 높이 %.2f)",
                        x, groundHint, g));
            }
            return g;
        }

        /** 몸 상자 폭(기준점 왼쪽 0.26 ~ 오른쪽 0.16) 아래 지면 중 가장 높은 곳 (비탈에서도 상자가 안 묻히게) */
        double footGround(List<Shape> sh, double x, double groundHint) {
            double g = ground(sh, x, groundHint);
            for (double dx = GameConfig.BODY_LEFT; dx <= GameConfig.BODY_RIGHT + 1e-9; dx += 0.02) {
                g = Math.max(g, surfaceBelow(sh, x + dx, g + 0.8));
            }
            return g;
        }

        void add(String name, Move move, double x, double groundHint, double hx, double hHint, int cp) {
            String dev = nextDevice;
            nextDevice = null;
            List<Shape> sh = shapes(dev);
            double y = footGround(sh, x, groundHint) + STAND;
            double hy = Double.NaN;
            if (!Double.isNaN(hx)) hy = ground(sh, hx, hHint) + 0.12;
            int dir = steps.isEmpty() ? 1 : (x >= steps.get(steps.size() - 1).x() ? 1 : -1);
            boolean hard = false;
            for (HardZone z : map.hardZones()) hard |= z.area().contains(x, y);
            steps.add(new RouteStep(steps.size(), section, name, move, x, y, hx, hy, dir, cp, dev, hard));
        }

        public void start(String name, double x, double g) {
            add(name, Move.START, x, g, Double.NaN, Double.NaN, 0);
        }

        public void walk(String name, double x, double g) {
            add(name, Move.WALK, x, g, Double.NaN, Double.NaN, 0);
        }

        public void climb(String name, double x, double g) {
            add(name, Move.CLIMB, x, g, Double.NaN, Double.NaN, 0);
        }

        public void crawl(String name, double x, double g) {
            add(name, Move.CRAWL, x, g, Double.NaN, Double.NaN, 0);
        }

        public void hook(String name, double x, double g, double hx, double hg) {
            add(name, Move.HOOK, x, g, hx, hg, 0);
        }

        public void checkpoint(String name, int index, double x, double g) {
            add(name, Move.WALK, x, g, Double.NaN, Double.NaN, index);
        }
    }
}
