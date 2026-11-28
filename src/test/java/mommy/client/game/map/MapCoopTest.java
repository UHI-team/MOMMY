package mommy.client.game.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.CoopPlan;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;

/**
 * 협동 장치·버튼·발판·어려운 곳 검사와 소프트락 검사.
 *
 * <h3>소프트락 검사 (그래프)</h3>
 * 맵을 "서 있을 수 있는 곳 묶음"(구역) 19 개로 나누고, 구역 사이를 잇는 길을 적는다.
 * <ul>
 *   <li>오르기·떨어지기 길: 혼자 갈 수 있다. 떨어지기는 언제든 할 수 있다(뛰어내리기). 어려운 곳 낭떠러지로 떨어지면
 *       게임오버 → 둘 다 세이브 포인트로 (둘이 같은 세이브 구역에 서는 상태로 간다).</li>
 *   <li>대개편 잡기 길: <b>다른 사람이 위 구역에 서 있어야</b> 지나갈 수 있다(위 사람이 망치를 내밀어 끌어올림).
 *       잡기 구간의 장치(들창·도개교)는 누르는 곳이 아래 구역에만 있어서, 먼저 간 사람은 다시 켜 줄 수 없다
 *       → 남은 사람은 잡기 길로만 올라간다. 잡기 길을 빼면 둘이 정상에 갈 수 없다(pullIsRequired).</li>
 *   <li>장치 길: 그 장치의 버튼·발판이 있는 구역에 <b>다른 사람</b>이 서 있어야 지나갈 수 있다(누르는 사람은 지나갈 수 없다).
 *       누르는 곳은 장치마다 앞쪽(아직 안 지난 쪽)·뒤쪽(지난 쪽)에 하나씩 있다.</li>
 * </ul>
 * 두 사람 상태 (엄마 구역, 아빠 구역) 를 모두 너비 우선으로 훑어서, 시작에서 갈 수 있는 모든 상태에서
 * "둘 다 정상" 에 갈 수 있는지 본다(= 어떤 순서로 움직여도 서로 막혀 영영 못 가는 상태가 없다).
 * 구역 상자는 실제 맵 좌표이고, 버튼·발판이 그 구역에 정말 있는지, 길의 걸음이 구역을 순서대로 지나는지도 확인한다.
 *
 * 담당: 맵팀
 */
class MapCoopTest {

    private static MapData map;
    private static List<RouteStep> route;

    // =====================================================================
    // 구역 그래프 (맵 좌표: 그 구역에 선 몸 기준점이 들어가는 상자)
    // =====================================================================

    /** 구역 하나. save = 세이브 포인트 번호(그 바닥이면), 아니면 -1 */
    record Region(String id, String name, int section, int save, Rectangle2D box) {
    }

    /**
     * 길 하나. device 가 있으면 다른 사람이 그 장치를 눌러 줘야 지나간다. hardFall = 어려운 곳 낭떠러지.
     * pull = 대개편 잡기 길: 다른 사람이 to 구역에 서서 끌어올려 줘야 지나간다
     */
    record Link(String from, String to, String device, boolean hardFall, boolean pull) {
        Link(String from, String to, String device, boolean hardFall) {
            this(from, to, device, hardFall, false);
        }
    }

    static final Map<String, Region> REGIONS = new LinkedHashMap<>();
    static final List<Link> LINKS = new ArrayList<>();
    /** 장치 id → 누르는 곳이 있는 구역들 */
    static final Map<String, List<String>> PRESS = new HashMap<>();

