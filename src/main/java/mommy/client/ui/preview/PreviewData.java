package mommy.client.ui.preview;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

import mommy.client.api.MapData;
import mommy.client.api.OpponentView;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;

/**
 * 미리보기·테스트용 가짜 데이터 (서버·게임플레이팀 코드 없이 화면을 확인하려고).
 * 진짜 게임 맵은 게임플레이팀이 만든다. 여기 맵은 화면 확인용 연습 맵이다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
public final class PreviewData {

    private PreviewData() {
    }

    /**
     * 연습 맵 (폭 24 m, 높이 60 m). 진짜 맵 형식 그대로: 오목한 다각형 지형 + 재질 + 장식.
     *   0~15 m  지하   : 콘크리트 바닥·계단(오목), 바위 더미, 철판 받침(ㄱ자), 무너진 나무 무대(체크포인트 1)
     *   15~29 m 창고   : 계단처럼 쌓인 상자(오목), 나무 선반, 상자 턱(체크포인트 2)
     *   29~43 m 환풍구 : ㄱ자 덕트, U자 통풍구(오목), 얼음 턱, 철판(체크포인트 3)
     *   43~60 m 바깥   : 바위 턱, 처마처럼 튀어나온 바위(오목), 정상 바위
     * 협동 장치(12주차 그림 확인용, 충돌은 가짜 게임이라 없음)
     *   gate1  지하 시작 자리 오른쪽 쇠창살 문 ← 바닥 버튼(망치)
     *   lift1  체크포인트 1 오른쪽 승강판(14 m → 19.5 m) ← 체크포인트 1 단 위 발판
     *   gate2  창고 상자 턱 사이 문 ← 왼쪽 나무 벽에 붙은 버튼
     *   bridge1 환풍구 U자 덕트 → 새 철판 턱 사이 다리 ← 덕트 위 발판
     * 맵팀의 새 장식(valve, ladder, fence)도 한 번씩 놓았다.
     */
    public static MapData map() {
        List<Shape> terrain = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        List<MapData.Decor> decor = new ArrayList<>();
        // ---- 벽·바닥 (구역마다 재질이 다름) ----
        add(terrain, kinds, MapData.KIND_CONCRETE, rect(0, 0, 24, 1));
        add(terrain, kinds, MapData.KIND_CONCRETE, rect(0, 1, 1, 15));
        add(terrain, kinds, MapData.KIND_CONCRETE, rect(23, 1, 24, 15));
        add(terrain, kinds, MapData.KIND_WOOD, rect(0, 15, 1, 29));
        add(terrain, kinds, MapData.KIND_WOOD, rect(23, 15, 24, 29));
        add(terrain, kinds, MapData.KIND_METAL, rect(0, 29, 1, 43));
        add(terrain, kinds, MapData.KIND_METAL, rect(23, 29, 24, 43));
        add(terrain, kinds, MapData.KIND_ROCK, rect(0, 43, 1, 60));
        add(terrain, kinds, MapData.KIND_ROCK, rect(23, 43, 24, 60));

        // ---- 지하 ----
        add(terrain, kinds, MapData.KIND_ROCK, poly(2, 1, 8, 1, 8, 2.1, 7.1, 2.9, 5.8, 2.5, 4.7, 3.3, 3.3, 3.0, 2.4, 2.1));
        add(terrain, kinds, MapData.KIND_CONCRETE, poly(14, 1, 22.95, 1, 22.95, 7.5, 21.2, 7.5, 21.2, 6.0, 19.4, 6.0,
                19.4, 4.5, 17.6, 4.5, 17.6, 3.0, 15.8, 3.0, 15.8, 2.0, 14, 2.0));
        add(terrain, kinds, MapData.KIND_METAL, poly(9, 6.5, 13.5, 6.5, 13.5, 6.1, 10.0, 6.1, 10.0, 5.3, 9, 5.3));
        add(terrain, kinds, MapData.KIND_ROCK, slab(2, 7.5, 9.0, 0.9, 11));
        add(terrain, kinds, MapData.KIND_METAL, poly(15, 10.6, 20, 10.6, 20, 10.2, 15, 10.2));
        add(terrain, kinds, MapData.KIND_WOOD, poly(1, 14.0, 10.5, 14.0, 10.5, 13.4, 9.9, 13.4, 9.9, 12.4, 9.3, 12.4,
                9.3, 13.4, 1, 13.4));
        decor.add(new MapData.Decor("curtain", 5.5, 15.5, 8.0, 2.6, 0));
        decor.add(new MapData.Decor("pipe", 12, 12.5, 9.0, 0.3, 0));
        decor.add(new MapData.Decor("pipe", 22.2, 10, 0.32, 8.0, 0));
        decor.add(new MapData.Decor("lamp", 13, 9.4, 0.5, 1.6, 0));
        decor.add(new MapData.Decor("chain", 16.5, 12.6, 0.12, 2.6, 0));
        decor.add(new MapData.Decor("poster", 3.2, 5.2, 0.6, 0.8, 0.05));
        decor.add(new MapData.Decor("pizza_box", 16.7, 3.17, 0.6, 0.35, 0));
        decor.add(new MapData.Decor("pizza_box", 21.0, 7.6, 0.6, 0.2, 0.25));
        decor.add(new MapData.Decor("mushroom", 6.0, 2.85, 0.6, 0.45, 0));
        decor.add(new MapData.Decor("sign", 11.5, 8.6, 1.6, 0.5, 0));
        decor.add(new MapData.Decor("cobweb", 1.5, 12.6, 1.0, 1.0, 0));

        // ---- 창고 ----
        add(terrain, kinds, MapData.KIND_BOX, poly(14, 16.5, 22.95, 16.5, 22.95, 20.5, 21, 20.5, 21, 19.2, 19, 19.2,
                19, 18.0, 16.5, 18.0, 16.5, 17.4, 14, 17.4));
        add(terrain, kinds, MapData.KIND_WOOD, poly(8, 19.5, 12.5, 19.5, 12.5, 19.15, 8, 19.15));
        add(terrain, kinds, MapData.KIND_WOOD, poly(2, 22, 8, 22, 8, 21.5, 2, 21.5));
        add(terrain, kinds, MapData.KIND_BOX, poly(11, 24.5, 17, 24.5, 17, 23.8, 11, 23.8));
        add(terrain, kinds, MapData.KIND_BOX, poly(14, 27.4, 22.95, 27.4, 22.95, 26.6, 14, 26.6));
        decor.add(new MapData.Decor("crate", 9.0, 19.85, 0.7, 0.7, 0));
        decor.add(new MapData.Decor("arcade", 4.0, 22.9, 0.8, 1.8, 0));
        decor.add(new MapData.Decor("chair", 6.6, 22.45, 0.5, 0.9, 0));
        decor.add(new MapData.Decor("table", 12.6, 25.0, 1.4, 1.0, 0));
        decor.add(new MapData.Decor("pizza_box", 15.6, 24.68, 0.6, 0.36, 0));
        decor.add(new MapData.Decor("balloon", 13.2, 26.0, 0.36, 1.6, 0));
        decor.add(new MapData.Decor("poster", 20.0, 22.6, 0.6, 0.8, -0.06));
        decor.add(new MapData.Decor("plant", 21.6, 27.8, 0.5, 0.8, 0));
        decor.add(new MapData.Decor("lamp", 9.0, 26.2, 0.5, 1.3, 0));
        decor.add(new MapData.Decor("doll_shelf", 3.0, 25.0, 0.8, 0.6, 0)); // 모르는 kind 예시
        decor.add(new MapData.Decor("sign", 18.5, 21.5, 1.5, 0.45, 0));

        // ---- 환풍구 ----
        add(terrain, kinds, MapData.KIND_METAL, poly(3, 31, 10, 31, 10, 30.4, 4, 30.4, 4, 29.5, 3, 29.5));
        add(terrain, kinds, MapData.KIND_METAL, poly(13, 33.5, 19, 33.5, 19, 33.0, 13, 33.0));
        add(terrain, kinds, MapData.KIND_METAL, poly(5, 36.5, 11, 36.5, 11, 35.0, 10.4, 35.0, 10.4, 35.9, 5.6, 35.9,
                5.6, 35.0, 5, 35.0));
        add(terrain, kinds, MapData.KIND_ICE, poly(15, 38, 20, 38, 20, 37.5, 15, 37.5));
        add(terrain, kinds, MapData.KIND_METAL, poly(1, 40.6, 9, 40.6, 9, 40.0, 1, 40.0));
        decor.add(new MapData.Decor("fan", 16, 31, 1.4, 1.4, 0));
        decor.add(new MapData.Decor("vent", 7, 33, 1.2, 0.8, 0));
        decor.add(new MapData.Decor("chain", 12, 38.5, 0.12, 3.0, 0));
        decor.add(new MapData.Decor("cable", 17.5, 41.2, 4.0, 1.0, 0));
        decor.add(new MapData.Decor("pipe", 21.5, 36, 0.3, 6.0, 0));
        decor.add(new MapData.Decor("sign", 13.5, 40.0, 1.4, 0.45, 0.04));
        decor.add(new MapData.Decor("cobweb", 22.4, 42.4, 1.0, 1.0, 0));

        // ---- 바깥 ----
        add(terrain, kinds, MapData.KIND_ROCK, slab(12, 18, 44.5, 1.0, 21));
        add(terrain, kinds, MapData.KIND_ROCK, slab(4, 9, 47.5, 0.9, 22));
        add(terrain, kinds, MapData.KIND_ROCK, poly(14, 50.5, 21, 50.5, 21, 49.2, 19.5, 48.6, 18, 49.5, 16, 49.0, 14, 49.8));
        add(terrain, kinds, MapData.KIND_ROCK, poly(3, 54, 9, 54, 10, 54.25, 12, 54.1, 20, 54, 20, 53.0, 14, 52.6, 8, 52.9, 3, 53.2));
        decor.add(new MapData.Decor("window", 2.4, 45.6, 1.0, 1.2, 0));
        decor.add(new MapData.Decor("plant", 6.0, 47.9, 0.6, 0.8, 0));
        decor.add(new MapData.Decor("mushroom", 8.2, 47.7, 0.5, 0.4, 0));
        decor.add(new MapData.Decor("lamp", 16, 46.6, 0.5, 1.4, 0));
        decor.add(new MapData.Decor("balloon", 15, 55.6, 0.4, 1.6, 0));

        // ---- 맵팀의 새 장식 ----
        decor.add(new MapData.Decor("valve", 22.2, 11.0, 0.7, 0.7, 0));
        decor.add(new MapData.Decor("ladder", 16.0, 33.78, 3.0, 0.5, 0));
        decor.add(new MapData.Decor("fence", 17.5, 54.5, 3.0, 1.0, 0));

        // ---- 협동 장치 (12주차) ----
        add(terrain, kinds, MapData.KIND_METAL, poly(15, 36.5, 17.5, 36.5, 17.5, 35.9, 15, 35.9)); // 다리 건너편 턱
        List<MapData.Device> devices = List.of(
                new MapData.Device("gate1", MapData.DEVICE_GATE, rect(13.4, 1.0, 13.7, 3.6), null),
                new MapData.Device("lift1", MapData.DEVICE_LIFT, rect(12.65, 13.75, 13.9, 14.0), rect(12.65, 19.25, 13.9, 19.5)),
                new MapData.Device("gate2", MapData.DEVICE_GATE, rect(15.0, 24.5, 15.3, 26.2), null),
                new MapData.Device("bridge1", MapData.DEVICE_BRIDGE, null, rect(11.0, 36.25, 15.0, 36.5)));
        List<MapData.Trigger> triggers = List.of(
                new MapData.Trigger("gate1", MapData.TRIGGER_BUTTON, new java.awt.geom.Rectangle2D.Double(8.2, 1.0, 0.6, 0.5)),
                new MapData.Trigger("lift1", MapData.TRIGGER_PLATE, new java.awt.geom.Rectangle2D.Double(7.6, 14.0, 1.0, 0.5)),
                new MapData.Trigger("gate2", MapData.TRIGGER_BUTTON, new java.awt.geom.Rectangle2D.Double(1.0, 23.0, 0.5, 0.6)),
                new MapData.Trigger("bridge1", MapData.TRIGGER_PLATE, new java.awt.geom.Rectangle2D.Double(6.0, 36.5, 1.2, 0.5)));
        List<MapData.HardZone> hard = List.of(new MapData.HardZone(2, new java.awt.geom.Rectangle2D.Double(1, 29, 22, 12)));

        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "무너진 무대", 5, 14.0 - GameConfig.BODY_BOTTOM),
                new MapData.Checkpoint(2, "피자 상자 더미", 18.5, 27.4 - GameConfig.BODY_BOTTOM),
                new MapData.Checkpoint(3, "환풍구", 5, 40.6 - GameConfig.BODY_BOTTOM),
                new MapData.Checkpoint(GameConfig.SUMMIT_INDEX, "정상", 11, 54.0 - GameConfig.BODY_BOTTOM));
        return new MapData(24, 60, terrain, kinds, decor, devices, triggers, hard, cps, 10, 12, 1.0 - GameConfig.BODY_BOTTOM);
    }

    private static void add(List<Shape> terrain, List<String> kinds, String kind, Shape s) {
        terrain.add(s);
        kinds.add(kind);
    }

    /** 꼭짓점 (x, y, x, y, ...) 로 닫힌 다각형 */
    private static Shape poly(double... xy) {
        Path2D p = new Path2D.Double();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i + 1 < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.closePath();
        return p;
    }

    private static Shape rect(double x0, double y0, double x1, double y1) {
        return poly(x0, y0, x1, y0, x1, y1, x0, y1);
    }

    /** 윗면이 울퉁불퉁한 바위 턱 하나 (top 이 윗면 높이, thick 만큼 아래로 두께) */
    private static Shape slab(double x0, double x1, double top, double thick, long seed) {
        Random rnd = new Random(seed);
        Path2D p = new Path2D.Double();
        p.moveTo(x0, top);
        int n = Math.max(2, (int) ((x1 - x0) / 0.8));
        for (int i = 1; i < n; i++) {
            double x = x0 + (x1 - x0) * i / n;
            p.lineTo(x, top + rnd.nextDouble() * 0.16 - 0.08);
        }
        p.lineTo(x1, top);
        p.lineTo(x1 - 0.2, top - thick * 0.6);
        for (int i = n - 1; i >= 1; i--) {
            double x = x0 + (x1 - x0) * i / n;
            p.lineTo(x, top - thick + rnd.nextDouble() * 0.4 - 0.2);
        }
        p.lineTo(x0 + 0.3, top - thick * 0.7);
        p.closePath();
        return p;
    }

    /** 로비용 방 목록 */
    public static List<RoomSummary> rooms() {
        return List.of(
                new RoomSummary(1, "허윤의 방", 1, false),
                new RoomSummary(2, "무서운 거 못 봐요", 2, false),
                new RoomSummary(3, "테스트", 2, true),
                new RoomSummary(4, "같이 하실 분", 0, false),
                new RoomSummary(5, "우리끼리만", 1, false, true)); // 비밀번호 방
    }

    /** 대기실 예: 나(1, 엄마, 준비 완료), 상대(2, 아빠, 대기 중) */
    public static RoomState room() {
        return new RoomState(1, "허윤의 방", List.of(
                new RoomState.Player(1, "허윤", Role.MOM, true),
                new RoomState.Player(2, "이성수", Role.DAD, false)));
    }

    /** 상대 캐릭터 (sample 이 부를 때마다 supplier 값) */
    public static OpponentView opponent(String nickname, Role role, Supplier<PlayerState> state) {
        return new OpponentView() {
            @Override
            public PlayerState sample() {
                return state.get();
            }

            @Override
            public String nickname() {
                return nickname;
            }

            @Override
            public Role role() {
                return role;
            }
        };
    }
}
