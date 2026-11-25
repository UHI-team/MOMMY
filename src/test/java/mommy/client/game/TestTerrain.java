package mommy.client.game;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 테스트용 작은 지형. 좌표를 원본 px(1 px = 1/40 m)로 적고 MapData(m)로 바꿔 준다.
 * PizzeriaMap 은 옛 크기용이라 조작 확인은 여기 지형으로 한다.
 * 12주차: 협동 장치 시험 맵(deviceMap), 떨어져서 게임오버 시험 맵(fallMap)을 더했다.
 *
 * 담당: 게임플레이팀(조작)
 */
final class TestTerrain {

    static final double PX = GameConfig.SCRATCH_PX_PER_M;
    /** 몸 상자 아래 길이 (px) = 37.06 */
    static final double BODY_DOWN = -TerrainCollider.BODY_B;

    private TestTerrain() {
    }

    /** px 좌표 직사각형 → m 단위 Shape */
    static Shape box(double x0, double y0, double x1, double y1) {
        return poly(x0, y0, x1, y0, x1, y1, x0, y1);
    }

    /** px 좌표 다각형(x, y, x, y, ...) → m 단위 Shape */
    static Shape poly(double... xy) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(xy[0] / PX, xy[1] / PX);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i] / PX, xy[i + 1] / PX);
        p.closePath();
        return p;
    }

    /** 윗면 높이 topPx 인 바닥 위에 서는 기준점 y (몸 상자 바닥이 1 px 위) */
    static double standY(double topPx) {
        return topPx + BODY_DOWN + 1;
    }

    /** 지형만 있는 계산기 (맵 너비 widthPx) */
    static ScratchClimber climber(List<Shape> terrain, double x, double y, double widthPx) {
        return new ScratchClimber(new TerrainCollider(terrain), new Tuning(), x, y, widthPx);
    }

    /** 바닥 (0,0)~(2000,100): 윗면 y = 100 px */
    static final double FLOOR_TOP = 100;

    static List<Shape> floor() {
        List<Shape> t = new ArrayList<>();
        t.add(box(0, 0, 2000, FLOOR_TOP));
        return t;
    }

    /**
     * 1 m 턱 맵: 바닥 윗면 100 px, x = 600 부터 오른쪽은 40 px(1 m) 높은 턱(윗면 140 px).
     *
     *            ┌──────────── 턱 (윗면 140)
     *   시작 ●   │
     *   ─────────┘ 바닥 (윗면 100)
     */
    static final double LEDGE_X = 600, LEDGE_TOP = FLOOR_TOP + 40;

    static List<Shape> ledge() {
        List<Shape> t = floor();
        t.add(box(LEDGE_X, FLOOR_TOP - 1, 2000, LEDGE_TOP));
        return t;
    }

    /**
     * 체크포인트 탑 맵 (PotClimbGame 테스트용, 30 x 30 m):
     * 바닥 윗면 40 px, 선반 1·2·3 윗면 280 / 540 / 800 px, 정상 평지 윗면 1060 px (x 300 ~ 1180).
     */
    static MapData towerMap() {
        List<Shape> t = new ArrayList<>();
        t.add(box(0, 0, 1200, 40));          // 바닥
        t.add(box(0, 0, 20, 1200));          // 왼쪽 벽
        t.add(box(1180, 0, 1200, 1200));     // 오른쪽 벽
        t.add(box(600, 260, 900, 280));      // 선반 1
        t.add(box(300, 520, 600, 540));      // 선반 2
        t.add(box(600, 780, 900, 800));      // 선반 3
        t.add(box(300, 1040, 1180, 1060));   // 정상 평지
        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "선반 1", 750 / PX, (standY(280) - 3) / PX),
                new MapData.Checkpoint(2, "선반 2", 450 / PX, (standY(540) - 3) / PX),
                new MapData.Checkpoint(3, "선반 3", 750 / PX, (standY(800) - 3) / PX),
                new MapData.Checkpoint(GameConfig.SUMMIT_INDEX, "정상", 900 / PX, (standY(1060) - 3) / PX));
        return new MapData(1200 / PX, 1200 / PX, t, cps, 100 / PX, 200 / PX, standY(40) / PX);
    }

    /** 1 m 턱 맵을 MapData 로 (PotClimbGame 으로 오를 때) */
    static MapData ledgeMap() {
        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "턱", 700 / PX, (standY(LEDGE_TOP) - 3) / PX));
        return new MapData(2000 / PX, 12, ledge(), cps, 450 / PX, 460 / PX, standY(FLOOR_TOP) / PX);
    }

    /** 지나간 자리를 PNG 로 (build/gameplay/이름.png). x0~x1, y0~y1 은 m */
    static void savePng(String name, MapData map, List<PlayerState> trail, double ppm,
                        double x0, double y0, double x1, double y1) {
        try {
            File dir = new File("build/gameplay");
            dir.mkdirs();
            ImageIO.write(DebugRenderer.region(map, trail, ppm, x0, y0, x1, y1), "png", new File(dir, name + ".png"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    // ------------------------------------------------------------------
    // 12주차: 협동 장치 · 떨어져서 게임오버
    // ------------------------------------------------------------------

    /** px 좌표 사각형 → m 단위 Rectangle2D (버튼·발판·어려운 구간 영역) */
    static Rectangle2D rect(double x0, double y0, double x1, double y1) {
        return new Rectangle2D.Double(x0 / PX, y0 / PX, (x1 - x0) / PX, (y1 - y0) / PX);
    }

    /** 장치 시험 맵 장치 id */
    static final String GATE = "gate", BRIDGE = "bridge", LIFT = "lift";
    /** 문 x 범위 (px) */
    static final double GATE_X0 = 700, GATE_X1 = 712;
    /** 다리 구덩이 x 범위와 구덩이 바닥 윗면, 다리 판 윗면 (px) */
    static final double PIT_X0 = 1000, PIT_X1 = 1200, PIT_TOP = 10, BRIDGE_TOP = 100;
    /** 승강판 x 범위, 꺼짐(낮은)·켜짐(높은) 판 윗면 (px) */
    static final double LIFT_X0 = 1400, LIFT_X1 = 1500, LIFT_LOW_TOP = 108, LIFT_HIGH_TOP = 308;

    /**
     * 협동 장치 시험 맵 (px, 2000 x 1200). 시작 x = 300 (엄마·아빠 같음).
     *
     *   바닥 윗면 100 (x 0~1000, 1200~2000), 구덩이 x 1000~1200 (구덩이 바닥 윗면 10)
     *   문 "gate"    : 꺼짐 = x 700~712, y 100~600 벽 / 켜짐 = 없음
     *   다리 "bridge" : 꺼짐 = 없음 / 켜짐 = 구덩이 위 판 (y 92~100)
     *   승강판 "lift" : 꺼짐 = x 1400~1500 의 y 100~108 판 / 켜짐 = 같은 x 의 y 300~308 판
     *   버튼 "gate" ① : (335~365, 140~175)  ← 몸 x 300 에 서서 무대 마우스 (50, 0) 이면 망치 머리가 (350, 158)
     *   발판 "lift"    : (480~540, 96~110)   ← 몸 x 510 에 서면 눌림
     *   발판 "gate"    : (560~620, 96~110)   ← 몸 x 590 에 서면 눌림
     *   버튼 "gate" ② : (625~655, 140~175)  ← 몸 x 590 + 마우스 (50, 0)
     */
    static MapData deviceMap() {
        List<Shape> t = new ArrayList<>();
        t.add(box(0, 0, PIT_X0, FLOOR_TOP));
        t.add(box(PIT_X1, 0, 2000, FLOOR_TOP));
        t.add(box(PIT_X0, 0, PIT_X1, PIT_TOP));
        List<MapData.Device> devices = List.of(
                new MapData.Device(GATE, MapData.DEVICE_GATE, box(GATE_X0, FLOOR_TOP, GATE_X1, 600), null),
                new MapData.Device(BRIDGE, MapData.DEVICE_BRIDGE, null, box(PIT_X0, 92, PIT_X1, BRIDGE_TOP)),
                new MapData.Device(LIFT, MapData.DEVICE_LIFT, box(LIFT_X0, FLOOR_TOP, LIFT_X1, LIFT_LOW_TOP),
                        box(LIFT_X0, 300, LIFT_X1, LIFT_HIGH_TOP)));
        List<MapData.Trigger> triggers = List.of(
                new MapData.Trigger(GATE, MapData.TRIGGER_BUTTON, rect(335, 140, 365, 175)),
                new MapData.Trigger(LIFT, MapData.TRIGGER_PLATE, rect(480, 96, 540, 110)),
                new MapData.Trigger(GATE, MapData.TRIGGER_PLATE, rect(560, 96, 620, 110)),
                new MapData.Trigger(GATE, MapData.TRIGGER_BUTTON, rect(625, 140, 655, 175)));
        return new MapData(2000 / PX, 1200 / PX, t, null, null, devices, triggers, null, List.of(),
                300 / PX, 300 / PX, standY(FLOOR_TOP) / PX);
    }

    /** 떨어짐 시험 맵: 어려운 구간 안 높은 판 x 범위, 걸리는 턱 x 범위, 구간 밖 높은 판 x 범위 (px) */
    static final double ZONE_PLAT_X0 = 400, ZONE_PLAT_X1 = 600, CATCH_X0 = 720, CATCH_X1 = 820,
            OUT_PLAT_X0 = 1000, OUT_PLAT_X1 = 1100;
    /** 높은 판 윗면, 걸리는 턱 윗면, 세이브 턱(체크포인트 1) 윗면 (px) */
    static final double HIGH_TOP = 500, CATCH_TOP = 280, SAVE_TOP = 262;

    /**
     * 떨어져서 게임오버 시험 맵 (px, 2000 x 1200). 시작 x = 200.
     *
     *   바닥 윗면 100 (서는 y ≈ 138)
     *   세이브 턱 = 체크포인트 1: x 1400~1600, 윗면 262 → 서는 y ≈ 300 px (7.5 m). 떨어짐 선 = 300 − 60 = 240 px
     *   어려운 구간 (세이브 1): x 300~820, y 320~1000
     *     · 그 안 높은 판 x 400~600 윗면 500 (서는 y 538)
     *     · 걸리는 턱 x 720~820 윗면 280 (서는 y 318: 떨어짐 선 위, 구간 아래쪽 밖)
     *   구간 밖 높은 판 x 1000~1100 윗면 500
     */
    static MapData fallMap() {
        List<Shape> t = floor();
        t.add(box(ZONE_PLAT_X0, 480, ZONE_PLAT_X1, HIGH_TOP));
        t.add(box(CATCH_X0, 260, CATCH_X1, CATCH_TOP));
        t.add(box(OUT_PLAT_X0, 480, OUT_PLAT_X1, HIGH_TOP));
        t.add(box(1400, FLOOR_TOP - 1, 1600, SAVE_TOP));
        List<MapData.HardZone> zones = List.of(new MapData.HardZone(1, rect(300, 320, 820, 1000)));
        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "세이브 턱", 1500 / PX, standY(SAVE_TOP) / PX));
        return new MapData(2000 / PX, 1200 / PX, t, null, null, null, null, zones, cps,
                200 / PX, 200 / PX, standY(FLOOR_TOP) / PX);
    }

    /** 지형만으로 그림용 MapData (체크포인트 없음) */
    static MapData plainMap(List<Shape> terrain, double widthPx, double heightPx) {
        return new MapData(widthPx / PX, heightPx / PX, terrain, List.of(), 1, 1, 1);
    }
}
