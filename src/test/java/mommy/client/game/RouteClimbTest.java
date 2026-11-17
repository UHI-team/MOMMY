package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 맵의 오르는 길 단계마다, 아래 면에 항아리를 세우고 ClimbBot 의 턱 오르기 동작을 그대로 해서
 * 실제로 위 턱에 올라서는지 확인한다. 시작 거리와 손 빠르기(보통, 1.5 배 느리게)를 바꿔 가며 해 본다.
 * (조작으로 맵을 끝까지 오를 수 있고, 한 가지 정확한 동작에만 기대지 않는다는 증거)
 *
 * 담당: 게임플레이팀
 */
class RouteClimbTest {

    private final MapData map = PizzeriaMap.create();

    @Test
    void everyRouteStepCanBeClimbedWithTheHammer() {
        List<String> failures = new ArrayList<>();
        StringBuilder report = new StringBuilder();
        int tries = 0;
        for (PizzeriaMap.Step st : PizzeriaMap.route()) {
            for (double gap : gapsFor(st)) {
                for (double tempo : new double[] {1.0, 1.5}) {
                    String r = tryStep(st, gap, tempo);
                    tries++;
                    report.append(String.format("%-10s 높이 %.1f 거리 %.1f 빠르기 x%.1f : %s%n",
                            st.name(), st.rise(), gap, tempo, r));
                    if (!r.startsWith("OK")) failures.add(st.name() + " 거리 " + gap + " x" + tempo + " → " + r);
                }
            }
        }
        System.out.print(report);
        System.out.println("오르기 시도 " + tries + "번, 실패 " + failures.size() + "번");
        assertTrue(failures.isEmpty(), "오르지 못한 단계: " + failures);
    }

    /** 계단은 앞면에서 0.9·1.3·1.7 m, 굴뚝 턱은 좁아서 1.2·1.7 m 에서 시작해 본다 */
    private static double[] gapsFor(PizzeriaMap.Step st) {
        return st.name().contains("계단") ? new double[] {0.9, 1.3, 1.7} : new double[] {1.2, 1.7};
    }

    private String tryStep(PizzeriaMap.Step st, double gap, double tempo) {
        double sx = st.faceX() - st.dir() * gap;
        double sy = st.fromTop() + GameConfig.POT_RADIUS;
        ClimbWorld w = new ClimbWorld(map.terrain(), sx, sy);
        // 처음 0.5 초는 가만히 세워 둔다
        double[][] ready = {{0, ClimbBot.READY_X * st.dir(), ClimbBot.READY_Y}};
        ClimbBot.play(w, ready, 0.5);
        ClimbBot.play(w, ClimbBot.slowed(ClimbBot.ledgeClimb(st.dir(), st.rise(), gap), tempo),
                ClimbBot.LEDGE_CLIMB_SECONDS * tempo);
        List<PlayerState> trail = ClimbBot.play(w, ready, 1.0);
        PlayerState end = trail.get(trail.size() - 1);
        double standY = st.toTop() + GameConfig.POT_RADIUS;
        boolean onTop = Math.abs(end.y() - standY) < 0.15 && (end.x() - st.faceX()) * st.dir() > 0.15;
        boolean still = Math.hypot(end.vx(), end.vy()) < 0.3;
        String where = String.format("끝 위치 (%.2f, %.2f), 목표 높이 %.2f", end.x(), end.y(), standY);
        return (onTop && still ? "OK " : "실패 ") + where;
    }
}
