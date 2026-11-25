package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Point2D;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 순간이동 없이 "마우스 조작만으로" 바닥에서 정상까지 오르는 통합 테스트.
 * ClimbBot 의 걷기·턱 오르기 동작을 이어 붙여 PotClimbGame 을 한 틱씩 돌린다.
 * 지나간 길은 build/gameplay/full_climb_*.png 로 저장한다.
 *
 * 담당: 게임플레이팀
 */
class FullClimbTest {

    @Test
    void momClimbsToTheSummitWithTheHammerOnly() throws IOException {
        climbAll(Role.MOM);
    }

    @Test
    void dadClimbsToTheSummitWithTheHammerOnly() throws IOException {
        climbAll(Role.DAD);
    }

    private void climbAll(Role role) throws IOException {
        PotClimbGame game = new PotClimbGame();
        List<Integer> reached = new CopyOnWriteArrayList<>();
        game.setListener(reached::add);
        game.setup(role);
        List<PlayerState> trail = new ArrayList<>();
        StringBuilder log = new StringBuilder();

        // 사람처럼 오른다: 턱 하나를 오르고, 실패해서 아래 단으로 떨어지면 "지금 서 있는 단"부터 다시 오른다.
        // (11주차에 망치를 단단하게 바꾼 뒤, 굴뚝에서 한 단 떨어지면 같은 턱만 3번 시도하다 멈추던 것을 고쳤다)
        List<PizzeriaMap.Step> route = PizzeriaMap.route();
        int i = 0;
        int tries = 0, falls = 0;
        int maxTries = route.size() * 3;
        while (i < route.size() && !game.isAtSummit() && tries < maxTries) {
            PizzeriaMap.Step st = route.get(i);
            approach(game, st, trail);
            double gap = (st.faceX() - game.getLocalState().x()) * st.dir();
            play(game, ClimbBot.ledgeClimb(st.dir(), st.rise(), gap), ClimbBot.LEDGE_CLIMB_SECONDS, trail);
            tries++;
            PlayerState s = game.getLocalState();
            boolean done = game.isAtSummit() || Math.abs(s.y() - (st.toTop() + GameConfig.POT_RADIUS)) < 0.2;
            log.append(String.format("%s: 거리 %.2f 에서 → (%.2f, %.2f) %s%n", st.name(), gap, s.x(), s.y(),
                    done ? "성공" : "다시"));
            if (done) {
                i++;
                continue;
            }
            // 실패: 자세를 가다듬고 지금 높이에 맞는 단을 찾는다 (떨어졌으면 그 아래 단부터)
            play(game, new double[][] {{0, ClimbBot.READY_X * st.dir(), ClimbBot.READY_Y}}, 1.0, trail);
            int now = stepStandingOn(route, game.getLocalState());
            if (now >= 0 && now < i) {
                falls++;
                log.append(String.format("  → %s 단으로 떨어짐, 거기서 다시%n", route.get(now).name()));
            }
            if (now >= 0) i = now;
        }
        System.out.print(log);
        System.out.printf("%s 턱 오르기 시도 %d번, 떨어짐 %d번%n", role, tries, falls);

        File dir = new File("build/gameplay");
        dir.mkdirs();
        ImageIO.write(DebugRenderer.overview(game.getMap(), trail, 20), "png",
                new File(dir, "full_climb_" + role.name().toLowerCase() + ".png"));

        assertTrue(game.isAtSummit(), "정상에 못 갔다:\n" + log);
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached);
        System.out.printf("%s 등반 시간(게임 시간) %.0f 초%n", role, trail.size() * ClimbWorld.DT);
    }

    /** 턱 앞면에서 0.45~1.7 m 가 될 때까지 걷는다 (ClimbBot 턱 오르기가 되는 거리) */
    /** 지금 몸이 서 있는 단(그 단에서 다음 턱을 오르는 경로 단계)의 번호. 못 찾으면 -1 */
    private static int stepStandingOn(List<PizzeriaMap.Step> route, PlayerState s) {
        int best = -1;
        double bestErr = 0.25;
        for (int k = 0; k < route.size(); k++) {
            PizzeriaMap.Step st = route.get(k);
            double err = Math.abs(s.y() - (st.fromTop() + GameConfig.POT_RADIUS));
            if (err < bestErr) {
                bestErr = err;
                best = k;
            }
        }
        return best;
    }

    private void approach(PotClimbGame game, PizzeriaMap.Step st, List<PlayerState> trail) {
        for (int i = 0; i < 12; i++) {
            double gap = (st.faceX() - game.getLocalState().x()) * st.dir();
            if (gap > 1.7) {
                double reach = Math.min(1.7, gap - 0.3);           // 턱 앞 땅을 짚는다
                double pull = Math.max(0.3, Math.min(1.0, (gap - 1.3) / 1.2));
                play(game, ClimbBot.pullStride(st.dir(), reach, pull), ClimbBot.WALK_STRIDE_SECONDS, trail);
            } else if (gap < 0.45) {
                play(game, ClimbBot.pullStride(-st.dir(), 1.2, 0.3), ClimbBot.WALK_STRIDE_SECONDS, trail);
            } else {
                return;
            }
        }
    }

    /** 키프레임 오프셋을 마우스 목표로 바꿔 넣으며 게임을 한 틱씩 돌린다 */
    private void play(PotClimbGame game, double[][] keys, double seconds, List<PlayerState> trail) {
        int n = (int) Math.round(seconds / ClimbWorld.DT);
        for (int i = 0; i < n && !game.isAtSummit(); i++) {
            double[] o = ClimbBot.offsetAt(keys, i * ClimbWorld.DT);
            PlayerState s = game.getLocalState();
            game.setAimWorld(new Point2D.Double(s.x() + o[0], s.y() + o[1]));
            game.stepOnce();
            trail.add(game.getLocalState());
        }
    }
}
