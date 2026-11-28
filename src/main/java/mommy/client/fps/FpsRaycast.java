package mommy.client.fps;

import java.util.ArrayList;
import java.util.List;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;

/**
 * 주먹이 닿는 것 찾기 (좌클릭 휘두르기). 눈에서 보는 방향으로 짧은 거리를 2 cm 씩 훑어 처음 닿는 것을 고른다.
 *   닿는 것: 벽 칸, 잠긴 출구 문, 바닥·천장, 소품(그림 상자 — 충돌이 없는 포스터·전구도), 사람·인형(세로 기둥)
 * 게임 판정에는 쓰지 않는다 (소리·흔들림만). JavaFX 를 몰라서 화면 없이 테스트한다.
 *
 * 담당: 허윤(조작)
 */
public final class FpsRaycast {

    private FpsRaycast() {
    }

    /** 사람·인형 하나 (세로 기둥) */
    public record Target(double x, double y, double z, double radius, double height, String kind) {
    }

    /**
     * 맞은 것. kind = 타격음 분류 (wood·metal·box·wall·soft·plastic), x y z = 맞은 자리, distance = 눈에서 거리.
     * box = 맞은 소품 상자 (소품이 아니면 null), surface = 그 겉면
     */
    public record Hit(String kind, double x, double y, double z, double distance, EscapeMap.Box box, EscapeMap.Surface surface) {
    }

    private static final double STEP = 0.02;

    /**
     * @param eye      눈 자리 (월드 m)
     * @param yawDeg   보는 방향 (0 = 북쪽 -z, + 오른쪽)
     * @param pitchDeg 위아래 (+ 위)
     * @param reach    닿는 거리 (m)
     * @param doorOpen 출구 문이 열렸는지
     * @param targets  사람·인형
     * @return 맞은 것, 없으면 null
     */
    public static Hit cast(EscapeMap map, double[] eye, double yawDeg, double pitchDeg, double reach, boolean doorOpen,
                           List<Target> targets) {
        double yawR = Math.toRadians(yawDeg), pitchR = Math.toRadians(pitchDeg);
        double dx = Math.cos(pitchR) * Math.sin(yawR), dy = Math.sin(pitchR), dz = -Math.cos(pitchR) * Math.cos(yawR);
        double ex = eye[0], ey = eye[1], ez = eye[2];
        int level = EscapeMap.levelOf(ey - EscapeRules.EYE_HEIGHT);
        EscapeMap.Zone standing = map.zoneAt(ex, ey - EscapeRules.EYE_HEIGHT, ez);
        // 가까운 그림 상자만 미리 추린다
        List<EscapeMap.Part> near = new ArrayList<>();
        for (EscapeMap.Part p : map.parts()) {
            EscapeMap.Box b = p.box();
            if (b.x1() < ex - reach - 0.1 || b.x0() > ex + reach + 0.1 || b.z1() < ez - reach - 0.1 || b.z0() > ez + reach + 0.1) continue;
            if (b.y1() < ey - reach - 0.1 || b.y0() > ey + reach + 0.1) continue;
            near.add(p);
        }
        int n = (int) Math.ceil(reach / STEP);
        for (int i = 1; i <= n; i++) {
            double t = i * STEP;
            double x = ex + dx * t, y = ey + dy * t, z = ez + dz * t;
            // 사람·인형
            if (targets != null) {
                for (Target g : targets) {
                    if (y < g.y() || y > g.y() + g.height()) continue;
                    if (Math.hypot(x - g.x(), z - g.z()) <= g.radius()) {
                        return new Hit(FpsSounds.punchOfCharacter(g.kind()), x, y, z, t, null, null);
                    }
                }
            }
            // 소품 (작은 것이 큰 것 안에 있으면 작은 것을 고른다: 선반 위 인형 등)
            EscapeMap.Part best = null;
            double bestVol = Double.MAX_VALUE;
            for (EscapeMap.Part p : near) {
                EscapeMap.Box b = p.box();
                if (!b.contains(x, y, z)) continue;
                double vol = (b.x1() - b.x0()) * (b.y1() - b.y0()) * (b.z1() - b.z0());
                if (vol < bestVol) {
                    bestVol = vol;
                    best = p;
                }
            }
            if (best != null) return new Hit(FpsSounds.punchOf(best.surface()), x, y, z, t, best.box(), best.surface());
            // 벽 칸·문
            int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
            EscapeMap.Zone zone = map.zone(level, cx, cz);
            if (zone == EscapeMap.Zone.DOOR && !doorOpen) return new Hit("wood", x, y, z, t, null, EscapeMap.Surface.DOOR_WOOD);
            if (!map.walkable(level, cx, cz, doorOpen)) return new Hit(FpsSounds.punchOfWall(standing), x, y, z, t, null, null);
            // 바닥·천장 (문틀 포함)
            double floor = map.floorAt(level, x, z);
            if (y <= floor) {
                String f = FpsSounds.floorOf(map.zone(level, cx, cz));
                return new Hit(FpsSounds.punchOfFloor(f), x, floor, z, t, null, null);
            }
            double ceil = zone == EscapeMap.Zone.DOOR ? EscapeMap.F1_FLOOR + EscapeMap.DOOR_H : map.ceilingAt(level, cx, cz);
            if (y >= ceil) return new Hit("wall", x, ceil, z, t, null, null);
        }
        return null;
    }

    /** 맞은 것이 없을 때 FSWING 에 실을 자리 (주먹이 가장 멀리 나간 곳) */
    public static double[] reachPoint(double[] eye, double yawDeg, double pitchDeg, double reach) {
        double yawR = Math.toRadians(yawDeg), pitchR = Math.toRadians(pitchDeg);
        return new double[]{eye[0] + Math.cos(pitchR) * Math.sin(yawR) * reach, eye[1] + Math.sin(pitchR) * reach,
                eye[2] - Math.cos(pitchR) * Math.cos(yawR) * reach};
    }
}
