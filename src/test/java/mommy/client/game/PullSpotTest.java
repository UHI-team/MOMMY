package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap;
import mommy.client.game.map.BasementCliffMap.PullSpot;
import mommy.common.GameConfig;

/**
 * 대개편: "반드시 잡기를 써야 하는 구간" 검사 (BasementCliffMap.pullSpots).
 *
 * <ul>
 *   <li>모양: 아래 사람이 서는 낮은 통로(천장 1.5 m, 10 m 넘게 이어짐), 그 위층 바닥이 통로 끝보다 2.6 m 앞으로 나온 처마,
 *       처마 밑은 바닥 없는 낭떠러지.</li>
 *   <li>혼자서는 못 간다: ① 통로 안 어디에 서도 위층 윗면은 망치(1.93 m)가 닿지 않는다(0.8 m 넘게 모자람).
 *       ② 원본 조작에 마구잡이 마우스를 넣는 탐색(FlingSearch)을 시작 자리 셋에서 1만 5천 번 넘게 돌려도 위층에 못 올라간다.
 *       (원작 물리는 튕기는 힘이 커서 아주 드물게 — 다른 씨앗으로 수만 번에 한 번꼴 — "통로 끝에 매달렸다가 세게 밀어
 *       처마 밖으로 튕겨 나가는" 묘기가 나온다. 사람이 일부러 하기는 매우 어렵다. 맵 설계 시 처마 길이·두께별로 이 비율을 재서
 *       0.6 m · 2.6 m 를 골랐다: 끌어올리기 6/6, 혼자 4만 번 탐색 0번. docs/map.md "잡기 구간")</li>
 *   <li>잡기로는 된다: 위 사람이 처마 끝 안쪽에 서서 망치를 내밀면(1.35배) 처마 밑으로 들어가 아래 사람 손에
 *       잡는 반경(HELP_GRAB_RADIUS) 안까지 닿고, 잡힌 뒤(무거워진 망치) 끌어 위층에 내려놓는다(PullSim, 실제 조작 코드).
 *       서는 자리를 조금씩 바꾼 여섯 경우 모두.</li>
 * </ul>
 *
 * 담당: 맵·난이도 팀
 */
class PullSpotTest {

    static final double PX = ScratchClimber.PX_PER_M;

    private static MapData map;
    private static TerrainCollider col;
    private static List<PullSpot> spots;
    private static List<Shape> solids;

    @BeforeAll
    static void setup() {
        map = BasementCliffMap.create();
        col = new TerrainCollider(map.terrain(), map.devices()); // 장치는 모두 꺼짐 (혼자 남은 사람은 누를 사람이 없다)
        spots = BasementCliffMap.pullSpots();
        solids = BasementCliffMap.solids(map, List.of());
    }

    private static boolean solid(double x, double y) {
        for (Shape s : solids) {
            if (s.contains(x, y)) return true;
        }
        return false;
    }

    @Test
    void thereAreAtLeastTwoPullSpotsWithOneSidedDevices() {
        assertTrue(spots.size() >= 2, "잡기 구간이 두 곳 이상: " + spots.size());
        for (PullSpot p : spots) {
            // 장치를 켜는 곳(버튼·발판)은 모두 통로(아래) 쪽에만 있다: 위로 간 사람은 다시 켜 줄 수 없다
            int count = 0;
            for (MapData.Trigger t : map.triggers()) {
                if (!t.deviceId().equals(p.deviceId())) continue;
                count++;
                assertTrue(t.area().getCenterY() < p.topY() - 0.3,
                        p.name() + ": 누르는 곳이 위층에 있으면 안 된다 (" + t.area() + ")");
            }
            assertTrue(count >= 1, p.name() + ": 장치를 켜는 곳이 있어야 한다");
        }
    }

