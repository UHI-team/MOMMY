package mommy.client.game;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

import mommy.client.api.MapData;
import mommy.common.GameConfig;

/**
 * 협동 장치·떨어져서 게임오버 연습 맵 (샌드박스 전용, 12주차). 맵팀의 새 맵에 장치가 들어오기 전에
 * 문·다리·승강판, 버튼·발판, 어려운 구간을 서버 없이 해 보려고 만든 작은 맵이다. 게임에는 쓰지 않는다.
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0 —
 *  이 맵은 우리가 직접 만든 것)
 *
 *   실행: ./gradlew runSandbox --args="devices"   (F 키 = 장치 전부 켜기/끄기, 혼자서도 지나가 볼 수 있게)
 *
 *    y                                   ┌─────── 꼭대기(세이브 2)
 *   12.6                           ▓▓▓▓▓▓▓   ▒ 어려운 구간 (세이브 1, 반투명 빨강)
 *   10.8                                  ▓▓ 들보2   ▒  여기서 왼쪽으로 떨어지면 세이브 1 − 1.5 m 아래 → 게임오버
 *    9.1                                       ▓▓ 들보1
 *    7.0                                ┌──────────── 높은 턱 (세이브 1)
 *    5.2                   승강판(켜짐) ═│
 *    3.0  엄마 아빠 [버튼] ┃문┃ [발판]═다리═ [발판] 승강판(꺼짐)│
 *    0.5                         └구덩이┘  ← 다리 위에서 떨어지면 시작 − 1.5 m 아래 → 게임오버(세이브 0)
 *         0     5   8          13   16  17   19.6 22             32  x (m)
 *
 *   - 문(gate1): 꺼짐 = 6 m 높이 벽(넘어갈 수 없음), 켜짐 = 없음. 버튼은 문에서 2.8 m 앞 바닥(망치로 누르고 있기).
 *   - 다리(bridge1): 꺼짐 = 없음(2.5 m 구덩이), 켜짐 = 구덩이 위 판. 발판은 구덩이 왼쪽 바닥(올라서 있기).
 *   - 승강판(lift1): 꺼짐 = 바닥 위 낮은 판, 켜짐 = 높은 턱 아래 2.2 m 높이 판(그걸 밟아야 턱에 망치가 닿음).
 *   - 문·다리·승강판 모두 누르는 사람이 지나가는 자리에 닿지 않게 떨어뜨려 두었다(혼자서는 F 키로 연다).
 *
 * 담당: 게임플레이팀(조작)
 */
final class DevicePracticeMap {

    static final double WIDTH = 32, HEIGHT = 18;
    /** 바닥 윗면 (m) */
    static final double FLOOR_TOP = 3;
    /** 윗면 위에 서 있을 때 몸 기준점까지 높이 (m) = 몸 상자 아래 0.9265 + 1 px */
    static final double STAND = -GameConfig.BODY_BOTTOM + 1 / GameConfig.SCRATCH_PX_PER_M;
    /** 높은 턱(세이브 1) 윗면, 꼭대기(세이브 2) 윗면 */
    static final double LEDGE_TOP = 7.0, TOP_TOP = 12.6;

    static final String GATE = "gate1", BRIDGE = "bridge1", LIFT = "lift1";

    private DevicePracticeMap() {
    }

    static MapData create() {
        List<Shape> t = new ArrayList<>();
        t.add(box(0, 0, 13, FLOOR_TOP));           // 바닥 (구덩이 왼쪽)
        t.add(box(16, 0, 32, FLOOR_TOP));          // 바닥 (구덩이 오른쪽)
        t.add(box(13, 0, 16, 0.5));                // 구덩이 바닥
        t.add(box(0, 0, 0.5, HEIGHT));             // 왼쪽 벽
        t.add(box(31.5, 0, 32, HEIGHT));           // 오른쪽 벽
        t.add(box(22, FLOOR_TOP - 0.01, 31.5, LEDGE_TOP)); // 높은 턱 (4 m 벽이라 승강판 없이는 망치가 안 닿음)
        t.add(box(22.6, 8.8, 23.6, 9.1));          // 들보 1 (턱 위)
        t.add(box(20.8, 10.5, 21.8, 10.8));        // 들보 2 (허공 위)
        t.add(box(16.5, 12.2, 20.0, TOP_TOP));     // 꼭대기

        List<MapData.Device> devices = List.of(
                new MapData.Device(GATE, MapData.DEVICE_GATE, box(8.0, FLOOR_TOP, 8.4, 9.0), null),
                new MapData.Device(BRIDGE, MapData.DEVICE_BRIDGE, null, box(13.0, 2.8, 16.0, FLOOR_TOP)),
                new MapData.Device(LIFT, MapData.DEVICE_LIFT,
                        box(19.6, FLOOR_TOP, 21.6, FLOOR_TOP + 0.2), box(19.6, 5.0, 21.6, 5.2)));
        List<MapData.Trigger> triggers = List.of(
                new MapData.Trigger(GATE, MapData.TRIGGER_BUTTON, new Rectangle2D.Double(4.6, 2.95, 0.6, 0.25)),
                new MapData.Trigger(BRIDGE, MapData.TRIGGER_PLATE, new Rectangle2D.Double(10.6, 2.95, 1.0, 0.25)),
                new MapData.Trigger(LIFT, MapData.TRIGGER_PLATE, new Rectangle2D.Double(17.0, 2.95, 0.8, 0.25)));
        List<MapData.HardZone> zones = List.of(
                // 다리 위·구덩이 가장자리: 떨어지면 시작 자리(세이브 0)로
                new MapData.HardZone(0, new Rectangle2D.Double(12.6, 3.5, 3.8, 2.0)),
                // 들보들: 높은 턱(세이브 1) 위. 턱 위로 떨어지면 괜찮고, 허공 쪽으로 떨어지면 게임오버
                new MapData.HardZone(1, new Rectangle2D.Double(16.0, 8.4, 15.5, 3.9)));
        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "높은 턱 (세이브 1)", 24.0, LEDGE_TOP + STAND),
                new MapData.Checkpoint(2, "꼭대기 (세이브 2)", 17.5, TOP_TOP + STAND));
        List<String> kinds = new ArrayList<>();
        for (int i = 0; i < t.size(); i++) kinds.add(MapData.KIND_CONCRETE);
        return new MapData(WIDTH, HEIGHT, t, kinds, List.of(), devices, triggers, zones, cps,
                2.0, 3.0, FLOOR_TOP + STAND);
    }

    /** m 좌표 직사각형 (반시계 다각형) */
    static Shape box(double x0, double y0, double x1, double y1) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x0, y0);
        p.lineTo(x1, y0);
        p.lineTo(x1, y1);
        p.lineTo(x0, y1);
        p.closePath();
        return p;
    }
}