    private static void region(String id, String name, int section, int save, double x0, double y0, double x1,
                               double y1) {
        REGIONS.put(id, new Region(id, name, section, save, new Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0)));
    }

    private static void climb(String from, String to) {
        LINKS.add(new Link(from, to, null, false));
    }

    private static void fall(String from, String... to) {
        for (String t : to) LINKS.add(new Link(from, t, null, false));
    }

    private static void hardFall(String from, String... to) {
        for (String t : to) LINKS.add(new Link(from, t, null, true));
    }

    /** 장치를 지나는 길 (양쪽으로) */
    private static void device(String a, String b, String id) {
        LINKS.add(new Link(a, b, id, false));
        LINKS.add(new Link(b, a, id, false));
    }

    /** 대개편: 잡기 길 (아래 → 위, 위에 다른 사람이 있어야) */
    private static void pull(String from, String to) {
        LINKS.add(new Link(from, to, null, false, true));
    }

    static {
        // ① 무너진 무대 밑
        region("S0", "시작 바닥·구덩이", 1, 0, 2, 0, 20.3, 6);
        region("B0", "무대 둔덕", 1, -1, 20.3, 9, 30.2, 13.6);
        region("M0", "발코니 M1", 1, -1, 26.4, 14.5, 30.2, 16);
        region("D0", "셔터 너머 갱도 사다리", 1, -1, 31, 14.5, 38, 25.5);
        region("F0", "갱도 바닥", 1, -1, 31, 9, 38, 10.5);
        // ② 지하 창고
        region("S1", "체크포인트 1 바닥", 2, 1, 2, 26.5, 31, 27.5);
        region("M1", "선반 M2", 2, -1, 22.4, 31.6, 32.6, 33);
        region("T1", "윗선반 T2·창고 계단", 2, -1, 21.6, 41.5, 32.6, 45.6);
        region("U1", "낮은 통로 (들창·처마 밑)", 2, -1, 11.4, 46.5, 21.6, 47.2);
        // ③ 환풍구
        region("S2", "체크포인트 2 바닥", 3, 2, 9, 48.5, 38, 49.5);
        region("M2", "철골 M3", 3, -1, 7, 55.8, 20.8, 57);
        region("W2", "기름 비탈 꼭대기", 3, -1, 7.5, 62.3, 9.4, 63.5);
        region("T2", "철골 통로 T3·RS 사다리", 3, -1, 12.0, 62.3, 38, 69.5);
        // ④ 얼음 동굴
        region("S3", "체크포인트 3 바닥 (갱도 아래 낮은 길)", 4, 3, 2, 70.5, 31, 71.5);
        region("I3", "얼음 턱·기울어진 기둥·갱도 바위 턱", 4, -1, 12.8, 72.6, 19.0, 82.2);
        region("U3", "무너진 갱도 (도개교·처마 밑)", 4, -1, 19.0, 82.5, 30.1, 83.3);
        region("T3", "바위 띠 T4 (철문 앞)", 4, -1, 10.4, 84.6, 32.6, 86);
        region("Z3", "철문 너머 바위 사다리", 4, -1, 2, 84.6, 9.6, 91.5);
        region("S4", "정상", 5, 4, 9, 92.5, 38, 93.5);

        // 오르기 (혼자). 어려운 곳을 지나는 길도 혼자 갈 수 있다
        climb("S0", "B0");   // [어려움] 트러스 토막
        climb("B0", "M0");
        climb("F0", "B0");   // 칸막이 밑 구멍으로 걸어 나오기
        climb("D0", "S1");
        climb("M1", "T1");   // [어려움] 매달린 팔레트
        climb("T1", "U1");   // 창고 계단 → 낮은 통로
        climb("S2", "M2");
        climb("M2", "W2");   // [어려움] 좁은 받침·기름 비탈
        climb("T2", "S3");
        climb("S3", "I3");   // 얼음 비탈·기울어진 기둥
        climb("I3", "U3");   // 갱도 바위 턱 → 무너진 갱도
        climb("Z3", "S4");
        // 장치 (다른 사람이 눌러 줘야 함). 잡기 구간 장치(들창·도개교)는 누르는 곳이 아래(통로) 쪽에만 있다
        device("M0", "D0", BasementCliffMap.GATE1);
        device("S1", "M1", BasementCliffMap.LIFT2);
        device("U1", "S2", BasementCliffMap.HATCH2);
        device("W2", "T2", BasementCliffMap.BRIDGE3);
        device("U3", "T3", BasementCliffMap.BRIDGE4);
        device("T3", "Z3", BasementCliffMap.GATE4);
        // 대개편 잡기: 위 사람이 처마 끝에서 망치를 내밀어 끌어올림
        pull("U1", "S2");
        pull("U3", "T3");
        // 떨어지기·뛰어내리기 (언제든)
        fall("B0", "S0");
        fall("M0", "B0");
        fall("D0", "F0");
        fall("S1", "D0", "F0");              // 바닥 오른쪽 끝에서 RS 로 뛰어내리기 (세이브 위 장난)
        fall("M1", "S1");
        fall("T1", "M1", "S1");
        fall("U1", "T1", "S1");              // 통로에서 창고로 내려가기, 통로 끝(F)에서 LS 로 (창고 바닥까지)
        fall("S2", "S1");                    // 바닥 왼쪽 끝(처마)에서 LS 로
        fall("M2", "S2");
        fall("W2", "M2");
        fall("T2", "M2", "S2");
        fall("S3", "T2", "S2");              // 바닥 오른쪽 끝에서 RS 로
        fall("I3", "S3");
        fall("U3", "I3");                    // 갱도 왼쪽 끝에서 동굴로
        fall("Z3", "S3");                    // 바위 사다리에서 LS 굴로 (W4 밑 길로 걸어 나옴)
        fall("S4", "Z3", "S3");              // 정상 왼쪽 끝에서 LS 로
        // 어려운 곳 낭떠러지 (게임오버로 처리되기 전, 몸이 실제로 떨어지는 곳)
        hardFall("S0", "S0");
        hardFall("M1", "D0", "F0");
        hardFall("T1", "D0", "F0");
        hardFall("M2", "T1", "S1");
        hardFall("W2", "T1", "S1");
        hardFall("U3", "T2", "S2");          // 갱도 끝(F)·도개교에서 RS 낭떠러지로
        hardFall("T3", "T2", "S2");          // T4 오른쪽 끝(처마)에서 RS 로
        // 누르는 곳: 앞쪽, 뒤쪽 (잡기 구간 장치는 앞쪽 하나뿐)
        PRESS.put(BasementCliffMap.GATE1, List.of("B0", "D0"));
        PRESS.put(BasementCliffMap.LIFT2, List.of("S1", "M1"));
        PRESS.put(BasementCliffMap.HATCH2, List.of("U1"));
        PRESS.put(BasementCliffMap.BRIDGE3, List.of("M2", "T2"));
        PRESS.put(BasementCliffMap.BRIDGE4, List.of("U3"));
        PRESS.put(BasementCliffMap.GATE4, List.of("T3", "Z3"));
    }

    @BeforeAll
    static void build() {
        map = BasementCliffMap.create();
        route = BasementCliffMap.route();
    }

    // =====================================================================
    // 장치·버튼·발판·어려운 곳 모양
    // =====================================================================

    @Test
    void devicesHaveValidIdsKindsAndShapes() {
        Set<String> ids = new HashSet<>();
        Set<String> kinds = Set.of(MapData.DEVICE_GATE, MapData.DEVICE_LIFT, MapData.DEVICE_BRIDGE);
        for (MapData.Device d : map.devices()) {
            assertTrue(d.id() != null && d.id().matches("[A-Za-z0-9]+"), "장치 id 는 영문·숫자: " + d.id());
            assertTrue(ids.add(d.id()), "장치 id 중복: " + d.id());
            assertTrue(kinds.contains(d.kind()), d.id() + ": 모르는 종류 " + d.kind());
            assertTrue(d.offShape() != null || d.onShape() != null, d.id() + ": 모양이 하나는 있어야 한다");
            switch (d.kind()) {
                case MapData.DEVICE_GATE -> assertTrue(d.offShape() != null && d.onShape() == null,
                        d.id() + ": 문은 꺼짐 = 막힘, 켜짐 = 열림(null)");
                case MapData.DEVICE_BRIDGE -> assertTrue(d.offShape() == null && d.onShape() != null,
                        d.id() + ": 다리는 꺼짐 = 없음(null), 켜짐 = 판");
                default -> assertTrue(d.offShape() != null && d.onShape() != null, d.id() + ": 승강판은 두 위치");
            }
            for (Shape s : new Shape[] {d.offShape(), d.onShape()}) {
                if (s == null) continue;
                List<double[]> v = BasementCliffMapTest.vertices(s);
                assertTrue(v.size() >= 3, d.id() + ": 꼭짓점 3개 이상");
                Rectangle2D b = s.getBounds2D();
                assertTrue(b.getMinX() >= 0 && b.getMaxX() <= map.width() && b.getMinY() >= 0
                        && b.getMaxY() <= map.height(), d.id() + ": 맵 안");
                assertTrue(b.getWidth() >= 0.3 && b.getHeight() >= 0.3, d.id() + ": 0.3 m 보다 얇지 않다 " + b);
            }
        }
        assertEquals(6, map.devices().size(), "구간마다 장치 하나 + 잡기 구간 장치 둘");
        assertEquals(Set.of(BasementCliffMap.GATE1, BasementCliffMap.LIFT2, BasementCliffMap.HATCH2, BasementCliffMap.BRIDGE3,
                BasementCliffMap.BRIDGE4, BasementCliffMap.GATE4), ids);
    }

    @Test
    void liftCarriesNobody() {
        // 승강판은 순간이동이라 사람을 실어 나르지 않는다: 아래 판 위에 선 몸 상자가 위 판과 겹치지 않고,
        // 위 판 위에 선 몸이 아래 판과 겹치지 않는다 (켜지고 꺼질 때 몸이 판 속에 끼지 않음)
        for (MapData.Device d : map.devices()) {
            if (!MapData.DEVICE_LIFT.equals(d.kind())) continue;
            Rectangle2D off = d.offShape().getBounds2D(), on = d.onShape().getBounds2D();
            double body = GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM;
            assertTrue(on.getMinY() - off.getMaxY() > body + 0.3, d.id() + ": 아래 판에 선 사람 머리 위로 위 판이 떠야 한다");
        }
    }

    @Test
    void triggersArePressableAndLinked() {
        Map<String, Integer> count = new HashMap<>();
        List<Shape> solid = BasementCliffMap.solids(map, List.of());
        for (MapData.Trigger t : map.triggers()) {
            assertNotNull(map.device(t.deviceId()), "없는 장치를 켜는 누르는 곳: " + t.deviceId());
            count.merge(t.deviceId(), 1, Integer::sum);
            Rectangle2D a = t.area();
            assertTrue(a.getMinX() >= 0 && a.getMaxX() <= map.width() && a.getMinY() >= 0
                    && a.getMaxY() <= map.height(), "누르는 곳이 맵 안: " + t);
            // 영역 바로 밑(가운데)에 받침 윗면이 있다
            double top = BasementCliffMap.surfaceBelow(solid, a.getCenterX(), a.getMaxY());
            assertTrue(top >= a.getMinY() && top <= a.getMinY() + 0.1, "누르는 곳 밑에 받침 윗면: " + t + " 윗면 " + top);
            if (MapData.TRIGGER_BUTTON.equals(t.kind())) {
                // 망치 머리(반지름 0.1)가 윗면에 얹히면 겹친다: 윗면 위로 0.2 m 넘게 덮는다 (팀장 안내: 0.1 m 이상)
                assertTrue(a.getMaxY() - top >= 0.2, "버튼이 윗면 위를 충분히 덮는다: " + t);
                assertTrue(a.getWidth() >= 0.5, "버튼 폭 0.5 m 이상: " + t);
                double hx = a.getCenterX(), hy = top + GameConfig.HAMMER_HEAD_RADIUS + 0.01;
                double hr = GameConfig.HAMMER_HEAD_RADIUS;
                assertTrue(a.intersects(hx - hr, hy - hr, 2 * hr, 2 * hr), "윗면에 얹은 망치 머리가 버튼과 겹친다: " + t);
            } else {
                assertEquals(MapData.TRIGGER_PLATE, t.kind());
                assertTrue(a.getWidth() >= 1.0, "발판 폭 1 m 이상: " + t);
                double bx = a.getCenterX(), by = top + BasementCliffMap.STAND;
                assertTrue(BasementCliffMapTest.bodyFree(solid, bx, by), "발판 위에 설 수 있다: " + t);
                assertTrue(a.intersects(bx + GameConfig.BODY_LEFT, by + GameConfig.BODY_BOTTOM,
                        GameConfig.BODY_RIGHT - GameConfig.BODY_LEFT, GameConfig.BODY_TOP - GameConfig.BODY_BOTTOM),
                        "발판 위에 선 몸 상자가 발판과 겹친다: " + t);
            }
        }
        for (MapData.Device d : map.devices()) {
            int need = PRESS.get(d.id()).size(); // 잡기 구간 장치는 앞쪽 하나뿐(일부러), 나머지는 앞·뒤 둘
            assertTrue(count.getOrDefault(d.id(), 0) >= need, d.id() + ": 누르는 곳 " + need + "개 이상");
            if (need == 1) {
                assertEquals(1, count.get(d.id()), d.id() + ": 잡기 구간 장치는 누르는 곳이 아래 하나뿐");
            }
        }
    }

    @Test
    void nearTriggersAreTooFarToHoldWhilePassing() {
        // 앞쪽(아직 안 지난 쪽) 누르는 곳은 장치에서 3.5 m 넘게 떨어져 있다:
        // 몸(0.42 m)과 망치(1.93 m)로 누른 채 장치를 지나갈 수 없다 = 혼자서는 못 지나간다
        for (MapData.Device d : map.devices()) {
            Rectangle2D dev = (d.offShape() != null ? d.offShape() : d.onShape()).getBounds2D();
            if (d.onShape() != null) dev = dev.createUnion(d.onShape().getBounds2D());
            String near = PRESS.get(d.id()).get(0);
            boolean found = false;
            for (MapData.Trigger t : map.triggers()) {
                if (!t.deviceId().equals(d.id()) || !inRegion(t, near)) continue;
                found = true;
                double gap = rectGap(dev, t.area());
                assertTrue(gap >= 3.5, String.format("%s: 앞쪽 누르는 곳이 %.2f m 로 가깝다", d.id(), gap));
            }
            assertTrue(found, d.id() + ": 앞쪽 구역 " + near + " 에 누르는 곳이 있다");
        }
    }

    @Test
    void hardZonesAreValid() {
        assertEquals(4, map.hardZones().size(), "구간마다 어려운 곳 하나");
        for (MapData.HardZone z : map.hardZones()) {
            Rectangle2D a = z.area();
            assertTrue(z.savePoint() >= 0 && z.savePoint() < GameConfig.SUMMIT_INDEX, "세이브 포인트 번호 " + z);
            assertTrue(a.getMinX() >= 0 && a.getMaxX() <= map.width() && a.getMinY() >= 0
                    && a.getMaxY() <= map.height(), "맵 안: " + z);
            double save = map.savePointY(z.savePoint());
            // 팀장 안내: 세이브 포인트에 선 몸 기준점 y 보다 위에서 시작 (세이브 포인트 위 장난은 게임오버가 아님)
            assertTrue(a.getMinY() > save + 0.3, "세이브 포인트 위에서 시작: " + z + " (세이브 y " + save + ")");
            // 다음 세이브 포인트보다 아래
            assertTrue(a.getMaxY() < map.savePointY(z.savePoint() + 1), "다음 세이브 포인트 아래: " + z);
            // 스폰·체크포인트 자리는 들어 있지 않다
            for (MapData.Checkpoint c : map.checkpoints()) assertFalse(a.contains(c.x(), c.y()), "체크포인트 " + c);
            assertFalse(a.contains(map.momSpawnX(), map.spawnY()) || a.contains(map.dadSpawnX(), map.spawnY()));
        }
        for (int sp = 0; sp < GameConfig.SUMMIT_INDEX; sp++) {
            final int k = sp;
            assertEquals(1, map.hardZones().stream().filter(z -> z.savePoint() == k).count(), "세이브 " + sp);
        }
    }

    @Test
    void routeDeviceStepsMatchCoopPlan() {
        List<CoopPlan> plan = BasementCliffMap.coopPlan();
        assertEquals(6, plan.size());
        for (int i = 0; i < plan.size(); i++) {
            CoopPlan p = plan.get(i);
            assertTrue(i == 0 || plan.get(i - 1).section() <= p.section(), "구간 순서");
            assertNotNull(map.device(p.deviceId()), p.deviceId());
            assertEquals(map.device(p.deviceId()).kind(), p.deviceKind());
            assertFalse(p.steps().isEmpty(), p.deviceId() + ": 장치를 쓰는 걸음");
            assertTrue(p.order().size() >= 4, p.deviceId() + ": 순서 설명");
            for (int idx : p.steps()) {
                RouteStep s = route.get(idx);
                assertEquals(p.deviceId(), s.device());
                assertEquals(p.section(), s.section(), "장치 걸음은 그 구간 안");
            }
        }
        long devSteps = route.stream().filter(RouteStep::needsDevice).count();
        assertEquals(devSteps, plan.stream().mapToInt(p -> p.steps().size()).sum(), "모든 장치 걸음이 순서표에 있다");
        for (int sec = 1; sec <= 4; sec++) {
            final int k = sec;
            assertTrue(route.stream().anyMatch(s -> s.section() == k && s.needsDevice()), "구간 " + sec + " 장치 걸음");
            assertTrue(route.stream().anyMatch(s -> s.section() == k && s.hard()), "구간 " + sec + " 어려운 걸음");
        }
    }

    @Test
    void deviceStepsAreImpossibleWithoutTheDevice() {
        // 장치 걸음은 장치가 꺼져 있으면 막힌다: 문은 꺼짐 모양이 길을 막고, 다리·승강판은 꺼지면 디딜 곳이 없다
        List<Shape> off = BasementCliffMap.solids(map, List.of());
        for (int i = 1; i < route.size(); i++) {
            RouteStep prev = route.get(i - 1), s = route.get(i);
            if (!s.needsDevice()) continue;
            String id = s.index() + " " + s.name();
            if (s.hasHook()) {
                // 망치 걸 곳이 사라지거나(승강판에 걸기), 망치를 걸 때 서 있던 자리가 사라진다(승강판 위에서 걸기),
                // 또는 몸이 지나갈 길이 막힌다(대개편: 닫힌 들창이 위층으로 올라갈 구멍을 막음)
                double g = BasementCliffMap.surfaceBelow(off, s.hookX(), s.hookY());
                boolean hookGone = Double.isNaN(g) || s.hookY() - g > 1.0;
                double pg = BasementCliffMap.surfaceBelow(off, prev.x(), prev.y());
                boolean standGone = prev.device() != null && (Double.isNaN(pg) || prev.groundY() - pg > 1.0);
                boolean pathBlocked = false;
                for (int k = 0; k <= 40 && !pathBlocked; k++) {
                    double x = prev.x() + (s.x() - prev.x()) * k / 40.0, y = prev.y() + (s.y() - prev.y()) * k / 40.0;
                    double up = Math.max(prev.y(), s.y()); // 위로 먼저 오르는 길 (끌어올리기)
                    if (!BasementCliffMapTest.bodyFree(off, prev.x(), prev.y() + (up - prev.y()) * k / 40.0)
                            && !BasementCliffMapTest.bodyFree(off, x, y)) pathBlocked = true;
                }
                assertTrue(hookGone || standGone || pathBlocked, id + ": 장치가 꺼져도 걸 수 있다");
            } else {
                boolean blocked = false;
                for (int k = 0; k <= 40 && !blocked; k++) {
                    double x = prev.x() + (s.x() - prev.x()) * k / 40.0;
                    double y = prev.y() + (s.y() - prev.y()) * k / 40.0;
                    if (!BasementCliffMapTest.bodyFree(off, x, y)) blocked = true;
                    double g = BasementCliffMap.surfaceBelow(off, x, y);
                    if (Double.isNaN(g) || y - g > 1.6) blocked = true;
                }
                assertTrue(blocked, id + ": 장치가 꺼져도 걸어서 지나갈 수 있다");
            }
        }
    }

    // =====================================================================
    // 소프트락 (그래프)
    // =====================================================================

    @Test
    void regionGraphMatchesTheMap() {
        // 누르는 곳이 정말 그 구역에 있다
        for (Map.Entry<String, List<String>> e : PRESS.entrySet()) {
            for (String r : e.getValue()) {
                assertTrue(map.triggers().stream().anyMatch(t -> t.deviceId().equals(e.getKey()) && inRegion(t, r)),
                        e.getKey() + ": 구역 " + r + " 에 누르는 곳이 없다");
            }
        }
        // 모든 누르는 곳이 어떤 구역에 들어 있다
        for (MapData.Trigger t : map.triggers()) {
            assertTrue(PRESS.get(t.deviceId()).stream().anyMatch(r -> inRegion(t, r)), "구역 밖 누르는 곳: " + t);
        }
        // 길의 걸음은 구역을 그래프 길을 따라 지난다 (서는 자리가 구역 상자 안이면 그 구역)
        String cur = "S0";
        for (RouteStep s : route) {
            String r = regionOf(s.x(), s.y());
            if (r == null || r.equals(cur)) continue;
            final String from = cur;
            assertTrue(LINKS.stream().anyMatch(l -> l.from().equals(from) && l.to().equals(r) && !l.hardFall()),
                    s.index() + " " + s.name() + ": 그래프에 " + from + " → " + r + " 길이 없다");
            Link l = LINKS.stream().filter(k -> k.from().equals(from) && k.to().equals(r)).findFirst().orElseThrow();
            assertEquals(l.device(), s.device(), s.index() + " " + s.name() + ": 장치 걸음과 그래프 장치 길이 같다");
            cur = r;
        }
        assertEquals("S4", cur, "길은 정상 구역에서 끝난다");
        // 체크포인트·스폰이 세이브 구역 안
        assertEquals("S0", regionOf(map.momSpawnX(), map.spawnY()));
        for (MapData.Checkpoint c : map.checkpoints()) {
            String r = regionOf(c.x(), c.y());
            assertNotNull(r, "체크포인트 " + c.index());
            assertEquals(c.index(), REGIONS.get(r).save(), "체크포인트 " + c.index() + " 구역");
        }
    }

    @Test
    void noSoftlockForTwoPlayers() {
        List<String> ids = new ArrayList<>(REGIONS.keySet());
        int n = ids.size();
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < n; i++) idx.put(ids.get(i), i);
        int start = idx.get("S0") * n + idx.get("S0"), goal = idx.get("S4") * n + idx.get("S4");
        List<List<Integer>> next = new ArrayList<>();
        for (int s = 0; s < n * n; s++) next.add(moves(s / n, s % n, ids, idx, n));
        // 시작에서 갈 수 있는 상태
        boolean[] reach = bfs(start, next, n * n);
        // 정상에 갈 수 있는 상태 (거꾸로)
        List<List<Integer>> prev = new ArrayList<>();
        for (int s = 0; s < n * n; s++) prev.add(new ArrayList<>());
        for (int s = 0; s < n * n; s++) for (int t : next.get(s)) prev.get(t).add(s);
        boolean[] canFinish = bfs(goal, prev, n * n);
        assertTrue(reach[goal], "둘 다 정상에 갈 수 있다");
        int reachable = 0;
        for (int s = 0; s < n * n; s++) {
            if (!reach[s]) continue;
            reachable++;
            assertTrue(canFinish[s], "소프트락: 엄마 " + ids.get(s / n) + ", 아빠 " + ids.get(s % n)
                    + " 에서 더는 둘 다 정상에 갈 수 없다");
        }
        System.out.printf("[coop] 구역 %d개, 두 사람 상태 %d개 중 갈 수 있는 %d개 모두 정상까지 갈 수 있다%n", n, n * n, reachable);
    }

    @Test
    void onePlayerAloneCannotPassAnyDevice() {
        // 혼자(상대가 시작 바닥에 가만히 있으면)는 첫 장치(셔터)를 못 지나간다 = 장치가 정말 둘이 해야 하는 것
        List<String> ids = new ArrayList<>(REGIONS.keySet());
        int n = ids.size();
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < n; i++) idx.put(ids.get(i), i);
        boolean[] seen = new boolean[n];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        seen[idx.get("S0")] = true;
        q.add(idx.get("S0"));
        while (!q.isEmpty()) {
            String a = ids.get(q.poll());
            for (Link l : LINKS) {
                if (!l.from().equals(a) || l.device() != null || l.hardFall()) continue;
                int t = idx.get(l.to());
                if (!seen[t]) {
                    seen[t] = true;
                    q.add(t);
                }
            }
        }
        assertTrue(seen[idx.get("M0")], "혼자서도 셔터 앞(발코니)까지는 간다");
        assertFalse(seen[idx.get("D0")] || seen[idx.get("S1")], "혼자서는 셔터 너머로 못 간다");
    }

    @Test
    void pullIsRequiredForTheSecondPlayer() {
        // 잡기 길을 빼면 둘이 함께 정상에 갈 수 없다 = 잡기 구간은 정말 잡기로만 넘는다
        List<String> ids = new ArrayList<>(REGIONS.keySet());
        int n = ids.size();
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < n; i++) idx.put(ids.get(i), i);
        int start = idx.get("S0") * n + idx.get("S0"), goal = idx.get("S4") * n + idx.get("S4");
        for (boolean withPull : new boolean[] {true, false}) {
            List<List<Integer>> next = new ArrayList<>();
            for (int st = 0; st < n * n; st++) next.add(moves(st / n, st % n, ids, idx, n, withPull));
            boolean[] reach = bfs(start, next, n * n);
            assertEquals(withPull, reach[goal], withPull ? "잡기로는 둘 다 정상에 간다" : "잡기 없이도 둘 다 정상에 간다");
            if (!withPull) {
                // 잡기 없이는 들창(②)에서 막힌다: 한 사람이 체크포인트 2 바닥에 가도 다른 사람은 통로에 남는다
                int s2 = idx.get("S2"), u1 = idx.get("U1");
                assertTrue(reach[s2 * n + u1] || reach[u1 * n + s2], "한 사람만 들창 위로 갈 수 있다");
                assertFalse(reach[s2 * n + s2], "잡기 없이 둘 다 체크포인트 2 바닥에 갈 수 없다");
            }
        }
        // 잡기 구간 장치는 혼자 남은 쪽(아래)에서만 켤 수 있다: 위층 구역에는 누르는 곳이 없다
        for (BasementCliffMap.PullSpot p : BasementCliffMap.pullSpots()) {
            assertEquals(1, PRESS.get(p.deviceId()).size(), p.deviceId());
        }
    }

    /** 한 상태(엄마 a, 아빠 b)에서 갈 수 있는 다음 상태들 */
    private static List<Integer> moves(int a, int b, List<String> ids, Map<String, Integer> idx, int n) {
        return moves(a, b, ids, idx, n, true);
    }

    /** withPull = false 면 잡기 길을 쓰지 않는다 */
    private static List<Integer> moves(int a, int b, List<String> ids, Map<String, Integer> idx, int n, boolean withPull) {
        List<Integer> out = new ArrayList<>();
        for (int who = 0; who < 2; who++) {
            String me = ids.get(who == 0 ? a : b), other = ids.get(who == 0 ? b : a);
            for (Link l : LINKS) {
                if (!l.from().equals(me)) continue;
                if (l.device() != null && !PRESS.get(l.device()).contains(other)) continue;
                if (l.pull() && (!withPull || !other.equals(l.to()))) continue;
                int t = idx.get(l.to());
                out.add(who == 0 ? t * n + b : a * n + t);
                if (l.hardFall()) {
                    // 게임오버: 둘 다 "둘 다 도착한 가장 높은 세이브 포인트"로. 그보다 낮은 세이브 포인트들도 모두 넣는다
                    int top = Math.min(saveReached(ids.get(a)), saveReached(ids.get(b)));
                    for (int sp = 0; sp <= top; sp++) {
                        int r = idx.get("S" + sp);
                        out.add(r * n + r);
                    }
                }
            }
        }
        return out;
    }

    /** 이 구역에 있으면 적어도 도착한 세이브 포인트 */
    private static int saveReached(String region) {
        Region r = REGIONS.get(region);
        return r.save() >= 0 ? r.save() : r.section() - 1;
    }

    private static boolean[] bfs(int from, List<List<Integer>> edges, int size) {
        boolean[] seen = new boolean[size];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        seen[from] = true;
        q.add(from);
        while (!q.isEmpty()) {
            for (int t : edges.get(q.poll())) {
                if (!seen[t]) {
                    seen[t] = true;
                    q.add(t);
                }
            }
        }
        return seen;
    }

    // =====================================================================
    // 도구
    // =====================================================================

    private static boolean inRegion(MapData.Trigger t, String region) {
        Rectangle2D box = REGIONS.get(region).box();
        Rectangle2D grown = new Rectangle2D.Double(box.getX() - 0.5, box.getY() - 1.6, box.getWidth() + 1.0,
                box.getHeight() + 1.6);
        return grown.contains(t.area().getCenterX(), t.area().getCenterY());
    }

    private static String regionOf(double x, double y) {
        for (Region r : REGIONS.values()) {
            if (r.box().contains(x, y)) return r.id();
        }
        return null;
    }

    private static double rectGap(Rectangle2D a, Rectangle2D b) {
        double dx = Math.max(0, Math.max(a.getMinX() - b.getMaxX(), b.getMinX() - a.getMaxX()));
        double dy = Math.max(0, Math.max(a.getMinY() - b.getMaxY(), b.getMinY() - a.getMaxY()));
        return Math.hypot(dx, dy);
    }
}