    @Test
    void shapeIsLowTunnelUnderLongOverhang() {
        for (PullSpot p : spots) {
            String id = p.name();
            double d = p.dir();
            assertEquals(BasementCliffMap.PULL_OVERHANG, Math.abs(p.edgeX() - p.floorEndX()), 1e-9, id + ": 처마 길이");
            // 통로 바닥과 천장: 통로 끝에서 안쪽으로 10 m 넘게, 천장이 바닥에서 1.5 m (몸 1.24 m 가 겨우 지나감)
            for (double k = 0.3; k <= 9.9; k += 0.1) {
                double x = p.floorEndX() - d * k;
                assertTrue(solid(x, p.floorY() - 0.05), String.format(Locale.ROOT, "%s: x=%.2f 통로 바닥", id, x));
                assertFalse(solid(x, p.floorY() + 0.05), String.format(Locale.ROOT, "%s: x=%.2f 통로 안", id, x));
                assertFalse(solid(x, p.ceilingY() - 0.05), String.format(Locale.ROOT, "%s: x=%.2f 통로 안", id, x));
                assertTrue(solid(x, p.ceilingY() + 0.05), String.format(Locale.ROOT, "%s: x=%.2f 통로 천장(1.5 m)", id, x));
            }
            // 처마 밑(F ~ E)은 바닥 없는 낭떠러지: 통로 바닥 높이에서 아래 6 m 까지 아무것도 없다
            for (double x = p.floorEndX() + d * 0.15; (p.edgeX() - x) * d > 0.15; x += d * 0.1) {
                for (double y = p.ceilingY() - 0.05; y > p.floorY() - 6; y -= 0.1) {
                    assertFalse(solid(x, y), String.format(Locale.ROOT, "%s: 처마 밑 (%.2f, %.2f) 에 디딜 곳", id, x, y));
                }
                assertTrue(solid(x, p.ceilingY() + 0.05) && solid(x, p.topY() - 0.05),
                        String.format(Locale.ROOT, "%s: x=%.2f 처마", id, x));
            }
            // 처마 끝 바깥은 위층 높이까지 비어 있다 (위 사람이 망치를 내려 보낼 길)
            for (double y = p.topY() + 1; y > p.floorY(); y -= 0.1) {
                assertFalse(solid(p.edgeX() + d * 0.45, y), String.format(Locale.ROOT, "%s: 처마 끝 바깥 y=%.2f", id, y));
            }
        }
    }

    @Test
    void topIsOutOfHammerReachFromAnywhereInTheTunnel() {
        // 통로에 선 몸 기준점(바닥 + 0.93 ~ 천장 아래 0.31)에서 망치 머리가 처마를 돌아 나가려면 처마 끝 바깥
        // (E 바깥 0.12 m, 천장 높이)을 지나야 하는데, 그 자리까지가 망치 최대 길이보다 멀다 → 위층 윗면에 걸 수 없다
        for (PullSpot p : spots) {
            double nearest = Double.MAX_VALUE;
            double cx = p.edgeX() + p.dir() * 0.12, cy = p.ceilingY() - 0.12;
            for (double k = -0.16; k <= 10; k += 0.02) {
                double x = p.floorEndX() - p.dir() * k;
                for (double y = p.floorY() + BasementCliffMap.STAND; y <= p.ceilingY() - GameConfig.BODY_TOP; y += 0.02) {
                    nearest = Math.min(nearest, Math.hypot(cx - x, cy - y));
                }
            }
            System.out.printf(Locale.ROOT, "[잡기] %s: 통로에 선 자리에서 처마 끝 바깥까지 가장 가까운 거리 %.2f m (망치 %.2f m)%n",
                    p.name(), nearest, GameConfig.HAMMER_MAX_LEN);
            assertTrue(nearest > GameConfig.HAMMER_MAX_LEN + 0.4, p.name() + ": 통로에서 망치가 처마를 돌아 나간다 " + nearest);
        }
    }

    @Test
    void helperCanPullTheLowerPlayerUp() {
        for (PullSpot p : spots) {
            for (double helperDx : new double[] {0, 0.2}) {
                for (double lowerDx : new double[] {0, 0.2, 0.4}) {
                    PullSim.Result r = new PullSim(map, col, p, helperDx, lowerDx).run();
                    String msg = String.format(Locale.ROOT,
                            "%s (위 사람 안쪽 +%.1f m, 아래 사람 안쪽 +%.1f m): 잡음 %s(%.2f m), 매달림 %.1f 초·최대 %.2f m, 섬 %s (%.2f, %.2f)",
                            p.name(), helperDx, lowerDx, r.grabbed(), r.grabDist(), r.holdSeconds(), r.maxHoldDist(),
                            r.landed(), r.endX(), r.endY());
                    System.out.println("[잡기] " + msg);
                    assertTrue(r.grabbed(), msg + " → 내민 망치가 손에 닿지 않는다");
                    assertTrue(r.grabDist() <= GameConfig.HELP_GRAB_RADIUS, msg);
                    assertTrue(r.maxHoldDist() <= GameConfig.HELP_HOLD_BREAK_M, msg + " → 끌다가 놓친다");
                    assertTrue(r.holdSeconds() * 1000 < GameConfig.HELP_HOLD_MAX_MS, msg + " → 너무 오래 매달림");
                    assertTrue(r.landed(), msg + " → 위층에 서지 못했다");
                }
            }
        }
    }

