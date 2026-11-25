package mommy.client.game;

import java.awt.Shape;
import java.awt.geom.Path2D;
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

    /** 지형만으로 그림용 MapData (체크포인트 없음) */
    static MapData plainMap(List<Shape> terrain, double widthPx, double heightPx) {
        return new MapData(widthPx / PX, heightPx / PX, terrain, List.of(), 1, 1, 1);
    }
}