    @Test
    void lowerPlayerAloneCannotGetUpEvenWithWildSwings() {
        FlingSearch fs = new FlingSearch(col, map.width() * PX);
        for (PullSpot p : spots) {
            double e = p.edgeX();
            FlingSearch.Goal goal = new FlingSearch.Goal() {
                @Override
                public boolean reached(ScratchClimber c) {
                    // 몸 기준점이 위층 윗면 + 0.5 m 위 = 몸 아래쪽이 거의 윗면 높이 (처마 끝 근처 어디든)
                    return c.playerY() / PX > p.topY() + 0.5;
                }

                @Override
                public double score(ScratchClimber c) {
                    return c.playerY() / PX - 0.3 * Math.abs(c.playerX() / PX - e);
                }
            };
            int tries = 0;
            double best = -1e9;
            int start = 0;
            for (double k : new double[] {0.05, 3.0, 7.0}) {
                double x = (p.floorEndX() - p.dir() * k) * PX;
                ScratchClimber probe = new ScratchClimber(col, new Tuning(), x, p.lowerY() * PX + 2, map.width() * PX);
                double y = probe.findStandY(x, p.lowerY() * PX + 2, 20, 30);
                FlingSearch.Result r = fs.search(x, y, goal, 20, 260, 1000L * ++start + p.section());
                tries += r.tries();
                best = Math.max(best, r.bestScore());
                assertFalse(r.success(), String.format(Locale.ROOT, "%s: 통로 끝에서 %.1f m 안쪽에서 혼자 올라갔다", p.name(), k));
            }
            System.out.printf(Locale.ROOT, "[잡기] %s: 혼자 오르기 탐색 %d 번 모두 실패 (가장 좋은 점수 = 위층보다 %.2f m 아래)%n",
                    p.name(), tries, p.topY() - best);
        }
    }

    @Test
    void drawPullSpots() {
        // 잡기 구간 그림: build/climb/pull_1.png, pull_2.png
        // (선 = 아래 사람 몸 기준점, 파랑 → 빨강 시간 순, 옅은 점 = 위 사람 망치 머리, 분홍 원 = 처마 끝 E·통로 끝 F)
        int k = 0;
        for (PullSpot p : spots) {
            k++;
            PullSim.Result r = new PullSim(map, col, p, 0, 0.2).run();
            List<double[]> trail = new java.util.ArrayList<>();
            for (int i = 0; i < r.trailB().size(); i++) {
                double[] b = r.trailB().get(i), a = r.trailA().get(i);
                trail.add(new double[] {b[0] * PX, b[1] * PX, a[0] * PX, a[1] * PX});
            }
            double x0 = Math.min(p.edgeX(), p.floorEndX()) - 3.5, x1 = Math.max(p.edgeX(), p.floorEndX()) + 3.5;
            new ClimbPlot(map, x0, p.floorY() - 3, x1, p.topY() + 3.2, 70).trail(trail, 2)
                    .mark(p.edgeX(), p.topY(), java.awt.Color.PINK, 0.12)
                    .mark(p.floorEndX(), p.floorY(), java.awt.Color.PINK, 0.12)
                    .body(p.helperX(), p.helperY(), java.awt.Color.ORANGE)
                    .body(r.endX(), r.endY(), java.awt.Color.GREEN)
                    .caption(String.format(Locale.ROOT, "잡기 구간 %d: %s — 잡음 %.2f m, 매달림 %.1f 초, 섬 %s", k, p.name(),
                            r.grabDist(), r.holdSeconds(), r.landed()), 0)
                    .caption("주황 = 위 사람(처마 끝 안쪽), 초록 = 끌어올린 뒤 선 자리, 옅은 점 = 내민 망치 머리", 1)
                    .save("pull_" + k);
            assertTrue(java.nio.file.Files.exists(java.nio.file.Path.of("build", "climb", "pull_" + k + ".png")));
        }
    }
}
